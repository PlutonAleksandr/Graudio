package com.audiobook.player.domain.logic

import com.audiobook.player.domain.model.BookStatus
import com.audiobook.player.domain.model.COMPLETION_THRESHOLD_FRACTION
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.DEFAULT_PLAYBACK_SPEED
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.Track
import com.audiobook.player.domain.model.TrackPosition
import kotlin.math.roundToLong

class TimelineCalculator {

    fun calculateTotalDurationMs(tracks: List<Track>): Long {
        var total = 0L
        for (track in tracks) {
            total = saturatedAdd(total, track.durationMs.coerceAtLeast(0L))
        }
        return total
    }

    fun calculateElapsedMs(
        tracks: List<Track>,
        currentTrackId: String,
        currentPositionMs: Long,
    ): Long {
        val ordered = tracks.sortedBy { it.sortOrder }
        var elapsed = 0L
        for (track in ordered) {
            val duration = track.durationMs.coerceAtLeast(0L)
            if (track.id == currentTrackId) {
                return saturatedAdd(elapsed, currentPositionMs.coerceIn(0L, duration))
            }
            elapsed = saturatedAdd(elapsed, duration)
        }
        return 0L
    }

    fun calculateProgressFraction(
        totalDurationMs: Long,
        elapsedTotalMs: Long,
    ): Double {
        if (totalDurationMs <= 0L) return 0.0
        val clampedElapsed = elapsedTotalMs.coerceIn(0L, totalDurationMs)
        return (clampedElapsed.toDouble() / totalDurationMs.toDouble()).coerceIn(0.0, 1.0)
    }

    fun calculateRemainingMs(
        totalDurationMs: Long,
        elapsedTotalMs: Long,
        playbackSpeed: Float = DEFAULT_PLAYBACK_SPEED,
    ): Long {
        val safeTotal = totalDurationMs.coerceAtLeast(0L)
        val rawRemaining = (safeTotal - elapsedTotalMs.coerceIn(0L, safeTotal)).coerceAtLeast(0L)
        if (rawRemaining == 0L) return 0L
        val safeSpeed = if (playbackSpeed.isFinite() && playbackSpeed > 0f) {
            playbackSpeed.toDouble()
        } else {
            DEFAULT_PLAYBACK_SPEED.toDouble()
        }
        return (rawRemaining.toDouble() / safeSpeed).roundToLong().coerceAtLeast(0L)
    }

    fun resolvePosition(
        tracks: List<Track>,
        elapsedTotalMs: Long,
    ): TrackPosition? {
        if (tracks.isEmpty()) return null
        val ordered = tracks.sortedBy { it.sortOrder }
        val totalDuration = calculateTotalDurationMs(ordered)
        if (totalDuration == 0L) {
            return TrackPosition(ordered.first().id, 0L)
        }

        var remaining = elapsedTotalMs.coerceIn(0L, totalDuration)
        for (track in ordered) {
            val duration = track.durationMs.coerceAtLeast(0L)
            if (remaining < duration) {
                return TrackPosition(track.id, remaining)
            }
            remaining -= duration
        }

        val lastPlayable = ordered.lastOrNull { it.durationMs > 0L } ?: ordered.last()
        return TrackPosition(lastPlayable.id, lastPlayable.durationMs.coerceAtLeast(0L))
    }

    fun seekRelative(
        tracks: List<Track>,
        currentTrackId: String,
        currentPositionMs: Long,
        deltaMs: Long,
    ): TrackPosition? {
        if (tracks.isEmpty()) return null
        val ordered = tracks.sortedBy { it.sortOrder }
        if (ordered.none { it.id == currentTrackId }) return null

        val totalDuration = calculateTotalDurationMs(ordered)
        val currentElapsed = calculateElapsedMs(ordered, currentTrackId, currentPositionMs)
        val targetElapsed = when {
            deltaMs >= 0L -> {
                val headroom = totalDuration - currentElapsed
                if (deltaMs >= headroom) totalDuration else currentElapsed + deltaMs
            }
            else -> {
                if (deltaMs <= -currentElapsed) 0L else currentElapsed + deltaMs
            }
        }
        return resolvePosition(ordered, targetElapsed)
    }

    fun findCurrentChapter(
        chapters: List<Chapter>,
        trackId: String,
        positionMs: Long,
    ): Chapter? {
        val trackChapters = chapters
            .filter { it.trackId == trackId }
            .sortedWith(compareBy<Chapter>({ it.startMs }, { it.orderIndex }))
        if (trackChapters.isEmpty()) return null

        val pos = positionMs.coerceAtLeast(0L)

        // Exact half-open interval match [startMs, endMs)
        val exactMatch = trackChapters.firstOrNull { pos >= it.startMs && pos < it.endMs }
        if (exactMatch != null) return exactMatch

        // Exact end of chapter when no later chapter starts at or before pos
        val lastAtOrBefore = trackChapters.lastOrNull { it.startMs <= pos }
        return lastAtOrBefore ?: trackChapters.first()
    }

    fun nextChapter(
        chapters: List<Chapter>,
        currentTrackId: String,
        currentPositionMs: Long,
    ): TrackPosition? {
        if (chapters.isEmpty()) return null
        val ordered = chapters.sortedBy { it.orderIndex }
        val current = findCurrentChapter(ordered, currentTrackId, currentPositionMs) ?: return null
        val currentIndex = ordered.indexOfFirst { it.id == current.id }
        if (currentIndex < 0 || currentIndex + 1 >= ordered.size) return null

        val next = ordered[currentIndex + 1]
        return TrackPosition(next.trackId, next.startMs.coerceAtLeast(0L))
    }

    fun previousChapter(
        chapters: List<Chapter>,
        currentTrackId: String,
        currentPositionMs: Long,
    ): TrackPosition? {
        if (chapters.isEmpty()) return null
        val ordered = chapters.sortedBy { it.orderIndex }
        val current = findCurrentChapter(ordered, currentTrackId, currentPositionMs) ?: return null
        val currentIndex = ordered.indexOfFirst { it.id == current.id }
        if (currentIndex < 0) return null

        return if (currentIndex > 0) {
            val prev = ordered[currentIndex - 1]
            TrackPosition(prev.trackId, prev.startMs.coerceAtLeast(0L))
        } else {
            val start = current.startMs.coerceAtLeast(0L)
            if (currentPositionMs > start) {
                TrackPosition(current.trackId, start)
            } else {
                null
            }
        }
    }

    fun isBookCompleted(
        totalDurationMs: Long,
        elapsedTotalMs: Long,
        thresholdFraction: Double = COMPLETION_THRESHOLD_FRACTION,
    ): Boolean {
        if (totalDurationMs <= 0L) return false
        return calculateProgressFraction(totalDurationMs, elapsedTotalMs) >= thresholdFraction
    }

    fun resolveStatus(
        progress: PlaybackProgress?,
        elapsedTotalMs: Long,
    ): BookStatus = when {
        progress?.isCompleted == true -> BookStatus.COMPLETED
        progress != null && elapsedTotalMs > 0L -> BookStatus.IN_PROGRESS
        else -> BookStatus.NEW
    }

    private fun saturatedAdd(a: Long, b: Long): Long {
        if (a > Long.MAX_VALUE - b) return Long.MAX_VALUE
        return a + b
    }
}
