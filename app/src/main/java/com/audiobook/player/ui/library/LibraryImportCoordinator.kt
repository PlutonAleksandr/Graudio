package com.audiobook.player.ui.library

import android.net.Uri
import com.audiobook.player.data.scanner.SafLibraryScanner
import com.audiobook.player.data.scanner.ScanResult
import com.audiobook.player.data.scanner.ScannedBookData
import com.audiobook.player.data.scanner.SkippedFile
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.SourceType
import com.audiobook.player.domain.repository.BookRepository
import com.audiobook.player.domain.repository.SettingsRepository

internal data class ImportOutcome(
    val message: String,
    val markUnavailableBookId: String? = null,
    val clearUnavailableBookId: String? = null,
    val skippedFilesDialog: Pair<String, List<SkippedFile>>? = null,
)

internal class LibraryImportCoordinator(
    private val bookRepository: BookRepository,
    private val settingsRepository: SettingsRepository,
    private val safLibraryScanner: SafLibraryScanner,
) {

    suspend fun importNew(
        uri: Uri,
        isFolder: Boolean,
        onScanningUpdate: (ScanningState) -> Unit,
    ): ImportOutcome {
        val existing = bookRepository.getBookByRootUri(uri.toString())
        if (existing != null) {
            return rescanExisting(existing, onScanningUpdate)
        }
        val settings = settingsRepository.getSettings()
        onScanningUpdate(
            ScanningState(
                modeLabel = if (isFolder) "Сканирование папки…" else "Добавление файла…",
            ),
        )
        val result = scanUri(
            uri = uri,
            isFolder = isFolder,
            playbackSpeed = settings.defaultPlaybackSpeed,
            existing = null,
            onScanningUpdate = onScanningUpdate,
        )
        return handleScanResult(result, existingBook = null)
    }

    suspend fun rescanExisting(
        book: Book,
        onScanningUpdate: (ScanningState) -> Unit,
    ): ImportOutcome {
        val uri = Uri.parse(book.rootUri)
        val isFolder = book.sourceType == SourceType.DIRECTORY
        onScanningUpdate(
            ScanningState(modeLabel = "Пересканирование: ${book.title}"),
        )
        val result = scanUri(
            uri = uri,
            isFolder = isFolder,
            playbackSpeed = book.playbackSpeed,
            existing = book,
            onScanningUpdate = onScanningUpdate,
        )
        return handleScanResult(result, existingBook = book)
    }

    suspend fun rebindExisting(
        bookId: String,
        newUri: Uri,
        isFolder: Boolean,
        onScanningUpdate: (ScanningState) -> Unit,
    ): ImportOutcome {
        val existing = bookRepository.getBook(bookId)
            ?: return ImportOutcome(message = "Книга не найдена в библиотеке")
        val conflict = bookRepository.getBookByRootUri(newUri.toString())
        if (conflict != null && conflict.id != bookId) {
            return ImportOutcome(
                message = "Этот источник уже добавлен как книга «${conflict.title}»",
            )
        }
        onScanningUpdate(
            ScanningState(modeLabel = "Перепривязка: ${existing.title}"),
        )
        val result = scanUri(
            uri = newUri,
            isFolder = isFolder,
            playbackSpeed = existing.playbackSpeed,
            existing = existing,
            onScanningUpdate = onScanningUpdate,
        )
        return handleScanResult(result, existingBook = existing)
    }

    private suspend fun scanUri(
        uri: Uri,
        isFolder: Boolean,
        playbackSpeed: Float,
        existing: Book?,
        onScanningUpdate: (ScanningState) -> Unit,
    ): ScanResult = if (isFolder) {
        safLibraryScanner.importFolder(
            treeUri = uri,
            defaultPlaybackSpeed = playbackSpeed,
            existingBookId = existing?.id,
            existingAddedAt = existing?.addedAt,
            existingLastPlayedAt = existing?.lastPlayedAt,
            onProgress = { scanned, total, currentName ->
                val label = if (existing == null) {
                    "Сканирование папки…"
                } else {
                    "Обновление: ${existing.title}"
                }
                onScanningUpdate(
                    ScanningState(
                        modeLabel = label,
                        scanned = scanned,
                        total = total,
                        currentFileName = currentName,
                    ),
                )
            },
        )
    } else {
        safLibraryScanner.importSingleFile(
            uri = uri,
            defaultPlaybackSpeed = playbackSpeed,
            existingBookId = existing?.id,
            existingAddedAt = existing?.addedAt,
            existingLastPlayedAt = existing?.lastPlayedAt,
        )
    }

    private suspend fun handleScanResult(
        result: ScanResult,
        existingBook: Book?,
    ): ImportOutcome = when (result) {
        is ScanResult.Success -> persistScannedBook(
            data = result.data,
            isUpdate = existingBook != null,
        )
        is ScanResult.Empty -> ImportOutcome(
            message = result.message,
            skippedFilesDialog = result.skippedFiles.takeIf { it.isNotEmpty() }?.let {
                (existingBook?.title ?: "Выбранная папка") to it
            },
        )
        is ScanResult.PermissionDenied -> ImportOutcome(
            message = result.message,
            markUnavailableBookId = existingBook?.id,
        )
        is ScanResult.Error -> ImportOutcome(
            message = result.message,
            skippedFilesDialog = result.skippedFiles.takeIf { it.isNotEmpty() }?.let {
                (existingBook?.title ?: "Импорт книги") to it
            },
        )
    }

    private suspend fun persistScannedBook(
        data: ScannedBookData,
        isUpdate: Boolean,
    ): ImportOutcome {
        val message = if (isUpdate) {
            bookRepository.replaceBookContents(data.book, data.tracks, data.chapters)
            "Книга «${data.book.title}» обновлена (${data.tracks.size} трек.)"
        } else {
            bookRepository.saveBook(data.book, data.tracks, data.chapters, data.initialProgress)
            "Добавлена книга «${data.book.title}»"
        }
        return ImportOutcome(
            message = message,
            clearUnavailableBookId = data.book.id,
            skippedFilesDialog = data.skippedFiles.takeIf { it.isNotEmpty() }?.let {
                data.book.title to it
            },
        )
    }
}
