package com.audiobook.player.domain.logic

import com.audiobook.player.domain.model.DEFAULT_SMART_REWIND_AMOUNT_MS
import com.audiobook.player.domain.model.DEFAULT_SMART_REWIND_THRESHOLD_MS
import com.audiobook.player.domain.model.UserSettings

class SmartRewindPolicy {

    fun calculateResumePosition(
        currentPositionMs: Long,
        chapterStartMs: Long,
        pauseDurationMs: Long,
        enabled: Boolean = true,
        thresholdMs: Long = DEFAULT_SMART_REWIND_THRESHOLD_MS,
        rewindMs: Long = DEFAULT_SMART_REWIND_AMOUNT_MS,
    ): Long {
        val safeCurrent = currentPositionMs.coerceAtLeast(0L)
        if (
            !enabled ||
            pauseDurationMs < 0L ||
            thresholdMs < 0L ||
            rewindMs <= 0L ||
            pauseDurationMs < thresholdMs
        ) {
            return safeCurrent
        }
        val minPosition = chapterStartMs.coerceIn(0L, safeCurrent)
        val rewound = if (rewindMs >= safeCurrent) 0L else safeCurrent - rewindMs
        return rewound.coerceAtLeast(minPosition)
    }

    fun calculateResumePosition(
        currentPositionMs: Long,
        chapterStartMs: Long,
        pauseDurationMs: Long,
        settings: UserSettings,
    ): Long = calculateResumePosition(
        currentPositionMs = currentPositionMs,
        chapterStartMs = chapterStartMs,
        pauseDurationMs = pauseDurationMs,
        enabled = settings.smartRewindEnabled,
        thresholdMs = settings.smartRewindThresholdMs,
        rewindMs = settings.smartRewindAmountMs,
    )
}
