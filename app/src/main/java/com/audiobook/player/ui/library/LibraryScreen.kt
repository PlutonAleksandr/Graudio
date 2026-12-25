package com.audiobook.player.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.BookFilter
import com.audiobook.player.domain.model.SourceType
import com.audiobook.player.ui.player.MiniPlayerBar
import kotlinx.coroutines.flow.Flow

@Composable
fun LibraryScreen(
    uiState: LibraryUiState,
    events: Flow<LibraryEvent>,
    onSearchQueryChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onFilterSelect: (BookFilter) -> Unit,
    onBookClick: (String) -> Unit,
    onMiniPlayerClick: () -> Unit,
    onMiniPlayerPlayPause: () -> Unit,
    onOpenSettings: () -> Unit,
    onShowAddDialog: () -> Unit,
    onDismissDialog: () -> Unit,
    onAddFileClick: () -> Unit,
    onAddFolderClick: () -> Unit,
    onRequestRescan: (Book) -> Unit,
    onConfirmRescan: () -> Unit,
    onRequestDelete: (Book) -> Unit,
    onConfirmDelete: () -> Unit,
    onUnavailableBookClick: (Book) -> Unit,
    onRebindFile: (String) -> Unit,
    onRebindFolder: (String) -> Unit,
    onCancelScan: () -> Unit,
    onRefreshAccessibility: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                is LibraryEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshAccessibility()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            LibraryTopBar(
                isSearchVisible = uiState.isSearchVisible,
                onToggleSearch = onToggleSearch,
                onOpenSettings = onOpenSettings,
            )
        },
        floatingActionButton = {
            AddBookFab(onClick = onShowAddDialog)
        },
        bottomBar = {
            uiState.miniPlayer?.let { miniPlayerState ->
                MiniPlayerBar(
                    state = miniPlayerState,
                    onClick = onMiniPlayerClick,
                    onPlayPauseClick = onMiniPlayerPlayPause,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LibrarySearchSection(
                visible = uiState.isSearchVisible,
                query = uiState.searchQuery,
                onQueryChange = onSearchQueryChange,
            )
            LibraryFilterRow(
                selectedFilter = uiState.selectedFilter,
                onFilterSelect = onFilterSelect,
            )
            uiState.scanningState?.let { scanning ->
                ScanningProgressBanner(
                    state = scanning,
                    onCancel = onCancelScan,
                )
            }

            if (uiState.isLoaded && uiState.books.isEmpty()) {
                LibraryEmptyState(
                    totalBookCount = uiState.totalBookCount,
                    searchQuery = uiState.searchQuery,
                    selectedFilter = uiState.selectedFilter,
                    onAddFile = onAddFileClick,
                    onAddFolder = onAddFolderClick,
                    onResetFilters = {
                        onFilterSelect(BookFilter.ALL)
                        if (uiState.searchQuery.isNotEmpty()) onSearchQueryChange("")
                    },
                    modifier = Modifier.weight(1f),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = 92.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(
                        items = uiState.books,
                        key = { it.book.id },
                    ) { item ->
                        BookCard(
                            item = item,
                            onClick = { onBookClick(item.book.id) },
                            onUnavailableClick = { onUnavailableBookClick(item.book) },
                            onRescanClick = { onRequestRescan(item.book) },
                            onRebindClick = {
                                if (item.isDirectory) {
                                    onRebindFolder(item.book.id)
                                } else {
                                    onRebindFile(item.book.id)
                                }
                            },
                            onDeleteClick = { onRequestDelete(item.book) },
                        )
                    }
                }
            }
        }
    }

    when (val dialog = uiState.dialogState) {
        LibraryDialogState.None -> Unit
        LibraryDialogState.AddBookChoice -> AddBookChoiceSheet(
            onAddFile = onAddFileClick,
            onAddFolder = onAddFolderClick,
            onDismiss = onDismissDialog,
        )
        is LibraryDialogState.ConfirmDelete -> DeleteBookDialog(
            book = dialog.book,
            onConfirm = onConfirmDelete,
            onDismiss = onDismissDialog,
        )
        is LibraryDialogState.ConfirmRescan -> RescanBookDialog(
            book = dialog.book,
            onConfirm = onConfirmRescan,
            onDismiss = onDismissDialog,
        )
        is LibraryDialogState.UnavailableBook -> UnavailableBookDialog(
            book = dialog.book,
            onRebind = {
                if (dialog.book.sourceType == SourceType.DIRECTORY) {
                    onRebindFolder(dialog.book.id)
                } else {
                    onRebindFile(dialog.book.id)
                }
            },
            onDelete = { onRequestDelete(dialog.book) },
            onDismiss = onDismissDialog,
        )
        is LibraryDialogState.SkippedFiles -> SkippedFilesDialog(
            bookTitle = dialog.bookTitle,
            skippedFiles = dialog.skippedFiles,
            onDismiss = onDismissDialog,
        )
    }
}
