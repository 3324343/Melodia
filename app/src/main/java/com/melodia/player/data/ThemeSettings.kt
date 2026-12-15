package com.melodia.player.data

import android.app.ActivityManager
import android.content.Context
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class AlbumColorMode { OFF, NOW_PLAYING, APP }
enum class NavLabels { ALWAYS, SELECTED, HIDDEN }

val DEFAULT_ACCENT: Int = 0xFF6750A4.toInt()

data class ThemeSettings(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val amoled: Boolean = false,
    /** Material You: colours follow the wallpaper (Android 12+). */
    val dynamicColor: Boolean = true,
    /** Used when Material You is off/unavailable. */
    val accentSeed: Int = DEFAULT_ACCENT,
    val albumColors: AlbumColorMode = AlbumColorMode.NOW_PLAYING,
    /** Base corner radius in dp; 28 = the default look. */
    val cornerRadius: Int = 28,
    val navLabels: NavLabels = NavLabels.ALWAYS,
    val floatingNav: Boolean = false,
    val animations: Boolean = true,
)

class ThemeSettingsRepository(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("theme", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<ThemeSettings> = _settings.asStateFlow()

    private fun load(): ThemeSettings {
        // Respect the system "remove animations" accessibility setting on first run.
        val systemAnimations = runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)

        // Weak phones get the reduced-motion default (still switchable in Settings).
        val lowRam = runCatching {
            (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
        }.getOrDefault(false)

        fun <E : Enum<E>> pick(key: String, values: Array<E>, def: E): E =
            values.getOrElse(prefs.getInt(key, def.ordinal)) { def }

        return ThemeSettings(
            mode = pick("mode", ThemeMode.values(), ThemeMode.SYSTEM),
            amoled = prefs.getBoolean("amoled", false),
            dynamicColor = prefs.getBoolean("dynamic", true),
            accentSeed = prefs.getInt("accent", DEFAULT_ACCENT),
            albumColors = pick("album", AlbumColorMode.values(), AlbumColorMode.NOW_PLAYING),
            cornerRadius = prefs.getInt("radius", 28),
            navLabels = pick("navLabels", NavLabels.values(), NavLabels.ALWAYS),
            floatingNav = prefs.getBoolean("floating", false),
            animations = prefs.getBoolean("animations", systemAnimations && !lowRam),
        )
    }

    fun update(f: (ThemeSettings) -> ThemeSettings) {
        val s = f(_settings.value)
        _settings.value = s
        prefs.edit()
            .putInt("mode", s.mode.ordinal)
            .putBoolean("amoled", s.amoled)
            .putBoolean("dynamic", s.dynamicColor)
            .putInt("accent", s.accentSeed)
            .putInt("album", s.albumColors.ordinal)
            .putInt("radius", s.cornerRadius)
            .putInt("navLabels", s.navLabels.ordinal)
            .putBoolean("floating", s.floatingNav)
            .putBoolean("animations", s.animations)
            .apply()
    }
}
