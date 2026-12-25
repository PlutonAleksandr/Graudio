package com.audiobook.player.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobook.player.domain.model.MAX_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MIN_PLAYBACK_SPEED
import com.audiobook.player.domain.model.ThemeMode
import com.audiobook.player.domain.repository.SettingsRepository
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = settingsRepository.observeSettings()
        .map { SettingsUiState(settings = it, isLoaded = true) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = SettingsUiState(),
        )

    fun onDefaultSpeedChange(speed: Float) {
        val snapped = if (speed.isFinite()) {
            ((speed * 20f).roundToInt() / 20f).coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
        } else {
            1.0f
        }
        viewModelScope.launch {
            settingsRepository.setDefaultPlaybackSpeed(snapped)
        }
    }

    fun onRewindStepChange(stepMs: Long) {
        viewModelScope.launch {
            settingsRepository.setRewindStepMs(stepMs)
        }
    }

    fun onForwardStepChange(stepMs: Long) {
        viewModelScope.launch {
            settingsRepository.setForwardStepMs(stepMs)
        }
    }

    fun onSmartRewindEnabledChange(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setSmartRewindEnabled(enabled)
        }
    }

    fun onSmartRewindThresholdChange(thresholdMs: Long) {
        viewModelScope.launch {
            settingsRepository.setSmartRewindThresholdMs(thresholdMs)
        }
    }

    fun onSmartRewindAmountChange(amountMs: Long) {
        viewModelScope.launch {
            settingsRepository.setSmartRewindAmountMs(amountMs)
        }
    }

    fun onThemeModeChange(themeMode: ThemeMode) {
        viewModelScope.launch {
            settingsRepository.setThemeMode(themeMode)
        }
    }
}
