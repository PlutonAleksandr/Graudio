package com.audiobook.player.domain.repository

import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.BookWithProgress
import com.audiobook.player.domain.model.Bookmark
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.Track
import kotlinx.coroutines.flow.Flow

interface BookRepository {
    fun observeBooks(): Flow<List<BookWithProgress>>

    fun observeBook(bookId: String): Flow<Book?>

    fun observeTracks(bookId: String): Flow<List<Track>>

    fun observeChapters(bookId: String): Flow<List<Chapter>>

    fun observeProgress(bookId: String): Flow<PlaybackProgress?>

    fun observeBookmarks(bookId: String): Flow<List<Bookmark>>

    suspend fun getBook(bookId: String): Book?

    suspend fun getBookByRootUri(rootUri: String): Book?

    suspend fun getTracks(bookId: String): List<Track>

    suspend fun getChapters(bookId: String): List<Chapter>

    suspend fun getProgress(bookId: String): PlaybackProgress?

    suspend fun saveBook(
        book: Book,
        tracks: List<Track>,
        chapters: List<Chapter>,
        initialProgress: PlaybackProgress,
    )

    suspend fun replaceBookContents(
        book: Book,
        tracks: List<Track>,
        chapters: List<Chapter>,
    )

    suspend fun deleteBook(bookId: String)

    suspend fun updatePlaybackSpeed(bookId: String, speed: Float)

    suspend fun updateLastPlayedAt(bookId: String, timestampMs: Long)

    suspend fun updateCoverPath(bookId: String, coverPath: String?)

    suspend fun saveProgress(progress: PlaybackProgress)

    suspend fun setBookCompleted(bookId: String, completed: Boolean, updatedAt: Long)

    suspend fun resetProgress(bookId: String, firstTrackId: String, updatedAt: Long)

    suspend fun addBookmark(bookmark: Bookmark)

    suspend fun deleteBookmark(bookmarkId: String)
}
