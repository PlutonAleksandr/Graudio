package com.audiobook.player.desktop.data

import com.audiobook.player.domain.model.ThemeMode
import com.audiobook.player.domain.model.UserSettings
import com.audiobook.player.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class DesktopSettingsRepository(
    private val store: DesktopJsonStore,
) : SettingsRepository {

    override fun observeSettings(): Flow<UserSettings> =
        store.snapshot.map { it.settings.toDomain() }

    override suspend fun getSettings(): UserSettings =
        store.read().settings.toDomain()

    override suspend fun updateSettings(settings: UserSettings) {
        store.update { snap -> snap.copy(settings = settings.toStored()) }
    }

    override suspend fun setDefaultPlaybackSpeed(speed: Float) {
        val safe = sanitizeSpeed(speed)
        store.update { snap -> snap.copy(settings = snap.settings.copy(defaultPlaybackSpeed = safe)) }
    }

    override suspend fun setRewindStepMs(stepMs: Long) {
        store.update { snap -> snap.copy(settings = snap.settings.copy(rewindStepMs = stepMs.coerceAtLeast(1_000L))) }
    }

    override suspend fun setForwardStepMs(stepMs: Long) {
        store.update { snap -> snap.copy(settings = snap.settings.copy(forwardStepMs = stepMs.coerceAtLeast(1_000L))) }
    }

    override suspend fun setSmartRewindEnabled(enabled: Boolean) {
        store.update { snap -> snap.copy(settings = snap.settings.copy(smartRewindEnabled = enabled)) }
    }

    override suspend fun setSmartRewindThresholdMs(thresholdMs: Long) {
        store.update { snap -> snap.copy(settings = snap.settings.copy(smartRewindThresholdMs = thresholdMs.coerceAtLeast(0L))) }
    }

    override suspend fun setSmartRewindAmountMs(amountMs: Long) {
        store.update { snap -> snap.copy(settings = snap.settings.copy(smartRewindAmountMs = amountMs.coerceAtLeast(0L))) }
    }

    override suspend fun setThemeMode(themeMode: ThemeMode) {
        store.update { snap -> snap.copy(settings = snap.settings.copy(themeMode = themeMode.name)) }
    }
}
