package com.audiobook.player.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.audiobook.player.data.scanner.SafLibraryScanner
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.BookFilter
import com.audiobook.player.domain.model.BookStatus
import com.audiobook.player.domain.model.BookWithProgress
import com.audiobook.player.domain.model.PlayerState
import com.audiobook.player.domain.model.SourceType
import com.audiobook.player.domain.repository.BookRepository
import com.audiobook.player.domain.repository.SettingsRepository
import com.audiobook.player.player.PlaybackController
import com.audiobook.player.ui.common.TimeFormatter
import com.audiobook.player.ui.navigation.SafPickerResult
import com.audiobook.player.ui.player.MiniPlayerUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val bookRepository: BookRepository,
    settingsRepository: SettingsRepository,
    safLibraryScanner: SafLibraryScanner,
    private val playbackController: PlaybackController,
    private val checkBookAccessible: suspend (Book) -> Boolean,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val importCoordinator = LibraryImportCoordinator(
        bookRepository = bookRepository,
        settingsRepository = settingsRepository,
        safLibraryScanner = safLibraryScanner,
    )

    private val selectedFilter = MutableStateFlow(BookFilter.ALL)
    private val searchQuery = MutableStateFlow("")
    private val isSearchVisible = MutableStateFlow(false)
    private val scanningState = MutableStateFlow<ScanningState?>(null)
    private val dialogState = MutableStateFlow<LibraryDialogState>(LibraryDialogState.None)
    private val unavailableBookIds = MutableStateFlow<Set<String>>(emptySet())

    private val _events = Channel<LibraryEvent>(Channel.BUFFERED)
    val events: Flow<LibraryEvent> = _events.receiveAsFlow()

    private var scanJob: Job? = null
    private var accessibilityJob: Job? = null
    private var latestBooks: List<Book> = emptyList()

    private data class ControlsState(
        val filter: BookFilter,
        val query: String,
        val searchVisible: Boolean,
        val scanning: ScanningState?,
        val dialog: LibraryDialogState,
        val unavailableIds: Set<String>,
    )

    private val controlsState: Flow<ControlsState> = combine(
        selectedFilter,
        searchQuery,
        isSearchVisible,
        scanningState,
        combine(dialogState, unavailableBookIds) { dialog, unavailable -> dialog to unavailable },
    ) { filter, query, searchVisible, scanning, (dialog, unavailable) ->
        ControlsState(filter, query, searchVisible, scanning, dialog, unavailable)
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        bookRepository.observeBooks(),
        playbackController.playerState,
        controlsState,
    ) { books, playerState, controls ->
        buildUiState(books, playerState, controls)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LibraryUiState(),
    )

    init {
        viewModelScope.launch {
            bookRepository.observeBooks()
                .map { items -> items.map { it.book } }
                .distinctUntilChanged { old, new -> old.map(::uriKey) == new.map(::uriKey) }
                .collect { books ->
                    latestBooks = books
                    checkBooksAccessibility(books)
                }
        }
    }

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onToggleSearch() {
        val next = !isSearchVisible.value
        isSearchVisible.value = next
        if (!next) searchQuery.value = ""
    }

    fun onFilterSelect(filter: BookFilter) {
        selectedFilter.value = filter
    }

    fun onShowAddDialog() {
        dialogState.value = LibraryDialogState.AddBookChoice
    }

    fun onDismissDialog() {
        dialogState.value = LibraryDialogState.None
    }

    fun onRequestRescan(book: Book) {
        dialogState.value = LibraryDialogState.ConfirmRescan(book)
    }

    fun onConfirmRescan() {
        val target = (dialogState.value as? LibraryDialogState.ConfirmRescan)?.book ?: return
        dialogState.value = LibraryDialogState.None
        launchScan {
            importCoordinator.rescanExisting(target) { scanningState.value = it }
        }
    }

    fun onRequestDelete(book: Book) {
        dialogState.value = LibraryDialogState.ConfirmDelete(book)
    }

    fun onConfirmDelete() {
        val target = (dialogState.value as? LibraryDialogState.ConfirmDelete)?.book ?: return
        dialogState.value = LibraryDialogState.None
        viewModelScope.launch {
            val activeState = playbackController.playerState.value
            if (activeState.book?.id == target.id) {
                playbackController.pause()
                if (activeState.isPlaying) delay(120L)
            }
            bookRepository.deleteBook(target.id)
            unavailableBookIds.value = unavailableBookIds.value - target.id
            sendMessage("Книга «${target.title}» удалена из библиотеки")
        }
    }

    fun onUnavailableBookClick(book: Book) {
        dialogState.value = LibraryDialogState.UnavailableBook(book)
    }

    fun onToggleMiniPlayerPlayPause() {
        playbackController.togglePlayPause()
    }

    fun onCancelScan() {
        scanJob?.cancel()
        scanJob = null
        scanningState.value = null
        sendMessage("Сканирование отменено")
    }

    fun refreshAccessibility() {
        checkBooksAccessibility(latestBooks)
    }

    fun handleSafResult(result: SafPickerResult) {
        if (result.permissionWarning) {
            sendMessage("Система не выдала постоянный доступ — может потребоваться перепривязка")
        }
        when (result) {
            is SafPickerResult.AddFile -> launchScan {
                importCoordinator.importNew(result.uri, isFolder = false) { scanningState.value = it }
            }
            is SafPickerResult.AddFolder -> launchScan {
                importCoordinator.importNew(result.uri, isFolder = true) { scanningState.value = it }
            }
            is SafPickerResult.RebindFile -> launchScan {
                importCoordinator.rebindExisting(
                    result.bookId,
                    result.uri,
                    isFolder = false,
                ) { scanningState.value = it }
            }
            is SafPickerResult.RebindFolder -> launchScan {
                importCoordinator.rebindExisting(
                    result.bookId,
                    result.uri,
                    isFolder = true,
                ) { scanningState.value = it }
            }
        }
    }

    private fun launchScan(block: suspend () -> ImportOutcome) {
        if (scanJob?.isActive == true) {
            sendMessage("Дождитесь завершения текущего сканирования")
            return
        }
        scanJob = viewModelScope.launch {
            try {
                applyOutcome(block())
            } catch (e: CancellationException) {
                throw e
            } finally {
                scanningState.value = null
                scanJob = null
            }
        }
    }

    private fun applyOutcome(outcome: ImportOutcome) {
        outcome.markUnavailableBookId?.let { id ->
            unavailableBookIds.value = unavailableBookIds.value + id
        }
        outcome.clearUnavailableBookId?.let { id ->
            unavailableBookIds.value = unavailableBookIds.value - id
        }
        outcome.skippedFilesDialog?.let { (title, files) ->
            dialogState.value = LibraryDialogState.SkippedFiles(title, files)
        }
        sendMessage(outcome.message)
    }

    private fun checkBooksAccessibility(books: List<Book>) {
        accessibilityJob?.cancel()
        if (books.isEmpty()) {
            unavailableBookIds.value = emptySet()
            return
        }
        accessibilityJob = viewModelScope.launch(ioDispatcher) {
            val missing = mutableSetOf<String>()
            for (book in books) {
                ensureActive()
                if (!checkBookAccessible(book)) missing.add(book.id)
            }
            unavailableBookIds.value = missing
        }
    }

    private fun buildUiState(
        books: List<BookWithProgress>,
        playerState: PlayerState,
        controls: ControlsState,
    ): LibraryUiState {
        val normalizedQuery = controls.query.trim()
        val filteredCards = books
            .filter { controls.filter.matches(it.status) }
            .filter { item ->
                normalizedQuery.isEmpty() ||
                    item.book.title.contains(normalizedQuery, ignoreCase = true) ||
                    item.book.author.contains(normalizedQuery, ignoreCase = true)
            }
            .map { item -> mapBookCard(item, item.book.id in controls.unavailableIds) }

        val activeBook = playerState.book
        val miniPlayer = if (activeBook != null && books.any { it.book.id == activeBook.id }) {
            MiniPlayerUiState(
                bookId = activeBook.id,
                title = activeBook.title,
                chapterTitle = playerState.currentChapter?.title
                    ?: playerState.tracks.firstOrNull { it.id == playerState.currentTrackId }?.title
                    ?: "",
                coverPath = activeBook.coverPath,
                progressFraction = playerState.progressFraction,
                isPlaying = playerState.isPlaying,
                isBuffering = playerState.isBuffering,
            )
        } else {
            null
        }

        return LibraryUiState(
            books = filteredCards,
            totalBookCount = books.size,
            selectedFilter = controls.filter,
            searchQuery = controls.query,
            isSearchVisible = controls.searchVisible,
            scanningState = controls.scanning,
            miniPlayer = miniPlayer,
            dialogState = controls.dialog,
            isLoaded = true,
        )
    }

    private fun mapBookCard(item: BookWithProgress, isUnavailable: Boolean): BookCardUiState =
        BookCardUiState(
            book = item.book,
            status = item.status,
            progressFraction = item.progressFraction,
            progressPercentLabel = TimeFormatter.formatPercent(item.progressFraction),
            remainingLabel = TimeFormatter.formatRemainingLabel(
                remainingMs = item.remainingMs,
                isCompleted = item.status == BookStatus.COMPLETED,
            ),
            statusLabel = when (item.status) {
                BookStatus.NEW -> "Новая"
                BookStatus.IN_PROGRESS -> "Слушаю"
                BookStatus.COMPLETED -> "Завершена"
            },
            sourceLabel = if (item.book.sourceType == SourceType.DIRECTORY) "Папка" else "Файл",
            isUnavailable = isUnavailable,
        )

    private fun uriKey(book: Book): Triple<String, String, SourceType> =
        Triple(book.id, book.rootUri, book.sourceType)

    private fun sendMessage(message: String) {
        _events.trySend(LibraryEvent.ShowMessage(message))
    }
}
