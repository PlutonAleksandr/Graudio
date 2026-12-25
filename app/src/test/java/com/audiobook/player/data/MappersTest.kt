package com.audiobook.player.data

import com.audiobook.player.data.db.BookEntity
import com.audiobook.player.data.db.BookWithRelations
import com.audiobook.player.data.db.BookmarkEntity
import com.audiobook.player.data.db.ChapterEntity
import com.audiobook.player.data.db.ProgressEntity
import com.audiobook.player.data.db.TrackEntity
import com.audiobook.player.data.db.toDomain
import com.audiobook.player.data.db.toEntity
import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.BookStatus
import com.audiobook.player.domain.model.Bookmark
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.SourceType
import com.audiobook.player.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class MappersTest {

    private val calculator = TimelineCalculator()

    @Test
    fun bookRoundTripsBetweenDomainAndEntity() {
        val domain = Book(
            id = "b1",
            title = "Дюна",
            author = "Фрэнк Герберт",
            rootUri = "content://tree/dune",
            sourceType = SourceType.SINGLE_FILE,
            coverPath = "/data/covers/b1.jpg",
            totalDurationMs = 720_000L,
            playbackSpeed = 1.25f,
            addedAt = 1_700_000_000_000L,
            lastPlayedAt = 1_700_000_123_000L,
        )
        val entity = domain.toEntity()
        assertEquals("SINGLE_FILE", entity.sourceType)
        assertEquals(domain, entity.toDomain())
    }

    @Test
    fun unknownSourceTypeFallsBackToDirectory() {
        val entity = BookEntity(
            id = "b2",
            title = "Test",
            author = "Author",
            rootUri = "content://tree/test",
            sourceType = "UNKNOWN_LEGACY",
            coverPath = null,
            totalDurationMs = 1_000L,
            playbackSpeed = 1.0f,
            addedAt = 10L,
            lastPlayedAt = null,
        )
        assertEquals(SourceType.DIRECTORY, entity.toDomain().sourceType)
    }

    @Test
    fun trackChapterProgressAndBookmarkRoundTrip() {
        val track = Track(
            id = "t1",
            bookId = "b1",
            fileUri = "content://file/1",
            relativePath = "Том 1/Глава 1.mp3",
            volumeName = "Том 1",
            title = "Глава 1",
            durationMs = 180_000L,
            sortOrder = 0,
        )
        assertEquals(track, track.toEntity().toDomain())

        val chapter = Chapter(
            id = "c1",
            bookId = "b1",
            trackId = "t1",
            volumeName = "Том 1",
            title = "Глава 1",
            startMs = 10_000L,
            endMs = 90_000L,
            orderIndex = 2,
        )
        assertEquals(chapter, chapter.toEntity().toDomain())

        val progress = PlaybackProgress(
            bookId = "b1",
            currentTrackId = "t1",
            positionMs = 45_000L,
            updatedAt = 1_700_000_500_000L,
            isCompleted = false,
        )
        assertEquals(progress, progress.toEntity().toDomain())

        val bookmark = Bookmark(
            id = "bm1",
            bookId = "b1",
            trackId = "t1",
            positionMs = 12_345L,
            chapterTitle = "Глава 1",
            note = "Важный момент",
            createdAt = 1_700_000_600_000L,
        )
        assertEquals(bookmark, bookmark.toEntity().toDomain())

        val bookmarkEntity = BookmarkEntity(
            id = "bm1",
            bookId = "b1",
            trackId = "t1",
            positionMs = 12_345L,
            chapterTitle = "Глава 1",
            note = "Важный момент",
            createdAt = 1_700_000_600_000L,
        )
        assertEquals(bookmark, bookmarkEntity.toDomain())
    }

    @Test
    fun bookWithRelationsComputesProgressStatusAndRemainingWithSpeed() {
        val book = BookEntity(
            id = "b1",
            title = "Цикл",
            author = "Автор",
            rootUri = "content://tree/cycle",
            sourceType = SourceType.DIRECTORY.name,
            coverPath = null,
            totalDurationMs = 0L, // forces fallback sum of tracks
            playbackSpeed = 1.5f,
            addedAt = 100L,
            lastPlayedAt = 200L,
        )
        // Intentionally unsorted
        val tracks = listOf(
            TrackEntity("t2", "b1", "u2", "02.mp3", null, "2", 100_000L, sortOrder = 1),
            TrackEntity("t1", "b1", "u1", "01.mp3", null, "1", 100_000L, sortOrder = 0),
        )
        val inProgress = BookWithRelations(
            book = book,
            tracks = tracks,
            progress = ProgressEntity("b1", "t2", 50_000L, updatedAt = 300L, isCompleted = false),
        ).toDomain(calculator)

        assertEquals(150_000L, inProgress.elapsedTotalMs)
        assertEquals(0.75, inProgress.progressFraction, 1e-9)
        // Raw remaining = 50_000ms; at 1.5x = 33_333ms
        assertEquals(33_333L, inProgress.remainingMs)
        assertEquals(BookStatus.IN_PROGRESS, inProgress.status)

        val newBook = BookWithRelations(
            book = book.copy(totalDurationMs = 200_000L, playbackSpeed = 1.0f),
            tracks = tracks,
            progress = null,
        ).toDomain(calculator)
        assertEquals(0L, newBook.elapsedTotalMs)
        assertEquals(0.0, newBook.progressFraction, 1e-9)
        assertEquals(200_000L, newBook.remainingMs)
        assertEquals(BookStatus.NEW, newBook.status)

        val completedBook = BookWithRelations(
            book = book.copy(totalDurationMs = 200_000L, playbackSpeed = 2.0f),
            tracks = tracks,
            progress = ProgressEntity("b1", "t2", 100_000L, updatedAt = 400L, isCompleted = true),
        ).toDomain(calculator)
        assertEquals(200_000L, completedBook.elapsedTotalMs)
        assertEquals(1.0, completedBook.progressFraction, 1e-9)
        assertEquals(0L, completedBook.remainingMs)
        assertEquals(BookStatus.COMPLETED, completedBook.status)
    }

    @Test
    fun chapterEntityMapsFieldsDirectly() {
        val entity = ChapterEntity(
            id = "c9",
            bookId = "b9",
            trackId = "t9",
            volumeName = null,
            title = "Эпилог",
            startMs = 0L,
            endMs = 60_000L,
            orderIndex = 9,
        )
        val domain = entity.toDomain()
        assertEquals(60_000L, domain.durationMs)
        assertEquals(entity, domain.toEntity())
    }
}
