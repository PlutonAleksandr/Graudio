package com.audiobook.player.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.player.SleepTimerMode
import com.audiobook.player.ui.common.TimeFormatter
import com.audiobook.player.ui.sheets.BookmarksSheet
import com.audiobook.player.ui.sheets.ChaptersSheet
import com.audiobook.player.ui.sheets.SleepTimerSheet
import com.audiobook.player.ui.sheets.SpeedSheet
import kotlinx.coroutines.flow.Flow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    uiState: PlayerUiState,
    events: Flow<PlayerEvent>,
    onNavigateBack: () -> Unit,
    onPlayPause: () -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onRewind: () -> Unit,
    onForward: () -> Unit,
    onSeekToChapterPosition: (Long) -> Unit,
    onOpenSheet: (ActivePlayerSheet) -> Unit,
    onDismissSheet: () -> Unit,
    onSelectChapter: (Chapter) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onSelectSleepTimer: (SleepTimerMode) -> Unit,
    onAddBookmark: (String) -> Unit,
    onSelectBookmark: (BookmarkItemUi) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onDismissError: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                is PlayerEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = "Сейчас играет",
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Назад в библиотеку",
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        when {
            uiState.isLoading && !uiState.hasActiveBook -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            !uiState.hasActiveBook -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = uiState.errorMessage ?: "Книга не выбрана",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = onNavigateBack) {
                        Text("Вернуться в библиотеку")
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (uiState.errorMessage != null) {
                        PlayerErrorBanner(
                            message = uiState.errorMessage,
                            onDismiss = onDismissError,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    PlayerCoverAndInfo(
                        bookTitle = uiState.bookTitle,
                        bookAuthor = uiState.bookAuthor,
                        volumeName = uiState.currentVolumeName,
                        chapterTitle = uiState.currentChapterTitle,
                        coverPath = uiState.coverPath,
                    )
                    Spacer(modifier = Modifier.height(26.dp))

                    ChapterSeekSection(
                        chapterId = uiState.currentChapterId,
                        chapterPositionMs = uiState.chapterPositionMs,
                        chapterDurationMs = uiState.chapterDurationMs,
                        progressFraction = uiState.progressFraction,
                        remainingMs = uiState.remainingMs,
                        isCompleted = uiState.isCompleted,
                        playbackSpeed = uiState.playbackSpeed,
                        onSeekToChapterPosition = onSeekToChapterPosition,
                    )
                    Spacer(modifier = Modifier.height(22.dp))

                    TransportControlsRow(
                        isPlaying = uiState.isPlaying,
                        isBuffering = uiState.isBuffering,
                        rewindStepMs = uiState.rewindStepMs,
                        forwardStepMs = uiState.forwardStepMs,
                        hasPreviousChapter = uiState.hasPreviousChapter,
                        hasNextChapter = uiState.hasNextChapter,
                        onPreviousChapter = onPreviousChapter,
                        onRewind = onRewind,
                        onPlayPause = onPlayPause,
                        onForward = onForward,
                        onNextChapter = onNextChapter,
                    )

                    Spacer(modifier = Modifier.weight(1f, fill = true))
                    Spacer(modifier = Modifier.height(24.dp))

                    PlayerBottomToolbar(
                        playbackSpeed = uiState.playbackSpeed,
                        sleepTimerMode = uiState.sleepTimerMode,
                        sleepTimerRemainingMs = uiState.sleepTimerRemainingMs,
                        bookmarksCount = uiState.bookmarks.size,
                        onSpeedClick = { onOpenSheet(ActivePlayerSheet.SPEED) },
                        onSleepTimerClick = { onOpenSheet(ActivePlayerSheet.SLEEP_TIMER) },
                        onChaptersClick = { onOpenSheet(ActivePlayerSheet.CHAPTERS) },
                        onBookmarksClick = { onOpenSheet(ActivePlayerSheet.BOOKMARKS) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }

    when (uiState.activeSheet) {
        ActivePlayerSheet.CHAPTERS -> ChaptersSheet(
            sections = uiState.chapterSections,
            currentChapterId = uiState.currentChapterId,
            onSelectChapter = onSelectChapter,
            onDismiss = onDismissSheet,
        )

        ActivePlayerSheet.BOOKMARKS -> BookmarksSheet(
            bookmarks = uiState.bookmarks,
            currentChapterTitle = uiState.currentChapterTitle,
            currentTimeLabel = TimeFormatter.formatTimestamp(uiState.chapterPositionMs),
            onAddBookmark = onAddBookmark,
            onSelectBookmark = onSelectBookmark,
            onDeleteBookmark = onDeleteBookmark,
            onDismiss = onDismissSheet,
        )

        ActivePlayerSheet.SPEED -> SpeedSheet(
            currentSpeed = uiState.playbackSpeed,
            remainingMs = uiState.remainingMs,
            isCompleted = uiState.isCompleted,
            onSpeedChange = onSpeedChange,
            onDismiss = onDismissSheet,
        )

        ActivePlayerSheet.SLEEP_TIMER -> SleepTimerSheet(
            activeMode = uiState.sleepTimerMode,
            remainingMs = uiState.sleepTimerRemainingMs,
            isFadingOut = uiState.sleepTimerIsFadingOut,
            hasActiveChapter = uiState.currentChapterId != null,
            onSelectMode = onSelectSleepTimer,
            onDismiss = onDismissSheet,
        )

        ActivePlayerSheet.NONE -> Unit
    }
}
