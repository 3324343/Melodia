package com.melodia.player.playback

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.melodia.player.data.PlaybackSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * A real overlapping crossfade with one session player.
 *
 * ~2.5 s before the fade starts, a second "tail" player is pre-loaded with the current track at the
 * point where the fade will begin. When the track is [crossfadeMs] from its end, the tail starts
 * playing that last stretch (fading out) while the main player jumps to the next track (fading in),
 * using equal-power curves. The media session only ever sees the main player, so the queue, the
 * notification and the statistics behave exactly as usual.
 *
 * If the tail isn't ready in time, nothing special happens: the transition is the normal gapless one.
 */
class CrossfadeManager(
    private val ctx: Context,
    private val main: ExoPlayer,
    private val scope: CoroutineScope,
    private val isActive: () -> Boolean,
    private val setGain: (Float) -> Unit,
    private val settings: () -> PlaybackSettings,
) {
    private var tail: ExoPlayer? = null
    private var armedFor: String? = null
    private var ticker: Job? = null
    private var fade: Job? = null
    private var selfAdvance = false

    /** Whether the most recent item transition was started by this crossfade. */
    var lastTransitionWasSelf = false
        private set

    fun start() {
        ticker = scope.launch {
            while (true) {
                delay(if (settings().crossfadeMs > 0L) TICK_MS else IDLE_MS) // no polling while crossfade is off
                runCatching { tick() }
            }
        }
    }

    fun release() {
        ticker?.cancel()
        cancelAll()
        tail?.release()
        tail = null
    }

    fun cancelAll() {
        cancelFade()
        disarm()
    }

    /** Must be called from a player listener registered before all other transition listeners. */
    fun onTransition() {
        lastTransitionWasSelf = selfAdvance
        selfAdvance = false
        if (!lastTransitionWasSelf) cancelAll() // the user skipped or the queue changed
    }

    private fun tick() {
        val s = settings()
        val x = s.crossfadeMs
        if (!isActive() || x <= 0L) {
            if (fade != null || armedFor != null) cancelAll()
            return
        }
        if (fade != null) {
            if (!main.playWhenReady) cancelFade() // paused or lost audio focus mid-fade
            return
        }
        if (!main.isPlaying) return

        val cur = main.currentMediaItem ?: return
        val dur = main.duration
        if (dur <= 0L || dur < 4 * x || dur < 8_000L ||
            main.repeatMode == Player.REPEAT_MODE_ONE ||
            !main.hasNextMediaItem() ||
            SleepTimer.state.value.endOfTrack
        ) {
            disarm()
            return
        }
        val next = main.getMediaItemAt(main.nextMediaItemIndex)
        if (s.keepAlbumsGapless && sameAlbum(cur, next)) {
            disarm()
            return
        }

        val remaining = dur - main.currentPosition
        if (remaining <= x + ARM_MS && armedFor != cur.mediaId) arm(cur, (dur - x).coerceAtLeast(0L))
        if (remaining <= x && remaining > MIN_FADE_MS) begin(remaining)
    }

    private fun arm(item: MediaItem, startMs: Long) {
        val t = tail ?: buildTail().also { tail = it }
        t.volume = 1f
        t.setMediaItem(item, startMs)
        t.playWhenReady = false
        t.prepare()
        armedFor = item.mediaId
    }

    private fun begin(fadeMs: Long) {
        val t = tail ?: return
        val cur = main.currentMediaItem ?: return
        // Not ready in time -> stay on the normal gapless path.
        if (armedFor != cur.mediaId || t.playbackState != Player.STATE_READY) return

        val pos = main.currentPosition
        if (abs(t.currentPosition - pos) > 400L) t.seekTo(pos)
        t.volume = 1f
        t.playWhenReady = true
        setGain(0f)
        selfAdvance = true
        main.seekToNextMediaItem()

        fade = scope.launch {
            try {
                val startedAt = SystemClock.elapsedRealtime()
                while (true) {
                    val p = ((SystemClock.elapsedRealtime() - startedAt).toFloat() / fadeMs).coerceIn(0f, 1f)
                    val angle = p * (PI / 2).toFloat()
                    t.volume = cos(angle) // outgoing
                    setGain(sin(angle))   // incoming (equal-power: constant loudness through the blend)
                    if (p >= 1f) break
                    delay(40)
                }
            } finally {
                t.stop()
                t.clearMediaItems()
                armedFor = null
                setGain(1f)
                fade = null
            }
        }
    }

    private fun cancelFade() {
        val f = fade ?: return
        fade = null
        f.cancel() // its finally block restores the volume and stops the tail
    }

    private fun disarm() {
        if (armedFor == null) return
        tail?.let { it.stop(); it.clearMediaItems() }
        armedFor = null
    }

    private fun buildTail(): ExoPlayer = ExoPlayer.Builder(ctx)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            /* handleAudioFocus = */ false // the main player owns audio focus
        )
        .build()

    private fun sameAlbum(a: MediaItem, b: MediaItem): Boolean {
        val ma = a.mediaMetadata
        val mb = b.mediaMetadata
        val album = ma.albumTitle?.toString().orEmpty()
        return album.isNotEmpty() &&
            album == mb.albumTitle?.toString().orEmpty() &&
            ma.albumArtist?.toString().orEmpty() == mb.albumArtist?.toString().orEmpty()
    }

    private companion object {
        const val TICK_MS = 100L
        const val IDLE_MS = 1_000L
        const val ARM_MS = 2_500L
        const val MIN_FADE_MS = 600L
    }
}
