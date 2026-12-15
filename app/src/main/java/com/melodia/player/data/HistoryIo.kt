package com.melodia.player.data

import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.Reader
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlin.math.abs

enum class ExportFormat(val mime: String) {
    /** Every listen, lossless; can be imported again. */
    HISTORY_JSON("application/json"),
    /** Same data for Excel / Google Sheets; can be imported again. */
    HISTORY_CSV("text/csv"),
    /** Habits, charts and top lists of the selected range as a report (not importable). */
    SUMMARY_JSON("application/json"),
}

class ParsedHistory(val records: List<PlayRecord>, val skippedRows: Int, val isSummary: Boolean)

/** A parsed file waiting for the user to choose merge / replace. */
class PendingImport(val records: List<PlayRecord>, val skippedRows: Int, val newCount: Int)

/** Reading and writing listening history as JSON / CSV (streamed, so large histories are fine). */
object HistoryIo {
    private const val DAY_MS = 24L * 60 * 60 * 1000

    // ------------------------------------------------------------------ export

    fun writeJson(out: OutputStream, records: List<PlayRecord>): Int {
        val w = JsonWriter(BufferedWriter(OutputStreamWriter(out, Charsets.UTF_8)))
        w.beginObject()
        w.kv("app", "Melodia")
        w.kv("type", "listening_history")
        w.kv("version", 1)
        w.kv("exportedAt", System.currentTimeMillis())
        w.kv("count", records.size)
        w.name("records").beginArray()
        for (r in records) {
            w.beginObject()
            w.kv("songId", r.songId)
            w.kv("title", r.title)
            w.kv("artist", r.artist)
            w.kv("album", r.album)
            w.kv("albumArtist", r.albumArtist)
            w.kv("genre", r.genre)
            w.kv("startedAt", r.startedAt)
            w.kv("listenedMs", r.listenedMs)
            w.kv("durationMs", r.durationMs)
            w.name("counted").value(r.counted)
            w.name("completed").value(r.completed)
            w.endObject()
        }
        w.endArray()
        w.endObject()
        w.flush()
        return records.size
    }

    fun writeCsv(out: OutputStream, records: List<PlayRecord>): Int {
        val w = BufferedWriter(OutputStreamWriter(out, Charsets.UTF_8))
        w.write("\uFEFF") // BOM: lets Excel detect UTF-8
        w.write("started_at,started_at_iso,song_id,title,artist,album,album_artist,genre,listened_ms,duration_ms,counted,completed\r\n")
        for (r in records) {
            w.write(
                listOf(
                    r.startedAt.toString(), Instant.ofEpochMilli(r.startedAt).toString(), r.songId.toString(),
                    csv(r.title), csv(r.artist), csv(r.album), csv(r.albumArtist), csv(r.genre),
                    r.listenedMs.toString(), r.durationMs.toString(),
                    if (r.counted) "1" else "0", if (r.completed) "1" else "0",
                ).joinToString(",")
            )
            w.write("\r\n")
        }
        w.flush()
        return records.size
    }

    /** Habits report for one range. Human readable, meant for sharing/analysis (not re-importable). */
    fun writeSummary(out: OutputStream, s: Stats) {
        val w = JsonWriter(BufferedWriter(OutputStreamWriter(out, Charsets.UTF_8)))
        w.setIndent("  ")
        w.beginObject()
        w.kv("app", "Melodia")
        w.kv("type", "stats_summary")
        w.kv("version", 1)
        w.kv("generatedAt", Instant.now().toString())
        w.kv("range", s.range.label)

        w.name("totals").beginObject()
        w.kv("listenedMs", s.totalMs)
        if (s.previousMs != null) w.kv("previousPeriodListenedMs", s.previousMs)
        w.kv("plays", s.plays)
        w.kv("skips", s.skips)
        w.kv("uniqueSongs", s.uniqueSongs)
        w.kv("uniqueArtists", s.uniqueArtists)
        w.kv("activeDays", s.activeDays)
        w.kv("avgPerActiveDayMs", s.avgPerActiveDayMs)
        w.endObject()

        w.name("habits").beginObject()
        w.kv("sessions", s.sessions)
        w.kv("longestSessionMs", s.longestSessionMs)
        w.kv("currentStreakDays", s.streak)
        w.kv("bestStreakDays", s.bestStreak)
        s.hourMs.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }?.let { w.kv("peakHour", it.index) }
        s.weekdayMs.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }
            ?.let { w.kv("favouriteWeekday", java.time.DayOfWeek.of(it.index + 1).name) }
        w.name("listenedMsByHour").beginArray(); s.hourMs.forEach { w.value(it) }; w.endArray()
        w.name("listenedMsByWeekday").beginArray(); s.weekdayMs.forEach { w.value(it) }; w.endArray() // Monday first
        w.endObject()

        w.name("chart").beginObject()
        w.kv("title", s.barsTitle)
        w.name("bars").beginArray()
        for (b in s.bars) { w.beginObject(); w.kv("label", b.label); w.kv("listenedMs", b.valueMs); w.endObject() }
        w.endArray()
        w.endObject()

        w.name("top").beginObject()
        w.items("songs", s.topSongs)
        w.items("artists", s.topArtists)
        w.items("albums", s.topAlbums)
        w.items("genres", s.topGenres)
        w.endObject()

        w.endObject()
        w.flush()
    }

    // ------------------------------------------------------------------ import

    /** Reads a JSON backup or a CSV. The format is detected from the content, not the file name. */
    fun read(input: InputStream): ParsedHistory {
        val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
        reader.mark(64 * 1024)
        var c = reader.read()
        while (c != -1 && (c.toChar().isWhitespace() || c == 0xFEFF)) c = reader.read()
        reader.reset()
        return if (c == '{'.code || c == '['.code) readJson(reader) else readCsv(reader)
    }

    private fun readJson(reader: Reader): ParsedHistory {
        val out = ArrayList<PlayRecord>()
        var skipped = 0
        var type: String? = null
        JsonReader(reader).use { r ->
            fun records() {
                r.beginArray()
                while (r.hasNext()) {
                    val rec = readJsonRecord(r)
                    if (rec != null) out += rec else skipped++
                }
                r.endArray()
            }
            if (r.peek() == JsonToken.BEGIN_ARRAY) records()
            else {
                r.beginObject()
                while (r.hasNext()) {
                    when (r.nextName()) {
                        "type" -> type = r.str()
                        "records" -> records()
                        else -> r.skipValue()
                    }
                }
                r.endObject()
            }
        }
        return ParsedHistory(out, skipped, type == "stats_summary")
    }

    private fun readJsonRecord(r: JsonReader): PlayRecord? {
        var songId: Long? = null
        var title = ""; var artist = ""; var album = ""; var albumArtist = ""; var genre = ""
        var startedAt = 0L; var listened = 0L; var duration = 0L
        var counted: Boolean? = null; var completed = false
        r.beginObject()
        while (r.hasNext()) {
            when (r.nextName()) {
                "songId" -> songId = r.lng()
                "title" -> title = r.str()
                "artist" -> artist = r.str()
                "album" -> album = r.str()
                "albumArtist" -> albumArtist = r.str()
                "genre" -> genre = r.str()
                "startedAt" -> startedAt = r.lng()
                "listenedMs" -> listened = r.lng()
                "durationMs" -> duration = r.lng()
                "counted" -> counted = r.bool()
                "completed" -> completed = r.bool()
                else -> r.skipValue()
            }
        }
        r.endObject()
        return build(songId, title, artist, album, albumArtist, genre, startedAt, listened, duration, counted, completed)
    }

    private fun readCsv(reader: Reader): ParsedHistory {
        val parser = CsvParser(reader)
        val header = parser.nextRow() ?: return ParsedHistory(emptyList(), 0, false)
        val col = HashMap<String, Int>()
        header.forEachIndexed { i, h -> col[norm(h)] = i }

        val out = ArrayList<PlayRecord>()
        var skipped = 0
        while (true) {
            val row = parser.nextRow() ?: break
            if (row.size == 1 && row[0].isBlank()) continue // blank line
            fun get(vararg names: String): String? = names.firstNotNullOfOrNull { n ->
                col[n]?.let { i -> row.getOrNull(i) }?.trim()?.takeIf { it.isNotEmpty() }
            }
            val startedAt = get("startedat")?.toLongOrNull()?.let { if (it < 100_000_000_000L) it * 1000 else it }
                ?: get("startedatiso", "date", "timestamp", "time")?.let { parseTime(it) } ?: 0L
            val rec = build(
                songId = get("songid")?.toLongOrNull(),
                title = unguard(get("title").orEmpty()),
                artist = unguard(get("artist").orEmpty()),
                album = unguard(get("album").orEmpty()),
                albumArtist = unguard(get("albumartist").orEmpty()),
                genre = unguard(get("genre").orEmpty()),
                startedAt = startedAt,
                listened = get("listenedms")?.toLongOrNull() ?: -1L,
                duration = get("durationms")?.toLongOrNull() ?: 0L,
                counted = get("counted")?.let { parseBool(it) },
                completed = get("completed")?.let { parseBool(it) } ?: false,
            )
            if (rec != null) out += rec else skipped++
        }
        return ParsedHistory(out, skipped, false)
    }

    private fun build(
        songId: Long?, title: String, artist: String, album: String, albumArtist: String, genre: String,
        startedAt: Long, listened: Long, duration: Long, counted: Boolean?, completed: Boolean,
    ): PlayRecord? {
        val now = System.currentTimeMillis()
        if (startedAt <= 0L || startedAt > now + DAY_MS) return null
        if (listened < 0L || listened > DAY_MS) return null
        val dur = duration.coerceIn(0L, DAY_MS)
        // Files from elsewhere may lack a song id: derive a stable negative one so grouping still works.
        val id = songId ?: -(abs((title.lowercase() + "\u0000" + artist.lowercase()).hashCode().toLong()) + 1)
        val threshold = if (dur > 0) minOf(30_000L, dur / 2) else 30_000L
        return PlayRecord(
            songId = id, title = title.take(300), artist = artist.take(300), album = album.take(300),
            albumArtist = albumArtist.take(300), genre = genre.take(100),
            startedAt = startedAt, listenedMs = listened, durationMs = dur,
            counted = counted ?: (completed || listened >= threshold), completed = completed,
        )
    }

    // ------------------------------------------------------------------ helpers

    private fun JsonWriter.kv(k: String, v: String) { name(k).value(v) }
    private fun JsonWriter.kv(k: String, v: Long) { name(k).value(v) }
    private fun JsonWriter.kv(k: String, v: Int) { name(k).value(v.toLong()) }

    private fun JsonWriter.items(key: String, list: List<RankedItem>) {
        name(key).beginArray()
        for (i in list) {
            beginObject()
            kv("title", i.title)
            if (i.subtitle.isNotBlank()) kv("subtitle", i.subtitle)
            kv("plays", i.plays)
            kv("listenedMs", i.listenedMs)
            endObject()
        }
        endArray()
    }

    private fun JsonReader.str(): String =
        if (peek() == JsonToken.NULL) { nextNull(); "" } else nextString()

    private fun JsonReader.lng(): Long =
        if (peek() == JsonToken.NULL) { nextNull(); 0L } else nextLong()

    private fun JsonReader.bool(): Boolean = when (peek()) {
        JsonToken.BOOLEAN -> nextBoolean()
        JsonToken.NULL -> { nextNull(); false }
        else -> nextString().let { parseBool(it) }
    }

    private fun parseBool(s: String) = s.trim().lowercase().let { it == "1" || it == "true" || it == "yes" }

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    private fun parseTime(s: String): Long? = runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { LocalDateTime.parse(s.replace(' ', 'T')).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { LocalDate.parse(s).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()

    /** Quotes a CSV field, and neutralises spreadsheet formulas ("=...", "+...", "-...", "@..."). */
    private fun csv(value: String): String {
        var v = value
        if (v.isNotEmpty() && v[0] in "=+-@\t\r") v = "'$v"
        return if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v
    }

    /** Undo the formula guard added by [csv]. */
    private fun unguard(v: String) = if (v.length > 1 && v[0] == '\'' && v[1] in "=+-@\t\r") v.substring(1) else v

    /** Small RFC 4180 reader: quoted fields, escaped quotes and newlines inside quotes. */
    private class CsvParser(private val r: BufferedReader) {
        constructor(reader: Reader) : this(reader as? BufferedReader ?: BufferedReader(reader))

        fun nextRow(): List<String>? {
            val fields = ArrayList<String>()
            val sb = StringBuilder()
            var inQuotes = false
            var any = false
            while (true) {
                val c = r.read()
                if (c == -1) {
                    if (!any) return null
                    fields += sb.toString()
                    return fields
                }
                any = true
                val ch = c.toChar()
                if (inQuotes) {
                    if (ch == '"') {
                        r.mark(1)
                        val n = r.read()
                        if (n == '"'.code) sb.append('"')
                        else { inQuotes = false; if (n != -1) r.reset() }
                    } else sb.append(ch)
                } else when (ch) {
                    '"' -> if (sb.isEmpty()) inQuotes = true else sb.append(ch)
                    ',' -> { fields += sb.toString(); sb.setLength(0) }
                    '\r' -> {}
                    '\n' -> { fields += sb.toString(); return fields }
                    '\uFEFF' -> {}
                    else -> sb.append(ch)
                }
            }
        }
    }
}
