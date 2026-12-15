package com.melodia.player.playback

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.android.gms.cast.framework.CastContext
import com.melodia.player.MainActivity
import com.melodia.player.audio.EqualizerManager
import com.melodia.player.cast.LocalMediaServer
import com.melodia.player.data.HistoryStore
import com.melodia.player.data.MusicRepository
import com.melodia.player.data.PlaybackSettingsStore
import com.melodia.player.data.QueueStore
import com.melodia.player.data.toMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Owns two players and swaps which one the MediaSession drives:
 *  - ExoPlayer  : local, offline playback (with the equalizer attached)
 *  - CastPlayer : when a Cast session is connected; files are served by LocalMediaServer
 */
class PlaybackService : MediaSessionService(), SessionAvailabilityListener {

    private lateinit var exo: ExoPlayer
    private var cast: CastPlayer? = null
    private var session: MediaSession? = null
    private var server: LocalMediaServer? = null
    private var casting = false
    private val scope = MainScope()
    private val tracker = ListeningTracker()
    private lateinit var crossfade: CrossfadeManager

    private data class Snap(
        val items: List<MediaItem> = emptyList(),
        val index: Int = 0,
        val pos: Long = 0L,
        val play: Boolean = false,
    )
    private var snap = Snap()

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            cast?.takeIf { casting && it.mediaItemCount > 0 }?.let { snap = snap.copy(pos = it.currentPosition) }
            if (casting) handler.postDelayed(this, 1000)
        }
    }

    // Remembers the last known cast queue/position so we can resume locally when casting stops.
    private val castListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (player.mediaItemCount == 0) return
            val items = if (events.contains(Player.EVENT_TIMELINE_CHANGED) || snap.items.isEmpty())
                List(player.mediaItemCount) { toLocal(player.getMediaItemAt(it)) } else snap.items
            snap = Snap(items, player.currentMediaItemIndex, player.currentPosition, player.playWhenReady)
        }
    }

    // ---- volume: the sleep-timer fade and the crossfade multiply ----
    private var sleepGain = 1f
    private var fadeGain = 1f
    private fun setSleepGain(g: Float) { sleepGain = g; applyVolume() }
    private fun setFadeGain(g: Float) { fadeGain = g; applyVolume() }
    private fun applyVolume() { if (::exo.isInitialized) exo.volume = sleepGain * fadeGain }

    // ---- the audio engine ----
    private val audioAttrs = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    /** [extensionMode] decides whether the optional FFmpeg decoders (if bundled) are used. */
    private fun buildMainPlayer(extensionMode: Int): ExoPlayer = ExoPlayer.Builder(
        this, DefaultRenderersFactory(this).setExtensionRendererMode(extensionMode)
    )
        .setAudioAttributes(audioAttrs, /* handleAudioFocus = */ true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()

    // ---- remember the queue so playback can resume after the process was killed ----
    private val saveRunnable = Runnable { saveQueueNow() }
    private fun scheduleSave() {
        handler.removeCallbacks(saveRunnable)
        handler.postDelayed(saveRunnable, 1_500)
    }

    private fun saveQueueNow() {
        if (!::exo.isInitialized || session?.player !== exo || exo.mediaItemCount == 0) return
        val n = exo.mediaItemCount
        val ids = (0 until n).mapNotNull { exo.getMediaItemAt(it).mediaId.toLongOrNull() }
        if (ids.size != n) return
        QueueStore.save(
            this, ids, exo.currentMediaItemIndex, exo.currentPosition,
            exo.shuffleModeEnabled, exo.repeatMode
        )
    }

    private val periodicSave = object : Runnable {
        override fun run() {
            if (exo.isPlaying) {
                saveQueueNow()
                handler.postDelayed(this, 20_000)
            }
        }
    }

    private fun persistListener() = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                    Player.EVENT_IS_PLAYING_CHANGED
                )
            ) scheduleSave()
            if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && player.isPlaying) {
                handler.removeCallbacks(periodicSave)
                handler.postDelayed(periodicSave, 20_000)
            }
        }
    }

    /**
     * Puts the last queue back (paused) so the app, a headset button or Bluetooth can just press play.
     * The MediaStore lookup and the item building run off the main thread.
     */
    private fun restoreQueue() {
        if (!PlaybackSettingsStore.settings.value.restoreQueue || exo.mediaItemCount > 0) return
        val saved = QueueStore.load(this) ?: return
        scope.launch {
            val items = withContext(Dispatchers.IO) {
                runCatching {
                    val songs = MusicRepository.loadBlocking(this@PlaybackService, saved.ids).associateBy { it.id }
                    val ordered = saved.ids.mapNotNull { songs[it] }
                    ordered.map { it.id to it.toMediaItem() }
                }.getOrNull().orEmpty()
            }
            if (items.isEmpty() || exo.mediaItemCount > 0) return@launch // the user already started something
            val currentId = saved.ids.getOrNull(saved.index)
            val idx = items.indexOfFirst { it.first == currentId }.coerceAtLeast(0)
            val pos = if (items[idx].first == currentId) saved.positionMs else 0L
            exo.setMediaItems(items.map { it.second }, idx, pos)
            exo.repeatMode = saved.repeat
            exo.shuffleModeEnabled = saved.shuffle
            exo.prepare() // stays paused
        }
    }

    // Cast is optional and slow to initialise (Play services), so it starts after the UI is up.
    private val castInit = Runnable { initCast() }

    @Suppress("DEPRECATION")
    private fun initCast() {
        if (session == null || cast != null) return
        runCatching {
            cast = CastPlayer(CastContext.getSharedInstance(this)).also {
                it.setSessionAvailabilityListener(this)
                it.addListener(castListener)
                it.addListener(sleepListener)
                it.addListener(trackingListener(it))
                if (it.isCastSessionAvailable) onCastSessionAvailable()
            }
        }
    }

    // "End of track" sleep mode: pause as soon as the current track finishes.
    private val sleepListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val auto = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            if (auto && SleepTimer.state.value.endOfTrack) {
                session?.player?.pause()
                SleepTimer.cancel()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED && SleepTimer.state.value.endOfTrack) SleepTimer.cancel()
        }
    }

    // Listening statistics: only the player that currently drives the session is tracked.
    private fun trackingListener(p: Player) = object : Player.Listener {
        private fun active() = p === session?.player

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (!active()) return
            val finished = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT ||
                (p === exo && crossfade.lastTransitionWasSelf)
            tracker.onTransition(mediaItem, finished, p.duration.takeIf { it > 0 } ?: 0L)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (active()) tracker.onPlaying(isPlaying)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (!active()) return
            if (playbackState == Player.STATE_READY) tracker.onDuration(p.duration)
            if (playbackState == Player.STATE_ENDED) tracker.onEnded()
        }
    }

    // Countdown sleep timer: fade the (local) volume over the last seconds, then pause.
    private fun watchSleepTimer() {
        scope.launch {
            SleepTimer.state.collectLatest { s ->
                setSleepGain(1f)
                if (s.endAtMs <= 0L) return@collectLatest
                while (true) {
                    val left = s.endAtMs - SystemClock.elapsedRealtime()
                    if (left <= 0L) {
                        session?.player?.pause()
                        setSleepGain(1f)
                        SleepTimer.cancel()
                        break
                    }
                    if (left < FADE_MS && session?.player === exo) {
                        setSleepGain((left / FADE_MS.toFloat()).coerceIn(0f, 1f))
                    }
                    delay(250)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate() {
        super.onCreate()
        HistoryStore.init(this)
        PlaybackSettingsStore.init(this)
        val extensionMode = when (PlaybackSettingsStore.settings.value.ffmpegMode) {
            0 -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
            2 -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
            else -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
        }
        // If the optional FFmpeg library is broken or mismatched, fall back to the platform decoders.
        exo = runCatching { buildMainPlayer(extensionMode) }
            .getOrElse { buildMainPlayer(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF) }

        EqualizerManager.init(this)
        EqualizerManager.attach(exo.audioSessionId)
        exo.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) = EqualizerManager.attach(audioSessionId)
        })

        crossfade = CrossfadeManager(
            this, exo, scope,
            isActive = { session?.player === exo },
            setGain = { setFadeGain(it) },
            settings = { PlaybackSettingsStore.settings.value },
        )
        // Registered first on purpose: it tells the listeners below whether a transition was a crossfade.
        exo.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = crossfade.onTransition()
        })
        exo.addListener(sleepListener)
        exo.addListener(trackingListener(exo))
        exo.addListener(persistListener())
        watchSleepTimer()

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, exo).setId("melodia").setSessionActivity(open).build()
        restoreQueue()
        crossfade.start()

        handler.postDelayed(castInit, 1_500)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(castInit)
        handler.removeCallbacks(saveRunnable)
        handler.removeCallbacks(periodicSave)
        saveQueueNow()
        tracker.flush()
        crossfade.release()
        scope.cancel()
        handler.removeCallbacks(tick)
        session?.release(); session = null
        cast?.setSessionAvailabilityListener(null)
        cast?.release()
        exo.release()
        server?.stop()
        super.onDestroy()
    }

    // ---------------- Cast switching ----------------

    override fun onCastSessionAvailable() {
        val cp = cast ?: return
        if (casting) return
        if (ensureServer() == null) return // no Wi-Fi/LAN address -> stay local
        casting = true

        val total = exo.mediaItemCount
        val start = exo.currentMediaItemIndex
        val items = if (total == 0) emptyList()
        else List(minOf(MAX_CAST_QUEUE, total - start)) { exo.getMediaItemAt(start + it) }
        val pos = exo.currentPosition
        val play = exo.playWhenReady
        val repeat = exo.repeatMode

        crossfade.cancelAll()
        exo.pause(); exo.stop(); exo.clearMediaItems()
        cp.repeatMode = repeat
        if (items.isNotEmpty()) {
            cp.setMediaItems(items.map(::toCast), 0, pos)
            cp.playWhenReady = play
            cp.prepare()
            snap = Snap(items, 0, pos, play)
        }
        session?.player = cp
        tracker.attach(cp) // keep counting while casting
        handler.postDelayed(tick, 1000)
    }

    override fun onCastSessionUnavailable() {
        if (!casting) return
        casting = false
        handler.removeCallbacks(tick)
        val s = snap
        snap = Snap()
        tracker.flush()
        session?.player = exo
        if (s.items.isNotEmpty()) {
            exo.setMediaItems(s.items, s.index.coerceIn(0, s.items.lastIndex), s.pos)
            exo.playWhenReady = s.play
            exo.prepare()
        }
        server?.stop(); server = null
    }

    private fun ensureServer(): LocalMediaServer? {
        server?.let { return it }
        val ip = LocalMediaServer.localIpv4(this) ?: return null
        return runCatching { LocalMediaServer(applicationContext, ip).also { it.start() } }
            .getOrNull().also { server = it }
    }

    private fun toCast(item: MediaItem): MediaItem {
        val id = item.mediaId.toLongOrNull() ?: return item
        val url = server?.urlFor(id) ?: return item
        return item.buildUpon().setUri(url).build() // mimeType + metadata are preserved
    }

    private fun toLocal(item: MediaItem): MediaItem {
        val id = item.mediaId.toLongOrNull() ?: return item
        return item.buildUpon()
            .setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id))
            .build()
    }

    private companion object {
        const val MAX_CAST_QUEUE = 200
        const val FADE_MS = 8_000L
    }
}
