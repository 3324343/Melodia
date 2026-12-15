package com.melodia.player.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlaybackSettings(
    /** 0 = off (pure gapless). */
    val crossfadeSec: Int = 0,
    /** Never crossfade between tracks of the same album (live / concept albums stay gapless). */
    val keepAlbumsGapless: Boolean = true,
    /** Restore the last queue, position, shuffle and repeat when the player starts. */
    val restoreQueue: Boolean = true,
    /** FFmpeg decoders: 0 = off, 1 = fallback (platform decoders first), 2 = prefer FFmpeg. */
    val ffmpegMode: Int = 1,
) {
    val crossfadeMs: Long get() = crossfadeSec * 1000L
}

/** Shared between the UI and the playback service (same process). */
object PlaybackSettingsStore {
    private lateinit var prefs: SharedPreferences
    private val _settings = MutableStateFlow(PlaybackSettings())
    val settings: StateFlow<PlaybackSettings> = _settings.asStateFlow()

    @Synchronized
    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("playback", Context.MODE_PRIVATE)
        _settings.value = PlaybackSettings(
            crossfadeSec = prefs.getInt("crossfade", 0),
            keepAlbumsGapless = prefs.getBoolean("albumGapless", true),
            restoreQueue = prefs.getBoolean("restore", true),
            ffmpegMode = prefs.getInt("ffmpeg", 1),
        )
    }

    fun update(f: (PlaybackSettings) -> PlaybackSettings) {
        val s = f(_settings.value)
        _settings.value = s
        if (::prefs.isInitialized) {
            prefs.edit()
                .putInt("crossfade", s.crossfadeSec)
                .putBoolean("albumGapless", s.keepAlbumsGapless)
                .putBoolean("restore", s.restoreQueue)
                .putInt("ffmpeg", s.ffmpegMode)
                .apply()
        }
    }
}

/** True when the optional Media3 FFmpeg decoder library is part of this build and loads. */
fun isFfmpegAvailable(): Boolean = runCatching {
    val c = Class.forName("androidx.media3.decoder.ffmpeg.FfmpegLibrary")
    c.getMethod("isAvailable").invoke(null) as Boolean
}.getOrDefault(false)

class SavedQueue(val ids: List<Long>, val index: Int, val positionMs: Long, val shuffle: Boolean, val repeat: Int)

/** The queue is remembered so playback can resume after the app/service is killed. */
object QueueStore {
    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("queue", Context.MODE_PRIVATE)

    fun save(ctx: Context, ids: List<Long>, index: Int, positionMs: Long, shuffle: Boolean, repeat: Int) {
        prefs(ctx).edit()
            .putString("ids", ids.joinToString(","))
            .putInt("index", index)
            .putLong("pos", positionMs)
            .putBoolean("shuffle", shuffle)
            .putInt("repeat", repeat)
            .apply()
    }

    fun load(ctx: Context): SavedQueue? {
        val p = prefs(ctx)
        val ids = (p.getString("ids", "") ?: "").split(',').mapNotNull { it.toLongOrNull() }
        if (ids.isEmpty()) return null
        return SavedQueue(ids, p.getInt("index", 0), p.getLong("pos", 0L), p.getBoolean("shuffle", false), p.getInt("repeat", 0))
    }
}
