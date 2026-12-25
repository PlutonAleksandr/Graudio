package com.audiobook.player.ui.library

import com.audiobook.player.data.scanner.SkippedFile
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.BookFilter
import com.audiobook.player.domain.model.BookStatus
import com.audiobook.player.domain.model.SourceType
import com.audiobook.player.ui.player.MiniPlayerUiState

data class BookCardUiState(
    val book: Book,
    val status: BookStatus,
    val progressFraction: Double,
    val progressPercentLabel: String,
    val remainingLabel: String,
    val statusLabel: String,
    val sourceLabel: String,
    val isUnavailable: Boolean,
) {
    val isDirectory: Boolean
        get() = book.sourceType == SourceType.DIRECTORY
}

data class ScanningState(
    val modeLabel: String,
    val scanned: Int = 0,
    val total: Int = 0,
    val currentFileName: String = "",
)

sealed interface LibraryDialogState {
    data object None : LibraryDialogState
    data object AddBookChoice : LibraryDialogState
    data class ConfirmDelete(val book: Book) : LibraryDialogState
    data class ConfirmRescan(val book: Book) : LibraryDialogState
    data class UnavailableBook(val book: Book) : LibraryDialogState
    data class SkippedFiles(
        val bookTitle: String,
        val skippedFiles: List<SkippedFile>,
    ) : LibraryDialogState
}

sealed interface LibraryEvent {
    data class ShowMessage(val message: String) : LibraryEvent
}

data class LibraryUiState(
    val books: List<BookCardUiState> = emptyList(),
    val totalBookCount: Int = 0,
    val selectedFilter: BookFilter = BookFilter.ALL,
    val searchQuery: String = "",
    val isSearchVisible: Boolean = false,
    val scanningState: ScanningState? = null,
    val miniPlayer: MiniPlayerUiState? = null,
    val dialogState: LibraryDialogState = LibraryDialogState.None,
    val isLoaded: Boolean = false,
)
