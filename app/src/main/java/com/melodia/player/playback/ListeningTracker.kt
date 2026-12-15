package com.melodia.player.playback

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.melodia.player.data.HistoryStore
import com.melodia.player.data.PlayRecord
import java.util.concurrent.atomic.AtomicLong

/**
 * Measures how long each track is *actually* played (pauses and skipped time don't count) and
 * writes it to [HistoryStore]. It lives in the playback service, so it keeps working with the
 * app closed and while casting. The row is saved on pause / track change / stop and then
 * updated in place, so one listen is always exactly one record.
 */
class ListeningTracker {

    private class Segment(
        val songId: Long,
        val title: String,
        val artist: String,
        val album: String,
        val albumArtist: String,
        val genre: String,
    ) {
        var startedAt = System.currentTimeMillis()
        var listenedMs = 0L
        var durationMs = 0L
        var completed = false
        val rowId = AtomicLong(0)
    }

    private var seg: Segment? = null
    private var lastItem: MediaItem? = null
    private var playingSince = 0L // elapsedRealtime while playing, else 0

    private fun accumulate() {
        if (playingSince != 0L) {
            val now = SystemClock.elapsedRealtime()
            seg?.let { it.listenedMs += now - playingSince }
            playingSince = now
        }
    }

    private fun begin(item: MediaItem?, durationMs: Long): Segment? {
        lastItem = item
        if (item == null) return null
        val id = item.mediaId.toLongOrNull() ?: return null
        val md = item.mediaMetadata
        return Segment(
            id, md.title?.toString().orEmpty(), md.artist?.toString().orEmpty(),
            md.albumTitle?.toString().orEmpty(), md.albumArtist?.toString().orEmpty(),
            md.genre?.toString().orEmpty()
        ).also { it.durationMs = durationMs.coerceAtLeast(0L) }
    }

    /** Start tracking whatever [player] is doing right now (used after switching players). */
    fun attach(player: Player) {
        flush()
        seg = begin(player.currentMediaItem, player.duration.takeIf { it > 0 } ?: 0L)
        if (player.isPlaying) playingSince = SystemClock.elapsedRealtime()
    }

    fun onTransition(item: MediaItem?, previousFinished: Boolean, durationMs: Long) {
        accumulate()
        seg?.let { it.completed = previousFinished; save(it) }
        seg = begin(item, durationMs)
    }

    fun onPlaying(playing: Boolean) {
        if (playing) {
            if (playingSince == 0L) {
                playingSince = SystemClock.elapsedRealtime()
                seg?.let { if (it.listenedMs == 0L && it.rowId.get() == 0L) it.startedAt = System.currentTimeMillis() }
            }
        } else {
            accumulate()
            playingSince = 0L
            seg?.let { save(it) }
        }
    }

    fun onDuration(ms: Long) {
        if (ms > 0) seg?.durationMs = ms
    }

    /** The queue finished: record the last track as completed and get ready for a replay. */
    fun onEnded() {
        accumulate()
        playingSince = 0L
        val s = seg ?: return
        s.completed = true
        save(s)
        seg = begin(lastItem, s.durationMs)
    }

    fun flush() {
        accumulate()
        playingSince = 0L
        seg?.let { save(it) }
        seg = null
    }

    private fun save(s: Segment) {
        if (!HistoryStore.enabled || s.listenedMs < MIN_RECORD_MS) return // ignore accidental taps
        val threshold = if (s.durationMs > 0) minOf(COUNT_MS, s.durationMs / 2) else COUNT_MS
        HistoryStore.save(
            s.rowId,
            PlayRecord(
                songId = s.songId, title = s.title, artist = s.artist, album = s.album,
                albumArtist = s.albumArtist, genre = s.genre, startedAt = s.startedAt,
                listenedMs = s.listenedMs, durationMs = s.durationMs,
                counted = s.completed || s.listenedMs >= threshold,
                completed = s.completed,
            )
        )
    }

    private companion object {
        const val MIN_RECORD_MS = 3_000L // below this it's an accidental tap
        const val COUNT_MS = 30_000L     // 30 s or half the track counts as a play
    }
}
