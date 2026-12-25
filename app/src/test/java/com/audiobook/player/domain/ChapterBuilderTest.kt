package com.audiobook.player.domain

import com.audiobook.player.domain.logic.ChapterBuilder
import com.audiobook.player.domain.logic.EmbeddedChapter
import com.audiobook.player.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterBuilderTest {

    private val builder = ChapterBuilder()

    @Test
    fun returnsEmptyListWhenNoTracksProvided() {
        assertTrue(builder.build(emptyList()).isEmpty())
    }

    @Test
    fun buildsOneChapterPerTrackWhenNoEmbeddedChaptersExist() {
        val tracks = listOf(
            track("t2", title = "Глава 2", durationMs = 40_000L, sortOrder = 1, volumeName = "Том 1"),
            track("t1", title = "Глава 1", durationMs = 60_000L, sortOrder = 0, volumeName = "Том 1"),
        )
        val result = builder.build(tracks)
        assertEquals(2, result.size)

        assertEquals("t1_ch_0", result[0].id)
        assertEquals("t1", result[0].trackId)
        assertEquals("Том 1", result[0].volumeName)
        assertEquals("Глава 1", result[0].title)
        assertEquals(0L, result[0].startMs)
        assertEquals(60_000L, result[0].endMs)
        assertEquals(0, result[0].orderIndex)

        assertEquals("t2_ch_0", result[1].id)
        assertEquals("t2", result[1].trackId)
        assertEquals("Глава 2", result[1].title)
        assertEquals(0L, result[1].startMs)
        assertEquals(40_000L, result[1].endMs)
        assertEquals(1, result[1].orderIndex)
    }

    @Test
    fun buildsChaptersFromStartOnlyM4bMarkersSortedByStart() {
        val m4b = track("m1", title = "Книга", durationMs = 180_000L, sortOrder = 0)
        val embedded = mapOf(
            "m1" to listOf(
                EmbeddedChapter(title = "Глава 2", startMs = 90_000L),
                EmbeddedChapter(title = "Пролог", startMs = 0L),
                EmbeddedChapter(title = "Глава 1", startMs = 30_000L),
            ),
        )
        val result = builder.build(listOf(m4b), embedded)
        assertEquals(3, result.size)

        assertEquals("Пролог", result[0].title)
        assertEquals(0L, result[0].startMs)
        assertEquals(30_000L, result[0].endMs)
        assertEquals(0, result[0].orderIndex)

        assertEquals("Глава 1", result[1].title)
        assertEquals(30_000L, result[1].startMs)
        assertEquals(90_000L, result[1].endMs)
        assertEquals(1, result[1].orderIndex)

        assertEquals("Глава 2", result[2].title)
        assertEquals(90_000L, result[2].startMs)
        assertEquals(180_000L, result[2].endMs)
        assertEquals(2, result[2].orderIndex)
    }

    @Test
    fun trimsOverlappingExplicitEndsAndPreservesGaps() {
        val m4b = track("m1", title = "Книга", durationMs = 100_000L, sortOrder = 0)
        val embedded = mapOf(
            "m1" to listOf(
                EmbeddedChapter(title = "Ch 1", startMs = -5_000L, endMs = 40_000L),
                EmbeddedChapter(title = "Ch 2", startMs = 30_000L, endMs = 50_000L),
                EmbeddedChapter(title = "Ch 3", startMs = 60_000L, endMs = 150_000L),
            ),
        )
        val result = builder.build(listOf(m4b), embedded)
        assertEquals(3, result.size)

        assertEquals(0L, result[0].startMs)
        assertEquals(30_000L, result[0].endMs)

        assertEquals(30_000L, result[1].startMs)
        assertEquals(50_000L, result[1].endMs)

        assertEquals(60_000L, result[2].startMs)
        assertEquals(100_000L, result[2].endMs)
    }

    @Test
    fun filtersInvalidAndDuplicateMarkersAndFallsBackIfAllInvalid() {
        val m4b = track("m1", title = "Резерв", durationMs = 60_000L, sortOrder = 0)

        // All invalid markers -> single track fallback
        val allInvalid = mapOf(
            "m1" to listOf(
                EmbeddedChapter(title = "PastEnd", startMs = 70_000L),
                EmbeddedChapter(title = "NegativeEnd", startMs = -10_000L, endMs = -1_000L),
                EmbeddedChapter(title = "Inverted", startMs = 20_000L, endMs = 10_000L),
                EmbeddedChapter(title = "ZeroLen", startMs = 10_000L, endMs = 10_000L),
            ),
        )
        val fallback = builder.build(listOf(m4b), allInvalid)
        assertEquals(1, fallback.size)
        assertEquals("Резерв", fallback[0].title)
        assertEquals(0L, fallback[0].startMs)
        assertEquals(60_000L, fallback[0].endMs)

        // Duplicate startMs keeps usable span without zero-length chapter
        val duplicates = mapOf(
            "m1" to listOf(
                EmbeddedChapter(title = "Dup1", startMs = 10_000L),
                EmbeddedChapter(title = "Dup2", startMs = 10_000L),
                EmbeddedChapter(title = "BadSameStart", startMs = 10_000L, endMs = 10_000L),
                EmbeddedChapter(title = "Last", startMs = 40_000L),
            ),
        )
        val deduped = builder.build(listOf(m4b), duplicates)
        assertEquals(2, deduped.size)
        assertEquals("Dup2", deduped[0].title)
        assertEquals(10_000L, deduped[0].startMs)
        assertEquals(40_000L, deduped[0].endMs)
        assertEquals("Last", deduped[1].title)
        assertEquals(40_000L, deduped[1].startMs)
        assertEquals(60_000L, deduped[1].endMs)
    }

    @Test
    fun handlesZeroDurationTrackAndBlankTitles() {
        val zeroTrack = track("z1", title = "   ", durationMs = 0L, sortOrder = 0)
        val result = builder.build(
            tracks = listOf(zeroTrack),
            embeddedChaptersByTrackId = mapOf("z1" to listOf(EmbeddedChapter("Ignored", 0L, 10_000L))),
        )
        assertEquals(1, result.size)
        assertEquals("Глава 1", result[0].title)
        assertEquals(0L, result[0].startMs)
        assertEquals(0L, result[0].endMs)

        val blankEmbedded = track("t1", title = "Файл", durationMs = 60_000L, sortOrder = 0)
        val withBlank = builder.build(
            tracks = listOf(blankEmbedded),
            embeddedChaptersByTrackId = mapOf(
                "t1" to listOf(
                    EmbeddedChapter("  ", 0L, 30_000L),
                    EmbeddedChapter("", 30_000L, 60_000L),
                ),
            ),
        )
        assertEquals("Глава 1", withBlank[0].title)
        assertEquals("Глава 2", withBlank[1].title)
    }

    @Test
    fun mixesPlainTracksAndEmbeddedM4bAcrossVolumesWithCustomIds() {
        val customBuilder = ChapterBuilder { track, idx -> "custom-${track.id}-$idx" }
        val tracks = listOf(
            track("v1_m4b", title = "Часть 1", durationMs = 100_000L, sortOrder = 0, volumeName = "Том 1"),
            track("v1_mp3", title = "Бонус", durationMs = 20_000L, sortOrder = 1, volumeName = "Том 1"),
            track("v2_m4b", title = "Часть 2", durationMs = 90_000L, sortOrder = 2, volumeName = "Том 2"),
        )
        val embedded = mapOf(
            "v1_m4b" to listOf(
                EmbeddedChapter("Введение", 0L),
                EmbeddedChapter("Глава 1", 40_000L),
            ),
            "v2_m4b" to listOf(
                EmbeddedChapter("Глава 2", 0L),
                EmbeddedChapter("Эпилог", 60_000L),
            ),
        )
        val result = customBuilder.build(tracks, embedded)
        assertEquals(5, result.size)
        assertEquals(listOf(0, 1, 2, 3, 4), result.map { it.orderIndex })
        assertEquals(
            listOf("Том 1", "Том 1", "Том 1", "Том 2", "Том 2"),
            result.map { it.volumeName },
        )
        assertEquals(
            listOf("Введение", "Глава 1", "Бонус", "Глава 2", "Эпилог"),
            result.map { it.title },
        )
        assertEquals(
            listOf("custom-v1_m4b-0", "custom-v1_m4b-1", "custom-v1_mp3-0", "custom-v2_m4b-0", "custom-v2_m4b-1"),
            result.map { it.id },
        )
    }

    private fun track(
        id: String,
        title: String,
        durationMs: Long,
        sortOrder: Int,
        volumeName: String? = null,
    ): Track = Track(
        id = id,
        bookId = "book-1",
        fileUri = "content://book/$id",
        relativePath = if (volumeName != null) "$volumeName/$id" else id,
        volumeName = volumeName,
        title = title,
        durationMs = durationMs,
        sortOrder = sortOrder,
    )
}
