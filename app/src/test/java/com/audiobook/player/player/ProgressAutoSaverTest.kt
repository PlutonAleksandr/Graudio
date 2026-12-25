package com.audiobook.player.player

import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.BookWithProgress
import com.audiobook.player.domain.model.Bookmark
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.Track
import com.audiobook.player.domain.repository.BookRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProgressAutoSaverTest {

    private val track1 = Track(
        id = "t1",
        bookId = "b1",
        fileUri = "content://book/1.mp3",
        relativePath = "1.mp3",
        title = "Глава 1",
        durationMs = 60_000L,
        sortOrder = 0,
    )
    private val track2 = Track(
        id = "t2",
        bookId = "b1",
        fileUri = "content://book/2.mp3",
        relativePath = "2.mp3",
        title = "Глава 2",
        durationMs = 40_000L,
        sortOrder = 1,
    )

    @Test
    fun savesPeriodicallyEveryFiveSecondsAndStopsOnPause() = runTest {
        val repo = FakeBookRepository(tracks = listOf(track1, track2))
        val dispatcher = StandardTestDispatcher(testScheduler)
        var positionMs = 0L

        val saver = ProgressAutoSaver(
            scope = this,
            bookRepository = repo,
            ioDispatcher = dispatcher,
            clock = { 1_000L + testScheduler.currentTime },
            intervalMs = 5_000L,
            snapshotProvider = {
                ProgressSnapshot(
                    bookId = "b1",
                    trackId = "t1",
                    positionMs = positionMs,
                    tracks = listOf(track1, track2),
                    totalDurationMs = 100_000L,
                )
            },
        )

        saver.start()
        assertTrue(saver.isRunning)

        positionMs = 4_999L
        advanceTimeBy(4_999L)
        runCurrent()
        assertEquals(0, repo.savedProgress.size)

        positionMs = 5_000L
        advanceTimeBy(1L)
        runCurrent()
        assertEquals(1, repo.savedProgress.size)
        assertEquals(5_000L, repo.savedProgress.last().positionMs)
        assertEquals(6_000L, repo.savedProgress.last().updatedAt)
        assertFalse(repo.savedProgress.last().isCompleted)

        positionMs = 10_000L
        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(2, repo.savedProgress.size)
        assertEquals(10_000L, repo.savedProgress.last().positionMs)

        positionMs = 15_000L
        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(3, repo.savedProgress.size)
        assertEquals(15_000L, repo.savedProgress.last().positionMs)

        // Stopping on pause cancels the periodic save loop.
        saver.stop()
        assertFalse(saver.isRunning)
        positionMs = 30_000L
        advanceTimeBy(20_000L)
        runCurrent()
        assertEquals(3, repo.savedProgress.size)
    }

    @Test
    fun saveNowPersistsImmediatelyWithoutWaitingForInterval() = runTest {
        val repo = FakeBookRepository(tracks = listOf(track1, track2))
        val dispatcher = StandardTestDispatcher(testScheduler)
        var positionMs = 22_500L

        val saver = ProgressAutoSaver(
            scope = this,
            bookRepository = repo,
            ioDispatcher = dispatcher,
            clock = { 42_000L },
            intervalMs = 5_000L,
            snapshotProvider = {
                ProgressSnapshot(
                    bookId = "b1",
                    trackId = "t1",
                    positionMs = positionMs,
                    totalDurationMs = 100_000L,
                )
            },
        )

        val saved = saver.saveNow()
        assertTrue(saved)
        assertEquals(1, repo.savedProgress.size)
        assertEquals("t1", repo.savedProgress.last().currentTrackId)
        assertEquals(22_500L, repo.savedProgress.last().positionMs)
        assertEquals(42_000L, repo.savedProgress.last().updatedAt)
        assertFalse(repo.savedProgress.last().isCompleted)
        // Tracks loaded once from repository and reused on subsequent saves.
        assertEquals(1, repo.getTracksCalls)

        positionMs = 25_000L
        saver.saveNow()
        assertEquals(2, repo.savedProgress.size)
        assertEquals(1, repo.getTracksCalls)
    }

    @Test
    fun marksBookCompletedAtCompletionThresholdOrEndOfLastTrack() = runTest {
        val repo = FakeBookRepository(tracks = listOf(track1, track2))
        val dispatcher = StandardTestDispatcher(testScheduler)

        val saver = ProgressAutoSaver(
            scope = this,
            bookRepository = repo,
            ioDispatcher = dispatcher,
            clock = { 100_000L },
        )

        // 98.9% -> not yet completed (total = 100s, t1 = 60s, t2 pos = 38.9s)
        saver.saveNow(
            snapshotOverride = ProgressSnapshot(
                bookId = "b1",
                trackId = "t2",
                positionMs = 38_900L,
                tracks = listOf(track1, track2),
                totalDurationMs = 100_000L,
            ),
        )
        assertFalse(repo.savedProgress.last().isCompleted)

        // 99.0% -> completed by TimelineCalculator threshold
        saver.saveNow(
            snapshotOverride = ProgressSnapshot(
                bookId = "b1",
                trackId = "t2",
                positionMs = 39_000L,
                tracks = listOf(track1, track2),
                totalDurationMs = 100_000L,
            ),
        )
        assertTrue(repo.savedProgress.last().isCompleted)

        // Playback ended on last track -> completed and clamped to track duration
        saver.saveNow(
            snapshotOverride = ProgressSnapshot(
                bookId = "b1",
                trackId = "t2",
                positionMs = 45_000L,
                tracks = listOf(track1, track2),
                totalDurationMs = 100_000L,
                isPlaybackEnded = true,
            ),
        )
        assertTrue(repo.savedProgress.last().isCompleted)
        assertEquals(40_000L, repo.savedProgress.last().positionMs)
    }

    @Test
    fun saveNowReturnsFalseWhenSnapshotIsNull() = runTest {
        val repo = FakeBookRepository(tracks = listOf(track1))
        val saver = ProgressAutoSaver(
            scope = this,
            bookRepository = repo,
            ioDispatcher = StandardTestDispatcher(testScheduler),
            snapshotProvider = { null },
        )

        assertFalse(saver.saveNow())
        assertTrue(repo.savedProgress.isEmpty())
    }

    private class FakeBookRepository(
        private val tracks: List<Track>,
    ) : BookRepository {
        val savedProgress = mutableListOf<PlaybackProgress>()
        var getTracksCalls = 0

        override fun observeBooks(): Flow<List<BookWithProgress>> = emptyFlow()
        override fun observeBook(bookId: String): Flow<Book?> = emptyFlow()
        override fun observeTracks(bookId: String): Flow<List<Track>> = emptyFlow()
        override fun observeChapters(bookId: String): Flow<List<Chapter>> = emptyFlow()
        override fun observeProgress(bookId: String): Flow<PlaybackProgress?> = emptyFlow()
        override fun observeBookmarks(bookId: String): Flow<List<Bookmark>> = emptyFlow()
        override suspend fun getBook(bookId: String): Book? = null
        override suspend fun getBookByRootUri(rootUri: String): Book? = null

        override suspend fun getTracks(bookId: String): List<Track> {
            getTracksCalls++
            return tracks.filter { it.bookId == bookId }
        }

        override suspend fun getChapters(bookId: String): List<Chapter> = emptyList()
        override suspend fun getProgress(bookId: String): PlaybackProgress? = savedProgress.lastOrNull()
        override suspend fun saveBook(
            book: Book,
            tracks: List<Track>,
            chapters: List<Chapter>,
            initialProgress: PlaybackProgress,
        ) = Unit

        override suspend fun replaceBookContents(
            book: Book,
            tracks: List<Track>,
            chapters: List<Chapter>,
        ) = Unit

        override suspend fun deleteBook(bookId: String) = Unit
        override suspend fun updatePlaybackSpeed(bookId: String, speed: Float) = Unit
        override suspend fun updateLastPlayedAt(bookId: String, timestampMs: Long) = Unit
        override suspend fun updateCoverPath(bookId: String, coverPath: String?) = Unit

        override suspend fun saveProgress(progress: PlaybackProgress) {
            savedProgress.add(progress)
        }

        override suspend fun setBookCompleted(bookId: String, completed: Boolean, updatedAt: Long) = Unit
        override suspend fun resetProgress(bookId: String, firstTrackId: String, updatedAt: Long) = Unit
        override suspend fun addBookmark(bookmark: Bookmark) = Unit
        override suspend fun deleteBookmark(bookmarkId: String) = Unit
    }
}
