package com.audiobook.player.player

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.audiobook.player.domain.logic.SmartRewindPolicy
import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.Track
import com.audiobook.player.domain.model.UserSettings
import com.audiobook.player.domain.repository.BookRepository
import com.audiobook.player.domain.repository.SettingsRepository
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal sealed interface BookLoadResult {
    data object NotFound : BookLoadResult
    data object EmptyTracks : BookLoadResult
    data class Loaded(val data: LoadedBookData) : BookLoadResult
}

internal data class LoadedBookData(
    val book: Book,
    val tracks: List<Track>,
    val chapters: List<Chapter>,
    val progress: PlaybackProgress?,
    val settings: UserSettings,
    val artworkUri: Uri?,
)

internal data class PreparedPlayback(
    val mediaItems: List<MediaItem>,
    val startIndex: Int,
    val startPositionMs: Long,
    val playbackSpeed: Float,
    val isCompleted: Boolean,
    val lastPausedAtMs: Long?,
)

internal class PlaybackSessionPreparer(
    private val bookRepository: BookRepository,
    private val settingsRepository: SettingsRepository,
    private val timelineCalculator: TimelineCalculator,
    private val smartRewindPolicy: SmartRewindPolicy,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: () -> Long,
) {
    suspend fun load(bookId: String): BookLoadResult = withContext(ioDispatcher) {
        val book = bookRepository.getBook(bookId) ?: return@withContext BookLoadResult.NotFound
        val tracks = bookRepository.getTracks(bookId).sortedBy { it.sortOrder }
        if (tracks.isEmpty()) return@withContext BookLoadResult.EmptyTracks

        val chapters = bookRepository.getChapters(bookId).sortedBy { it.orderIndex }
        val progress = bookRepository.getProgress(bookId)
        val settings = settingsRepository.getSettings()
        val artworkUri = book.coverPath
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?.takeIf { it.exists() }
            ?.let(Uri::fromFile)

        BookLoadResult.Loaded(
            LoadedBookData(book, tracks, chapters, progress, settings, artworkUri),
        )
    }

    fun prepare(data: LoadedBookData, autoPlay: Boolean): PreparedPlayback {
        val totalDurationMs = if (data.book.totalDurationMs > 0L) {
            data.book.totalDurationMs
        } else {
            timelineCalculator.calculateTotalDurationMs(data.tracks)
        }
        val saved = data.progress
        val targetTrack = saved
            ?.let { p -> data.tracks.firstOrNull { it.id == p.currentTrackId } }
            ?: data.tracks.first()
        val startIndex = data.tracks.indexOfFirst { it.id == targetTrack.id }.coerceAtLeast(0)
        val rawPos = if (saved?.currentTrackId == targetTrack.id) {
            saved.positionMs.coerceAtLeast(0L)
        } else {
            0L
        }
        val clampedPos = clampToTrack(rawPos, targetTrack)
        val isCompleted = saved?.isCompleted == true

        val (startPos, nextPausedAtMs) = if (autoPlay && !isCompleted && saved != null) {
            val rewound = applySmartRewind(
                chapters = data.chapters,
                trackId = targetTrack.id,
                positionMs = clampedPos,
                pauseDurationMs = (clock() - saved.updatedAt).coerceAtLeast(0L),
                settings = data.settings,
            )
            rewound to null
        } else {
            clampedPos to if (!isCompleted) saved?.updatedAt else null
        }

        return PreparedPlayback(
            mediaItems = buildMediaItems(data.book, data.tracks, totalDurationMs, data.artworkUri),
            startIndex = startIndex,
            startPositionMs = startPos,
            playbackSpeed = clampPlaybackSpeed(data.book.playbackSpeed),
            isCompleted = isCompleted,
            lastPausedAtMs = nextPausedAtMs,
        )
    }

    suspend fun persistCurrentProgress(
        progressSaver: ProgressAutoSaver,
        book: Book?,
        tracks: List<Track>,
        controller: MediaController,
    ) {
        val previousBook = book ?: return
        val trackId = controller.currentMediaItem?.mediaId ?: return
        progressSaver.persistSnapshot(
            ProgressSnapshot(
                bookId = previousBook.id,
                trackId = trackId,
                positionMs = controller.currentPosition.coerceAtLeast(0L),
                tracks = tracks,
                totalDurationMs = previousBook.totalDurationMs,
                isPlaybackEnded = controller.playbackState == Player.STATE_ENDED,
            ),
        )
    }

    fun applyPendingSmartRewind(
        controller: MediaController,
        chapters: List<Chapter>,
        pausedAtMs: Long?,
        isCompleted: Boolean,
        settings: UserSettings,
    ) {
        val pausedAt = pausedAtMs ?: return
        if (isCompleted) return
        val trackId = controller.currentMediaItem?.mediaId ?: return
        val currentPos = controller.currentPosition.coerceAtLeast(0L)
        val rewoundPos = applySmartRewind(
            chapters = chapters,
            trackId = trackId,
            positionMs = currentPos,
            pauseDurationMs = (clock() - pausedAt).coerceAtLeast(0L),
            settings = settings,
        )
        if (rewoundPos != currentPos) {
            controller.seekTo(rewoundPos)
        }
    }

    fun applySmartRewind(
        chapters: List<Chapter>,
        trackId: String,
        positionMs: Long,
        pauseDurationMs: Long,
        settings: UserSettings,
    ): Long {
        val chapterStartMs = timelineCalculator
            .findCurrentChapter(chapters, trackId, positionMs)
            ?.startMs
            ?: 0L
        return smartRewindPolicy.calculateResumePosition(
            currentPositionMs = positionMs,
            chapterStartMs = chapterStartMs,
            pauseDurationMs = pauseDurationMs,
            settings = settings,
        )
    }

    fun clampToTrack(positionMs: Long, track: Track): Long {
        val safePos = positionMs.coerceAtLeast(0L)
        return if (track.durationMs > 0L) safePos.coerceAtMost(track.durationMs) else safePos
    }
}
