package com.melodia.player.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared sleep-timer state. The UI changes it; PlaybackService (which keeps running when the app
 * is closed) watches it, fades the volume out over the last seconds, and pauses playback.
 */
object SleepTimer {
    data class State(val endAtMs: Long = 0L, val endOfTrack: Boolean = false) {
        val active get() = endAtMs > 0L || endOfTrack
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun start(minutes: Int) {
        _state.value = State(endAtMs = SystemClock.elapsedRealtime() + minutes * 60_000L)
    }

    fun extend(minutes: Int) {
        val s = _state.value
        if (s.endAtMs > 0L) _state.value = s.copy(endAtMs = s.endAtMs + minutes * 60_000L)
    }

    fun endOfTrack() { _state.value = State(endOfTrack = true) }
    fun cancel() { _state.value = State() }
    fun remainingMs(): Long = (_state.value.endAtMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
}
