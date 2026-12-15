package com.melodia.player.audio

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Wraps the platform audio effects attached to the ExoPlayer audio session:
 * Equalizer (any number of bands, mapped from preset curves), BassBoost, Virtualizer
 * and LoudnessEnhancer (used as a pre-amp). Lives in the service process = app process.
 */
object EqualizerManager {

    data class UiState(
        val ready: Boolean = false,
        val enabled: Boolean = true,
        val freqsHz: List<Int> = emptyList(),
        val minMb: Int = -1500,
        val maxMb: Int = 1500,
        val levels: List<Int> = emptyList(),
        val preset: String = "Flat",
        val bass: Int = 0,          // 0..1000
        val virtualizer: Int = 0,   // 0..1000
        val preampMb: Int = 0,      // 0..1500 millibels
        val custom: Map<String, List<Int>> = emptyMap(),
    )

    // Reference curves in dB at these frequencies; resampled to the device's real bands.
    private val refHz = listOf(60, 230, 910, 3600, 14000)
    val presets: Map<String, List<Float>> = linkedMapOf(
        "Flat" to listOf(0f, 0f, 0f, 0f, 0f),
        "Bass Boost" to listOf(6f, 4f, 0f, 0f, 0f),
        "Treble Boost" to listOf(0f, 0f, 0f, 4f, 6f),
        "Vocal" to listOf(-2f, 0f, 3f, 4f, 2f),
        "Rock" to listOf(5f, 3f, -1f, 3f, 5f),
        "Pop" to listOf(-1f, 2f, 4f, 2f, -1f),
        "Jazz" to listOf(3f, 2f, -2f, 2f, 4f),
        "Classical" to listOf(0f, 0f, 0f, -2f, -4f),
        "Electronic" to listOf(5f, 3f, 0f, 2f, 4f),
        "Hip-Hop" to listOf(6f, 4f, 0f, 1f, 3f),
        "Acoustic" to listOf(3f, 2f, 1f, 2f, 2f),
        "Loudness" to listOf(6f, 3f, -1f, 3f, 6f),
    )

    private lateinit var prefs: SharedPreferences
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null
    private var loud: LoudnessEnhancer? = null
    private var session = 0

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    @Synchronized
    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        prefs = ctx.applicationContext.getSharedPreferences("equalizer", Context.MODE_PRIVATE)
        _state.value = UiState(
            enabled = prefs.getBoolean("enabled", true),
            preset = prefs.getString("preset", "Flat") ?: "Flat",
            levels = (prefs.getString("levels", "") ?: "").split(',').mapNotNull { it.toIntOrNull() },
            bass = prefs.getInt("bass", 0),
            virtualizer = prefs.getInt("virt", 0),
            preampMb = prefs.getInt("preamp", 0),
            custom = parseCustom(prefs.getString("custom", "") ?: ""),
        )
    }

    @Synchronized
    fun attach(sessionId: Int) {
        if (sessionId == 0 || (sessionId == session && eq != null)) return
        releaseEffects()
        session = sessionId
        runCatching {
            val e = Equalizer(0, sessionId)
            eq = e
            val n = e.numberOfBands.toInt()
            val freqs = List(n) { e.getCenterFreq(it.toShort()) / 1000 }
            val range = e.bandLevelRange
            val lo = range[0].toInt(); val hi = range[1].toInt()
            val s = _state.value
            val levels = (if (s.levels.size == n) s.levels else presetLevels(s.preset, freqs, lo, hi, s.custom))
                .map { it.coerceIn(lo, hi) }
            _state.value = s.copy(ready = true, freqsHz = freqs, minMb = lo, maxMb = hi, levels = levels)
        }
        bass = runCatching { BassBoost(0, sessionId) }.getOrNull()
        virt = runCatching { Virtualizer(0, sessionId) }.getOrNull()
        loud = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()
        applyAll()
    }

    fun setEnabled(on: Boolean) { update { it.copy(enabled = on) }; applyAll() }

    fun setBand(i: Int, mb: Int) {
        update { s ->
            if (i !in s.levels.indices) s
            else s.copy(levels = s.levels.toMutableList().also { l -> l[i] = mb }, preset = "Custom")
        }
        applyBand(i) // just the dragged band: one audio-server call instead of one per band
    }

    fun applyPreset(name: String) {
        update { s ->
            val lv = presetLevels(name, s.freqsHz, s.minMb, s.maxMb, s.custom)
            if (lv.isEmpty()) s else s.copy(preset = name, levels = lv)
        }
        applyEqualizer()
    }

    fun setBass(v: Int) { update { it.copy(bass = v) }; applyBass() }
    fun setVirtualizer(v: Int) { update { it.copy(virtualizer = v) }; applyVirtualizer() }
    fun setPreamp(mb: Int) { update { it.copy(preampMb = mb) }; applyLoudness() }

    fun saveCustom(rawName: String) = update { s ->
        val n = rawName.replace(Regex("[|;,]"), " ").trim().take(24)
        if (n.isEmpty() || n in presets || s.levels.isEmpty()) s
        else s.copy(custom = s.custom + (n to s.levels), preset = n)
    }

    fun deleteCustom(name: String) = update { s ->
        s.copy(custom = s.custom - name, preset = if (s.preset == name) "Custom" else s.preset)
    }

    // ---- internals ----

    private val handler = Handler(Looper.getMainLooper())
    private val persistTask = Runnable { persist() }

    private inline fun update(f: (UiState) -> UiState) {
        _state.value = f(_state.value)
        schedulePersist()
    }

    // Slider drags fire dozens of updates per second: write the prefs once, after a short pause.
    private fun schedulePersist() {
        handler.removeCallbacks(persistTask)
        handler.postDelayed(persistTask, 400)
    }

    private fun applyAll() { applyEqualizer(); applyBass(); applyVirtualizer(); applyLoudness() }

    private fun applyEqualizer() {
        val s = _state.value
        runCatching {
            eq?.let { e ->
                e.enabled = s.enabled
                s.levels.forEachIndexed { i, l -> e.setBandLevel(i.toShort(), l.toShort()) }
            }
        }
    }

    private fun applyBand(i: Int) {
        val s = _state.value
        if (i !in s.levels.indices) return
        runCatching { eq?.setBandLevel(i.toShort(), s.levels[i].toShort()) }
    }

    private fun applyBass() {
        val s = _state.value
        runCatching {
            bass?.let { b ->
                if (b.strengthSupported) b.setStrength(s.bass.toShort())
                b.enabled = s.enabled && s.bass > 0
            }
        }
    }

    private fun applyVirtualizer() {
        val s = _state.value
        runCatching {
            virt?.let { v ->
                if (v.strengthSupported) v.setStrength(s.virtualizer.toShort())
                v.enabled = s.enabled && s.virtualizer > 0
            }
        }
    }

    private fun applyLoudness() {
        val s = _state.value
        runCatching {
            loud?.let { l ->
                l.setTargetGain(s.preampMb)
                l.enabled = s.enabled && s.preampMb > 0
            }
        }
    }

    private fun releaseEffects() {
        runCatching { eq?.release() }; runCatching { bass?.release() }
        runCatching { virt?.release() }; runCatching { loud?.release() }
        eq = null; bass = null; virt = null; loud = null
    }

    private fun persist() {
        if (!::prefs.isInitialized) return
        val s = _state.value
        prefs.edit()
            .putBoolean("enabled", s.enabled)
            .putString("preset", s.preset)
            .putString("levels", s.levels.joinToString(","))
            .putInt("bass", s.bass).putInt("virt", s.virtualizer).putInt("preamp", s.preampMb)
            .putString("custom", s.custom.entries.joinToString(";") { (k, v) -> "$k|${v.joinToString(",")}" })
            .apply()
    }

    private fun parseCustom(raw: String): Map<String, List<Int>> =
        raw.split(';').filter { it.contains('|') }.associate {
            it.substringBefore('|') to it.substringAfter('|').split(',').mapNotNull { n -> n.toIntOrNull() }
        }

    private fun presetLevels(
        name: String, freqs: List<Int>, lo: Int, hi: Int, custom: Map<String, List<Int>>,
    ): List<Int> {
        if (freqs.isEmpty()) return emptyList()
        presets[name]?.let { g -> return freqs.map { (gainAt(it, g) * 100).roundToInt().coerceIn(lo, hi) } }
        custom[name]?.takeIf { it.size == freqs.size }?.let { return it }
        return List(freqs.size) { 0 }
    }

    private fun gainAt(freq: Int, gains: List<Float>): Float {
        val r = refHz.map { ln(it.toFloat()) }
        val f = ln(freq.toFloat())
        if (f <= r.first()) return gains.first()
        if (f >= r.last()) return gains.last()
        val i = r.indexOfLast { it <= f }
        val t = (f - r[i]) / (r[i + 1] - r[i])
        return gains[i] + (gains[i + 1] - gains[i]) * t
    }
}
