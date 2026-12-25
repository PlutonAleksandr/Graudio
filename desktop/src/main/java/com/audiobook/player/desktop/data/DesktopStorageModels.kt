package com.audiobook.player.desktop.data

import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.Bookmark
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.DEFAULT_FORWARD_STEP_MS
import com.audiobook.player.domain.model.DEFAULT_PLAYBACK_SPEED
import com.audiobook.player.domain.model.DEFAULT_REWIND_STEP_MS
import com.audiobook.player.domain.model.DEFAULT_SMART_REWIND_AMOUNT_MS
import com.audiobook.player.domain.model.DEFAULT_SMART_REWIND_THRESHOLD_MS
import com.audiobook.player.domain.model.MAX_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MIN_PLAYBACK_SPEED
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.SourceType
import com.audiobook.player.domain.model.ThemeMode
import com.audiobook.player.domain.model.Track
import com.audiobook.player.domain.model.UserSettings

data class DesktopLibrarySnapshot(
    val schemaVersion: Int = 1,
    val books: List<StoredBook> = emptyList(),
    val tracks: List<StoredTrack> = emptyList(),
    val chapters: List<StoredChapter> = emptyList(),
    val progress: List<StoredProgress> = emptyList(),
    val bookmarks: List<StoredBookmark> = emptyList(),
    val settings: StoredSettings = StoredSettings(),
)

data class StoredBook(
    val id: String = "",
    val title: String = "",
    val author: String = "",
    val rootUri: String = "",
    val sourceType: String = SourceType.SINGLE_FILE.name,
    val coverPath: String? = null,
    val totalDurationMs: Long = 0L,
    val playbackSpeed: Float = DEFAULT_PLAYBACK_SPEED,
    val addedAt: Long = 0L,
    val lastPlayedAt: Long? = null,
) {
    fun toDomain(): Book = Book(
        id = id,
        title = title,
        author = author,
        rootUri = rootUri,
        sourceType = runCatching { SourceType.valueOf(sourceType) }.getOrDefault(SourceType.SINGLE_FILE),
        coverPath = coverPath,
        totalDurationMs = totalDurationMs.coerceAtLeast(0L),
        playbackSpeed = sanitizeSpeed(playbackSpeed),
        addedAt = addedAt,
        lastPlayedAt = lastPlayedAt,
    )
}

data class StoredTrack(
    val id: String = "",
    val bookId: String = "",
    val fileUri: String = "",
    val relativePath: String = "",
    val volumeName: String? = null,
    val title: String = "",
    val durationMs: Long = 0L,
    val sortOrder: Int = 0,
) {
    fun toDomain(): Track = Track(
        id = id,
        bookId = bookId,
        fileUri = fileUri,
        relativePath = relativePath,
        volumeName = volumeName,
        title = title,
        durationMs = durationMs.coerceAtLeast(0L),
        sortOrder = sortOrder,
    )
}

data class StoredChapter(
    val id: String = "",
    val bookId: String = "",
    val trackId: String = "",
    val volumeName: String? = null,
    val title: String = "",
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val orderIndex: Int = 0,
) {
    fun toDomain(): Chapter = Chapter(
        id = id,
        bookId = bookId,
        trackId = trackId,
        volumeName = volumeName,
        title = title,
        startMs = startMs.coerceAtLeast(0L),
        endMs = endMs.coerceAtLeast(startMs.coerceAtLeast(0L)),
        orderIndex = orderIndex,
    )
}

data class StoredProgress(
    val bookId: String = "",
    val currentTrackId: String = "",
    val positionMs: Long = 0L,
    val updatedAt: Long = 0L,
    val isCompleted: Boolean = false,
) {
    fun toDomain(): PlaybackProgress = PlaybackProgress(
        bookId = bookId,
        currentTrackId = currentTrackId,
        positionMs = positionMs.coerceAtLeast(0L),
        updatedAt = updatedAt,
        isCompleted = isCompleted,
    )
}

data class StoredBookmark(
    val id: String = "",
    val bookId: String = "",
    val trackId: String = "",
    val positionMs: Long = 0L,
    val chapterTitle: String = "",
    val note: String = "",
    val createdAt: Long = 0L,
) {
    fun toDomain(): Bookmark = Bookmark(
        id = id,
        bookId = bookId,
        trackId = trackId,
        positionMs = positionMs.coerceAtLeast(0L),
        chapterTitle = chapterTitle,
        note = note,
        createdAt = createdAt,
    )
}

data class StoredSettings(
    val defaultPlaybackSpeed: Float = DEFAULT_PLAYBACK_SPEED,
    val rewindStepMs: Long = DEFAULT_REWIND_STEP_MS,
    val forwardStepMs: Long = DEFAULT_FORWARD_STEP_MS,
    val smartRewindEnabled: Boolean = true,
    val smartRewindThresholdMs: Long = DEFAULT_SMART_REWIND_THRESHOLD_MS,
    val smartRewindAmountMs: Long = DEFAULT_SMART_REWIND_AMOUNT_MS,
    val themeMode: String = ThemeMode.SYSTEM.name,
) {
    fun toDomain(): UserSettings = UserSettings(
        defaultPlaybackSpeed = sanitizeSpeed(defaultPlaybackSpeed),
        rewindStepMs = rewindStepMs.coerceAtLeast(1_000L),
        forwardStepMs = forwardStepMs.coerceAtLeast(1_000L),
        smartRewindEnabled = smartRewindEnabled,
        smartRewindThresholdMs = smartRewindThresholdMs.coerceAtLeast(0L),
        smartRewindAmountMs = smartRewindAmountMs.coerceAtLeast(0L),
        themeMode = runCatching { ThemeMode.valueOf(themeMode) }.getOrDefault(ThemeMode.SYSTEM),
    )
}

fun Book.toStored(): StoredBook = StoredBook(
    id = id,
    title = title,
    author = author,
    rootUri = rootUri,
    sourceType = sourceType.name,
    coverPath = coverPath,
    totalDurationMs = totalDurationMs,
    playbackSpeed = sanitizeSpeed(playbackSpeed),
    addedAt = addedAt,
    lastPlayedAt = lastPlayedAt,
)

fun Track.toStored(): StoredTrack = StoredTrack(
    id = id,
    bookId = bookId,
    fileUri = fileUri,
    relativePath = relativePath,
    volumeName = volumeName,
    title = title,
    durationMs = durationMs,
    sortOrder = sortOrder,
)

fun Chapter.toStored(): StoredChapter = StoredChapter(
    id = id,
    bookId = bookId,
    trackId = trackId,
    volumeName = volumeName,
    title = title,
    startMs = startMs,
    endMs = endMs,
    orderIndex = orderIndex,
)

fun PlaybackProgress.toStored(): StoredProgress = StoredProgress(
    bookId = bookId,
    currentTrackId = currentTrackId,
    positionMs = positionMs,
    updatedAt = updatedAt,
    isCompleted = isCompleted,
)

fun Bookmark.toStored(): StoredBookmark = StoredBookmark(
    id = id,
    bookId = bookId,
    trackId = trackId,
    positionMs = positionMs,
    chapterTitle = chapterTitle,
    note = note,
    createdAt = createdAt,
)

fun UserSettings.toStored(): StoredSettings = StoredSettings(
    defaultPlaybackSpeed = sanitizeSpeed(defaultPlaybackSpeed),
    rewindStepMs = rewindStepMs,
    forwardStepMs = forwardStepMs,
    smartRewindEnabled = smartRewindEnabled,
    smartRewindThresholdMs = smartRewindThresholdMs,
    smartRewindAmountMs = smartRewindAmountMs,
    themeMode = themeMode.name,
)

internal fun sanitizeSpeed(speed: Float): Float =
    if (speed.isFinite()) speed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED) else DEFAULT_PLAYBACK_SPEED
