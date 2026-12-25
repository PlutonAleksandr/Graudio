package com.audiobook.player.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.DEFAULT_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MAX_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MIN_PLAYBACK_SPEED
import com.audiobook.player.domain.model.PlayerState
import com.audiobook.player.domain.model.Track
import java.io.FileNotFoundException

internal const val EXTRA_BOOK_ID = "com.audiobook.player.extra.BOOK_ID"
internal const val EXTRA_TOTAL_DURATION_MS = "com.audiobook.player.extra.TOTAL_DURATION_MS"
internal const val ACTION_REWIND_15S = "com.audiobook.player.action.REWIND_15S"
internal const val ACTION_FORWARD_30S = "com.audiobook.player.action.FORWARD_30S"

internal fun clampPlaybackSpeed(speed: Float): Float = if (speed.isFinite()) {
    speed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
} else {
    DEFAULT_PLAYBACK_SPEED
}

internal fun buildMediaItems(
    book: Book,
    tracks: List<Track>,
    totalDurationMs: Long,
    artworkUri: Uri?,
): List<MediaItem> = tracks.map { track ->
    val extras = Bundle().apply {
        putString(EXTRA_BOOK_ID, book.id)
        putLong(EXTRA_TOTAL_DURATION_MS, totalDurationMs)
    }
    val metadata = MediaMetadata.Builder()
        .setTitle(track.title)
        .setAlbumTitle(book.title)
        .setArtist(book.author)
        .setArtworkUri(artworkUri)
        .setExtras(extras)
        .build()
    MediaItem.Builder()
        .setMediaId(track.id)
        .setUri(Uri.parse(track.fileUri))
        .setMediaMetadata(metadata)
        .build()
}

internal fun mapPlaybackExceptionMessage(error: PlaybackException): String {
    val causeChain = generateSequence<Throwable>(error) { it.cause }
    val hasSecurityError = causeChain.any { it is SecurityException }
    val hasFileNotFound = causeChain.any { it is FileNotFoundException }

    return when {
        hasSecurityError || error.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
            "Нет доступа к аудиофайлу. Перепривяжите файл или папку в библиотеке."
        hasFileNotFound || error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
            "Файл недоступен или был перемещён. Перепривяжите файл или папку."
        error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED ->
            "Не удалось прочитать аудиофайл. Проверьте, что файл доступен и не повреждён."
        error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
            error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
            "Формат аудиофайла не поддерживается или файл повреждён."
        else -> "Ошибка воспроизведения: ${error.errorCodeName}"
    }
}

internal fun buildPlayerState(
    timelineCalculator: TimelineCalculator,
    book: Book?,
    tracks: List<Track>,
    chapters: List<Chapter>,
    currentTrackId: String?,
    currentPositionMs: Long,
    isPlaying: Boolean,
    isBuffering: Boolean,
    playbackSpeed: Float,
    isCompletedOverride: Boolean?,
    sleepTimerState: SleepTimerState,
    errorMessage: String?,
): PlayerState {
    if (book == null) {
        return PlayerState(
            sleepTimerRemainingMs = sleepTimerState.remainingMs,
            sleepTimerEndOfChapter = sleepTimerState.isEndOfChapter,
            errorMessage = errorMessage,
        )
    }

    val safeTrackId = currentTrackId ?: tracks.firstOrNull()?.id
    val currentTrackDurationMs = tracks
        .firstOrNull { it.id == safeTrackId }
        ?.durationMs
        ?.coerceAtLeast(0L)
    val clampedPos = if (currentTrackDurationMs != null && currentTrackDurationMs > 0L) {
        currentPositionMs.coerceIn(0L, currentTrackDurationMs)
    } else {
        currentPositionMs.coerceAtLeast(0L)
    }

    val totalDurationMs = if (book.totalDurationMs > 0L) {
        book.totalDurationMs
    } else {
        timelineCalculator.calculateTotalDurationMs(tracks)
    }
    val elapsedTotalMs = if (safeTrackId != null) {
        timelineCalculator.calculateElapsedMs(tracks, safeTrackId, clampedPos)
    } else {
        0L
    }
    val currentChapter = if (safeTrackId != null) {
        timelineCalculator.findCurrentChapter(chapters, safeTrackId, clampedPos)
    } else {
        null
    }
    val safeSpeed = clampPlaybackSpeed(playbackSpeed)
    val remainingMs = timelineCalculator.calculateRemainingMs(totalDurationMs, elapsedTotalMs, safeSpeed)
    val progressFraction = timelineCalculator.calculateProgressFraction(totalDurationMs, elapsedTotalMs)
    val isCompleted = isCompletedOverride
        ?: timelineCalculator.isBookCompleted(totalDurationMs, elapsedTotalMs)

    return PlayerState(
        book = book,
        tracks = tracks,
        chapters = chapters,
        currentTrackId = safeTrackId,
        currentPositionMs = clampedPos,
        currentChapter = currentChapter,
        isPlaying = isPlaying,
        isBuffering = isBuffering,
        playbackSpeed = safeSpeed,
        elapsedTotalMs = elapsedTotalMs,
        totalDurationMs = totalDurationMs,
        remainingMs = remainingMs,
        progressFraction = progressFraction,
        isCompleted = isCompleted,
        sleepTimerRemainingMs = sleepTimerState.remainingMs,
        sleepTimerEndOfChapter = sleepTimerState.isEndOfChapter,
        errorMessage = errorMessage,
    )
}
