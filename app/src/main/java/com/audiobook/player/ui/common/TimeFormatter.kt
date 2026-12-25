package com.audiobook.player.ui.common

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object TimeFormatter {

    fun formatTimestamp(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1_000L)
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatDurationSummary(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        if (safeMs == 0L) return "0 мин"
        val totalMinutes = safeMs / 60_000L
        if (totalMinutes == 0L) return "< 1 мин"
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours > 0L && minutes > 0L -> "$hours ч $minutes мин"
            hours > 0L -> "$hours ч"
            else -> "$minutes мин"
        }
    }

    fun formatRemainingLabel(remainingMs: Long, isCompleted: Boolean = false): String {
        if (isCompleted) return "Завершена"
        if (remainingMs <= 0L) return "Завершена"
        return "Осталось ${formatDurationSummary(remainingMs)}"
    }

    fun formatSpeed(speed: Float): String {
        val safeSpeed = if (speed.isFinite() && speed > 0f) speed else 1.0f
        val hundredths = (safeSpeed * 100f).roundToInt()
        val whole = hundredths / 100
        val frac = hundredths % 100
        return when {
            frac == 0 -> "$whole.0x"
            frac % 10 == 0 -> "$whole.${frac / 10}x"
            else -> String.format(Locale.US, "%.2fx", hundredths / 100f)
        }
    }

    fun formatPercent(fraction: Double): String {
        val safe = if (fraction.isFinite()) fraction.coerceIn(0.0, 1.0) else 0.0
        return "${(safe * 100.0).roundToInt()}%"
    }

    fun formatStepSeconds(stepMs: Long): Int =
        (stepMs.coerceAtLeast(1_000L).toDouble() / 1_000.0).roundToInt().coerceAtLeast(1)

    fun formatMinutesChip(ms: Long): String {
        val seconds = (ms.coerceAtLeast(0L).toDouble() / 1_000.0).roundToLong()
        return if (seconds >= 60L && seconds % 60L == 0L) {
            "${seconds / 60L} мин"
        } else {
            "${seconds} с"
        }
    }

    fun calculateRemainingAtSpeed(
        totalDurationMs: Long,
        elapsedTotalMs: Long,
        speed: Float,
    ): Long {
        val rawRemaining = (totalDurationMs.coerceAtLeast(0L) - elapsedTotalMs.coerceAtLeast(0L))
            .coerceAtLeast(0L)
        if (rawRemaining == 0L) return 0L
        val safeSpeed = if (speed.isFinite() && speed > 0f) speed.toDouble() else 1.0
        return (rawRemaining.toDouble() / safeSpeed).roundToLong().coerceAtLeast(0L)
    }

    fun isSameSpeed(a: Float, b: Float): Boolean = abs(a - b) < 0.005f
}
