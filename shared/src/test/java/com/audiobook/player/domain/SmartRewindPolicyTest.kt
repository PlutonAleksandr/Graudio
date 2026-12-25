package com.audiobook.player.domain

import com.audiobook.player.domain.logic.SmartRewindPolicy
import com.audiobook.player.domain.model.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class SmartRewindPolicyTest {

    private val policy = SmartRewindPolicy()

    @Test
    fun doesNotRewindWhenPauseIsBelowThreshold() {
        val result = policy.calculateResumePosition(
            currentPositionMs = 50_000L,
            chapterStartMs = 0L,
            pauseDurationMs = 119_999L,
            thresholdMs = 120_000L,
            rewindMs = 10_000L,
        )
        assertEquals(50_000L, result)
    }

    @Test
    fun rewindsAtAndAboveThreshold() {
        assertEquals(
            40_000L,
            policy.calculateResumePosition(
                currentPositionMs = 50_000L,
                chapterStartMs = 0L,
                pauseDurationMs = 120_000L,
                thresholdMs = 120_000L,
                rewindMs = 10_000L,
            ),
        )
        assertEquals(
            40_000L,
            policy.calculateResumePosition(
                currentPositionMs = 50_000L,
                chapterStartMs = 0L,
                pauseDurationMs = 600_000L,
                thresholdMs = 120_000L,
                rewindMs = 10_000L,
            ),
        )
    }

    @Test
    fun clampsRewindToStartOfCurrentChapter() {
        // Track-level chapter starting at 0ms
        assertEquals(
            0L,
            policy.calculateResumePosition(
                currentPositionMs = 4_000L,
                chapterStartMs = 0L,
                pauseDurationMs = 180_000L,
                thresholdMs = 120_000L,
                rewindMs = 10_000L,
            ),
        )
        // Embedded M4B chapter starting at 60_000ms
        assertEquals(
            60_000L,
            policy.calculateResumePosition(
                currentPositionMs = 65_000L,
                chapterStartMs = 60_000L,
                pauseDurationMs = 180_000L,
                thresholdMs = 120_000L,
                rewindMs = 10_000L,
            ),
        )
        // Already at chapter start
        assertEquals(
            60_000L,
            policy.calculateResumePosition(
                currentPositionMs = 60_000L,
                chapterStartMs = 60_000L,
                pauseDurationMs = 300_000L,
                thresholdMs = 120_000L,
                rewindMs = 10_000L,
            ),
        )
    }

    @Test
    fun doesNotJumpForwardWhenCurrentPositionIsBeforeChapterStart() {
        assertEquals(
            500L,
            policy.calculateResumePosition(
                currentPositionMs = 500L,
                chapterStartMs = 1_000L,
                pauseDurationMs = 300_000L,
                thresholdMs = 120_000L,
                rewindMs = 10_000L,
            ),
        )
    }

    @Test
    fun respectsDisabledFlagAndEdgeValues() {
        assertEquals(
            50_000L,
            policy.calculateResumePosition(
                currentPositionMs = 50_000L,
                chapterStartMs = 0L,
                pauseDurationMs = 999_999L,
                enabled = false,
            ),
        )
        assertEquals(
            50_000L,
            policy.calculateResumePosition(
                currentPositionMs = 50_000L,
                chapterStartMs = 0L,
                pauseDurationMs = -5_000L,
                thresholdMs = 0L,
                rewindMs = 10_000L,
            ),
        )
        assertEquals(
            50_000L,
            policy.calculateResumePosition(
                currentPositionMs = 50_000L,
                chapterStartMs = 0L,
                pauseDurationMs = 300_000L,
                rewindMs = 0L,
            ),
        )
        assertEquals(
            50_000L,
            policy.calculateResumePosition(
                currentPositionMs = 50_000L,
                chapterStartMs = 0L,
                pauseDurationMs = 300_000L,
                thresholdMs = -1L,
            ),
        )
        assertEquals(
            0L,
            policy.calculateResumePosition(
                currentPositionMs = -100L,
                chapterStartMs = 0L,
                pauseDurationMs = 300_000L,
            ),
        )
        assertEquals(
            60_000L,
            policy.calculateResumePosition(
                currentPositionMs = 80_000L,
                chapterStartMs = 60_000L,
                pauseDurationMs = 300_000L,
                rewindMs = Long.MAX_VALUE,
            ),
        )
    }

    @Test
    fun overloadUsesUserSettingsValues() {
        val enabledSettings = UserSettings(
            smartRewindEnabled = true,
            smartRewindThresholdMs = 60_000L,
            smartRewindAmountMs = 15_000L,
        )
        assertEquals(
            105_000L,
            policy.calculateResumePosition(
                currentPositionMs = 120_000L,
                chapterStartMs = 100_000L,
                pauseDurationMs = 60_000L,
                settings = enabledSettings,
            ),
        )

        val disabledSettings = enabledSettings.copy(smartRewindEnabled = false)
        assertEquals(
            120_000L,
            policy.calculateResumePosition(
                currentPositionMs = 120_000L,
                chapterStartMs = 100_000L,
                pauseDurationMs = 300_000L,
                settings = disabledSettings,
            ),
        )
    }
}
