package com.audiobook.player.player

import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.Track
import com.audiobook.player.domain.repository.BookRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ProgressSnapshot(
    val bookId: String,
    val trackId: String,
    val positionMs: Long,
    val tracks: List<Track> = emptyList(),
    val totalDurationMs: Long = 0L,
    val isPlaybackEnded: Boolean = false,
)

class ProgressAutoSaver(
    private val scope: CoroutineScope,
    private val bookRepository: BookRepository,
    private val timelineCalculator: TimelineCalculator = TimelineCalculator(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val intervalMs: Long = DEFAULT_SAVE_INTERVAL_MS,
    private val snapshotProvider: () -> ProgressSnapshot? = { null },
) {

    private val saveMutex = Mutex()
    private var periodicJob: Job? = null
    private var cachedTracks: TracksCache? = null

    val isRunning: Boolean
        get() = periodicJob?.isActive == true

    fun start() {
        if (periodicJob?.isActive == true) return
        val safeIntervalMs = intervalMs.coerceAtLeast(MIN_INTERVAL_MS)
        periodicJob = scope.launch {
            while (isActive) {
                delay(safeIntervalMs)
                saveNow()
            }
        }
    }

    fun stop() {
        periodicJob?.cancel()
        periodicJob = null
    }

    suspend fun saveNow(
        snapshotOverride: ProgressSnapshot? = null,
        forceCompleted: Boolean = false,
    ): Boolean {
        val snapshot = snapshotOverride ?: snapshotProvider() ?: return false
        return persistSnapshot(snapshot = snapshot, forceCompleted = forceCompleted)
    }

    suspend fun persistSnapshot(
        snapshot: ProgressSnapshot,
        forceCompleted: Boolean = false,
    ): Boolean = withContext(ioDispatcher) {
        saveMutex.withLock {
            val orderedTracks = resolveTracks(snapshot)
            val totalDurationMs = if (snapshot.totalDurationMs > 0L) {
                snapshot.totalDurationMs
            } else {
                timelineCalculator.calculateTotalDurationMs(orderedTracks)
            }

            val trackDurationMs = orderedTracks
                .firstOrNull { it.id == snapshot.trackId }
                ?.durationMs
                ?.coerceAtLeast(0L)

            val clampedPositionMs = if (trackDurationMs != null && trackDurationMs > 0L) {
                snapshot.positionMs.coerceIn(0L, trackDurationMs)
            } else {
                snapshot.positionMs.coerceAtLeast(0L)
            }

            val isCompleted = forceCompleted || resolveIsCompleted(
                snapshot = snapshot,
                orderedTracks = orderedTracks,
                totalDurationMs = totalDurationMs,
                clampedPositionMs = clampedPositionMs,
            )

            val progress = PlaybackProgress(
                bookId = snapshot.bookId,
                currentTrackId = snapshot.trackId,
                positionMs = clampedPositionMs,
                updatedAt = clock(),
                isCompleted = isCompleted,
            )
            bookRepository.saveProgress(progress)
            true
        }
    }

    fun clearTrackCache() {
        cachedTracks = null
    }

    private suspend fun resolveTracks(snapshot: ProgressSnapshot): List<Track> {
        if (snapshot.tracks.isNotEmpty()) {
            val ordered = snapshot.tracks.sortedBy { it.sortOrder }
            cachedTracks = TracksCache(
                bookId = snapshot.bookId,
                expectedTotalDurationMs = snapshot.totalDurationMs,
                tracks = ordered,
            )
            return ordered
        }

        val existing = cachedTracks
        if (
            existing != null &&
            existing.bookId == snapshot.bookId &&
            (snapshot.totalDurationMs <= 0L || existing.expectedTotalDurationMs == snapshot.totalDurationMs)
        ) {
            return existing.tracks
        }

        val loaded = bookRepository.getTracks(snapshot.bookId).sortedBy { it.sortOrder }
        if (loaded.isNotEmpty()) {
            cachedTracks = TracksCache(
                bookId = snapshot.bookId,
                expectedTotalDurationMs = snapshot.totalDurationMs,
                tracks = loaded,
            )
        }
        return loaded
    }

    private fun resolveIsCompleted(
        snapshot: ProgressSnapshot,
        orderedTracks: List<Track>,
        totalDurationMs: Long,
        clampedPositionMs: Long,
    ): Boolean {
        if (orderedTracks.isEmpty()) return snapshot.isPlaybackEnded
        if (totalDurationMs <= 0L) return snapshot.isPlaybackEnded

        val lastPlayableTrack = orderedTracks.lastOrNull { it.durationMs > 0L } ?: orderedTracks.last()
        val atEndOfLastTrack = snapshot.trackId == lastPlayableTrack.id && (
            snapshot.isPlaybackEnded ||
                (lastPlayableTrack.durationMs > 0L && clampedPositionMs >= lastPlayableTrack.durationMs)
            )
        if (atEndOfLastTrack) return true

        val elapsedTotalMs = timelineCalculator.calculateElapsedMs(
            tracks = orderedTracks,
            currentTrackId = snapshot.trackId,
            currentPositionMs = clampedPositionMs,
        )
        return timelineCalculator.isBookCompleted(
            totalDurationMs = totalDurationMs,
            elapsedTotalMs = elapsedTotalMs,
        )
    }

    private data class TracksCache(
        val bookId: String,
        val expectedTotalDurationMs: Long,
        val tracks: List<Track>,
    )

    companion object {
        const val DEFAULT_SAVE_INTERVAL_MS = 5_000L
        private const val MIN_INTERVAL_MS = 250L
    }
}
