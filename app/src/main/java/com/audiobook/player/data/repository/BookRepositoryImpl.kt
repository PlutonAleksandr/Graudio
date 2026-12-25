package com.audiobook.player.data.repository

import androidx.room.withTransaction
import com.audiobook.player.data.cover.CoverCacheManager
import com.audiobook.player.data.db.AppDatabase
import com.audiobook.player.data.db.BookEntity
import com.audiobook.player.data.db.BookmarkEntity
import com.audiobook.player.data.db.ChapterEntity
import com.audiobook.player.data.db.ProgressEntity
import com.audiobook.player.data.db.TrackEntity
import com.audiobook.player.data.db.toDomain
import com.audiobook.player.data.db.toEntity
import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.BookWithProgress
import com.audiobook.player.domain.model.Bookmark
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.DEFAULT_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MAX_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MIN_PLAYBACK_SPEED
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.Track
import com.audiobook.player.domain.repository.BookRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class BookRepositoryImpl(
    private val database: AppDatabase,
    private val timelineCalculator: TimelineCalculator = TimelineCalculator(),
    private val coverCacheManager: CoverCacheManager? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BookRepository {

    private val bookDao = database.bookDao()
    private val progressDao = database.progressDao()

    override fun observeBooks(): Flow<List<BookWithProgress>> =
        bookDao.observeBooksWithRelations()
            .map { rows -> rows.map { it.toDomain(timelineCalculator) } }
            .flowOn(ioDispatcher)

    override fun observeBook(bookId: String): Flow<Book?> =
        bookDao.observeBook(bookId)
            .map { it?.toDomain() }
            .flowOn(ioDispatcher)

    override fun observeTracks(bookId: String): Flow<List<Track>> =
        bookDao.observeTracks(bookId)
            .map { rows -> rows.map(TrackEntity::toDomain) }
            .flowOn(ioDispatcher)

    override fun observeChapters(bookId: String): Flow<List<Chapter>> =
        bookDao.observeChapters(bookId)
            .map { rows -> rows.map(ChapterEntity::toDomain) }
            .flowOn(ioDispatcher)

    override fun observeProgress(bookId: String): Flow<PlaybackProgress?> =
        progressDao.observeProgress(bookId)
            .map { it?.toDomain() }
            .flowOn(ioDispatcher)

    override fun observeBookmarks(bookId: String): Flow<List<Bookmark>> =
        progressDao.observeBookmarks(bookId)
            .map { rows -> rows.map(BookmarkEntity::toDomain) }
            .flowOn(ioDispatcher)

    override suspend fun getBook(bookId: String): Book? = withContext(ioDispatcher) {
        bookDao.getBook(bookId)?.toDomain()
    }

    override suspend fun getBookByRootUri(rootUri: String): Book? = withContext(ioDispatcher) {
        bookDao.getBookByRootUri(rootUri)?.toDomain()
    }

    override suspend fun getTracks(bookId: String): List<Track> = withContext(ioDispatcher) {
        bookDao.getTracks(bookId).map(TrackEntity::toDomain)
    }

    override suspend fun getChapters(bookId: String): List<Chapter> = withContext(ioDispatcher) {
        bookDao.getChapters(bookId).map(ChapterEntity::toDomain)
    }

    override suspend fun getProgress(bookId: String): PlaybackProgress? = withContext(ioDispatcher) {
        progressDao.getProgress(bookId)?.toDomain()
    }

    override suspend fun saveBook(
        book: Book,
        tracks: List<Track>,
        chapters: List<Chapter>,
        initialProgress: PlaybackProgress,
    ) = withContext(ioDispatcher) {
        database.withTransaction {
            if (bookDao.getBook(book.id) != null) {
                bookDao.deleteBookById(book.id)
            }
            bookDao.insertBook(book.toEntity())
            if (tracks.isNotEmpty()) {
                bookDao.insertTracks(tracks.map(Track::toEntity))
            }
            if (chapters.isNotEmpty()) {
                bookDao.insertChapters(chapters.map(Chapter::toEntity))
            }
            progressDao.upsertProgress(
                initialProgress.copy(positionMs = initialProgress.positionMs.coerceAtLeast(0L)).toEntity(),
            )
        }
    }

    override suspend fun replaceBookContents(
        book: Book,
        tracks: List<Track>,
        chapters: List<Chapter>,
    ) = withContext(ioDispatcher) {
        database.withTransaction {
            val bookEntity: BookEntity = book.toEntity()
            val updatedRows = bookDao.updateBook(bookEntity)
            if (updatedRows == 0) {
                bookDao.insertBook(bookEntity)
            }

            bookDao.deleteChaptersByBookId(book.id)
            bookDao.deleteTracksByBookId(book.id)

            if (tracks.isNotEmpty()) {
                bookDao.insertTracks(tracks.map(Track::toEntity))
            }
            if (chapters.isNotEmpty()) {
                bookDao.insertChapters(chapters.map(Chapter::toEntity))
            }

            val existingProgress = progressDao.getProgress(book.id)
            val firstTrackId = tracks.minByOrNull { it.sortOrder }?.id
            if (firstTrackId != null) {
                when {
                    existingProgress == null -> progressDao.upsertProgress(
                        ProgressEntity(
                            bookId = book.id,
                            currentTrackId = firstTrackId,
                            positionMs = 0L,
                            updatedAt = book.addedAt,
                            isCompleted = false,
                        ),
                    )
                    tracks.none { it.id == existingProgress.currentTrackId } -> progressDao.resetProgress(
                        bookId = book.id,
                        firstTrackId = firstTrackId,
                        updatedAt = existingProgress.updatedAt,
                    )
                }
            }
        }
    }

    override suspend fun deleteBook(bookId: String) = withContext(ioDispatcher) {
        bookDao.deleteBookById(bookId)
        coverCacheManager?.deleteCover(bookId)
        Unit
    }

    override suspend fun updatePlaybackSpeed(bookId: String, speed: Float) =
        withContext(ioDispatcher) {
            val safeSpeed = if (speed.isFinite()) {
                speed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
            } else {
                DEFAULT_PLAYBACK_SPEED
            }
            bookDao.updatePlaybackSpeed(bookId, safeSpeed)
        }

    override suspend fun updateLastPlayedAt(bookId: String, timestampMs: Long) =
        withContext(ioDispatcher) {
            bookDao.updateLastPlayedAt(bookId, timestampMs)
        }

    override suspend fun updateCoverPath(bookId: String, coverPath: String?) =
        withContext(ioDispatcher) {
            bookDao.updateCoverPath(bookId, coverPath)
        }

    override suspend fun saveProgress(progress: PlaybackProgress) = withContext(ioDispatcher) {
        progressDao.upsertProgress(
            progress.copy(positionMs = progress.positionMs.coerceAtLeast(0L)).toEntity(),
        )
    }

    override suspend fun setBookCompleted(
        bookId: String,
        completed: Boolean,
        updatedAt: Long,
    ) = withContext(ioDispatcher) {
        database.withTransaction {
            val updatedRows = progressDao.updateCompleted(bookId, completed, updatedAt)
            if (updatedRows == 0) {
                val firstTrack = bookDao.getTracks(bookId).firstOrNull()
                if (firstTrack != null) {
                    progressDao.upsertProgress(
                        ProgressEntity(
                            bookId = bookId,
                            currentTrackId = firstTrack.id,
                            positionMs = 0L,
                            updatedAt = updatedAt,
                            isCompleted = completed,
                        ),
                    )
                }
            }
        }
    }

    override suspend fun resetProgress(
        bookId: String,
        firstTrackId: String,
        updatedAt: Long,
    ) = withContext(ioDispatcher) {
        database.withTransaction {
            val updatedRows = progressDao.resetProgress(bookId, firstTrackId, updatedAt)
            if (updatedRows == 0) {
                progressDao.upsertProgress(
                    ProgressEntity(
                        bookId = bookId,
                        currentTrackId = firstTrackId,
                        positionMs = 0L,
                        updatedAt = updatedAt,
                        isCompleted = false,
                    ),
                )
            }
        }
    }

    override suspend fun addBookmark(bookmark: Bookmark) = withContext(ioDispatcher) {
        progressDao.upsertBookmark(
            bookmark.copy(positionMs = bookmark.positionMs.coerceAtLeast(0L)).toEntity(),
        )
    }

    override suspend fun deleteBookmark(bookmarkId: String) = withContext(ioDispatcher) {
        progressDao.deleteBookmarkById(bookmarkId)
    }
}
