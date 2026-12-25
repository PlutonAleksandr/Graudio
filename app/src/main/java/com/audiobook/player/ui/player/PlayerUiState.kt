package com.audiobook.player.ui.player

import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.DEFAULT_FORWARD_STEP_MS
import com.audiobook.player.domain.model.DEFAULT_PLAYBACK_SPEED
import com.audiobook.player.domain.model.DEFAULT_REWIND_STEP_MS
import com.audiobook.player.player.SleepTimerMode

enum class ActivePlayerSheet {
    NONE,
    CHAPTERS,
    BOOKMARKS,
    SPEED,
    SLEEP_TIMER,
}

data class ChapterVolumeSection(
    val volumeName: String?,
    val chapters: List<Chapter>,
)

data class BookmarkItemUi(
    val id: String,
    val trackId: String,
    val positionMs: Long,
    val chapterTitle: String,
    val note: String,
    val timeLabel: String,
    val totalPositionLabel: String,
)

data class PlayerUiState(
    val bookId: String? = null,
    val bookTitle: String = "",
    val bookAuthor: String = "",
    val coverPath: String? = null,
    val currentVolumeName: String? = null,
    val currentChapterTitle: String = "",
    val currentChapterId: String? = null,
    val chapterPositionMs: Long = 0L,
    val chapterDurationMs: Long = 0L,
    val elapsedTotalMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val remainingMs: Long = 0L,
    val progressFraction: Double = 0.0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isCompleted: Boolean = false,
    val playbackSpeed: Float = DEFAULT_PLAYBACK_SPEED,
    val rewindStepMs: Long = DEFAULT_REWIND_STEP_MS,
    val forwardStepMs: Long = DEFAULT_FORWARD_STEP_MS,
    val hasPreviousChapter: Boolean = false,
    val hasNextChapter: Boolean = false,
    val chapterSections: List<ChapterVolumeSection> = emptyList(),
    val bookmarks: List<BookmarkItemUi> = emptyList(),
    val sleepTimerMode: SleepTimerMode = SleepTimerMode.Off,
    val sleepTimerRemainingMs: Long? = null,
    val sleepTimerIsFadingOut: Boolean = false,
    val activeSheet: ActivePlayerSheet = ActivePlayerSheet.NONE,
    val errorMessage: String? = null,
    val hasActiveBook: Boolean = false,
    val isLoading: Boolean = false,
)

sealed interface PlayerEvent {
    data class ShowMessage(val message: String) : PlayerEvent
}
