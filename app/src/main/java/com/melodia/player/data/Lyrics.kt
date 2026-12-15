package com.melodia.player.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class LyricLine(val timeMs: Long, val text: String)

data class Lyrics(val lines: List<LyricLine>, val synced: Boolean) {
    /** Index of the line that should be highlighted at [posMs] (-1 before the first line). */
    fun indexAt(posMs: Long): Int {
        var lo = 0; var hi = lines.lastIndex; var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (lines[mid].timeMs <= posMs) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        return ans
    }
}

object LrcParser {
    private val stamp = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""\[offset:\s*([+-]?\d+)]""", RegexOption.IGNORE_CASE)
    private val wordTag = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""") // enhanced-LRC word times

    fun parse(raw: String): Lyrics {
        val offset = offsetTag.find(raw)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val timed = mutableListOf<LyricLine>()
        val plain = mutableListOf<LyricLine>()
        for (rawLine in raw.lineSequence()) {
            val line = rawLine.trim().removePrefix("\uFEFF")
            val stamps = stamp.findAll(line).toList()
            if (stamps.isEmpty()) {
                if (line.isNotBlank() && !line.startsWith("[")) plain += LyricLine(0, line)
                continue
            }
            val text = wordTag.replace(line.substring(stamps.last().range.last + 1), "").trim()
            for (m in stamps) {
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                val ms = when (frac.length) {
                    0 -> 0L; 1 -> frac.toLong() * 100; 2 -> frac.toLong() * 10; else -> frac.take(3).toLong()
                }
                timed += LyricLine((min * 60_000 + sec * 1_000 + ms - offset).coerceAtLeast(0), text)
            }
        }
        return if (timed.isNotEmpty()) Lyrics(timed.sortedBy { it.timeMs }, true) else Lyrics(plain, false)
    }
}

/**
 * Lyrics lookup order:
 *  1. an .lrc you imported for that specific song (stored privately in the app)
 *  2. an .lrc inside the lyrics folder you picked (matched by file name / "Artist - Title" / title)
 *  3. lyrics embedded in the audio file's tags (ID3 SYLT/USLT, Vorbis comments, MP4 ©lyr)
 */
class LyricsRepository(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("lyrics", Context.MODE_PRIVATE)
    private val dir = File(ctx.filesDir, "lyrics").apply { mkdirs() }
    private var folderIndex: Map<String, Uri>? = null

    fun setFolder(uri: Uri) {
        ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        prefs.edit().putString("tree", uri.toString()).apply()
        folderIndex = null
    }

    suspend fun load(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        runCatching {
            val own = File(dir, "${song.id}.lrc")
            val text = if (own.exists()) own.readText() else findInFolder(song)
            text?.takeIf { it.isNotBlank() }?.let(LrcParser::parse)?.takeIf { it.lines.isNotEmpty() }
                ?: EmbeddedLyrics.read(ctx, song) // tags inside the audio file
        }.getOrNull()
    }

    suspend fun import(song: Song, uri: Uri) = withContext(Dispatchers.IO) {
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            File(dir, "${song.id}.lrc").outputStream().use { input.copyTo(it) }
        }
    }

    private fun index(): Map<String, Uri> {
        folderIndex?.let { return it }
        val map = HashMap<String, Uri>()
        val tree = prefs.getString("tree", null)?.let(Uri::parse)
        val root = tree?.let { DocumentFile.fromTreeUri(ctx, it) }
        fun walk(d: DocumentFile, depth: Int) {
            for (f in d.listFiles()) {
                val name = f.name ?: continue
                if (f.isDirectory && depth < 3) walk(f, depth + 1)
                else if (name.endsWith(".lrc", true)) map[name.dropLast(4).lowercase()] = f.uri
            }
        }
        root?.let { walk(it, 0) }
        folderIndex = map
        return map
    }

    private fun findInFolder(song: Song): String? {
        val idx = index()
        if (idx.isEmpty()) return null
        val keys = listOf(
            song.fileName.substringBeforeLast('.'),
            "${song.artist} - ${song.title}",
            song.title,
        ).map { it.lowercase() }
        val uri = keys.firstNotNullOfOrNull { idx[it] } ?: return null
        return ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    }
}
