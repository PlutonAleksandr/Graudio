package com.audiobook.player.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.model.Bookmark
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.MAX_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MIN_PLAYBACK_SPEED
import com.audiobook.player.domain.model.PlayerState
import com.audiobook.player.domain.model.Track
import com.audiobook.player.domain.model.UserSettings
import com.audiobook.player.domain.repository.BookRepository
import com.audiobook.player.domain.repository.SettingsRepository
import com.audiobook.player.player.PlaybackController
import com.audiobook.player.player.SleepTimerMode
import com.audiobook.player.player.SleepTimerState
import com.audiobook.player.ui.common.TimeFormatter
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModel(
    private val playbackController: PlaybackController,
    private val bookRepository: BookRepository,
    settingsRepository: SettingsRepository,
    private val timelineCalculator: TimelineCalculator = TimelineCalculator(),
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val activeSheet = MutableStateFlow(ActivePlayerSheet.NONE)
    private val isLoadingBook = MutableStateFlow(false)
    private val dismissedError = MutableStateFlow<String?>(null)
    private val pendingSeek = MutableStateFlow<PendingSeek?>(null)

    private val _events = Channel<PlayerEvent>(Channel.BUFFERED)
    val events: Flow<PlayerEvent> = _events.receiveAsFlow()

    private val bookmarksFlow: Flow<List<Bookmark>> = playbackController.playerState
        .map { it.book?.id }
        .distinctUntilChanged()
        .flatMapLatest { bookId ->
            if (bookId == null) flowOf(emptyList()) else bookRepository.observeBookmarks(bookId)
        }

    private data class ExtraUiState(
        val sheet: ActivePlayerSheet,
        val isLoading: Boolean,
        val dismissedError: String?,
        val pendingSeek: PendingSeek?,
    )

    private val extraStateFlow: Flow<ExtraUiState> = combine(
        activeSheet,
        isLoadingBook,
        dismissedError,
        pendingSeek,
    ) { sheet, loading, dismissed, seek ->
        ExtraUiState(sheet, loading, dismissed, seek)
    }

    val uiState: StateFlow<PlayerUiState> = combine(
        playbackController.playerState,
        playbackController.sleepTimerManager.state,
        settingsRepository.observeSettings(),
        bookmarksFlow,
        extraStateFlow,
    ) { playerState, sleepTimer, settings, bookmarks, extra ->
        buildUiState(playerState, sleepTimer, settings, bookmarks, extra)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlayerUiState(isLoading = true),
    )

    fun ensureBookLoaded(bookId: String?) {
        if (bookId.isNullOrBlank()) {
            isLoadingBook.value = false
            return
        }
        val currentBookId = playbackController.playerState.value.book?.id
        if (currentBookId == bookId) {
            isLoadingBook.value = false
            return
        }
        viewModelScope.launch {
            isLoadingBook.value = true
            try {
                playbackController.loadBook(bookId = bookId, autoPlay = false)
            } finally {
                isLoadingBook.value = false
            }
        }
    }

    fun onTogglePlayPause() {
        playbackController.togglePlayPause()
    }

    fun onPreviousChapter() {
        pendingSeek.value = null
        playbackController.previousChapter()
    }

    fun onNextChapter() {
        pendingSeek.value = null
        playbackController.nextChapter()
    }

    fun onRewind() {
        pendingSeek.value = null
        playbackController.seekRelative(-uiState.value.rewindStepMs)
    }

    fun onForward() {
        pendingSeek.value = null
        playbackController.seekRelative(uiState.value.forwardStepMs)
    }

    fun onSeekToChapterPosition(chapterOffsetMs: Long) {
        val state = playbackController.playerState.value
        val chapter = state.currentChapter ?: return
        val clampedOffset = chapterOffsetMs.coerceIn(0L, chapter.durationMs)
        pendingSeek.value = PendingSeek(
            chapterId = chapter.id,
            targetOffsetMs = clampedOffset,
            requestedAtMs = clock(),
        )
        playbackController.seekTo(
            trackId = chapter.trackId,
            positionMs = chapter.startMs + clampedOffset,
        )
    }

    fun onSelectChapter(chapter: Chapter) {
        pendingSeek.value = null
        playbackController.seekTo(chapter.trackId, chapter.startMs)
        activeSheet.value = ActivePlayerSheet.NONE
    }

    fun onSpeedChange(speed: Float) {
        val clamped = if (speed.isFinite()) {
            ((speed * 20f).roundToLong() / 20f).coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
        } else {
            1.0f
        }
        playbackController.setSpeed(clamped)
    }

    fun onSelectSleepTimer(mode: SleepTimerMode) {
        playbackController.setSleepTimer(mode)
        if (mode == SleepTimerMode.Off) {
            _events.trySend(PlayerEvent.ShowMessage("Таймер сна выключен"))
        }
    }

    fun onAddBookmark(note: String) {
        val state = playbackController.playerState.value
        val book = state.book ?: return
        val trackId = state.currentTrackId ?: return
        val trackTitle = state.tracks.firstOrNull { it.id == trackId }?.title
        val chapterTitle = state.currentChapter?.title ?: trackTitle ?: "Глава"
        val bookmark = Bookmark(
            id = UUID.randomUUID().toString(),
            bookId = book.id,
            trackId = trackId,
            positionMs = state.currentPositionMs.coerceAtLeast(0L),
            chapterTitle = chapterTitle,
            note = note.trim(),
            createdAt = clock(),
        )
        viewModelScope.launch {
            bookRepository.addBookmark(bookmark)
            _events.trySend(PlayerEvent.ShowMessage("Закладка сохранена"))
        }
    }

    fun onSelectBookmark(bookmark: BookmarkItemUi) {
        pendingSeek.value = null
        playbackController.seekTo(bookmark.trackId, bookmark.positionMs)
        activeSheet.value = ActivePlayerSheet.NONE
    }

    fun onDeleteBookmark(bookmarkId: String) {
        viewModelScope.launch {
            bookRepository.deleteBookmark(bookmarkId)
            _events.trySend(PlayerEvent.ShowMessage("Закладка удалена"))
        }
    }

    fun onOpenSheet(sheet: ActivePlayerSheet) {
        activeSheet.value = sheet
    }

    fun onDismissSheet() {
        activeSheet.value = ActivePlayerSheet.NONE
    }

    fun onDismissError() {
        dismissedError.value = playbackController.playerState.value.errorMessage
    }

    private fun buildUiState(
        playerState: PlayerState,
        sleepTimer: SleepTimerState,
        settings: UserSettings,
        bookmarks: List<Bookmark>,
        extra: ExtraUiState,
    ): PlayerUiState {
        val currentChapter = playerState.currentChapter
        val effectiveChapterPos = resolveChapterPosition(playerState, extra.pendingSeek)
        val currentTrackId = playerState.currentTrackId
        val hasPrev = currentTrackId != null &&
            timelineCalculator.previousChapter(
                playerState.chapters,
                currentTrackId,
                playerState.currentPositionMs,
            ) != null
        val hasNext = currentTrackId != null &&
            timelineCalculator.nextChapter(
                playerState.chapters,
                currentTrackId,
                playerState.currentPositionMs,
            ) != null

        val visibleError = playerState.errorMessage?.takeIf { it != extra.dismissedError }
        if (playerState.errorMessage == null && extra.dismissedError != null) {
            dismissedError.value = null
        }

        val currentTrackTitle = playerState.tracks
            .firstOrNull { it.id == playerState.currentTrackId }
            ?.title
            .orEmpty()

        return PlayerUiState(
            bookId = playerState.book?.id,
            bookTitle = playerState.book?.title.orEmpty(),
            bookAuthor = playerState.book?.author.orEmpty(),
            coverPath = playerState.book?.coverPath,
            currentVolumeName = currentChapter?.volumeName?.takeIf { it.isNotBlank() },
            currentChapterTitle = currentChapter?.title ?: currentTrackTitle,
            currentChapterId = currentChapter?.id,
            chapterPositionMs = effectiveChapterPos,
            chapterDurationMs = playerState.chapterDurationMs,
            elapsedTotalMs = playerState.elapsedTotalMs,
            totalDurationMs = playerState.totalDurationMs,
            remainingMs = playerState.remainingMs,
            progressFraction = playerState.progressFraction,
            isPlaying = playerState.isPlaying,
            isBuffering = playerState.isBuffering,
            isCompleted = playerState.isCompleted,
            playbackSpeed = playerState.playbackSpeed,
            rewindStepMs = settings.rewindStepMs,
            forwardStepMs = settings.forwardStepMs,
            hasPreviousChapter = hasPrev,
            hasNextChapter = hasNext,
            chapterSections = groupChaptersByVolume(playerState.chapters),
            bookmarks = mapBookmarks(bookmarks, playerState.tracks, playerState.chapters),
            sleepTimerMode = sleepTimer.mode,
            sleepTimerRemainingMs = sleepTimer.remainingMs,
            sleepTimerIsFadingOut = sleepTimer.isFadingOut,
            activeSheet = extra.sheet,
            errorMessage = visibleError,
            hasActiveBook = playerState.hasActiveBook,
            isLoading = extra.isLoading,
        )
    }

    private fun resolveChapterPosition(
        playerState: PlayerState,
        pending: PendingSeek?,
    ): Long {
        val chapter = playerState.currentChapter ?: return 0L
        val actual = playerState.chapterPositionMs
        if (pending == null || pending.chapterId != chapter.id) return actual
        val expired = clock() - pending.requestedAtMs > PENDING_SEEK_TIMEOUT_MS
        val caughtUp = abs(actual - pending.targetOffsetMs) <= PENDING_SEEK_TOLERANCE_MS
        if (expired || caughtUp) {
            pendingSeek.value = null
            return actual
        }
        return pending.targetOffsetMs.coerceIn(0L, chapter.durationMs)
    }

    private fun groupChaptersByVolume(chapters: List<Chapter>): List<ChapterVolumeSection> {
        if (chapters.isEmpty()) return emptyList()
        val hasVolumes = chapters.any { !it.volumeName.isNullOrBlank() }
        if (!hasVolumes) {
            return listOf(ChapterVolumeSection(volumeName = null, chapters = chapters))
        }
        val sections = mutableListOf<ChapterVolumeSection>()
        var currentVolume = chapters.first().volumeName?.takeIf { it.isNotBlank() }
        var bucket = mutableListOf<Chapter>()
        for (chapter in chapters) {
            val volume = chapter.volumeName?.takeIf { it.isNotBlank() }
            if (volume != currentVolume && bucket.isNotEmpty()) {
                sections.add(ChapterVolumeSection(currentVolume, bucket))
                bucket = mutableListOf()
                currentVolume = volume
            }
            bucket.add(chapter)
        }
        if (bucket.isNotEmpty()) {
            sections.add(ChapterVolumeSection(currentVolume, bucket))
        }
        return sections
    }

    private fun mapBookmarks(
        bookmarks: List<Bookmark>,
        tracks: List<Track>,
        chapters: List<Chapter>,
    ): List<BookmarkItemUi> = bookmarks.map { bookmark ->
        val chapter = timelineCalculator.findCurrentChapter(chapters, bookmark.trackId, bookmark.positionMs)
        val chapterOffsetMs = chapter?.let {
            (bookmark.positionMs - it.startMs).coerceIn(0L, it.durationMs)
        } ?: bookmark.positionMs
        val elapsedTotalMs = timelineCalculator.calculateElapsedMs(
            tracks = tracks,
            currentTrackId = bookmark.trackId,
            currentPositionMs = bookmark.positionMs,
        )
        BookmarkItemUi(
            id = bookmark.id,
            trackId = bookmark.trackId,
            positionMs = bookmark.positionMs,
            chapterTitle = bookmark.chapterTitle,
            note = bookmark.note,
            timeLabel = TimeFormatter.formatTimestamp(chapterOffsetMs),
            totalPositionLabel = TimeFormatter.formatTimestamp(elapsedTotalMs),
        )
    }

    private data class PendingSeek(
        val chapterId: String,
        val targetOffsetMs: Long,
        val requestedAtMs: Long,
    )

    companion object {
        private const val PENDING_SEEK_TIMEOUT_MS = 1_500L
        private const val PENDING_SEEK_TOLERANCE_MS = 1_200L
    }
}
