package com.audiobook.player.di

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import com.audiobook.player.data.cover.CoverCacheManager
import com.audiobook.player.data.db.AppDatabase
import com.audiobook.player.data.repository.BookRepositoryImpl
import com.audiobook.player.data.repository.SettingsRepositoryImpl
import com.audiobook.player.data.scanner.AudioMetadataReader
import com.audiobook.player.data.scanner.Mp4ChapterParser
import com.audiobook.player.data.scanner.SafAccessChecker
import com.audiobook.player.data.scanner.SafLibraryScanner
import com.audiobook.player.domain.logic.ChapterBuilder
import com.audiobook.player.domain.logic.NaturalSort
import com.audiobook.player.domain.logic.SmartRewindPolicy
import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.repository.BookRepository
import com.audiobook.player.domain.repository.SettingsRepository
import com.audiobook.player.player.PlaybackController
import com.audiobook.player.ui.common.viewModelFactory
import com.audiobook.player.ui.library.LibraryViewModel
import com.audiobook.player.ui.player.PlayerViewModel
import com.audiobook.player.ui.settings.SettingsViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(context: Context) {
    val applicationContext: Context = context.applicationContext
    val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    val naturalSort: NaturalSort = NaturalSort()
    val chapterBuilder: ChapterBuilder = ChapterBuilder()
    val timelineCalculator: TimelineCalculator = TimelineCalculator()
    val smartRewindPolicy: SmartRewindPolicy = SmartRewindPolicy()
    val mp4ChapterParser: Mp4ChapterParser = Mp4ChapterParser()

    val database: AppDatabase by lazy {
        AppDatabase.build(applicationContext)
    }

    val coverCacheManager: CoverCacheManager by lazy {
        CoverCacheManager(
            context = applicationContext,
            ioDispatcher = ioDispatcher,
        )
    }

    val audioMetadataReader: AudioMetadataReader by lazy {
        AudioMetadataReader(
            context = applicationContext,
            ioDispatcher = ioDispatcher,
        )
    }

    val safLibraryScanner: SafLibraryScanner by lazy {
        SafLibraryScanner(
            context = applicationContext,
            metadataReader = audioMetadataReader,
            mp4ChapterParser = mp4ChapterParser,
            coverCacheManager = coverCacheManager,
            naturalSort = naturalSort,
            chapterBuilder = chapterBuilder,
            timelineCalculator = timelineCalculator,
            ioDispatcher = ioDispatcher,
        )
    }

    val safAccessChecker: SafAccessChecker by lazy {
        SafAccessChecker(
            context = applicationContext,
            ioDispatcher = ioDispatcher,
        )
    }

    val bookRepository: BookRepository by lazy {
        BookRepositoryImpl(
            database = database,
            timelineCalculator = timelineCalculator,
            coverCacheManager = coverCacheManager,
            ioDispatcher = ioDispatcher,
        )
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepositoryImpl(
            dataStore = SettingsRepositoryImpl.createDataStore(applicationContext),
            ioDispatcher = ioDispatcher,
        )
    }

    val playbackController: PlaybackController by lazy {
        PlaybackController(
            context = applicationContext,
            bookRepository = bookRepository,
            settingsRepository = settingsRepository,
            timelineCalculator = timelineCalculator,
            smartRewindPolicy = smartRewindPolicy,
            ioDispatcher = ioDispatcher,
            mainDispatcher = mainDispatcher,
        )
    }

    fun createLibraryViewModelFactory(): ViewModelProvider.Factory = viewModelFactory {
        LibraryViewModel(
            bookRepository = bookRepository,
            settingsRepository = settingsRepository,
            safLibraryScanner = safLibraryScanner,
            playbackController = playbackController,
            checkBookAccessible = safAccessChecker::isBookAccessible,
            ioDispatcher = ioDispatcher,
        )
    }

    fun createPlayerViewModelFactory(): ViewModelProvider.Factory = viewModelFactory {
        PlayerViewModel(
            playbackController = playbackController,
            bookRepository = bookRepository,
            settingsRepository = settingsRepository,
            timelineCalculator = timelineCalculator,
        )
    }

    fun createSettingsViewModelFactory(): ViewModelProvider.Factory = viewModelFactory {
        SettingsViewModel(
            settingsRepository = settingsRepository,
        )
    }
}
