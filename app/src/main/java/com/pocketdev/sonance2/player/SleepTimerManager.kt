package com.pocketdev.sonance2.player

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class SleepTimerMode(val label: String) {
    OFF("Off"),
    DURATION("Countdown"),
    END_OF_TRACK("End of current track"),
    END_OF_PLAYLIST("End of playlist")
}

data class SleepTimerState(
    val mode: SleepTimerMode = SleepTimerMode.OFF,
    val remainingMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val fadeOutSeconds: Int = 15,
    val isPaused: Boolean = false,
    val isFadingOut: Boolean = false
) {
    val isActive: Boolean get() = mode != SleepTimerMode.OFF

    fun formattedRemaining(): String = when (mode) {
        SleepTimerMode.OFF -> "Off"
        SleepTimerMode.END_OF_TRACK -> "End of track"
        SleepTimerMode.END_OF_PLAYLIST -> "End of playlist"
        SleepTimerMode.DURATION -> {
            val totalSec = ((remainingMs + 999L) / 1000L).coerceAtLeast(0L)
            val hrs = totalSec / 3600L
            val mins = (totalSec % 3600L) / 60L
            val secs = totalSec % 60L
            if (hrs > 0L) "%d:%02d:%02d".format(hrs, mins, secs)
            else "%02d:%02d".format(mins, secs)
        }
    }
}

/**
 * Lifecycle-safe sleep timer running inside the playback service scope (continues accurately
 * across background playback and screen lock). Supports preset/custom countdowns, End-of-Track,
 * End-of-Playlist, pause/resume/cancel, and smooth gradual volume fade-out with automatic volume
 * restoration upon resume or cancellation.
 */
class SleepTimerManager(
    private val scope: CoroutineScope,
    private val onSetVolume: (Float) -> Unit,
    private val onStopPlayback: () -> Unit,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() }
) {
    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private var tickerJob: Job? = null
    private var endElapsedMs: Long = 0L

    fun startCountdown(minutes: Int, fadeOutSeconds: Int = _state.value.fadeOutSeconds) {
        val safeMins = minutes.coerceIn(1, 360)
        val totalMs = safeMins * 60_000L
        val safeFade = fadeOutSeconds.coerceIn(0, 60)
        tickerJob?.cancel()
        onSetVolume(1f)
        endElapsedMs = clockMs() + totalMs
        _state.value = SleepTimerState(
            mode = SleepTimerMode.DURATION,
            remainingMs = totalMs,
            totalDurationMs = totalMs,
            fadeOutSeconds = safeFade,
            isPaused = false,
            isFadingOut = false
        )
        launchTicker()
    }

    fun startEndOfTrack(fadeOutSeconds: Int = _state.value.fadeOutSeconds) {
        tickerJob?.cancel()
        onSetVolume(1f)
        _state.value = SleepTimerState(
            mode = SleepTimerMode.END_OF_TRACK,
            remainingMs = 0L,
            totalDurationMs = 0L,
            fadeOutSeconds = fadeOutSeconds.coerceIn(0, 60),
            isPaused = false,
            isFadingOut = false
        )
    }

    fun startEndOfPlaylist(fadeOutSeconds: Int = _state.value.fadeOutSeconds) {
        tickerJob?.cancel()
        onSetVolume(1f)
        _state.value = SleepTimerState(
            mode = SleepTimerMode.END_OF_PLAYLIST,
            remainingMs = 0L,
            totalDurationMs = 0L,
            fadeOutSeconds = fadeOutSeconds.coerceIn(0, 60),
            isPaused = false,
            isFadingOut = false
        )
    }

    fun setFadeOutSeconds(seconds: Int) {
        _state.update { it.copy(fadeOutSeconds = seconds.coerceIn(0, 60)) }
    }

    fun pauseTimer() {
        val cur = _state.value
        if (cur.mode != SleepTimerMode.DURATION || cur.isPaused) return
        tickerJob?.cancel()
        val rem = (endElapsedMs - clockMs()).coerceAtLeast(0L)
        onSetVolume(1f)
        _state.update { it.copy(remainingMs = rem, isPaused = true, isFadingOut = false) }
    }

    fun resumeTimer() {
        val cur = _state.value
        if (cur.mode != SleepTimerMode.DURATION || !cur.isPaused) return
        if (cur.remainingMs <= 0L) {
            completeAndStop()
            return
        }
        endElapsedMs = clockMs() + cur.remainingMs
        _state.update { it.copy(isPaused = false) }
        launchTicker()
    }

    fun cancelTimer() {
        tickerJob?.cancel()
        onSetVolume(1f)
        _state.update { SleepTimerState(fadeOutSeconds = it.fadeOutSeconds) }
    }

    /**
     * Restores normal playback volume whenever user explicitly resumes playback after a fade-out.
     */
    fun onPlaybackResumedByUser() {
        if (!_state.value.isFadingOut) {
            onSetVolume(1f)
        }
    }

    /**
     * Called by [PlaybackController] when a track finishes.
     * Returns `true` if the sleep timer intercepted track transition and stopped playback.
     */
    fun handleTrackEnded(isLastTrackInQueue: Boolean): Boolean {
        val cur = _state.value
        return when (cur.mode) {
            SleepTimerMode.END_OF_TRACK -> {
                completeAndStop()
                true
            }
            SleepTimerMode.END_OF_PLAYLIST -> {
                if (isLastTrackInQueue) {
                    completeAndStop()
                    true
                } else false
            }
            else -> false
        }
    }

    /**
     * Computes smooth volume scale `[0f..1f]` during fade-out window.
     */
    fun computeFadeVolume(remainingMs: Long, fadeOutSeconds: Int): Float {
        if (fadeOutSeconds <= 0) return 1f
        val fadeMs = fadeOutSeconds * 1000L
        if (remainingMs >= fadeMs) return 1f
        return (remainingMs.toFloat() / fadeMs.toFloat()).coerceIn(0.02f, 1f)
    }

    private fun launchTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val cur = _state.value
                if (cur.mode != SleepTimerMode.DURATION || cur.isPaused) break
                val rem = (endElapsedMs - clockMs()).coerceAtLeast(0L)
                if (rem <= 0L) {
                    completeAndStop()
                    break
                }
                val fadeMs = cur.fadeOutSeconds * 1000L
                val fading = fadeMs > 0L && rem <= fadeMs
                if (fading) {
                    onSetVolume(computeFadeVolume(rem, cur.fadeOutSeconds))
                }
                _state.update { it.copy(remainingMs = rem, isFadingOut = fading) }
                delay(if (fading) 250L else 500L)
            }
        }
    }

    private fun completeAndStop() {
        tickerJob?.cancel()
        onStopPlayback()
        // Restore volume immediately after pausing so next manual resume starts at full normal volume
        onSetVolume(1f)
        _state.update { SleepTimerState(fadeOutSeconds = it.fadeOutSeconds) }
    }
}
