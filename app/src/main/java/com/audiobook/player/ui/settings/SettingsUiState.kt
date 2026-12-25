package com.audiobook.player.ui.settings

import com.audiobook.player.domain.model.UserSettings

data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val isLoaded: Boolean = false,
)
