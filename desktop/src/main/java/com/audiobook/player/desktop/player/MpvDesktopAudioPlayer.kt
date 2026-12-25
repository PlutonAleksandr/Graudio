package com.audiobook.player.desktop.player

import com.audiobook.player.desktop.data.DesktopBookRepository
import com.audiobook.player.domain.logic.SmartRewindPolicy
import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.DEFAULT_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MAX_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MIN_PLAYBACK_SPEED
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.PlayerState
import com.audiobook.player.domain.model.Track
import com.audiobook.player.domain.repository.SettingsRepository
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToLong

class MpvDesktopAudioPlayer(
    private val bookRepository: DesktopBookRepository,
    private val settingsRepository: SettingsRepository,
    private val scope: CoroutineScope,
    private val timelineCalculator: TimelineCalculator = TimelineCalculator(),
    private val smartRewindPolicy: SmartRewindPolicy = SmartRewindPolicy(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) : DesktopAudioPlayer {

    private val _state = MutableStateFlow(PlayerState())
    override val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _backendStatus = MutableStateFlow<AudioBackendStatus>(AudioBackendStatus.Ready)
    override val backendStatus: StateFlow<AudioBackendStatus> = _backendStatus.asStateFlow()

    private val sleepTimerManager = DesktopSleepTimer(scope = scope, onExpired = { pause() })
    override val sleepTimer: StateFlow<DesktopSleepTimerMode> = sleepTimerManager.mode

    private val commandMutex = Mutex()
    private var mpvExecutable: String? = null
    private var mpv: MpvIpcProcess? = null
    private var pollJob: Job? = null
    private var lastSavedAtMs: Long = 0L
    private var pausedAtMs: Long? = null
    private var loadedTrackId: String? = null

    init { checkBackend() }

    override fun checkBackend() {
        val found = MpvLocator.findExecutable()
        mpvExecutable = found
        _backendStatus.value = if (found != null) AudioBackendStatus.Ready else {
            AudioBackendStatus.Missing("mpv не найден", MpvLocator.installInstructions())
        }
    }

    override suspend fun openBook(bookId: String, autoPlay: Boolean) {
        val book = bookRepository.getBook(bookId) ?: return
        val tracks = bookRepository.getTracks(bookId)
        val chapters = bookRepository.getChapters(bookId)
        if (tracks.isEmpty()) {
            _state.update { it.copy(errorMessage = "У книги нет аудиофайлов") }
            return
        }
        saveProgressNow()
        val saved = bookRepository.getProgress(bookId)
        val initialTrack = tracks.firstOrNull { it.id == saved?.currentTrackId } ?: tracks.first()
        val initialPos = saved?.positionMs?.coerceAtLeast(0L) ?: 0L
        val settings = settingsRepository.getSettings()
        val speed = book.playbackSpeed.takeIf { it.isFinite() && it > 0f } ?: settings.defaultPlaybackSpeed
        pausedAtMs = null
        loadedTrackId = null
        applyFullSnapshot(book, tracks, chapters, initialTrack.id, initialPos, speed, saved?.isCompleted == true)
        bookRepository.updateLastPlayedAt(book.id, clock())
        if (autoPlay) loadAndApplyTrack(initialTrack, initialPos, speed, startPlaying = true)
    }

    override suspend fun play() {
        val s = _state.value
        val track = s.tracks.firstOrNull { it.id == s.currentTrackId } ?: return
        if (!ensureBackendReady()) return
        val settings = settingsRepository.getSettings()
        val pauseDuration = pausedAtMs?.let { (clock() - it).coerceAtLeast(0L) } ?: -1L
        val resumePos = if (loadedTrackId == track.id && pauseDuration >= 0L) {
            smartRewindPolicy.calculateResumePosition(
                s.currentPositionMs, s.currentChapter?.startMs ?: 0L, pauseDuration, settings,
            )
        } else s.currentPositionMs
        pausedAtMs = null
        if (loadedTrackId != track.id) {
            loadAndApplyTrack(track, resumePos, s.playbackSpeed, startPlaying = true)
        } else {
            withContext(ioDispatcher) {
                commandMutex.withLock {
                    if (resumePos != s.currentPositionMs) {
                        mpv?.sendCommand("seek", resumePos / 1000.0, "absolute", "exact")
                    }
                    mpv?.sendCommand("set_property", "speed", s.playbackSpeed.toDouble())
                    mpv?.sendCommand("set_property", "pause", false)
                }
            }
            _state.update { it.copy(isPlaying = true, currentPositionMs = resumePos, errorMessage = null) }
            recalculateTimeline()
            startPolling()
        }
    }

    override suspend fun pause() {
        val wasPlaying = _state.value.isPlaying
        withContext(ioDispatcher) { commandMutex.withLock { mpv?.sendCommand("set_property", "pause", true) } }
        stopPolling()
        if (wasPlaying) pausedAtMs = clock()
        _state.update { it.copy(isPlaying = false, isBuffering = false) }
        saveProgressNow()
    }

    override suspend fun togglePlayPause() { if (_state.value.isPlaying) pause() else play() }

    override suspend fun seekTo(trackId: String, positionMs: Long) {
        val s = _state.value
        val track = s.tracks.firstOrNull { it.id == trackId } ?: return
        val clampedPos = if (track.durationMs > 0L) positionMs.coerceIn(0L, track.durationMs) else positionMs.coerceAtLeast(0L)
        if (loadedTrackId == trackId && mpv?.isAlive == true) {
            withContext(ioDispatcher) {
                commandMutex.withLock { mpv?.sendCommand("seek", clampedPos / 1000.0, "absolute", "exact") }
            }
            _state.update { it.copy(currentPositionMs = clampedPos, errorMessage = null) }
            recalculateTimeline()
            saveProgressNow()
        } else {
            val shouldPlay = s.isPlaying
            _state.update { it.copy(currentTrackId = trackId, currentPositionMs = clampedPos, errorMessage = null) }
            recalculateTimeline()
            if (shouldPlay || mpv?.isAlive == true) {
                loadAndApplyTrack(track, clampedPos, s.playbackSpeed, startPlaying = shouldPlay)
            } else saveProgressNow()
        }
    }

    override suspend fun seekToChapter(chapter: Chapter) { seekTo(chapter.trackId, chapter.startMs) }

    override suspend fun seekBy(deltaMs: Long) {
        val s = _state.value
        val trackId = s.currentTrackId ?: return
        val target = timelineCalculator.seekRelative(s.tracks, trackId, s.currentPositionMs, deltaMs) ?: return
        seekTo(target.trackId, target.positionMs)
    }

    override suspend fun previousChapter() {
        val s = _state.value
        val trackId = s.currentTrackId ?: return
        val prev = timelineCalculator.previousChapter(s.chapters, trackId, s.currentPositionMs) ?: return
        seekTo(prev.trackId, prev.positionMs)
    }

    override suspend fun nextChapter() {
        val s = _state.value
        val trackId = s.currentTrackId ?: return
        val next = timelineCalculator.nextChapter(s.chapters, trackId, s.currentPositionMs) ?: return
        seekTo(next.trackId, next.positionMs)
    }

    override suspend fun setSpeed(speed: Float) {
        val safe = if (speed.isFinite()) speed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED) else DEFAULT_PLAYBACK_SPEED
        withContext(ioDispatcher) { commandMutex.withLock { mpv?.sendCommand("set_property", "speed", safe.toDouble()) } }
        val bookId = _state.value.book?.id
        _state.update { it.copy(playbackSpeed = safe) }
        recalculateTimeline()
        if (bookId != null) bookRepository.updatePlaybackSpeed(bookId, safe)
    }

    override fun setSleepTimerMinutes(minutes: Int) {
        if (minutes <= 0) cancelSleepTimer() else sleepTimerManager.startCountdown(minutes * 60_000L)
    }

    override fun setSleepTimerEndOfChapter() { sleepTimerManager.startEndOfChapter() }
    override fun cancelSleepTimer() { sleepTimerManager.cancel() }
    override fun clearError() { _state.update { it.copy(errorMessage = null) } }

    override suspend fun saveProgressNow() {
        val s = _state.value
        val bookId = s.book?.id ?: return
        val trackId = s.currentTrackId ?: return
        val completed = s.isCompleted || timelineCalculator.isBookCompleted(s.totalDurationMs, s.elapsedTotalMs)
        val now = clock()
        bookRepository.saveProgress(PlaybackProgress(bookId, trackId, s.currentPositionMs.coerceAtLeast(0L), now, completed))
        lastSavedAtMs = now
    }

    override suspend fun release() {
        sleepTimerManager.cancel()
        stopPolling()
        saveProgressNow()
        withContext(ioDispatcher) {
            commandMutex.withLock {
                mpv?.close()
                mpv = null
                loadedTrackId = null
            }
        }
    }

    private suspend fun ensureBackendReady(): Boolean {
        if (mpvExecutable == null) checkBackend()
        val exe = mpvExecutable ?: run {
            _state.update { it.copy(errorMessage = "mpv не установлен. См. инструкцию выше.") }
            return false
        }
        return withContext(ioDispatcher) {
            commandMutex.withLock {
                if (mpv?.isAlive == true) return@withLock true
                try {
                    val created = MpvIpcProcess(exe).apply { start() }
                    mpv = created
                    _backendStatus.value = AudioBackendStatus.Ready
                    true
                } catch (e: Exception) {
                    val msg = "Не удалось запустить mpv: ${e.message}"
                    _backendStatus.value = AudioBackendStatus.Error(msg)
                    _state.update { it.copy(errorMessage = msg) }
                    false
                }
            }
        }
    }

    private suspend fun loadAndApplyTrack(track: Track, positionMs: Long, speed: Float, startPlaying: Boolean) {
        if (!File(track.fileUri).exists()) {
            _state.update { it.copy(isPlaying = false, errorMessage = "Файл не найден: ${track.fileUri}") }
            return
        }
        if (!ensureBackendReady()) return
        withContext(ioDispatcher) {
            commandMutex.withLock {
                val proc = mpv ?: return@withLock
                proc.consumeEofEvent()
                proc.sendCommand("loadfile", track.fileUri, "replace")
                proc.sendCommand("set_property", "speed", speed.toDouble())
                proc.sendCommand("set_property", "pause", !startPlaying)
                if (positionMs > 0L) {
                    repeat(20) {
                        if (proc.getDoubleProperty("duration") != null) return@repeat
                        delay(40L)
                    }
                    proc.sendCommand("seek", positionMs / 1000.0, "absolute", "exact")
                }
            }
        }
        loadedTrackId = track.id
        _state.update {
            it.copy(currentTrackId = track.id, currentPositionMs = positionMs, isPlaying = startPlaying, playbackSpeed = speed, errorMessage = null)
        }
        recalculateTimeline()
        lastSavedAtMs = clock()
        if (startPlaying) startPolling() else { stopPolling(); saveProgressNow() }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (true) {
                delay(250L)
                val proc = mpv ?: break
                val r = withContext(ioDispatcher) {
                    commandMutex.withLock {
                        if (!proc.isAlive) return@withLock PollResult(null, null, true, false)
                        PollResult(
                            proc.getDoubleProperty("time-pos"),
                            proc.getDoubleProperty("duration"),
                            proc.getBooleanProperty("pause") ?: false,
                            proc.consumeEofEvent() || (proc.getBooleanProperty("eof-reached") == true),
                        )
                    }
                }
                if (r.durationSec != null && r.durationSec.isFinite() && r.durationSec > 0.0) {
                    applyDiscoveredDuration((r.durationSec * 1000.0).roundToLong())
                }
                if (r.eofReached) { handleTrackCompleted(); continue }
                if (r.timePosSec != null && r.timePosSec.isFinite() && r.timePosSec >= 0.0) {
                    val prevChapterId = _state.value.currentChapter?.id
                    _state.update { it.copy(currentPositionMs = (r.timePosSec * 1000.0).roundToLong(), isPlaying = !r.isPaused) }
                    recalculateTimeline()
                    val newChapterId = _state.value.currentChapter?.id
                    if (prevChapterId != null && newChapterId != null && prevChapterId != newChapterId) {
                        if (sleepTimerManager.onChapterBoundaryReached()) continue
                    }
                }
                if (_state.value.isPlaying && clock() - lastSavedAtMs >= 5_000L) saveProgressNow()
            }
        }
    }

    private suspend fun applyDiscoveredDuration(durationMs: Long) {
        val s = _state.value
        val book = s.book ?: return
        val track = s.tracks.firstOrNull { it.id == s.currentTrackId } ?: return
        if (durationMs <= 0L || track.durationMs == durationMs) return
        bookRepository.updateTrackDuration(book.id, track.id, durationMs)
        _state.update {
            it.copy(
                book = bookRepository.getBook(book.id) ?: book,
                tracks = bookRepository.getTracks(book.id),
                chapters = bookRepository.getChapters(book.id),
            )
        }
        recalculateTimeline()
    }

    private suspend fun handleTrackCompleted() {
        val s = _state.value
        val ordered = s.tracks.sortedBy { it.sortOrder }
        val idx = ordered.indexOfFirst { it.id == s.currentTrackId }
        if (sleepTimerManager.onChapterBoundaryReached()) return
        if (idx >= 0 && idx + 1 < ordered.size) {
            loadAndApplyTrack(ordered[idx + 1], 0L, s.playbackSpeed, startPlaying = true)
        } else {
            stopPolling()
            val endPos = ordered.getOrNull(idx)?.durationMs ?: s.currentPositionMs
            _state.update { it.copy(isPlaying = false, currentPositionMs = endPos, isCompleted = true) }
            recalculateTimeline()
            saveProgressNow()
        }
    }

    private fun stopPolling() { pollJob?.cancel(); pollJob = null }

    private fun applyFullSnapshot(
        book: Book, tracks: List<Track>, chapters: List<Chapter>,
        trackId: String, posMs: Long, speed: Float, completed: Boolean,
    ) {
        val total = timelineCalculator.calculateTotalDurationMs(tracks).takeIf { it > 0L } ?: book.totalDurationMs
        val elapsed = timelineCalculator.calculateElapsedMs(tracks, trackId, posMs)
        _state.value = PlayerState(
            book = book, tracks = tracks, chapters = chapters,
            currentTrackId = trackId, currentPositionMs = posMs,
            currentChapter = timelineCalculator.findCurrentChapter(chapters, trackId, posMs),
            playbackSpeed = speed, elapsedTotalMs = elapsed, totalDurationMs = total,
            remainingMs = if (completed) 0L else timelineCalculator.calculateRemainingMs(total, elapsed, speed),
            progressFraction = timelineCalculator.calculateProgressFraction(total, elapsed),
            isCompleted = completed,
        )
    }

    private fun recalculateTimeline() {
        _state.update { s ->
            val trackId = s.currentTrackId ?: return@update s
            val total = timelineCalculator.calculateTotalDurationMs(s.tracks).takeIf { it > 0L } ?: s.book?.totalDurationMs ?: 0L
            val elapsed = timelineCalculator.calculateElapsedMs(s.tracks, trackId, s.currentPositionMs)
            val completed = s.isCompleted && elapsed >= total * 0.99
            s.copy(
                currentChapter = timelineCalculator.findCurrentChapter(s.chapters, trackId, s.currentPositionMs),
                elapsedTotalMs = elapsed, totalDurationMs = total,
                remainingMs = if (completed) 0L else timelineCalculator.calculateRemainingMs(total, elapsed, s.playbackSpeed),
                progressFraction = timelineCalculator.calculateProgressFraction(total, elapsed),
                isCompleted = completed,
            )
        }
    }

    private data class PollResult(val timePosSec: Double?, val durationSec: Double?, val isPaused: Boolean, val eofReached: Boolean)
}
