package com.audiobook.player.desktop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.audiobook.player.desktop.di.DesktopContainer
import com.audiobook.player.desktop.player.AudioBackendStatus
import com.audiobook.player.desktop.scanner.DesktopScanResult
import com.audiobook.player.desktop.ui.common.DesktopCoverImage
import com.audiobook.player.desktop.ui.common.DesktopFileChoosers
import com.audiobook.player.desktop.ui.common.DesktopIcons
import com.audiobook.player.desktop.ui.library.DesktopLibraryScreen
import com.audiobook.player.desktop.ui.player.DesktopPlayerScreen
import com.audiobook.player.desktop.ui.settings.DesktopSettingsScreen
import com.audiobook.player.desktop.ui.theme.DesktopAudiobookTheme
import com.audiobook.player.domain.model.Bookmark
import com.audiobook.player.domain.model.SourceType
import com.audiobook.player.domain.model.UserSettings
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private enum class DesktopTab { LIBRARY, PLAYER, SETTINGS }

@Composable
fun DesktopApp(container: DesktopContainer) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by container.settingsRepository.observeSettings().collectAsState(initial = UserSettings())
    val books by container.bookRepository.observeBooks().collectAsState(initial = emptyList())
    val playerState by container.audioPlayer.state.collectAsState()
    val sleepTimer by container.audioPlayer.sleepTimer.collectAsState()
    val backendStatus by container.audioPlayer.backendStatus.collectAsState()

    val activeBookId = playerState.book?.id
    val bookmarksFlow = remember(activeBookId) {
        if (activeBookId != null) container.bookRepository.observeBookmarks(activeBookId) else flowOf(emptyList())
    }
    val bookmarks by bookmarksFlow.collectAsState(initial = emptyList())

    var currentTab by remember { mutableStateOf(DesktopTab.LIBRARY) }
    var isImporting by remember { mutableStateOf(false) }
    var importStatus by remember { mutableStateOf<String?>(null) }

    fun handleScanResult(result: DesktopScanResult, isRescan: Boolean) {
        scope.launch {
            when (result) {
                is DesktopScanResult.Success -> {
                    val data = result.data
                    if (isRescan) container.bookRepository.replaceBookContents(data.book, data.tracks, data.chapters)
                    else container.bookRepository.saveBook(data.book, data.tracks, data.chapters, data.initialProgress)
                    val skippedNote = if (data.skippedFiles.isNotEmpty()) " (пропущено: ${data.skippedFiles.size})" else ""
                    val prefix = if (isRescan) "Обновлена книга" else "Добавлена книга"
                    snackbarHostState.showSnackbar("$prefix: ${data.book.title}$skippedNote")
                }
                is DesktopScanResult.Empty -> snackbarHostState.showSnackbar(result.message)
                is DesktopScanResult.Error -> snackbarHostState.showSnackbar(result.message)
            }
        }
    }

    DesktopAudiobookTheme(themeMode = settings.themeMode) {
        Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (backendStatus is AudioBackendStatus.Missing) {
                    val missing = backendStatus as AudioBackendStatus.Missing
                    Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(missing.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                                Text(missing.instructions, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                            }
                            TextButton(onClick = { container.audioPlayer.checkBackend() }) { Text("Проверить снова") }
                        }
                    }
                }
                val errorMsg = playerState.errorMessage
                if (errorMsg != null) {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(errorMsg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
                            TextButton(onClick = { container.audioPlayer.clearError() }) { Text("Скрыть") }
                        }
                    }
                }

                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    NavigationRail {
                        Spacer(Modifier.height(12.dp))
                        NavigationRailItem(selected = currentTab == DesktopTab.LIBRARY, onClick = { currentTab = DesktopTab.LIBRARY }, icon = { Icon(DesktopIcons.Library, contentDescription = null) }, label = { Text("Библиотека") })
                        NavigationRailItem(selected = currentTab == DesktopTab.PLAYER, onClick = { currentTab = DesktopTab.PLAYER }, icon = { Icon(DesktopIcons.Headphones, contentDescription = null) }, label = { Text("Плеер") })
                        NavigationRailItem(selected = currentTab == DesktopTab.SETTINGS, onClick = { currentTab = DesktopTab.SETTINGS }, icon = { Icon(DesktopIcons.Settings, contentDescription = null) }, label = { Text("Настройки") })
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (currentTab) {
                            DesktopTab.LIBRARY -> DesktopLibraryScreen(
                                books = books,
                                activeBookId = activeBookId,
                                importStatus = importStatus,
                                isImporting = isImporting,
                                onImportFile = {
                                    scope.launch {
                                        val file = DesktopFileChoosers.pickAudioFile() ?: return@launch
                                        val existing = container.bookRepository.getBookByRootUri(file.canonicalFile.absolutePath)
                                        isImporting = true; importStatus = "Импорт файла ${file.name}..."
                                        val result = container.libraryScanner.importSingleFile(file, existing?.id, settings.defaultPlaybackSpeed)
                                        isImporting = false; importStatus = null
                                        handleScanResult(result, isRescan = existing != null)
                                    }
                                },
                                onImportFolder = {
                                    scope.launch {
                                        val folder = DesktopFileChoosers.pickAudioFolder() ?: return@launch
                                        val existing = container.bookRepository.getBookByRootUri(folder.canonicalFile.absolutePath)
                                        isImporting = true; importStatus = "Сканирование папки ${folder.name}..."
                                        val result = container.libraryScanner.importFolder(folder, existing?.id, settings.defaultPlaybackSpeed) { cur, total, name ->
                                            importStatus = "Сканирование $cur/$total: $name"
                                        }
                                        isImporting = false; importStatus = null
                                        handleScanResult(result, isRescan = existing != null)
                                    }
                                },
                                onOpenBook = { item -> scope.launch { container.audioPlayer.openBook(item.book.id, autoPlay = false); currentTab = DesktopTab.PLAYER } },
                                onRescanBook = { item ->
                                    scope.launch {
                                        isImporting = true; importStatus = "Пересканирование: ${item.book.title}..."
                                        val target = File(item.book.rootUri)
                                        val result = if (item.book.sourceType == SourceType.SINGLE_FILE) {
                                            container.libraryScanner.importSingleFile(target, item.book.id, item.book.playbackSpeed)
                                        } else {
                                            container.libraryScanner.importFolder(target, item.book.id, item.book.playbackSpeed)
                                        }
                                        isImporting = false; importStatus = null
                                        handleScanResult(result, isRescan = true)
                                    }
                                },
                                onDeleteBook = { item ->
                                    scope.launch {
                                        if (activeBookId == item.book.id) container.audioPlayer.pause()
                                        container.bookRepository.deleteBook(item.book.id)
                                        snackbarHostState.showSnackbar("Удалена книга: ${item.book.title}")
                                    }
                                },
                            )
                            DesktopTab.PLAYER -> DesktopPlayerScreen(
                                playerState = playerState, sleepTimer = sleepTimer, bookmarks = bookmarks, settings = settings,
                                onTogglePlayPause = { scope.launch { container.audioPlayer.togglePlayPause() } },
                                onSeekBy = { delta -> scope.launch { container.audioPlayer.seekBy(delta) } },
                                onSeekInChapter = { pos -> val ch = playerState.currentChapter ?: return@DesktopPlayerScreen; scope.launch { container.audioPlayer.seekTo(ch.trackId, ch.startMs + pos) } },
                                onPrevChapter = { scope.launch { container.audioPlayer.previousChapter() } },
                                onNextChapter = { scope.launch { container.audioPlayer.nextChapter() } },
                                onSelectChapter = { ch -> scope.launch { container.audioPlayer.seekToChapter(ch) } },
                                onSetSpeed = { speed -> scope.launch { container.audioPlayer.setSpeed(speed) } },
                                onSetSleepMinutes = { m -> container.audioPlayer.setSleepTimerMinutes(m) },
                                onSetSleepEndOfChapter = { container.audioPlayer.setSleepTimerEndOfChapter() },
                                onCancelSleep = { container.audioPlayer.cancelSleepTimer() },
                                onAddBookmark = { note ->
                                    val book = playerState.book ?: return@DesktopPlayerScreen
                                    val trackId = playerState.currentTrackId ?: return@DesktopPlayerScreen
                                    scope.launch {
                                        container.bookRepository.addBookmark(Bookmark(UUID.randomUUID().toString(), book.id, trackId, playerState.currentPositionMs, playerState.currentChapter?.title.orEmpty().ifBlank { "Глава" }, note, System.currentTimeMillis()))
                                        snackbarHostState.showSnackbar("Закладка сохранена")
                                    }
                                },
                                onSelectBookmark = { bm -> scope.launch { container.audioPlayer.seekTo(bm.trackId, bm.positionMs) } },
                                onDeleteBookmark = { bm -> scope.launch { container.bookRepository.deleteBookmark(bm.id) } },
                                onGoToLibrary = { currentTab = DesktopTab.LIBRARY },
                            )
                            DesktopTab.SETTINGS -> DesktopSettingsScreen(
                                settings = settings, libraryFilePath = container.paths.libraryFile.toString(), backendStatus = backendStatus,
                                onUpdateSettings = { updated -> scope.launch { container.settingsRepository.updateSettings(updated) } },
                                onRecheckBackend = { container.audioPlayer.checkBackend() },
                            )
                        }
                    }
                }

                if (currentTab != DesktopTab.PLAYER && playerState.book != null) {
                    val activeBook = playerState.book!!
                    HorizontalDivider()
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().clickable { currentTab = DesktopTab.PLAYER }) {
                        Column {
                            LinearProgressIndicator(progress = { playerState.progressFraction.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(3.dp))
                            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                DesktopCoverImage(activeBook.coverPath, activeBook.title, Modifier.size(40.dp), cornerRadius = 6.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(activeBook.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(playerState.currentChapter?.title.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { scope.launch { container.audioPlayer.seekBy(-settings.rewindStepMs) } }) { Icon(DesktopIcons.Replay, contentDescription = "Назад") }
                                IconButton(onClick = { scope.launch { container.audioPlayer.togglePlayPause() } }) { Icon(if (playerState.isPlaying) DesktopIcons.Pause else DesktopIcons.Play, contentDescription = "Воспроизвести/пауза") }
                                IconButton(onClick = { scope.launch { container.audioPlayer.seekBy(settings.forwardStepMs) } }) { Icon(DesktopIcons.Forward, contentDescription = "Вперёд") }
                                Spacer(Modifier.width(4.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
