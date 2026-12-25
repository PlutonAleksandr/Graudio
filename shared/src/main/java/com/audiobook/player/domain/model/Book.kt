package com.audiobook.player.domain.model

enum class SourceType {
    SINGLE_FILE,
    DIRECTORY,
}

data class Book(
    val id: String,
    val title: String,
    val author: String,
    val rootUri: String,
    val sourceType: SourceType,
    val coverPath: String? = null,
    val totalDurationMs: Long,
    val playbackSpeed: Float = DEFAULT_PLAYBACK_SPEED,
    val addedAt: Long,
    val lastPlayedAt: Long? = null,
)

data class Track(
    val id: String,
    val bookId: String,
    val fileUri: String,
    val relativePath: String,
    val volumeName: String? = null,
    val title: String,
    val durationMs: Long,
    val sortOrder: Int,
)

data class Chapter(
    val id: String,
    val bookId: String,
    val trackId: String,
    val volumeName: String? = null,
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val orderIndex: Int,
) {
    val durationMs: Long
        get() = (endMs - startMs).coerceAtLeast(0L)
}

data class PlaybackProgress(
    val bookId: String,
    val currentTrackId: String,
    val positionMs: Long,
    val updatedAt: Long,
    val isCompleted: Boolean = false,
)

data class Bookmark(
    val id: String,
    val bookId: String,
    val trackId: String,
    val positionMs: Long,
    val chapterTitle: String,
    val note: String = "",
    val createdAt: Long,
)

data class TrackPosition(
    val trackId: String,
    val positionMs: Long,
)

data class BookWithProgress(
    val book: Book,
    val progress: PlaybackProgress? = null,
    val elapsedTotalMs: Long = 0L,
    val progressFraction: Double = 0.0,
    val remainingMs: Long = book.totalDurationMs,
    val status: BookStatus = BookStatus.NEW,
)
