package com.audiobook.player.player

import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class SleepTimerManager(
    private val scope: CoroutineScope,
    private val onPause: () -> Unit,
    private val onSetVolume: (Float) -> Unit,
    private val fadeOutDurationMs: Long = DEFAULT_FADE_OUT_MS,
    private val tickIntervalMs: Long = DEFAULT_TICK_INTERVAL_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private var timerJob: Job? = null
    private var volumeModified: Boolean = false
    private var targetChapterId: String? = null

    fun setMode(
        mode: SleepTimerMode,
        currentChapterId: String? = null,
        chapterRemainingMs: Long? = null,
    ) {
        when (mode) {
            SleepTimerMode.Off -> cancel()
            is SleepTimerMode.Timed -> startTimed(mode.durationMs)
            SleepTimerMode.EndOfChapter -> startEndOfChapter(
                chapterId = currentChapterId,
                remainingMs = chapterRemainingMs,
            )
        }
    }

    fun startTimed(durationMs: Long) {
        cancelTimerJobAndRestoreVolume()
        targetChapterId = null
        if (durationMs <= 0L) {
            _state.value = SleepTimerState()
            return
        }

        val safeFadeMs = fadeOutDurationMs.coerceAtLeast(0L)
        val effectiveFadeMs = minOf(safeFadeMs, durationMs)
        val safeTickMs = tickIntervalMs.coerceAtLeast(MIN_TICK_INTERVAL_MS)
        val endTimeMs = clock() + durationMs

        _state.value = SleepTimerState(
            mode = SleepTimerMode.Timed(durationMs),
            remainingMs = durationMs,
            isFadingOut = false,
        )

        timerJob = scope.launch {
            while (currentCoroutineContext().isActive) {
                val remaining = (endTimeMs - clock()).coerceAtLeast(0L)
                if (remaining == 0L) {
                    finishTimer()
                    return@launch
                }

                val isFading = effectiveFadeMs > 0L && remaining <= effectiveFadeMs
                if (isFading) {
                    applyVolume((remaining.toFloat() / effectiveFadeMs.toFloat()).coerceIn(0f, 1f))
                }

                _state.value = SleepTimerState(
                    mode = SleepTimerMode.Timed(durationMs),
                    remainingMs = remaining,
                    isFadingOut = isFading,
                )

                delay(minOf(safeTickMs, remaining))
            }
        }
    }

    fun startEndOfChapter(
        chapterId: String? = null,
        remainingMs: Long? = null,
    ) {
        cancelTimerJobAndRestoreVolume()
        targetChapterId = chapterId
        val safeRemaining = remainingMs?.coerceAtLeast(0L)
        _state.value = SleepTimerState(
            mode = SleepTimerMode.EndOfChapter,
            remainingMs = safeRemaining,
            isFadingOut = false,
        )
    }

    fun reanchorChapter(
        chapterId: String?,
        chapterRemainingMs: Long? = null,
    ) {
        if (_state.value.mode != SleepTimerMode.EndOfChapter) return
        targetChapterId = chapterId
        restoreVolumeIfNeeded()
        _state.value = SleepTimerState(
            mode = SleepTimerMode.EndOfChapter,
            remainingMs = chapterRemainingMs?.coerceAtLeast(0L),
            isFadingOut = false,
        )
    }

    fun onPlaybackProgress(
        chapterId: String?,
        chapterRemainingMs: Long,
        playbackSpeed: Float = 1.0f,
        isPlaying: Boolean = true,
    ) {
        if (_state.value.mode != SleepTimerMode.EndOfChapter) return

        val trackedId = targetChapterId
        if (trackedId == null && chapterId != null) {
            targetChapterId = chapterId
        } else if (trackedId != null && chapterId != null && chapterId != trackedId) {
            finishTimer()
            return
        }

        val safeSpeed = if (playbackSpeed.isFinite() && playbackSpeed > 0f) {
            playbackSpeed.toDouble()
        } else {
            1.0
        }
        val wallRemainingMs = (chapterRemainingMs.coerceAtLeast(0L).toDouble() / safeSpeed)
            .roundToLong()
            .coerceAtLeast(0L)

        if (wallRemainingMs == 0L) {
            finishTimer()
            return
        }

        val safeFadeMs = fadeOutDurationMs.coerceAtLeast(0L)
        val isFading = isPlaying && safeFadeMs > 0L && wallRemainingMs <= safeFadeMs
        if (isFading) {
            applyVolume((wallRemainingMs.toFloat() / safeFadeMs.toFloat()).coerceIn(0f, 1f))
        } else if (safeFadeMs > 0L && wallRemainingMs > safeFadeMs) {
            restoreVolumeIfNeeded()
        }

        _state.value = SleepTimerState(
            mode = SleepTimerMode.EndOfChapter,
            remainingMs = wallRemainingMs,
            isFadingOut = isFading,
        )
    }

    fun onChapterEnded(endedChapterId: String? = null) {
        if (_state.value.mode != SleepTimerMode.EndOfChapter) return
        val trackedId = targetChapterId
        if (trackedId != null && endedChapterId != null && endedChapterId != trackedId) return
        finishTimer()
    }

    fun cancel() {
        cancelTimerJobAndRestoreVolume()
        targetChapterId = null
        _state.value = SleepTimerState()
    }

    private fun finishTimer() {
        timerJob = null
        targetChapterId = null
        onPause()
        volumeModified = false
        onSetVolume(NORMAL_VOLUME)
        _state.value = SleepTimerState()
    }

    private fun cancelTimerJobAndRestoreVolume() {
        timerJob?.cancel()
        timerJob = null
        restoreVolumeIfNeeded()
    }

    private fun applyVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, NORMAL_VOLUME)
        if (clamped < NORMAL_VOLUME) {
            volumeModified = true
        }
        onSetVolume(clamped)
    }

    private fun restoreVolumeIfNeeded() {
        if (volumeModified) {
            volumeModified = false
            onSetVolume(NORMAL_VOLUME)
        }
    }

    companion object {
        const val DEFAULT_FADE_OUT_MS = 10_000L
        const val DEFAULT_TICK_INTERVAL_MS = 250L
        const val NORMAL_VOLUME = 1.0f
        private const val MIN_TICK_INTERVAL_MS = 50L
    }
}
