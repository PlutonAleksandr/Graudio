package com.audiobook.player.desktop.player

import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.PlayerState
import kotlinx.coroutines.flow.StateFlow

sealed class AudioBackendStatus {
    data object Ready : AudioBackendStatus()
    data class Missing(
        val title: String,
        val instructions: String,
    ) : AudioBackendStatus()
    data class Error(val message: String) : AudioBackendStatus()
}

sealed class DesktopSleepTimerMode {
    data object Off : DesktopSleepTimerMode()
    data class Countdown(val remainingMs: Long) : DesktopSleepTimerMode()
    data object EndOfChapter : DesktopSleepTimerMode()
}

interface DesktopAudioPlayer {
    val state: StateFlow<PlayerState>
    val sleepTimer: StateFlow<DesktopSleepTimerMode>
    val backendStatus: StateFlow<AudioBackendStatus>

    fun checkBackend()
    suspend fun openBook(bookId: String, autoPlay: Boolean = false)
    suspend fun play()
    suspend fun pause()
    suspend fun togglePlayPause()
    suspend fun seekTo(trackId: String, positionMs: Long)
    suspend fun seekToChapter(chapter: Chapter)
    suspend fun seekBy(deltaMs: Long)
    suspend fun previousChapter()
    suspend fun nextChapter()
    suspend fun setSpeed(speed: Float)
    fun setSleepTimerMinutes(minutes: Int)
    fun setSleepTimerEndOfChapter()
    fun cancelSleepTimer()
    fun clearError()
    suspend fun saveProgressNow()
    suspend fun release()
}
