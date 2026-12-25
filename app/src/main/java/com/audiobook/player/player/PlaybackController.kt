package com.audiobook.player.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.audiobook.player.domain.logic.SmartRewindPolicy
import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.DEFAULT_PLAYBACK_SPEED
import com.audiobook.player.domain.model.PlayerState
import com.audiobook.player.domain.model.Track
import com.audiobook.player.domain.model.UserSettings
import com.audiobook.player.domain.repository.BookRepository
import com.audiobook.player.domain.repository.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlaybackController(
    context: Context,
    private val bookRepository: BookRepository,
    private val settingsRepository: SettingsRepository,
    private val timelineCalculator: TimelineCalculator = TimelineCalculator(),
    smartRewindPolicy: SmartRewindPolicy = SmartRewindPolicy(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val controllerScope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private val preparer = PlaybackSessionPreparer(
        bookRepository,
        settingsRepository,
        timelineCalculator,
        smartRewindPolicy,
        ioDispatcher,
        clock,
    )
    private val progressSaver = ProgressAutoSaver(
        scope = controllerScope,
        bookRepository = bookRepository,
        timelineCalculator = timelineCalculator,
        ioDispatcher = ioDispatcher,
        clock = clock,
    )

    private val _playerState = MutableStateFlow(PlayerState())
    val playerState: StateFlow<PlayerState> = _playerState.asStateFlow()

    val sleepTimerManager: SleepTimerManager = SleepTimerManager(
        scope = controllerScope,
        onPause = ::pause,
        onSetVolume = ::setPlayerVolume,
        clock = clock,
    )

    private var tickerJob: Job? = null
    private var isReleased = false
    private var currentBook: Book? = null
    private var currentTracks: List<Track> = emptyList()
    private var currentChapters: List<Chapter> = emptyList()
    private var cachedSettings: UserSettings = UserSettings()
    private var lastPausedAtMs: Long? = null
    private var lastErrorMessage: String? = null
    private var wasPlaying = false

    private val playerListener: Player.Listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val controller = connector.current ?: return
            if (isPlaying) {
                wasPlaying = true
                lastErrorMessage = null
                startPositionTicker()
            } else {
                stopPositionTicker()
                if (wasPlaying && controller.playerError == null && !_playerState.value.isCompleted) {
                    lastPausedAtMs = clock()
                }
                wasPlaying = false
            }
            publishState()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                stopPositionTicker()
                wasPlaying = false
                lastPausedAtMs = null
                sleepTimerManager.onChapterEnded()
                publishState(isCompletedOverride = true)
            } else {
                publishState()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            publishState()
            notifySleepTimerProgress()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) = publishState()

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) = publishState()

        override fun onPlayerError(error: PlaybackException) {
            stopPositionTicker()
            wasPlaying = false
            lastErrorMessage = mapPlaybackExceptionMessage(error)
            publishState()
        }
    }

    private val connector: MediaControllerConnector = MediaControllerConnector(
        context = context,
        playerListener = playerListener,
        onConnected = { controller ->
            if (controller.isPlaying) {
                wasPlaying = true
                startPositionTicker()
            }
        },
    )

    init {
        controllerScope.launch {
            settingsRepository.observeSettings().collect { cachedSettings = it }
        }
        controllerScope.launch {
            sleepTimerManager.state.collect { timerState ->
                _playerState.value = _playerState.value.copy(
                    sleepTimerRemainingMs = timerState.remainingMs,
                    sleepTimerEndOfChapter = timerState.isEndOfChapter,
                )
            }
        }
    }

    suspend fun loadBook(bookId: String, autoPlay: Boolean = false) {
        if (isReleased) return
        val controller = connectSafely() ?: return
        val loaded = when (val result = preparer.load(bookId)) {
            BookLoadResult.NotFound -> return showError("Книга не найдена в библиотеке.")
            BookLoadResult.EmptyTracks -> return showError("В выбранной книге нет аудиофайлов.")
            is BookLoadResult.Loaded -> result.data
        }

        withContext(mainDispatcher) {
            if (isReleased) return@withContext
            cachedSettings = loaded.settings
            lastErrorMessage = null

            val alreadyLoaded = currentBook?.id == loaded.book.id &&
                controller.mediaItemCount == loaded.tracks.size &&
                controller.playbackState != Player.STATE_IDLE
            if (alreadyLoaded) {
                currentBook = loaded.book
                currentTracks = loaded.tracks
                currentChapters = loaded.chapters
                publishState()
                if (autoPlay && !controller.isPlaying) play()
                return@withContext
            }

            preparer.persistCurrentProgress(progressSaver, currentBook, currentTracks, controller)
            val prepared = preparer.prepare(loaded, autoPlay)
            currentBook = loaded.book
            currentTracks = loaded.tracks
            currentChapters = loaded.chapters
            lastPausedAtMs = prepared.lastPausedAtMs

            controller.setMediaItems(prepared.mediaItems, prepared.startIndex, prepared.startPositionMs)
            controller.setPlaybackParameters(PlaybackParameters(prepared.playbackSpeed, PITCH_NATURAL))
            controller.prepare()
            publishState(isCompletedOverride = prepared.isCompleted)

            if (autoPlay) {
                controller.play()
                markLastPlayedAt(loaded.book.id)
            }
        }
    }

    fun togglePlayPause() {
        if (connector.current?.isPlaying == true) pause() else play()
    }

    fun play() {
        val book = currentBook ?: return
        controllerScope.launch {
            if (isReleased) return@launch
            val controller = connectSafely() ?: return@launch
            lastErrorMessage = null
            preparer.applyPendingSmartRewind(
                controller = controller,
                chapters = currentChapters,
                pausedAtMs = lastPausedAtMs,
                isCompleted = _playerState.value.isCompleted,
                settings = cachedSettings,
            )
            lastPausedAtMs = null
            if (controller.playbackState == Player.STATE_IDLE && controller.mediaItemCount > 0) {
                controller.prepare()
            }
            controller.play()
            markLastPlayedAt(book.id)
            publishState()
        }
    }

    fun pause() {
        val controller = connector.current ?: return
        if (controller.isPlaying && !_playerState.value.isCompleted) {
            lastPausedAtMs = clock()
        }
        controller.pause()
        publishState()
    }

    fun seekTo(trackId: String, positionMs: Long) {
        val controller = connector.current ?: return
        val trackIndex = currentTracks.indexOfFirst { it.id == trackId }
        if (trackIndex < 0) return

        val clampedPos = preparer.clampToTrack(positionMs, currentTracks[trackIndex])
        lastPausedAtMs = null
        lastErrorMessage = null
        controller.seekTo(trackIndex, clampedPos)

        val chapter = timelineCalculator.findCurrentChapter(currentChapters, trackId, clampedPos)
        sleepTimerManager.reanchorChapter(
            chapterId = chapter?.id,
            chapterRemainingMs = chapter?.let { (it.endMs - clampedPos).coerceAtLeast(0L) },
        )
        publishState(trackIdOverride = trackId, positionOverrideMs = clampedPos)
    }

    fun seekRelative(deltaMs: Long) {
        val (trackId, pos) = currentTrackAndPosition() ?: return
        timelineCalculator.seekRelative(currentTracks, trackId, pos, deltaMs)
            ?.let { seekTo(it.trackId, it.positionMs) }
    }

    fun setSpeed(speed: Float) {
        val clamped = clampPlaybackSpeed(speed)
        connector.current?.setPlaybackParameters(PlaybackParameters(clamped, PITCH_NATURAL))
        currentBook = currentBook?.copy(playbackSpeed = clamped)
        publishState(speedOverride = clamped)

        val bookId = currentBook?.id ?: return
        controllerScope.launch(ioDispatcher) { bookRepository.updatePlaybackSpeed(bookId, clamped) }
    }

    fun nextChapter() {
        val (trackId, pos) = currentTrackAndPosition() ?: return
        timelineCalculator.nextChapter(currentChapters, trackId, pos)
            ?.let { seekTo(it.trackId, it.positionMs) }
    }

    fun previousChapter() {
        val (trackId, pos) = currentTrackAndPosition() ?: return
        timelineCalculator.previousChapter(currentChapters, trackId, pos)
            ?.let { seekTo(it.trackId, it.positionMs) }
    }

    fun setSleepTimer(mode: SleepTimerMode) {
        val state = _playerState.value
        val chapter = state.currentChapter
        sleepTimerManager.setMode(
            mode = mode,
            currentChapterId = chapter?.id,
            chapterRemainingMs = chapter?.let { (it.endMs - state.currentPositionMs).coerceAtLeast(0L) },
        )
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        stopPositionTicker()
        sleepTimerManager.cancel()
        connector.release()
        controllerScope.cancel()
    }

    private suspend fun connectSafely(): MediaController? = try {
        withContext(mainDispatcher) { connector.getOrConnect() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        showError("Не удалось подключиться к сервису воспроизведения.")
        null
    }

    private fun showError(message: String) {
        lastErrorMessage = message
        publishState()
    }

    private fun startPositionTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = controllerScope.launch {
            while (isActive) {
                publishState()
                notifySleepTimerProgress()
                delay(POSITION_UPDATE_INTERVAL_MS)
            }
        }
    }

    private fun stopPositionTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun notifySleepTimerProgress() {
        val state = _playerState.value
        val chapter = state.currentChapter ?: return
        sleepTimerManager.onPlaybackProgress(
            chapterId = chapter.id,
            chapterRemainingMs = (chapter.endMs - state.currentPositionMs).coerceAtLeast(0L),
            playbackSpeed = state.playbackSpeed,
            isPlaying = state.isPlaying,
        )
    }

    private fun publishState(
        trackIdOverride: String? = null,
        positionOverrideMs: Long? = null,
        speedOverride: Float? = null,
        isCompletedOverride: Boolean? = null,
    ) {
        val controller = connector.current
        _playerState.value = buildPlayerState(
            timelineCalculator = timelineCalculator,
            book = currentBook,
            tracks = currentTracks,
            chapters = currentChapters,
            currentTrackId = trackIdOverride ?: controller?.currentMediaItem?.mediaId,
            currentPositionMs = positionOverrideMs ?: controller?.currentPosition?.coerceAtLeast(0L) ?: 0L,
            isPlaying = controller?.isPlaying == true,
            isBuffering = controller?.playbackState == Player.STATE_BUFFERING,
            playbackSpeed = speedOverride
                ?: controller?.playbackParameters?.speed
                ?: currentBook?.playbackSpeed
                ?: DEFAULT_PLAYBACK_SPEED,
            isCompletedOverride = isCompletedOverride,
            sleepTimerState = sleepTimerManager.state.value,
            errorMessage = lastErrorMessage,
        )
    }

    private fun currentTrackAndPosition(): Pair<String, Long>? {
        val state = _playerState.value
        val trackId = connector.current?.currentMediaItem?.mediaId ?: state.currentTrackId ?: return null
        val pos = connector.current?.currentPosition?.coerceAtLeast(0L) ?: state.currentPositionMs
        return trackId to pos
    }

    private fun setPlayerVolume(volume: Float) {
        val controller = connector.current ?: return
        if (controller.isCommandAvailable(Player.COMMAND_SET_VOLUME)) {
            controller.volume = volume.coerceIn(0f, SleepTimerManager.NORMAL_VOLUME)
        }
    }

    private fun markLastPlayedAt(bookId: String) {
        val timestamp = clock()
        controllerScope.launch(ioDispatcher) { bookRepository.updateLastPlayedAt(bookId, timestamp) }
    }

    companion object {
        const val POSITION_UPDATE_INTERVAL_MS = 500L
        private const val PITCH_NATURAL = 1.0f
    }
}
