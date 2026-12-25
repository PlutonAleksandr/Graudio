package com.audiobook.player.desktop.di

import com.audiobook.player.data.scanner.Mp4ChapterParser
import com.audiobook.player.desktop.data.DesktopBookRepository
import com.audiobook.player.desktop.data.DesktopDataPaths
import com.audiobook.player.desktop.data.DesktopJsonStore
import com.audiobook.player.desktop.data.DesktopSettingsRepository
import com.audiobook.player.desktop.player.DesktopAudioPlayer
import com.audiobook.player.desktop.player.MpvDesktopAudioPlayer
import com.audiobook.player.desktop.scanner.DesktopLibraryScanner
import com.audiobook.player.desktop.scanner.FfprobeAudioProbe
import com.audiobook.player.domain.logic.ChapterBuilder
import com.audiobook.player.domain.logic.NaturalSort
import com.audiobook.player.domain.logic.SmartRewindPolicy
import com.audiobook.player.domain.logic.TimelineCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

class DesktopContainer(
    val paths: DesktopDataPaths = DesktopDataPaths.resolveDefault(),
) {
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val naturalSort: NaturalSort = NaturalSort()
    val chapterBuilder: ChapterBuilder = ChapterBuilder()
    val timelineCalculator: TimelineCalculator = TimelineCalculator()
    val smartRewindPolicy: SmartRewindPolicy = SmartRewindPolicy()
    val mp4ChapterParser: Mp4ChapterParser = Mp4ChapterParser()

    val jsonStore: DesktopJsonStore = DesktopJsonStore(paths.libraryFile)
    val bookRepository: DesktopBookRepository = DesktopBookRepository(jsonStore, timelineCalculator)
    val settingsRepository: DesktopSettingsRepository = DesktopSettingsRepository(jsonStore)

    val libraryScanner: DesktopLibraryScanner = DesktopLibraryScanner(
        audioProbe = FfprobeAudioProbe(),
        mp4ChapterParser = mp4ChapterParser,
        naturalSort = naturalSort,
        chapterBuilder = chapterBuilder,
        timelineCalculator = timelineCalculator,
    )

    val audioPlayer: DesktopAudioPlayer = MpvDesktopAudioPlayer(
        bookRepository = bookRepository,
        settingsRepository = settingsRepository,
        scope = scope,
        timelineCalculator = timelineCalculator,
        smartRewindPolicy = smartRewindPolicy,
    )

    fun close() {
        runCatching {
            runBlocking {
                audioPlayer.release()
            }
        }
        scope.cancel()
    }
}
