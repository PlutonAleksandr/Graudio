package com.audiobook.player.domain

import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.model.BookStatus
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.Track
import com.audiobook.player.domain.model.TrackPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineCalculatorTest {

    private val calculator = TimelineCalculator()

    private val tracks = listOf(
        track("t1", sortOrder = 0, durationMs = 60_000L),
        track("t2", sortOrder = 1, durationMs = 40_000L),
        track("t3", sortOrder = 2, durationMs = 80_000L),
    )

    private val chapters = listOf(
        chapter("c1", trackId = "t1", startMs = 0L, endMs = 30_000L, orderIndex = 0),
        chapter("c2", trackId = "t1", startMs = 30_000L, endMs = 60_000L, orderIndex = 1),
        chapter("c3", trackId = "t2", startMs = 0L, endMs = 40_000L, orderIndex = 2),
        chapter("c4", trackId = "t3", startMs = 0L, endMs = 80_000L, orderIndex = 3),
    )

    @Test
    fun calculatesTotalDurationIgnoringNegativeValues() {
        assertEquals(0L, calculator.calculateTotalDurationMs(emptyList()))
        assertEquals(180_000L, calculator.calculateTotalDurationMs(tracks))
        val withNegative = listOf(
            track("a", sortOrder = 0, durationMs = 10_000L),
            track("b", sortOrder = 1, durationMs = -5_000L),
        )
        assertEquals(10_000L, calculator.calculateTotalDurationMs(withNegative))
    }

    @Test
    fun calculatesElapsedAcrossUnsortedTracksAndClampsPosition() {
        val shuffled = tracks.reversed()
        assertEquals(0L, calculator.calculateElapsedMs(shuffled, "t1", 0L))
        assertEquals(25_000L, calculator.calculateElapsedMs(shuffled, "t1", 25_000L))
        assertEquals(75_000L, calculator.calculateElapsedMs(shuffled, "t2", 15_000L))
        assertEquals(180_000L, calculator.calculateElapsedMs(shuffled, "t3", 999_999L))
        assertEquals(60_000L, calculator.calculateElapsedMs(shuffled, "t2", -1_000L))
        assertEquals(0L, calculator.calculateElapsedMs(shuffled, "unknown", 10_000L))
    }

    @Test
    fun calculatesProgressFractionWithBoundaryClamping() {
        assertEquals(0.0, calculator.calculateProgressFraction(0L, 100L), 1e-9)
        assertEquals(0.0, calculator.calculateProgressFraction(-10L, 5L), 1e-9)
        assertEquals(0.0, calculator.calculateProgressFraction(100_000L, -500L), 1e-9)
        assertEquals(0.25, calculator.calculateProgressFraction(100_000L, 25_000L), 1e-9)
        assertEquals(1.0, calculator.calculateProgressFraction(100_000L, 150_000L), 1e-9)
    }

    @Test
    fun calculatesRemainingTimeWithPlaybackSpeed() {
        assertEquals(60_000L, calculator.calculateRemainingMs(100_000L, 40_000L, playbackSpeed = 1.0f))
        assertEquals(48_000L, calculator.calculateRemainingMs(100_000L, 40_000L, playbackSpeed = 1.25f))
        assertEquals(40_000L, calculator.calculateRemainingMs(100_000L, 40_000L, playbackSpeed = 1.5f))
        assertEquals(30_000L, calculator.calculateRemainingMs(100_000L, 40_000L, playbackSpeed = 2.0f))
        assertEquals(80_000L, calculator.calculateRemainingMs(100_000L, 40_000L, playbackSpeed = 0.75f))
        assertEquals(24_000L, calculator.calculateRemainingMs(100_000L, 40_000L, playbackSpeed = 2.5f))
        assertEquals(6_667L, calculator.calculateRemainingMs(10_000L, 0L, playbackSpeed = 1.5f))
        assertEquals(0L, calculator.calculateRemainingMs(100_000L, 100_000L, playbackSpeed = 1.5f))
        assertEquals(0L, calculator.calculateRemainingMs(100_000L, 120_000L, playbackSpeed = 1.5f))
    }

    @Test
    fun invalidPlaybackSpeedFallsBackToNormalSpeed() {
        assertEquals(60_000L, calculator.calculateRemainingMs(100_000L, 40_000L, 0f))
        assertEquals(60_000L, calculator.calculateRemainingMs(100_000L, 40_000L, -1.5f))
        assertEquals(60_000L, calculator.calculateRemainingMs(100_000L, 40_000L, Float.NaN))
        assertEquals(60_000L, calculator.calculateRemainingMs(100_000L, 40_000L, Float.POSITIVE_INFINITY))
    }

    @Test
    fun seekRelativeWithinSameTrack() {
        assertEquals(
            TrackPosition("t1", 5_000L),
            calculator.seekRelative(tracks, "t1", 20_000L, -15_000L),
        )
        assertEquals(
            TrackPosition("t1", 50_000L),
            calculator.seekRelative(tracks, "t1", 20_000L, 30_000L),
        )
        assertEquals(
            TrackPosition("t2", 12_000L),
            calculator.seekRelative(tracks, "t2", 12_000L, 0L),
        )
    }

    @Test
    fun seekRelativeCrossesTrackBoundariesForwardAndBackward() {
        // +30s from t1@50s crosses into t2@20s
        assertEquals(
            TrackPosition("t2", 20_000L),
            calculator.seekRelative(tracks, "t1", 50_000L, 30_000L),
        )
        // +30s landing exactly on t1/t2 boundary lands at start of t2
        assertEquals(
            TrackPosition("t2", 0L),
            calculator.seekRelative(tracks, "t1", 30_000L, 30_000L),
        )
        // -15s from t2@10s crosses back into t1@55s
        assertEquals(
            TrackPosition("t1", 55_000L),
            calculator.seekRelative(tracks, "t2", 10_000L, -15_000L),
        )
        // -15s from exact start of t2 crosses back into t1@45s
        assertEquals(
            TrackPosition("t1", 45_000L),
            calculator.seekRelative(tracks, "t2", 0L, -15_000L),
        )
    }

    @Test
    fun seekRelativeCrossesMultipleTracksAndClampsAtBookEnds() {
        // t1@50s + 70s = 120s elapsed -> t3@20s
        assertEquals(
            TrackPosition("t3", 20_000L),
            calculator.seekRelative(tracks, "t1", 50_000L, 70_000L),
        )
        // t3@5s - 60s = 45s elapsed -> t1@45s
        assertEquals(
            TrackPosition("t1", 45_000L),
            calculator.seekRelative(tracks, "t3", 5_000L, -60_000L),
        )
        // Clamping past start
        assertEquals(
            TrackPosition("t1", 0L),
            calculator.seekRelative(tracks, "t1", 5_000L, -15_000L),
        )
        // Clamping past end
        assertEquals(
            TrackPosition("t3", 80_000L),
            calculator.seekRelative(tracks, "t3", 70_000L, 30_000L),
        )
        // Extreme Long values without overflow
        assertEquals(
            TrackPosition("t3", 80_000L),
            calculator.seekRelative(tracks, "t1", 10_000L, Long.MAX_VALUE),
        )
        assertEquals(
            TrackPosition("t1", 0L),
            calculator.seekRelative(tracks, "t3", 10_000L, Long.MIN_VALUE),
        )
    }

    @Test
    fun resolvePositionSkipsZeroDurationIntermediateTracks() {
        val withEmptyMiddle = listOf(
            track("t1", sortOrder = 0, durationMs = 60_000L),
            track("t2", sortOrder = 1, durationMs = 0L),
            track("t3", sortOrder = 2, durationMs = 60_000L),
        )
        assertEquals(
            TrackPosition("t3", 0L),
            calculator.seekRelative(withEmptyMiddle, "t1", 30_000L, 30_000L),
        )
        assertEquals(
            TrackPosition("t1", 45_000L),
            calculator.seekRelative(withEmptyMiddle, "t3", 0L, -15_000L),
        )
    }

    @Test
    fun resolvePositionAndSeekReturnNullForEmptyOrUnknownTrack() {
        assertNull(calculator.resolvePosition(emptyList(), 0L))
        assertNull(calculator.seekRelative(emptyList(), "t1", 0L, 15_000L))
        assertNull(calculator.seekRelative(tracks, "missing", 0L, 15_000L))

        val allZero = listOf(track("z1", sortOrder = 0, durationMs = 0L))
        assertEquals(TrackPosition("z1", 0L), calculator.resolvePosition(allZero, 5_000L))
    }

    @Test
    fun findsCurrentChapterAcrossBoundariesAndFallbacks() {
        val shuffled = chapters.reversed()
        assertEquals("c1", calculator.findCurrentChapter(shuffled, "t1", 0L)?.id)
        assertEquals("c1", calculator.findCurrentChapter(shuffled, "t1", 29_999L)?.id)
        assertEquals("c2", calculator.findCurrentChapter(shuffled, "t1", 30_000L)?.id)
        assertEquals("c2", calculator.findCurrentChapter(shuffled, "t1", 60_000L)?.id)
        assertEquals("c1", calculator.findCurrentChapter(shuffled, "t1", -500L)?.id)
        assertNull(calculator.findCurrentChapter(shuffled, "missing", 0L))
        assertNull(calculator.findCurrentChapter(emptyList(), "t1", 0L))

        // Gap and offset fallback
        val gapped = listOf(
            chapter("g1", trackId = "t1", startMs = 5_000L, endMs = 20_000L, orderIndex = 0),
            chapter("g2", trackId = "t1", startMs = 30_000L, endMs = 60_000L, orderIndex = 1),
        )
        assertEquals("g1", calculator.findCurrentChapter(gapped, "t1", 1_000L)?.id)
        assertEquals("g1", calculator.findCurrentChapter(gapped, "t1", 25_000L)?.id)
    }

    @Test
    fun navigatesToNextAndPreviousChaptersAcrossTracks() {
        assertEquals(TrackPosition("t1", 30_000L), calculator.nextChapter(chapters, "t1", 5_000L))
        assertEquals(TrackPosition("t2", 0L), calculator.nextChapter(chapters, "t1", 45_000L))
        assertEquals(TrackPosition("t3", 0L), calculator.nextChapter(chapters, "t2", 10_000L))
        assertNull(calculator.nextChapter(chapters, "t3", 10_000L))
        assertNull(calculator.nextChapter(chapters, "missing", 0L))
        assertNull(calculator.nextChapter(emptyList(), "t1", 0L))

        assertEquals(TrackPosition("t2", 0L), calculator.previousChapter(chapters, "t3", 20_000L))
        assertEquals(TrackPosition("t1", 30_000L), calculator.previousChapter(chapters, "t2", 10_000L))
        assertEquals(TrackPosition("t1", 0L), calculator.previousChapter(chapters, "t1", 45_000L))
        assertEquals(TrackPosition("t1", 0L), calculator.previousChapter(chapters, "t1", 10_000L))
        assertNull(calculator.previousChapter(chapters, "t1", 0L))
        assertNull(calculator.previousChapter(chapters, "missing", 0L))
        assertNull(calculator.previousChapter(emptyList(), "t1", 0L))
    }

    @Test
    fun evaluatesCompletionThresholdAndBookStatus() {
        assertFalse(calculator.isBookCompleted(0L, 0L))
        assertFalse(calculator.isBookCompleted(100_000L, 98_999L))
        assertTrue(calculator.isBookCompleted(100_000L, 99_000L))
        assertTrue(calculator.isBookCompleted(100_000L, 100_000L))

        assertEquals(BookStatus.NEW, calculator.resolveStatus(null, 0L))
        assertEquals(
            BookStatus.NEW,
            calculator.resolveStatus(PlaybackProgress("b1", "t1", 0L, 1L, isCompleted = false), 0L),
        )
        assertEquals(
            BookStatus.IN_PROGRESS,
            calculator.resolveStatus(PlaybackProgress("b1", "t1", 1_000L, 1L, isCompleted = false), 1_000L),
        )
        assertEquals(
            BookStatus.COMPLETED,
            calculator.resolveStatus(PlaybackProgress("b1", "t1", 0L, 1L, isCompleted = true), 0L),
        )
    }

    private fun track(id: String, sortOrder: Int, durationMs: Long): Track = Track(
        id = id,
        bookId = "book-1",
        fileUri = "content://book/$id.mp3",
        relativePath = "$id.mp3",
        title = id,
        durationMs = durationMs,
        sortOrder = sortOrder,
    )

    private fun chapter(
        id: String,
        trackId: String,
        startMs: Long,
        endMs: Long,
        orderIndex: Int,
    ): Chapter = Chapter(
        id = id,
        bookId = "book-1",
        trackId = trackId,
        title = id,
        startMs = startMs,
        endMs = endMs,
        orderIndex = orderIndex,
    )
}
