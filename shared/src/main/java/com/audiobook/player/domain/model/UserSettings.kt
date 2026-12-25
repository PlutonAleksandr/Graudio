package com.audiobook.player.domain.model

const val MIN_PLAYBACK_SPEED = 0.75f
const val MAX_PLAYBACK_SPEED = 2.50f
const val PLAYBACK_SPEED_STEP = 0.05f
const val DEFAULT_PLAYBACK_SPEED = 1.0f
const val DEFAULT_REWIND_STEP_MS = 15_000L
const val DEFAULT_FORWARD_STEP_MS = 30_000L
const val DEFAULT_SMART_REWIND_THRESHOLD_MS = 120_000L
const val DEFAULT_SMART_REWIND_AMOUNT_MS = 10_000L
const val COMPLETION_THRESHOLD_FRACTION = 0.99

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

data class UserSettings(
    val defaultPlaybackSpeed: Float = DEFAULT_PLAYBACK_SPEED,
    val rewindStepMs: Long = DEFAULT_REWIND_STEP_MS,
    val forwardStepMs: Long = DEFAULT_FORWARD_STEP_MS,
    val smartRewindEnabled: Boolean = true,
    val smartRewindThresholdMs: Long = DEFAULT_SMART_REWIND_THRESHOLD_MS,
    val smartRewindAmountMs: Long = DEFAULT_SMART_REWIND_AMOUNT_MS,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
)
