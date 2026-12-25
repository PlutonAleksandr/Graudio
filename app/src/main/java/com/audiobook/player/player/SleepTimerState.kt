package com.audiobook.player.player

sealed interface SleepTimerMode {
    data object Off : SleepTimerMode
    data class Timed(val durationMs: Long) : SleepTimerMode
    data object EndOfChapter : SleepTimerMode
}

data class SleepTimerState(
    val mode: SleepTimerMode = SleepTimerMode.Off,
    val remainingMs: Long? = null,
    val isFadingOut: Boolean = false,
) {
    val isActive: Boolean
        get() = mode != SleepTimerMode.Off

    val isEndOfChapter: Boolean
        get() = mode == SleepTimerMode.EndOfChapter
}
