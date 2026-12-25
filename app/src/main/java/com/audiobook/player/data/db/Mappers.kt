package com.audiobook.player.data.db

import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.BookWithProgress
import com.audiobook.player.domain.model.Bookmark
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.SourceType
import com.audiobook.player.domain.model.Track

fun BookEntity.toDomain(): Book = Book(
    id = id,
    title = title,
    author = author,
    rootUri = rootUri,
    sourceType = parseSourceType(sourceType),
    coverPath = coverPath,
    totalDurationMs = totalDurationMs,
    playbackSpeed = playbackSpeed,
    addedAt = addedAt,
    lastPlayedAt = lastPlayedAt,
)

fun Book.toEntity(): BookEntity = BookEntity(
    id = id,
    title = title,
    author = author,
    rootUri = rootUri,
    sourceType = sourceType.name,
    coverPath = coverPath,
    totalDurationMs = totalDurationMs,
    playbackSpeed = playbackSpeed,
    addedAt = addedAt,
    lastPlayedAt = lastPlayedAt,
)

fun TrackEntity.toDomain(): Track = Track(
    id = id,
    bookId = bookId,
    fileUri = fileUri,
    relativePath = relativePath,
    volumeName = volumeName,
    title = title,
    durationMs = durationMs,
    sortOrder = sortOrder,
)

fun Track.toEntity(): TrackEntity = TrackEntity(
    id = id,
    bookId = bookId,
    fileUri = fileUri,
    relativePath = relativePath,
    volumeName = volumeName,
    title = title,
    durationMs = durationMs,
    sortOrder = sortOrder,
)

fun ChapterEntity.toDomain(): Chapter = Chapter(
    id = id,
    bookId = bookId,
    trackId = trackId,
    volumeName = volumeName,
    title = title,
    startMs = startMs,
    endMs = endMs,
    orderIndex = orderIndex,
)

fun Chapter.toEntity(): ChapterEntity = ChapterEntity(
    id = id,
    bookId = bookId,
    trackId = trackId,
    volumeName = volumeName,
    title = title,
    startMs = startMs,
    endMs = endMs,
    orderIndex = orderIndex,
)

fun ProgressEntity.toDomain(): PlaybackProgress = PlaybackProgress(
    bookId = bookId,
    currentTrackId = currentTrackId,
    positionMs = positionMs,
    updatedAt = updatedAt,
    isCompleted = isCompleted,
)

fun PlaybackProgress.toEntity(): ProgressEntity = ProgressEntity(
    bookId = bookId,
    currentTrackId = currentTrackId,
    positionMs = positionMs,
    updatedAt = updatedAt,
    isCompleted = isCompleted,
)

fun BookmarkEntity.toDomain(): Bookmark = Bookmark(
    id = id,
    bookId = bookId,
    trackId = trackId,
    positionMs = positionMs,
    chapterTitle = chapterTitle,
    note = note,
    createdAt = createdAt,
)

fun Bookmark.toEntity(): BookmarkEntity = BookmarkEntity(
    id = id,
    bookId = bookId,
    trackId = trackId,
    positionMs = positionMs,
    chapterTitle = chapterTitle,
    note = note,
    createdAt = createdAt,
)

fun BookWithRelations.toDomain(
    timelineCalculator: TimelineCalculator = TimelineCalculator(),
): BookWithProgress {
    val domainBook = book.toDomain()
    val domainTracks = tracks.map(TrackEntity::toDomain).sortedBy { it.sortOrder }
    val domainProgress = progress?.toDomain()
    val effectiveDurationMs = if (domainBook.totalDurationMs > 0L) {
        domainBook.totalDurationMs
    } else {
        timelineCalculator.calculateTotalDurationMs(domainTracks)
    }
    val elapsedTotalMs = if (domainProgress != null && domainTracks.isNotEmpty()) {
        timelineCalculator.calculateElapsedMs(
            tracks = domainTracks,
            currentTrackId = domainProgress.currentTrackId,
            currentPositionMs = domainProgress.positionMs,
        )
    } else {
        0L
    }
    return BookWithProgress(
        book = domainBook,
        progress = domainProgress,
        elapsedTotalMs = elapsedTotalMs,
        progressFraction = timelineCalculator.calculateProgressFraction(
            totalDurationMs = effectiveDurationMs,
            elapsedTotalMs = elapsedTotalMs,
        ),
        remainingMs = timelineCalculator.calculateRemainingMs(
            totalDurationMs = effectiveDurationMs,
            elapsedTotalMs = elapsedTotalMs,
            playbackSpeed = domainBook.playbackSpeed,
        ),
        status = timelineCalculator.resolveStatus(
            progress = domainProgress,
            elapsedTotalMs = elapsedTotalMs,
        ),
    )
}

private fun parseSourceType(raw: String): SourceType =
    SourceType.entries.firstOrNull { it.name == raw } ?: SourceType.DIRECTORY
