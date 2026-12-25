package com.audiobook.player.desktop.scanner

import com.audiobook.player.data.scanner.Mp4ChapterParser
import com.audiobook.player.data.scanner.ScanFileRules
import com.audiobook.player.domain.logic.ChapterBuilder
import com.audiobook.player.domain.logic.EmbeddedChapter
import com.audiobook.player.domain.logic.NaturalSort
import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.DEFAULT_PLAYBACK_SPEED
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.SourceType
import com.audiobook.player.domain.model.Track
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class DesktopSkippedFile(
    val relativePath: String,
    val reason: String,
)

data class DesktopScannedBook(
    val book: Book,
    val tracks: List<Track>,
    val chapters: List<Chapter>,
    val initialProgress: PlaybackProgress,
    val skippedFiles: List<DesktopSkippedFile> = emptyList(),
)

sealed class DesktopScanResult {
    data class Success(val data: DesktopScannedBook) : DesktopScanResult()
    data class Empty(
        val message: String,
        val skippedFiles: List<DesktopSkippedFile> = emptyList(),
    ) : DesktopScanResult()
    data class Error(
        val message: String,
        val skippedFiles: List<DesktopSkippedFile> = emptyList(),
    ) : DesktopScanResult()
}

class DesktopLibraryScanner(
    private val audioProbe: DesktopAudioProbe = FfprobeAudioProbe(),
    private val mp4ChapterParser: Mp4ChapterParser = Mp4ChapterParser(),
    private val naturalSort: NaturalSort = NaturalSort(),
    private val chapterBuilder: ChapterBuilder = ChapterBuilder(),
    private val timelineCalculator: TimelineCalculator = TimelineCalculator(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun importSingleFile(
        file: File,
        existingBookId: String? = null,
        defaultPlaybackSpeed: Float = DEFAULT_PLAYBACK_SPEED,
        onProgress: ((current: Int, total: Int, fileName: String) -> Unit)? = null,
    ): DesktopScanResult = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        val canonical = runCatching { file.canonicalFile }.getOrElse { file }
        if (!canonical.exists() || !canonical.isFile) {
            return@withContext DesktopScanResult.Error("Файл не найден: ${file.name}")
        }
        if (!canonical.canRead()) {
            return@withContext DesktopScanResult.Error("Нет доступа для чтения файла: ${canonical.name}")
        }
        val extension = ScanFileRules.fileExtension(canonical.name)
        if (extension !in ScanFileRules.SUPPORTED_AUDIO_EXTENSIONS) {
            return@withContext DesktopScanResult.Error("Неподдерживаемый формат файла: ${canonical.name}")
        }

        val bookId = existingBookId ?: UUID.randomUUID().toString()
        onProgress?.invoke(1, 1, canonical.name)
        val metadata = audioProbe.probe(canonical)
        val baseName = ScanFileRules.stripExtension(canonical.name).ifBlank { ScanFileRules.DEFAULT_BOOK_TITLE }
        val trackId = ScanFileRules.deterministicTrackId(bookId, canonical.name)
        val track = Track(
            id = trackId,
            bookId = bookId,
            fileUri = canonical.absolutePath,
            relativePath = canonical.name,
            volumeName = null,
            title = metadata.title ?: baseName,
            durationMs = metadata.durationMs,
            sortOrder = 0,
        )

        val embeddedChapters = if (extension in ScanFileRules.MP4_CHAPTER_EXTENSIONS) {
            readMp4Chapters(canonical)
        } else {
            emptyList()
        }
        val chapters = chapterBuilder.build(
            tracks = listOf(track),
            embeddedChaptersByTrackId = mapOf(trackId to embeddedChapters),
        )
        val coverPath = canonical.parentFile?.let { findCoverInDirectory(it, maxDepth = 0) }
        val now = clock()
        val book = Book(
            id = bookId,
            title = metadata.album ?: metadata.title ?: baseName,
            author = metadata.albumArtist ?: metadata.artist ?: ScanFileRules.UNKNOWN_AUTHOR,
            rootUri = canonical.absolutePath,
            sourceType = SourceType.SINGLE_FILE,
            coverPath = coverPath,
            totalDurationMs = metadata.durationMs,
            playbackSpeed = defaultPlaybackSpeed,
            addedAt = now,
            lastPlayedAt = null,
        )
        val initialProgress = PlaybackProgress(
            bookId = bookId,
            currentTrackId = trackId,
            positionMs = 0L,
            updatedAt = now,
            isCompleted = false,
        )
        DesktopScanResult.Success(DesktopScannedBook(book, listOf(track), chapters, initialProgress))
    }

    suspend fun importFolder(
        directory: File,
        existingBookId: String? = null,
        defaultPlaybackSpeed: Float = DEFAULT_PLAYBACK_SPEED,
        onProgress: ((current: Int, total: Int, fileName: String) -> Unit)? = null,
    ): DesktopScanResult = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        val root = runCatching { directory.canonicalFile }.getOrElse { directory }
        if (!root.exists() || !root.isDirectory) {
            return@withContext DesktopScanResult.Error("Папка не найдена: ${directory.name}")
        }
        if (!root.canRead()) {
            return@withContext DesktopScanResult.Error("Нет доступа для чтения папки: ${root.name}")
        }

        val audioFiles = mutableListOf<DiscoveredFile>()
        val coverCandidates = mutableListOf<DiscoveredFile>()
        collectFilesRecursively(root, "", depth = 0, maxDepth = ScanFileRules.MAX_RECURSION_DEPTH, audioFiles, coverCandidates)

        if (audioFiles.isEmpty()) {
            return@withContext DesktopScanResult.Empty("В выбранной папке не найдено поддерживаемых аудиофайлов")
        }

        val sortedAudio = audioFiles.sortedWith { a, b ->
            naturalSort.comparePaths(a.relativePath, b.relativePath)
        }
        val bookId = existingBookId ?: UUID.randomUUID().toString()
        val tracks = mutableListOf<Track>()
        val embeddedByTrackId = mutableMapOf<String, List<EmbeddedChapter>>()
        val skippedFiles = mutableListOf<DesktopSkippedFile>()
        val metadataList = mutableListOf<DesktopAudioMetadata>()

        sortedAudio.forEachIndexed { index, discovered ->
            currentCoroutineContext().ensureActive()
            onProgress?.invoke(index + 1, sortedAudio.size, discovered.file.name)
            if (!discovered.file.canRead()) {
                skippedFiles.add(DesktopSkippedFile(discovered.relativePath, "Нет доступа для чтения"))
                return@forEachIndexed
            }
            val metadata = audioProbe.probe(discovered.file)
            metadataList.add(metadata)
            val trackId = ScanFileRules.deterministicTrackId(bookId, discovered.relativePath)
            val track = Track(
                id = trackId,
                bookId = bookId,
                fileUri = discovered.file.absolutePath,
                relativePath = discovered.relativePath,
                volumeName = ScanFileRules.extractVolumeName(discovered.relativePath),
                title = metadata.title ?: ScanFileRules.stripExtension(discovered.file.name).ifBlank { discovered.file.name },
                durationMs = metadata.durationMs,
                sortOrder = tracks.size,
            )
            tracks.add(track)
            if (ScanFileRules.fileExtension(discovered.file.name) in ScanFileRules.MP4_CHAPTER_EXTENSIONS) {
                val chapters = readMp4Chapters(discovered.file)
                if (chapters.isNotEmpty()) {
                    embeddedByTrackId[trackId] = chapters
                }
            }
        }

        if (tracks.isEmpty()) {
            return@withContext DesktopScanResult.Empty(
                message = "Не удалось прочитать ни одного аудиофайла",
                skippedFiles = skippedFiles,
            )
        }

        val chapters = chapterBuilder.build(tracks, embeddedByTrackId)
        val totalDuration = timelineCalculator.calculateTotalDurationMs(tracks)
        val rootName = root.name.takeIf { it.isNotBlank() } ?: ScanFileRules.DEFAULT_BOOK_TITLE
        val coverPath = selectBestCover(coverCandidates)?.file?.absolutePath
        val now = clock()
        val book = Book(
            id = bookId,
            title = ScanFileRules.resolveFolderTitle(rootName, metadataList.map { it.album }),
            author = ScanFileRules.resolveFolderAuthor(
                metadataList.map { it.albumArtist },
                metadataList.map { it.artist },
            ),
            rootUri = root.absolutePath,
            sourceType = SourceType.DIRECTORY,
            coverPath = coverPath,
            totalDurationMs = totalDuration,
            playbackSpeed = defaultPlaybackSpeed,
            addedAt = now,
            lastPlayedAt = null,
        )
        val initialProgress = PlaybackProgress(
            bookId = bookId,
            currentTrackId = tracks.first().id,
            positionMs = 0L,
            updatedAt = now,
            isCompleted = false,
        )
        DesktopScanResult.Success(DesktopScannedBook(book, tracks, chapters, initialProgress, skippedFiles))
    }

    private suspend fun collectFilesRecursively(
        directory: File,
        parentRelativePath: String,
        depth: Int,
        maxDepth: Int,
        audioFiles: MutableList<DiscoveredFile>,
        coverCandidates: MutableList<DiscoveredFile>,
    ) {
        currentCoroutineContext().ensureActive()
        val children = directory.listFiles() ?: return
        for (child in children) {
            currentCoroutineContext().ensureActive()
            val name = child.name.takeIf { it.isNotBlank() } ?: continue
            val relativePath = if (parentRelativePath.isEmpty()) name else "$parentRelativePath/$name"
            when {
                child.isDirectory && depth < maxDepth -> {
                    collectFilesRecursively(child, relativePath, depth + 1, maxDepth, audioFiles, coverCandidates)
                }
                child.isFile -> {
                    val lower = name.lowercase(Locale.ROOT)
                    val ext = ScanFileRules.fileExtension(lower)
                    when {
                        ext in ScanFileRules.SUPPORTED_AUDIO_EXTENSIONS ->
                            audioFiles.add(DiscoveredFile(child, relativePath))
                        lower in ScanFileRules.COVER_FILE_PRIORITY ->
                            coverCandidates.add(DiscoveredFile(child, relativePath))
                    }
                }
            }
        }
    }

    private suspend fun findCoverInDirectory(dir: File, maxDepth: Int): String? {
        val dummyAudio = mutableListOf<DiscoveredFile>()
        val covers = mutableListOf<DiscoveredFile>()
        collectFilesRecursively(dir, "", depth = 0, maxDepth = maxDepth, dummyAudio, covers)
        return selectBestCover(covers)?.file?.absolutePath
    }

    private fun selectBestCover(candidates: List<DiscoveredFile>): DiscoveredFile? {
        if (candidates.isEmpty()) return null
        return candidates
            .filter { it.file.canRead() }
            .sortedWith(
                compareBy<DiscoveredFile>(
                    { it.relativePath.count { ch -> ch == '/' } },
                    { ScanFileRules.COVER_FILE_PRIORITY.indexOf(it.file.name.lowercase(Locale.ROOT)) },
                ).thenComparator { a, b -> naturalSort.comparePaths(a.relativePath, b.relativePath) },
            )
            .firstOrNull()
    }

    private fun readMp4Chapters(file: File): List<EmbeddedChapter> = try {
        FileInputStream(file).buffered().use { stream ->
            mp4ChapterParser.parse(stream)
        }
    } catch (_: Exception) {
        emptyList()
    }

    private data class DiscoveredFile(
        val file: File,
        val relativePath: String,
    )
}
