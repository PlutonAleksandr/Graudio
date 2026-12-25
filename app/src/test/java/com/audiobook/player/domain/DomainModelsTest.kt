package com.audiobook.player.domain

import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.BookFilter
import com.audiobook.player.domain.model.BookStatus
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.DEFAULT_FORWARD_STEP_MS
import com.audiobook.player.domain.model.DEFAULT_PLAYBACK_SPEED
import com.audiobook.player.domain.model.DEFAULT_REWIND_STEP_MS
import com.audiobook.player.domain.model.DEFAULT_SMART_REWIND_AMOUNT_MS
import com.audiobook.player.domain.model.DEFAULT_SMART_REWIND_THRESHOLD_MS
import com.audiobook.player.domain.model.PlayerState
import com.audiobook.player.domain.model.SourceType
import com.audiobook.player.domain.model.ThemeMode
import com.audiobook.player.domain.model.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainModelsTest {

    @Test
    fun chapterDurationClampsNegativeRangeToZero() {
        val valid = Chapter("c1", "b1", "t1", null, "Ch 1", 10_000L, 45_000L, 0)
        val invalid = Chapter("c2", "b1", "t1", null, "Ch 2", 45_000L, 10_000L, 1)
        assertEquals(35_000L, valid.durationMs)
        assertEquals(0L, invalid.durationMs)
    }

    @Test
    fun bookFilterMatchesExpectedStatuses() {
        assertTrue(BookFilter.ALL.matches(BookStatus.NEW))
        assertTrue(BookFilter.ALL.matches(BookStatus.IN_PROGRESS))
        assertTrue(BookFilter.ALL.matches(BookStatus.COMPLETED))

        assertTrue(BookFilter.IN_PROGRESS.matches(BookStatus.IN_PROGRESS))
        assertFalse(BookFilter.IN_PROGRESS.matches(BookStatus.NEW))
        assertFalse(BookFilter.IN_PROGRESS.matches(BookStatus.COMPLETED))

        assertTrue(BookFilter.NEW.matches(BookStatus.NEW))
        assertFalse(BookFilter.NEW.matches(BookStatus.IN_PROGRESS))

        assertTrue(BookFilter.COMPLETED.matches(BookStatus.COMPLETED))
        assertFalse(BookFilter.COMPLETED.matches(BookStatus.NEW))
    }

    @Test
    fun playerStateComputesChapterProgressSafely() {
        val empty = PlayerState()
        assertFalse(empty.hasActiveBook)
        assertEquals(0L, empty.chapterPositionMs)
        assertEquals(0L, empty.chapterDurationMs)
        assertEquals(0.0, empty.chapterProgressFraction, 1e-9)

        val chapter = Chapter("c1", "b1", "t1", "Том 1", "Глава 1", 60_000L, 160_000L, 0)
        val book = Book("b1", "Книга", "Автор", "content://b1", SourceType.SINGLE_FILE, null, 200_000L, 1.0f, 0L)
        val active = PlayerState(
            book = book,
            currentTrackId = "t1",
            currentPositionMs = 85_000L,
            currentChapter = chapter,
        )
        assertTrue(active.hasActiveBook)
        assertEquals(100_000L, active.chapterDurationMs)
        assertEquals(25_000L, active.chapterPositionMs)
        assertEquals(0.25, active.chapterProgressFraction, 1e-9)

        val clampedLow = active.copy(currentPositionMs = 10_000L)
        assertEquals(0L, clampedLow.chapterPositionMs)
        val clampedHigh = active.copy(currentPositionMs = 200_000L)
        assertEquals(100_000L, clampedHigh.chapterPositionMs)
    }

    @Test
    fun userSettingsHasExpectedDefaults() {
        val settings = UserSettings()
        assertEquals(DEFAULT_PLAYBACK_SPEED, settings.defaultPlaybackSpeed)
        assertEquals(DEFAULT_REWIND_STEP_MS, settings.rewindStepMs)
        assertEquals(DEFAULT_FORWARD_STEP_MS, settings.forwardStepMs)
        assertTrue(settings.smartRewindEnabled)
        assertEquals(DEFAULT_SMART_REWIND_THRESHOLD_MS, settings.smartRewindThresholdMs)
        assertEquals(DEFAULT_SMART_REWIND_AMOUNT_MS, settings.smartRewindAmountMs)
        assertEquals(ThemeMode.SYSTEM, settings.themeMode)
    }
}
