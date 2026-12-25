package com.audiobook.player.desktop.data

import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.BookWithProgress
import com.audiobook.player.domain.model.Bookmark
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.Track
import com.audiobook.player.domain.repository.BookRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DesktopBookRepository(
    private val store: DesktopJsonStore,
    private val timelineCalculator: TimelineCalculator = TimelineCalculator(),
) : BookRepository {

    override fun observeBooks(): Flow<List<BookWithProgress>> =
        store.snapshot.map { snap -> buildBooksWithProgress(snap) }

    override fun observeBook(bookId: String): Flow<Book?> =
        store.snapshot.map { snap -> snap.books.firstOrNull { it.id == bookId }?.toDomain() }

    override fun observeTracks(bookId: String): Flow<List<Track>> =
        store.snapshot.map { snap ->
            snap.tracks.filter { it.bookId == bookId }
                .sortedBy { it.sortOrder }
                .map { it.toDomain() }
        }

    override fun observeChapters(bookId: String): Flow<List<Chapter>> =
        store.snapshot.map { snap ->
            snap.chapters.filter { it.bookId == bookId }
                .sortedBy { it.orderIndex }
                .map { it.toDomain() }
        }

    override fun observeProgress(bookId: String): Flow<PlaybackProgress?> =
        store.snapshot.map { snap -> snap.progress.firstOrNull { it.bookId == bookId }?.toDomain() }

    override fun observeBookmarks(bookId: String): Flow<List<Bookmark>> =
        store.snapshot.map { snap ->
            snap.bookmarks.filter { it.bookId == bookId }
                .sortedByDescending { it.createdAt }
                .map { it.toDomain() }
        }

    override suspend fun getBook(bookId: String): Book? =
        store.read().books.firstOrNull { it.id == bookId }?.toDomain()

    override suspend fun getBookByRootUri(rootUri: String): Book? =
        store.read().books.firstOrNull { it.rootUri == rootUri }?.toDomain()

    override suspend fun getTracks(bookId: String): List<Track> =
        store.read().tracks.filter { it.bookId == bookId }
            .sortedBy { it.sortOrder }
            .map { it.toDomain() }

    override suspend fun getChapters(bookId: String): List<Chapter> =
        store.read().chapters.filter { it.bookId == bookId }
            .sortedBy { it.orderIndex }
            .map { it.toDomain() }

    override suspend fun getProgress(bookId: String): PlaybackProgress? =
        store.read().progress.firstOrNull { it.bookId == bookId }?.toDomain()

    override suspend fun saveBook(
        book: Book,
        tracks: List<Track>,
        chapters: List<Chapter>,
        initialProgress: PlaybackProgress,
    ) {
        store.update { snap ->
            snap.copy(
                books = snap.books.filterNot { it.id == book.id } + book.toStored(),
                tracks = snap.tracks.filterNot { it.bookId == book.id } + tracks.map { it.toStored() },
                chapters = snap.chapters.filterNot { it.bookId == book.id } + chapters.map { it.toStored() },
                progress = snap.progress.filterNot { it.bookId == book.id } + initialProgress.toStored(),
            )
        }
    }

    override suspend fun replaceBookContents(
        book: Book,
        tracks: List<Track>,
        chapters: List<Chapter>,
    ) {
        store.update { snap ->
            val existing = snap.books.firstOrNull { it.id == book.id }
            val mergedBook = if (existing != null) {
                book.copy(
                    addedAt = existing.addedAt,
                    lastPlayedAt = existing.lastPlayedAt,
                    playbackSpeed = sanitizeSpeed(existing.playbackSpeed),
                )
            } else {
                book
            }
            val trackIds = tracks.mapTo(HashSet()) { it.id }
            val existingProgress = snap.progress.firstOrNull { it.bookId == book.id }
            val updatedProgress = if (existingProgress != null && existingProgress.currentTrackId !in trackIds && tracks.isNotEmpty()) {
                val firstTrack = tracks.minByOrNull { it.sortOrder } ?: tracks.first()
                existingProgress.copy(currentTrackId = firstTrack.id, positionMs = 0L)
            } else {
                existingProgress
            }
            val remainingProgress = snap.progress.filterNot { it.bookId == book.id }
            snap.copy(
                books = snap.books.filterNot { it.id == book.id } + mergedBook.toStored(),
                tracks = snap.tracks.filterNot { it.bookId == book.id } + tracks.map { it.toStored() },
                chapters = snap.chapters.filterNot { it.bookId == book.id } + chapters.map { it.toStored() },
                progress = if (updatedProgress != null) remainingProgress + updatedProgress else remainingProgress,
            )
        }
    }

    override suspend fun deleteBook(bookId: String) {
        store.update { snap ->
            snap.copy(
                books = snap.books.filterNot { it.id == bookId },
                tracks = snap.tracks.filterNot { it.bookId == bookId },
                chapters = snap.chapters.filterNot { it.bookId == bookId },
                progress = snap.progress.filterNot { it.bookId == bookId },
                bookmarks = snap.bookmarks.filterNot { it.bookId == bookId },
            )
        }
    }

    override suspend fun updatePlaybackSpeed(bookId: String, speed: Float) {
        val safeSpeed = sanitizeSpeed(speed)
        store.update { snap ->
            snap.copy(books = snap.books.map { if (it.id == bookId) it.copy(playbackSpeed = safeSpeed) else it })
        }
    }

    override suspend fun updateLastPlayedAt(bookId: String, timestampMs: Long) {
        store.update { snap ->
            snap.copy(books = snap.books.map { if (it.id == bookId) it.copy(lastPlayedAt = timestampMs) else it })
        }
    }

    override suspend fun updateCoverPath(bookId: String, coverPath: String?) {
        store.update { snap ->
            snap.copy(books = snap.books.map { if (it.id == bookId) it.copy(coverPath = coverPath) else it })
        }
    }

    override suspend fun saveProgress(progress: PlaybackProgress) {
        store.update { snap ->
            snap.copy(progress = snap.progress.filterNot { it.bookId == progress.bookId } + progress.toStored())
        }
    }

    override suspend fun setBookCompleted(bookId: String, completed: Boolean, updatedAt: Long) {
        store.update { snap ->
            val current = snap.progress.firstOrNull { it.bookId == bookId }
            val fallbackTrackId = snap.tracks.filter { it.bookId == bookId }
                .minByOrNull { it.sortOrder }?.id.orEmpty()
            val next = (current ?: StoredProgress(bookId = bookId, currentTrackId = fallbackTrackId))
                .copy(isCompleted = completed, updatedAt = updatedAt)
            snap.copy(progress = snap.progress.filterNot { it.bookId == bookId } + next)
        }
    }

    override suspend fun resetProgress(bookId: String, firstTrackId: String, updatedAt: Long) {
        saveProgress(
            PlaybackProgress(
                bookId = bookId,
                currentTrackId = firstTrackId,
                positionMs = 0L,
                updatedAt = updatedAt,
                isCompleted = false,
            ),
        )
    }

    override suspend fun addBookmark(bookmark: Bookmark) {
        store.update { snap ->
            snap.copy(bookmarks = snap.bookmarks.filterNot { it.id == bookmark.id } + bookmark.toStored())
        }
    }

    override suspend fun deleteBookmark(bookmarkId: String) {
        store.update { snap ->
            snap.copy(bookmarks = snap.bookmarks.filterNot { it.id == bookmarkId })
        }
    }

    suspend fun updateTrackDuration(bookId: String, trackId: String, durationMs: Long) {
        val safeDuration = durationMs.coerceAtLeast(0L)
        if (safeDuration <= 0L) return
        store.update { snap ->
            val trackChanged = snap.tracks.any {
                it.id == trackId && it.bookId == bookId && it.durationMs != safeDuration
            }
            if (!trackChanged) return@update snap

            val updatedTracks = snap.tracks.map {
                if (it.id == trackId && it.bookId == bookId) it.copy(durationMs = safeDuration) else it
            }
            val totalDuration = timelineCalculator.calculateTotalDurationMs(
                updatedTracks.filter { it.bookId == bookId }.map { it.toDomain() },
            )
            val trackChapters = snap.chapters.filter { it.bookId == bookId && it.trackId == trackId }
                .sortedBy { it.orderIndex }
            val updatedChapters = if (trackChapters.isNotEmpty()) {
                val lastChapterId = trackChapters.last().id
                snap.chapters.map { ch ->
                    when {
                        ch.id == lastChapterId && ch.endMs < safeDuration -> ch.copy(endMs = safeDuration)
                        ch.bookId == bookId && ch.trackId == trackId && ch.endMs > safeDuration && ch.startMs < safeDuration ->
                            ch.copy(endMs = safeDuration)
                        else -> ch
                    }
                }
            } else {
                snap.chapters
            }
            snap.copy(
                books = snap.books.map { if (it.id == bookId) it.copy(totalDurationMs = totalDuration) else it },
                tracks = updatedTracks,
                chapters = updatedChapters,
            )
        }
    }

    private fun buildBooksWithProgress(snap: DesktopLibrarySnapshot): List<BookWithProgress> {
        val tracksByBook = snap.tracks.groupBy { it.bookId }
        val progressByBook = snap.progress.associateBy { it.bookId }
        return snap.books.map { storedBook ->
            val book = storedBook.toDomain()
            val tracks = tracksByBook[book.id].orEmpty().map { it.toDomain() }
            val progress = progressByBook[book.id]?.toDomain()
            val totalDuration = timelineCalculator.calculateTotalDurationMs(tracks).takeIf { it > 0L }
                ?: book.totalDurationMs
            val elapsed = if (progress != null) {
                timelineCalculator.calculateElapsedMs(tracks, progress.currentTrackId, progress.positionMs)
            } else {
                0L
            }
            val fraction = timelineCalculator.calculateProgressFraction(totalDuration, elapsed)
            val remaining = if (progress?.isCompleted == true) {
                0L
            } else {
                timelineCalculator.calculateRemainingMs(totalDuration, elapsed, book.playbackSpeed)
            }
            val status = timelineCalculator.resolveStatus(progress, elapsed)
            BookWithProgress(
                book = book.copy(totalDurationMs = totalDuration),
                progress = progress,
                elapsedTotalMs = elapsed,
                progressFraction = fraction,
                remainingMs = remaining,
                status = status,
            )
        }.sortedWith(
            compareByDescending<BookWithProgress> { it.book.lastPlayedAt ?: 0L }
                .thenByDescending { it.book.addedAt },
        )
    }
}
