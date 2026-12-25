package com.audiobook.player.desktop.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DesktopSleepTimer(
    private val scope: CoroutineScope,
    private val onExpired: suspend () -> Unit,
    private val tickIntervalMs: Long = 1_000L,
) {
    private val _mode = MutableStateFlow<DesktopSleepTimerMode>(DesktopSleepTimerMode.Off)
    val mode: StateFlow<DesktopSleepTimerMode> = _mode.asStateFlow()

    private var timerJob: Job? = null

    fun startCountdown(durationMs: Long) {
        val safeDuration = durationMs.coerceAtLeast(1_000L)
        timerJob?.cancel()
        _mode.value = DesktopSleepTimerMode.Countdown(safeDuration)
        timerJob = scope.launch {
            var remaining = safeDuration
            while (remaining > 0L) {
                delay(tickIntervalMs.coerceAtMost(remaining))
                remaining = (remaining - tickIntervalMs).coerceAtLeast(0L)
                if (remaining > 0L) {
                    _mode.value = DesktopSleepTimerMode.Countdown(remaining)
                }
            }
            _mode.value = DesktopSleepTimerMode.Off
            onExpired()
        }
    }

    fun startEndOfChapter() {
        timerJob?.cancel()
        timerJob = null
        _mode.value = DesktopSleepTimerMode.EndOfChapter
    }

    fun cancel() {
        timerJob?.cancel()
        timerJob = null
        _mode.value = DesktopSleepTimerMode.Off
    }

    suspend fun onChapterBoundaryReached(): Boolean {
        if (_mode.value is DesktopSleepTimerMode.EndOfChapter) {
            _mode.value = DesktopSleepTimerMode.Off
            onExpired()
            return true
        }
        return false
    }
}
