package com.audiobook.player.domain.model

data class PlayerState(
    val book: Book? = null,
    val tracks: List<Track> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
    val currentTrackId: String? = null,
    val currentPositionMs: Long = 0L,
    val currentChapter: Chapter? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val playbackSpeed: Float = DEFAULT_PLAYBACK_SPEED,
    val elapsedTotalMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val remainingMs: Long = 0L,
    val progressFraction: Double = 0.0,
    val isCompleted: Boolean = false,
    val sleepTimerRemainingMs: Long? = null,
    val sleepTimerEndOfChapter: Boolean = false,
    val errorMessage: String? = null,
) {
    val hasActiveBook: Boolean
        get() = book != null

    val chapterDurationMs: Long
        get() = currentChapter?.durationMs ?: 0L

    val chapterPositionMs: Long
        get() = currentChapter?.let {
            (currentPositionMs - it.startMs).coerceIn(0L, it.durationMs)
        } ?: 0L

    val chapterProgressFraction: Double
        get() = if (chapterDurationMs > 0L) {
            (chapterPositionMs.toDouble() / chapterDurationMs.toDouble()).coerceIn(0.0, 1.0)
        } else {
            0.0
        }
}
