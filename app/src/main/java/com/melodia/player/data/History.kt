package com.melodia.player.data

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/** One listening segment of one track. Metadata is copied so stats survive library changes. */
data class PlayRecord(
    val songId: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val genre: String,
    val startedAt: Long,
    val listenedMs: Long,
    val durationMs: Long,
    /** Listened to at least 30 s or half the track (or finished it) = a real "play", otherwise a skip. */
    val counted: Boolean,
    val completed: Boolean,
)

private class HistoryDb(ctx: Context) : SQLiteOpenHelper(ctx, "history.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE plays (
                _id INTEGER PRIMARY KEY AUTOINCREMENT,
                song_id INTEGER NOT NULL,
                title TEXT NOT NULL,
                artist TEXT NOT NULL,
                album TEXT NOT NULL,
                album_artist TEXT NOT NULL,
                genre TEXT NOT NULL,
                started_at INTEGER NOT NULL,
                listened_ms INTEGER NOT NULL,
                duration_ms INTEGER NOT NULL,
                counted INTEGER NOT NULL,
                completed INTEGER NOT NULL
            )"""
        )
        db.execSQL("CREATE INDEX plays_started ON plays(started_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
}

/** Local-only listening history (SQLite). Written from the playback service, read by the Stats screen. */
object HistoryStore {
    private var db: HistoryDb? = null
    private lateinit var prefs: SharedPreferences
    private val io = Executors.newSingleThreadExecutor()

    private val _changes = MutableStateFlow(0)
    /** Bumps whenever the history changes, so open Stats screens refresh. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private val _enabled = MutableStateFlow(true)
    val enabledFlow: StateFlow<Boolean> = _enabled.asStateFlow()
    val enabled: Boolean get() = _enabled.value

    @Synchronized
    fun init(ctx: Context) {
        if (db != null) return
        val app = ctx.applicationContext
        db = HistoryDb(app)
        prefs = app.getSharedPreferences("history", Context.MODE_PRIVATE)
        _enabled.value = prefs.getBoolean("enabled", true)
    }

    fun setEnabled(on: Boolean) {
        _enabled.value = on
        if (::prefs.isInitialized) prefs.edit().putBoolean("enabled", on).apply()
    }

    /** Inserts the record the first time, then updates the same row as the listening time grows. */
    fun save(rowId: AtomicLong, r: PlayRecord) {
        val database = db ?: return
        io.execute {
            runCatching {
                val cv = ContentValues().apply {
                    put("song_id", r.songId)
                    put("title", r.title)
                    put("artist", r.artist)
                    put("album", r.album)
                    put("album_artist", r.albumArtist)
                    put("genre", r.genre)
                    put("started_at", r.startedAt)
                    put("listened_ms", r.listenedMs)
                    put("duration_ms", r.durationMs)
                    put("counted", if (r.counted) 1 else 0)
                    put("completed", if (r.completed) 1 else 0)
                }
                val id = rowId.get()
                if (id == 0L) rowId.set(database.writableDatabase.insert("plays", null, cv))
                else database.writableDatabase.update("plays", cv, "_id = ?", arrayOf(id.toString()))
                _changes.update { it + 1 }
            }
        }
    }

    fun clear() {
        val database = db ?: return
        io.execute {
            runCatching { database.writableDatabase.delete("plays", null, null) }
            _changes.update { it + 1 }
        }
    }

    fun load(sinceMs: Long): List<PlayRecord> {
        val database = db ?: return emptyList()
        val out = ArrayList<PlayRecord>()
        runCatching {
            database.readableDatabase.query(
                "plays", null, "started_at >= ?", arrayOf(sinceMs.toString()), null, null, "started_at ASC"
            ).use { c ->
                val iSong = c.getColumnIndexOrThrow("song_id")
                val iTitle = c.getColumnIndexOrThrow("title")
                val iArtist = c.getColumnIndexOrThrow("artist")
                val iAlbum = c.getColumnIndexOrThrow("album")
                val iAA = c.getColumnIndexOrThrow("album_artist")
                val iGenre = c.getColumnIndexOrThrow("genre")
                val iStart = c.getColumnIndexOrThrow("started_at")
                val iListened = c.getColumnIndexOrThrow("listened_ms")
                val iDur = c.getColumnIndexOrThrow("duration_ms")
                val iCounted = c.getColumnIndexOrThrow("counted")
                val iDone = c.getColumnIndexOrThrow("completed")
                while (c.moveToNext()) {
                    out += PlayRecord(
                        songId = c.getLong(iSong), title = c.getString(iTitle), artist = c.getString(iArtist),
                        album = c.getString(iAlbum), albumArtist = c.getString(iAA), genre = c.getString(iGenre),
                        startedAt = c.getLong(iStart), listenedMs = c.getLong(iListened),
                        durationMs = c.getLong(iDur), counted = c.getInt(iCounted) != 0,
                        completed = c.getInt(iDone) != 0,
                    )
                }
            }
        }
        return out
    }

    // ---------------------------------------------------------------- import support

    class ImportResult(val added: Int, val duplicates: Int)

    /** A listen is identified by which song and when it started. */
    private fun keyOf(r: PlayRecord) = "${r.songId}:${r.startedAt}"

    private fun existingKeys(): HashSet<String> {
        val out = HashSet<String>()
        val database = db ?: return out
        runCatching {
            database.readableDatabase.rawQuery("SELECT song_id, started_at FROM plays", null).use { c ->
                while (c.moveToNext()) out += "${c.getLong(0)}:${c.getLong(1)}"
            }
        }
        return out
    }

    /** How many of [records] are not in the history yet (also ignores repeats inside the file). */
    fun countNew(records: List<PlayRecord>): Int {
        val seen = existingKeys()
        var n = 0
        for (r in records) if (seen.add(keyOf(r))) n++
        return n
    }

    /** Merge (skip listens already present) or replace the whole history. Blocks until done. */
    fun importRecords(records: List<PlayRecord>, replace: Boolean): ImportResult {
        val database = db ?: return ImportResult(0, 0)
        return io.submit(Callable {
            val wdb = database.writableDatabase
            var added = 0
            var duplicates = 0
            wdb.beginTransaction()
            try {
                if (replace) wdb.delete("plays", null, null)
                val seen = if (replace) HashSet<String>() else existingKeys()
                val stmt = wdb.compileStatement(
                    "INSERT INTO plays (song_id, title, artist, album, album_artist, genre, started_at, " +
                        "listened_ms, duration_ms, counted, completed) VALUES (?,?,?,?,?,?,?,?,?,?,?)"
                )
                for (r in records) {
                    if (!seen.add(keyOf(r))) { duplicates++; continue }
                    stmt.clearBindings()
                    stmt.bindLong(1, r.songId)
                    stmt.bindString(2, r.title)
                    stmt.bindString(3, r.artist)
                    stmt.bindString(4, r.album)
                    stmt.bindString(5, r.albumArtist)
                    stmt.bindString(6, r.genre)
                    stmt.bindLong(7, r.startedAt)
                    stmt.bindLong(8, r.listenedMs)
                    stmt.bindLong(9, r.durationMs)
                    stmt.bindLong(10, if (r.counted) 1 else 0)
                    stmt.bindLong(11, if (r.completed) 1 else 0)
                    stmt.executeInsert()
                    added++
                }
                stmt.close()
                wdb.setTransactionSuccessful()
            } finally {
                wdb.endTransaction()
            }
            _changes.update { it + 1 }
            ImportResult(added, duplicates)
        }).get()
    }

    /** Every calendar day (device time zone) on which something was listened to. */
    fun activeDays(): List<LocalDate> {
        val database = db ?: return emptyList()
        val out = ArrayList<LocalDate>()
        runCatching {
            database.readableDatabase.rawQuery(
                "SELECT DISTINCT date(started_at / 1000, 'unixepoch', 'localtime') FROM plays", null
            ).use { c ->
                while (c.moveToNext()) {
                    runCatching { out += LocalDate.parse(c.getString(0)) }
                }
            }
        }
        return out.sorted()
    }
}
