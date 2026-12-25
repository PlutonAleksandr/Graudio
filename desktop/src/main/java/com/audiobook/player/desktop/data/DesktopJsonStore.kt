package com.audiobook.player.desktop.data

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Single local JSON store persisted atomically via `.tmp` write + fsync + move.
 */
class DesktopJsonStore(
    val libraryFile: Path,
    private val gson: Gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create(),
) {
    private val mutex = Mutex()
    private val _snapshot = MutableStateFlow(loadInitialSnapshot())
    val snapshot: StateFlow<DesktopLibrarySnapshot> = _snapshot.asStateFlow()

    suspend fun read(): DesktopLibrarySnapshot = _snapshot.value

    suspend fun update(transform: (DesktopLibrarySnapshot) -> DesktopLibrarySnapshot): DesktopLibrarySnapshot =
        mutex.withLock {
            val updated = transform(_snapshot.value)
            writeAtomically(updated)
            _snapshot.value = updated
            updated
        }

    private fun loadInitialSnapshot(): DesktopLibrarySnapshot {
        if (!Files.exists(libraryFile)) {
            return DesktopLibrarySnapshot()
        }
        return try {
            val raw = Files.readString(libraryFile, StandardCharsets.UTF_8)
            val parsed = gson.fromJson(raw, DesktopLibrarySnapshot::class.java)
            sanitizeSnapshot(parsed)
        } catch (e: Exception) {
            System.err.println("Failed to read $libraryFile: ${e.message}")
            backupCorruptedFile()
            DesktopLibrarySnapshot()
        }
    }

    private fun sanitizeSnapshot(raw: DesktopLibrarySnapshot?): DesktopLibrarySnapshot {
        if (raw == null) return DesktopLibrarySnapshot()
        return DesktopLibrarySnapshot(
            schemaVersion = raw.schemaVersion.takeIf { it > 0 } ?: 1,
            books = raw.books.orEmpty(),
            tracks = raw.tracks.orEmpty(),
            chapters = raw.chapters.orEmpty(),
            progress = raw.progress.orEmpty(),
            bookmarks = raw.bookmarks.orEmpty(),
            settings = raw.settings ?: StoredSettings(),
        )
    }

    private fun backupCorruptedFile() {
        runCatching {
            val backup = libraryFile.resolveSibling("${libraryFile.fileName}.broken-${System.currentTimeMillis()}")
            Files.copy(libraryFile, backup, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private suspend fun writeAtomically(data: DesktopLibrarySnapshot) = withContext(Dispatchers.IO) {
        val parent = libraryFile.toAbsolutePath().parent
        if (parent != null) {
            Files.createDirectories(parent)
        }
        val tmpFile = libraryFile.resolveSibling("${libraryFile.fileName}.tmp")
        val jsonBytes = gson.toJson(data).toByteArray(StandardCharsets.UTF_8)

        FileOutputStream(tmpFile.toFile()).use { out ->
            out.write(jsonBytes)
            out.flush()
            runCatching { out.fd.sync() }
        }

        try {
            Files.move(
                tmpFile,
                libraryFile,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmpFile, libraryFile, StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
