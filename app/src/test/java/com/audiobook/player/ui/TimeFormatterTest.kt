package com.audiobook.player.ui

import com.audiobook.player.ui.common.TimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeFormatterTest {

    @Test
    fun formatTimestamp_handlesMinutesHoursAndNegative() {
        assertEquals("0:00", TimeFormatter.formatTimestamp(-500L))
        assertEquals("0:00", TimeFormatter.formatTimestamp(0L))
        assertEquals("4:05", TimeFormatter.formatTimestamp(245_000L))
        assertEquals("1:02:03", TimeFormatter.formatTimestamp(3_723_000L))
    }

    @Test
    fun formatDurationSummary_formatsReadableRussianUnits() {
        assertEquals("0 мин", TimeFormatter.formatDurationSummary(0L))
        assertEquals("< 1 мин", TimeFormatter.formatDurationSummary(30_000L))
        assertEquals("45 мин", TimeFormatter.formatDurationSummary(45 * 60_000L))
        assertEquals("2 ч", TimeFormatter.formatDurationSummary(120 * 60_000L))
        assertEquals("3 ч 15 мин", TimeFormatter.formatDurationSummary((3 * 60 + 15) * 60_000L))
    }

    @Test
    fun formatRemainingLabel_handlesCompletedAndActive() {
        assertEquals("Завершена", TimeFormatter.formatRemainingLabel(0L))
        assertEquals("Завершена", TimeFormatter.formatRemainingLabel(5_000L, isCompleted = true))
        assertEquals("Осталось 1 ч 5 мин", TimeFormatter.formatRemainingLabel(65 * 60_000L))
    }

    @Test
    fun formatSpeed_andComparison_workProperly() {
        assertEquals("1.0x", TimeFormatter.formatSpeed(1.0f))
        assertEquals("1.5x", TimeFormatter.formatSpeed(1.5f))
        assertEquals("1.25x", TimeFormatter.formatSpeed(1.25f))
        assertEquals("2.5x", TimeFormatter.formatSpeed(2.50f))
        assertEquals("1.0x", TimeFormatter.formatSpeed(Float.NaN))
        assertTrue(TimeFormatter.isSameSpeed(1.25f, 1.251f))
        assertFalse(TimeFormatter.isSameSpeed(1.25f, 1.30f))
    }

    @Test
    fun formatPercent_clampsRange() {
        assertEquals("0%", TimeFormatter.formatPercent(-0.2))
        assertEquals("42%", TimeFormatter.formatPercent(0.42))
        assertEquals("100%", TimeFormatter.formatPercent(1.5))
    }

    @Test
    fun formatMinutesChip_andStepSeconds_formatCleanly() {
        assertEquals(15, TimeFormatter.formatStepSeconds(15_000L))
        assertEquals("1 мин", TimeFormatter.formatMinutesChip(60_000L))
        assertEquals("5 мин", TimeFormatter.formatMinutesChip(300_000L))
        assertEquals("30 с", TimeFormatter.formatMinutesChip(30_000L))
    }
}
