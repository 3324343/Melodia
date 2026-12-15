package com.melodia.player.data

import android.content.Context
import android.os.ParcelFileDescriptor
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets.ISO_8859_1
import java.nio.charset.StandardCharsets.UTF_16BE
import java.nio.charset.StandardCharsets.UTF_16LE
import java.nio.charset.StandardCharsets.UTF_8

/**
 * Reads lyrics stored inside the audio file's own tags, without any third-party library:
 *  - MP3 / ID3v2.2-2.4 : SYLT (synchronised, ms timestamps) and USLT (plain, or LRC text inside USLT)
 *  - FLAC               : Vorbis comment LYRICS / UNSYNCEDLYRICS / SYNCEDLYRICS
 *  - Ogg Vorbis / Opus  : same Vorbis comments (when the comment header fits the first 512 KB)
 *  - M4A / MP4 / AAC    : the ©lyr atom
 * Many taggers store full LRC text in these fields, so every text result goes through LrcParser.
 */
object EmbeddedLyrics {
    private const val MAX_BLOCK = 8 * 1024 * 1024
    private val vorbisKeys = setOf("LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS", "SYNCEDLYRICS", "LYRICS_SYNCED")

    fun read(ctx: Context, song: Song): Lyrics? = runCatching {
        val pfd = ctx.contentResolver.openFileDescriptor(song.uri, "r") ?: return@runCatching null
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { ins -> parse(ins.channel) }
    }.getOrNull()

    private fun parse(ch: FileChannel): Lyrics? {
        val head = readAt(ch, 0, 12)
        return when {
            head.startsWith("ID3") -> id3(ch, head)
            head.startsWith("fLaC") -> flac(ch)
            head.startsWith("OggS") -> ogg(ch)
            head.size >= 8 && String(head, 4, 4, ISO_8859_1) == "ftyp" -> mp4(ch)
            else -> null
        }
    }

    // ---------------- ID3v2 ----------------

    private fun id3(ch: FileChannel, h: ByteArray): Lyrics? {
        if (h.size < 10) return null
        val ver = u8(h, 3)
        if (ver !in 2..4) return null
        val flags = u8(h, 5)
        val unsync = (flags and 0x80) != 0
        val end = 10L + synchsafe(h, 6)
        var pos = 10L
        if ((flags and 0x40) != 0 && ver >= 3) { // extended header
            val eh = readAt(ch, pos, 4)
            if (eh.size < 4) return null
            pos += if (ver == 4) synchsafe(eh, 0).toLong() else be32(eh, 0) + 4
        }
        val idLen = if (ver == 2) 3 else 4
        val hdrLen = if (ver == 2) 6 else 10
        var uslt: String? = null
        var sylt: Lyrics? = null

        while (pos + hdrLen <= end) {
            val fh = readAt(ch, pos, hdrLen)
            if (fh.size < hdrLen || fh[0].toInt() == 0) break
            val id = String(fh, 0, idLen, ISO_8859_1)
            val size = when (ver) {
                2 -> (u8(fh, 3) shl 16) or (u8(fh, 4) shl 8) or u8(fh, 5)
                4 -> synchsafe(fh, 4)
                else -> be32(fh, 4).toInt()
            }
            if (size <= 0 || pos + hdrLen + size > end) break
            val wanted = id == "USLT" || id == "ULT" || id == "SYLT" || id == "SLT"
            if (wanted && size <= MAX_BLOCK) {
                var data = readAt(ch, pos + hdrLen, size)
                if (unsync) data = deunsync(data)
                if (ver == 4 && (u8(fh, 9) and 0x01) != 0 && data.size > 4) data = data.copyOfRange(4, data.size)
                when (id) {
                    "USLT", "ULT" -> if (uslt == null) uslt = usltText(data)
                    else -> if (sylt == null) sylt = syltLines(data)
                }
            }
            pos += hdrLen + size
        }
        return sylt ?: uslt?.let { LrcParser.parse(it).takeIf { l -> l.lines.isNotEmpty() } }
    }

    private fun usltText(d: ByteArray): String? {
        if (d.size < 5) return null
        val enc = u8(d, 0)
        val t = termIdx(d, 4, enc)
        if (t < 0) return null
        val s = t + termLen(enc)
        return decode(d, s, d.size - s, enc).takeIf { it.isNotBlank() }
    }

    private fun syltLines(d: ByteArray): Lyrics? {
        if (d.size < 8) return null
        val enc = u8(d, 0)
        if (u8(d, 4) != 2) return null // only millisecond timestamps (format 2) are supported
        val t0 = termIdx(d, 6, enc)
        if (t0 < 0) return null
        var p = t0 + termLen(enc)
        val lines = mutableListOf<LyricLine>()
        while (p < d.size) {
            val t = termIdx(d, p, enc)
            if (t < 0) break
            val text = decode(d, p, t - p, enc).trim('\n', '\r', ' ')
            p = t + termLen(enc)
            if (p + 4 > d.size) break
            lines += LyricLine(be32(d, p), text)
            p += 4
        }
        return if (lines.isNotEmpty()) Lyrics(lines.sortedBy { it.timeMs }, true) else null
    }

    // ---------------- FLAC / Ogg (Vorbis comments) ----------------

    private fun flac(ch: FileChannel): Lyrics? {
        var pos = 4L
        for (i in 0 until 64) {
            val h = readAt(ch, pos, 4)
            if (h.size < 4) return null
            val last = (u8(h, 0) and 0x80) != 0
            val type = u8(h, 0) and 0x7F
            val len = (u8(h, 1) shl 16) or (u8(h, 2) shl 8) or u8(h, 3)
            if (type == 4) {
                if (len > MAX_BLOCK) return null
                return vorbis(readAt(ch, pos + 4, len), 0)
            }
            if (last) return null
            pos += 4L + len
        }
        return null
    }

    private fun ogg(ch: FileChannel): Lyrics? {
        val b = readAt(ch, 0, 512 * 1024)
        var i = indexOf(b, "OpusTags".toByteArray(ISO_8859_1))
        if (i >= 0) return vorbis(b, i + 8)
        i = indexOf(b, "\u0003vorbis".toByteArray(ISO_8859_1))
        if (i >= 0) return vorbis(b, i + 7)
        return null
    }

    private fun vorbis(b: ByteArray, start: Int): Lyrics? {
        var p = start
        if (p + 4 > b.size) return null
        p += 4 + le32(b, p)
        if (p < 0 || p + 4 > b.size) return null
        val count = le32(b, p); p += 4
        for (i in 0 until count) {
            if (p + 4 > b.size) return null
            val len = le32(b, p); p += 4
            if (len < 0 || p + len > b.size) return null
            val s = String(b, p, len, UTF_8); p += len
            val eq = s.indexOf('=')
            if (eq > 0 && s.substring(0, eq).uppercase() in vorbisKeys) {
                return LrcParser.parse(s.substring(eq + 1)).takeIf { it.lines.isNotEmpty() }
            }
        }
        return null
    }

    // ---------------- MP4 / M4A ----------------

    private fun mp4(ch: FileChannel): Lyrics? {
        var found: String? = null
        val containers = setOf("moov", "udta", "ilst")
        fun walk(start: Long, end: Long) {
            var pos = start
            while (found == null && pos + 8 <= end) {
                val h = readAt(ch, pos, 16)
                if (h.size < 8) return
                var size = be32(h, 0)
                var hdr = 8L
                val type = String(h, 4, 4, ISO_8859_1)
                if (size == 1L && h.size >= 16) { size = (be32(h, 8) shl 32) or be32(h, 12); hdr = 16 }
                else if (size == 0L) size = end - pos
                if (size < hdr || pos + size > end) return
                when {
                    type in containers -> walk(pos + hdr, pos + size)
                    type == "meta" -> walk(pos + hdr + 4, pos + size)
                    type == "\u00A9lyr" -> { // child "data" atom: size, "data", flags(4), locale(4), text
                        val d = readAt(ch, pos + hdr, 8)
                        val dsize = if (d.size >= 8) be32(d, 0) else 0L
                        if (dsize in 17..MAX_BLOCK.toLong()) {
                            val tb = readAt(ch, pos + hdr + 16, (dsize - 16).toInt())
                            found = String(tb, UTF_8)
                        }
                    }
                }
                pos += size
            }
        }
        walk(0, ch.size())
        return found?.let { LrcParser.parse(it).takeIf { l -> l.lines.isNotEmpty() } }
    }

    // ---------------- helpers ----------------

    private fun readAt(ch: FileChannel, pos: Long, len: Int): ByteArray {
        val bb = ByteBuffer.allocate(len)
        var p = pos
        while (bb.hasRemaining()) {
            val n = ch.read(bb, p)
            if (n <= 0) break
            p += n
        }
        return bb.array().copyOf(bb.position())
    }

    private fun ByteArray.startsWith(s: String) = size >= s.length && s.indices.all { this[it] == s[it].code.toByte() }
    private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
    private fun be32(b: ByteArray, o: Int): Long =
        (u8(b, o).toLong() shl 24) or (u8(b, o + 1).toLong() shl 16) or (u8(b, o + 2).toLong() shl 8) or u8(b, o + 3).toLong()
    private fun le32(b: ByteArray, o: Int): Int =
        u8(b, o) or (u8(b, o + 1) shl 8) or (u8(b, o + 2) shl 16) or (u8(b, o + 3) shl 24)
    private fun synchsafe(b: ByteArray, o: Int): Int =
        ((u8(b, o) and 0x7F) shl 21) or ((u8(b, o + 1) and 0x7F) shl 14) or ((u8(b, o + 2) and 0x7F) shl 7) or (u8(b, o + 3) and 0x7F)

    private fun deunsync(b: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(b.size)
        var i = 0
        while (i < b.size) {
            out.write(b[i].toInt())
            if (b[i] == 0xFF.toByte() && i + 1 < b.size && b[i + 1] == 0.toByte()) i++
            i++
        }
        return out.toByteArray()
    }

    private fun indexOf(hay: ByteArray, needle: ByteArray): Int {
        outer@ for (i in 0..hay.size - needle.size) {
            for (j in needle.indices) if (hay[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }

    private fun termLen(enc: Int) = if (enc == 1 || enc == 2) 2 else 1

    private fun termIdx(b: ByteArray, from: Int, enc: Int): Int {
        if (enc == 1 || enc == 2) {
            var i = from
            while (i + 1 < b.size) {
                if (b[i] == 0.toByte() && b[i + 1] == 0.toByte()) return i
                i += 2
            }
            return -1
        }
        for (i in from until b.size) if (b[i] == 0.toByte()) return i
        return -1
    }

    private fun decode(b: ByteArray, off: Int, len: Int, enc: Int): String {
        if (len <= 0) return ""
        return when (enc) {
            0 -> String(b, off, len, ISO_8859_1)
            1 -> when {
                len >= 2 && u8(b, off) == 0xFE && u8(b, off + 1) == 0xFF -> String(b, off + 2, len - 2, UTF_16BE)
                len >= 2 && u8(b, off) == 0xFF && u8(b, off + 1) == 0xFE -> String(b, off + 2, len - 2, UTF_16LE)
                else -> String(b, off, len, UTF_16LE)
            }
            2 -> String(b, off, len, UTF_16BE)
            else -> String(b, off, len, UTF_8)
        }
    }
}
