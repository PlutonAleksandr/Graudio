package com.audiobook.player.domain.repository

import com.audiobook.player.domain.model.ThemeMode
import com.audiobook.player.domain.model.UserSettings
import kotlinx.coroutines.flow.Flow

interface SettingsRepository {
    fun observeSettings(): Flow<UserSettings>

    suspend fun getSettings(): UserSettings

    suspend fun updateSettings(settings: UserSettings)

    suspend fun setDefaultPlaybackSpeed(speed: Float)

    suspend fun setRewindStepMs(stepMs: Long)

    suspend fun setForwardStepMs(stepMs: Long)

    suspend fun setSmartRewindEnabled(enabled: Boolean)

    suspend fun setSmartRewindThresholdMs(thresholdMs: Long)

    suspend fun setSmartRewindAmountMs(amountMs: Long)

    suspend fun setThemeMode(themeMode: ThemeMode)
}
