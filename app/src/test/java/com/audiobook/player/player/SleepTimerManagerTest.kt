package com.audiobook.player.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SleepTimerManagerTest {

    @Test
    fun timedModeCountsDownAndFadesOverLastTenSeconds() = runTest {
        val events = mutableListOf<String>()
        val volumes = mutableListOf<Float>()
        var pauseCount = 0

        val manager = SleepTimerManager(
            scope = this,
            onPause = {
                pauseCount++
                events.add("pause")
            },
            onSetVolume = { volume ->
                volumes.add(volume)
                events.add("vol:$volume")
            },
            fadeOutDurationMs = 10_000L,
            tickIntervalMs = 1_000L,
            clock = { testScheduler.currentTime },
        )

        manager.startTimed(15_000L)
        runCurrent()

        assertTrue(manager.state.value.isActive)
        assertEquals(15_000L, manager.state.value.remainingMs)
        assertFalse(manager.state.value.isFadingOut)
        assertTrue(volumes.isEmpty())

        advanceTimeBy(4_000L)
        runCurrent()
        assertEquals(11_000L, manager.state.value.remainingMs)
        assertFalse(manager.state.value.isFadingOut)
        assertTrue(volumes.isEmpty())

        // Entering the last 10 seconds starts fade-out.
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(10_000L, manager.state.value.remainingMs)
        assertTrue(manager.state.value.isFadingOut)
        assertEquals(1.0f, volumes.last(), 0.001f)

        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(5_000L, manager.state.value.remainingMs)
        assertTrue(manager.state.value.isFadingOut)
        assertEquals(0.5f, volumes.last(), 0.001f)

        advanceTimeBy(4_000L)
        runCurrent()
        assertEquals(1_000L, manager.state.value.remainingMs)
        assertEquals(0.1f, volumes.last(), 0.001f)
        assertEquals(0, pauseCount)

        // Completion pauses first and restores volume to 1.0f.
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(1, pauseCount)
        assertFalse(manager.state.value.isActive)
        assertEquals(SleepTimerMode.Off, manager.state.value.mode)
        assertNull(manager.state.value.remainingMs)
        assertFalse(manager.state.value.isFadingOut)
        assertEquals(1.0f, volumes.last(), 0.001f)
        assertEquals(listOf("pause", "vol:1.0"), events.takeLast(2))

        // Verify monotonicity of fade-out volumes before the final restoration.
        val fadeVolumes = volumes.dropLast(1)
        assertTrue(fadeVolumes.size >= 10)
        for (i in 1 until fadeVolumes.size) {
            assertTrue(fadeVolumes[i] <= fadeVolumes[i - 1])
        }
    }

    @Test
    fun shortTimedDurationFadesSmoothlyFromFullVolume() = runTest {
        val volumes = mutableListOf<Float>()
        var pauseCount = 0

        val manager = SleepTimerManager(
            scope = this,
            onPause = { pauseCount++ },
            onSetVolume = { volumes.add(it) },
            fadeOutDurationMs = 10_000L,
            tickIntervalMs = 1_000L,
            clock = { testScheduler.currentTime },
        )

        manager.startTimed(4_000L)
        runCurrent()
        assertEquals(1.0f, volumes.first(), 0.001f)

        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(0.5f, volumes.last(), 0.001f)

        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(1, pauseCount)
        assertEquals(1.0f, volumes.last(), 0.001f)
        assertFalse(manager.state.value.isActive)
    }

    @Test
    fun cancelDuringFadeOutRestoresVolumeAndDoesNotPause() = runTest {
        val volumes = mutableListOf<Float>()
        var pauseCount = 0

        val manager = SleepTimerManager(
            scope = this,
            onPause = { pauseCount++ },
            onSetVolume = { volumes.add(it) },
            fadeOutDurationMs = 10_000L,
            tickIntervalMs = 1_000L,
            clock = { testScheduler.currentTime },
        )

        manager.startTimed(12_000L)
        advanceTimeBy(7_000L)
        runCurrent()
        assertTrue(manager.state.value.isFadingOut)
        assertEquals(0.5f, volumes.last(), 0.001f)

        manager.cancel()
        assertEquals(0, pauseCount)
        assertFalse(manager.state.value.isActive)
        assertNull(manager.state.value.remainingMs)
        assertFalse(manager.state.value.isFadingOut)
        assertEquals(1.0f, volumes.last(), 0.001f)

        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(0, pauseCount)
    }

    @Test
    fun endOfChapterModeFadesWithSpeedAndPausesOnChapterTransitionOrEnd() = runTest {
        val events = mutableListOf<String>()
        val volumes = mutableListOf<Float>()
        var pauseCount = 0

        val manager = SleepTimerManager(
            scope = this,
            onPause = {
                pauseCount++
                events.add("pause")
            },
            onSetVolume = { volume ->
                volumes.add(volume)
                events.add("vol:$volume")
            },
            fadeOutDurationMs = 10_000L,
            tickIntervalMs = 500L,
            clock = { testScheduler.currentTime },
        )

        manager.setMode(
            mode = SleepTimerMode.EndOfChapter,
            currentChapterId = "ch_1",
            chapterRemainingMs = 30_000L,
        )
        assertTrue(manager.state.value.isEndOfChapter)
        assertEquals(30_000L, manager.state.value.remainingMs)
        assertFalse(manager.state.value.isFadingOut)

        // At 1.5x speed, 15s audio remaining equals 10s wall-time remaining -> enters fade-out.
        manager.onPlaybackProgress(
            chapterId = "ch_1",
            chapterRemainingMs = 15_000L,
            playbackSpeed = 1.5f,
            isPlaying = true,
        )
        assertTrue(manager.state.value.isFadingOut)
        assertEquals(10_000L, manager.state.value.remainingMs)
        assertEquals(1.0f, volumes.last(), 0.001f)

        manager.onPlaybackProgress(
            chapterId = "ch_1",
            chapterRemainingMs = 7_500L,
            playbackSpeed = 1.5f,
            isPlaying = true,
        )
        assertEquals(5_000L, manager.state.value.remainingMs)
        assertEquals(0.5f, volumes.last(), 0.001f)

        // Crossing into the next chapter triggers pause and volume restore.
        manager.onPlaybackProgress(
            chapterId = "ch_2",
            chapterRemainingMs = 60_000L,
            playbackSpeed = 1.5f,
            isPlaying = true,
        )
        assertEquals(1, pauseCount)
        assertFalse(manager.state.value.isActive)
        assertEquals(listOf("pause", "vol:1.0"), events.takeLast(2))

        // Arming again and finishing via onChapterEnded.
        manager.startEndOfChapter(chapterId = "ch_2", remainingMs = 20_000L)
        manager.onPlaybackProgress(
            chapterId = "ch_2",
            chapterRemainingMs = 3_000L,
            playbackSpeed = 1.0f,
            isPlaying = true,
        )
        assertEquals(0.3f, volumes.last(), 0.001f)
        manager.onChapterEnded("ch_2")
        assertEquals(2, pauseCount)
        assertFalse(manager.state.value.isActive)
        assertEquals(1.0f, volumes.last(), 0.001f)
    }

    @Test
    fun restartingTimerCancelsPreviousTimerWithoutDoublePause() = runTest {
        var pauseCount = 0
        val manager = SleepTimerManager(
            scope = this,
            onPause = { pauseCount++ },
            onSetVolume = {},
            fadeOutDurationMs = 10_000L,
            tickIntervalMs = 500L,
            clock = { testScheduler.currentTime },
        )

        manager.startTimed(10_000L)
        advanceTimeBy(6_000L)
        runCurrent()

        manager.startTimed(20_000L)
        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(0, pauseCount)
        assertEquals(10_000L, manager.state.value.remainingMs)

        advanceTimeBy(10_000L)
        runCurrent()
        assertEquals(1, pauseCount)
        assertFalse(manager.state.value.isActive)
    }
}
