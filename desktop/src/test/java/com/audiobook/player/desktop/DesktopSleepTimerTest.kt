package com.audiobook.player.desktop

import com.audiobook.player.desktop.player.DesktopSleepTimer
import com.audiobook.player.desktop.player.DesktopSleepTimerMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopSleepTimerTest {

    @Test
    fun endOfChapterExpiresOnceOnBoundary() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            var expiredCount = 0
            val timer = DesktopSleepTimer(scope, onExpired = { expiredCount++ })
            timer.startEndOfChapter()
            assertEquals(DesktopSleepTimerMode.EndOfChapter, timer.mode.value)
            assertTrue(timer.onChapterBoundaryReached())
            assertEquals(1, expiredCount)
            assertEquals(DesktopSleepTimerMode.Off, timer.mode.value)
            assertFalse(timer.onChapterBoundaryReached())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun cancelResetsToOff() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val timer = DesktopSleepTimer(scope, onExpired = {})
            timer.startEndOfChapter()
            timer.cancel()
            assertEquals(DesktopSleepTimerMode.Off, timer.mode.value)
        } finally {
            scope.cancel()
        }
    }
}
