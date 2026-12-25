package com.audiobook.player.data.scanner

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.audiobook.player.data.cover.CoverCacheManager
import com.audiobook.player.domain.logic.ChapterBuilder
import com.audiobook.player.domain.logic.EmbeddedChapter
import com.audiobook.player.domain.logic.NaturalSort
import com.audiobook.player.domain.logic.TimelineCalculator
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.DEFAULT_PLAYBACK_SPEED
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.SourceType
import com.audiobook.player.domain.model.Track
import java.io.IOException
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class SafLibraryScanner(
    context: Context,
    private val metadataReader: AudioMetadataReader,
    private val mp4ChapterParser: Mp4ChapterParser,
    private val coverCacheManager: CoverCacheManager,
    private val naturalSort: NaturalSort = NaturalSort(),
    private val chapterBuilder: ChapterBuilder = ChapterBuilder(),
    private val timelineCalculator: TimelineCalculator = TimelineCalculator(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val appContext: Context = context.applicationContext

    suspend fun importSingleFile(
        uri: Uri,
        defaultPlaybackSpeed: Float = DEFAULT_PLAYBACK_SPEED,
        existingBookId: String? = null,
        existingAddedAt: Long? = null,
        existingLastPlayedAt: Long? = null,
    ): ScanResult = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        val isNewBook = existingBookId == null
        val bookId = existingBookId ?: UUID.randomUUID().toString()
        var createdCoverPath: String? = null

        try {
            val document = DocumentFile.fromSingleUri(appContext, uri)
                ?: return@withContext ScanResult.Error("Не удалось открыть выбранный файл")

            val fileName = document.name?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                ?: ScanFileRules.DEFAULT_BOOK_TITLE

            val extension = ScanFileRules.fileExtension(fileName)
            val mimeSupported = if (extension.isEmpty()) {
                ScanFileRules.isSupportedMimeType(document.type)
            } else {
                false
            }
            if (extension !in SUPPORTED_AUDIO_EXTENSIONS && !mimeSupported) {
                return@withContext ScanResult.Error("Неподдерживаемый формат файла: $fileName")
            }

            currentCoroutineContext().ensureActive()
            val metadataResult = metadataReader.read(uri = uri, includeEmbeddedCover = true)
            val metadata = when (metadataResult) {
                is MetadataReadResult.Success -> metadataResult.metadata
                is MetadataReadResult.Failure -> {
                    return@withContext when (metadataResult.reason) {
                        MetadataFailureReason.SECURITY_ERROR ->
                            ScanResult.PermissionDenied(metadataResult.message)
                        MetadataFailureReason.CORRUPT_OR_UNSUPPORTED ->
                            ScanResult.Error(metadataResult.message)
                    }
                }
            }

            currentCoroutineContext().ensureActive()
            val coverPath = metadata.embeddedCoverBytes?.let { bytes ->
                coverCacheManager.saveCover(bookId, bytes)
            }?.also { createdCoverPath = it }

            val baseName = ScanFileRules.stripExtension(fileName)
                .ifBlank { ScanFileRules.DEFAULT_BOOK_TITLE }
            val trackId = ScanFileRules.deterministicTrackId(bookId, fileName)
            val track = Track(
                id = trackId,
                bookId = bookId,
                fileUri = uri.toString(),
                relativePath = fileName,
                volumeName = null,
                title = metadata.title ?: baseName,
                durationMs = metadata.durationMs,
                sortOrder = 0,
            )

            val shouldParseMp4 = extension in ScanFileRules.MP4_CHAPTER_EXTENSIONS ||
                ScanFileRules.isMp4MimeType(document.type)
            val embeddedChapters = if (shouldParseMp4) readMp4Chapters(uri) else emptyList()
            val chapters = chapterBuilder.build(
                tracks = listOf(track),
                embeddedChaptersByTrackId = if (embeddedChapters.isNotEmpty()) {
                    mapOf(track.id to embeddedChapters)
                } else {
                    emptyMap()
                },
            )

            val now = clock()
            val book = Book(
                id = bookId,
                title = metadata.album ?: metadata.title ?: baseName,
                author = metadata.albumArtist ?: metadata.artist ?: UNKNOWN_AUTHOR,
                rootUri = uri.toString(),
                sourceType = SourceType.SINGLE_FILE,
                coverPath = coverPath,
                totalDurationMs = track.durationMs,
                playbackSpeed = defaultPlaybackSpeed,
                addedAt = existingAddedAt ?: now,
                lastPlayedAt = existingLastPlayedAt,
            )
            ScanResult.Success(
                ScannedBookData(
                    book = book,
                    tracks = listOf(track),
                    chapters = chapters,
                    initialProgress = PlaybackProgress(
                        bookId = bookId,
                        currentTrackId = track.id,
                        positionMs = 0L,
                        updatedAt = now,
                        isCompleted = false,
                    ),
                ),
            )
        } catch (e: CancellationException) {
            if (isNewBook && createdCoverPath != null) {
                withContext(NonCancellable) { coverCacheManager.deleteCover(bookId) }
            }
            throw e
        } catch (e: SecurityException) {
            Log.w(TAG, "Security error importing file $uri", e)
            ScanResult.PermissionDenied(e.message ?: "Нет доступа к выбранному файлу")
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unexpected error importing file $uri", e)
            ScanResult.Error(e.message ?: "Ошибка импорта файла")
        }
    }

    suspend fun importFolder(
        treeUri: Uri,
        defaultPlaybackSpeed: Float = DEFAULT_PLAYBACK_SPEED,
        existingBookId: String? = null,
        existingAddedAt: Long? = null,
        existingLastPlayedAt: Long? = null,
        onProgress: (scanned: Int, total: Int, currentName: String) -> Unit = { _, _, _ -> },
    ): ScanResult = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        val isNewBook = existingBookId == null
        val bookId = existingBookId ?: UUID.randomUUID().toString()
        var createdCoverPath: String? = null

        try {
            val root = DocumentFile.fromTreeUri(appContext, treeUri)
                ?: return@withContext ScanResult.Error("Не удалось открыть выбранную папку")
            if (!root.canRead()) {
                return@withContext ScanResult.PermissionDenied("Нет прав на чтение выбранной папки")
            }

            val rootName = root.name?.takeIf { it.isNotBlank() } ?: ScanFileRules.DEFAULT_BOOK_TITLE
            val audioFiles = mutableListOf<DiscoveredFile>()
            val coverCandidates = mutableListOf<DiscoveredFile>()
            collectFilesRecursively(
                directory = root,
                parentRelativePath = "",
                depth = 0,
                audioFiles = audioFiles,
                coverCandidates = coverCandidates,
            )

            if (audioFiles.isEmpty()) {
                return@withContext ScanResult.Empty(
                    message = "В выбранной папке не найдено поддерживаемых аудиофайлов",
                )
            }

            val sortedAudio = audioFiles.sortedWith { a, b ->
                naturalSort.comparePaths(a.relativePath, b.relativePath)
            }
            var coverPath = saveFirstFolderCover(bookId, coverCandidates)
                ?.also { createdCoverPath = it }

            val tracks = mutableListOf<Track>()
            val embeddedByTrackId = mutableMapOf<String, List<EmbeddedChapter>>()
            val skippedFiles = mutableListOf<SkippedFile>()
            val parsedMetadataList = mutableListOf<AudioMetadata>()

            val totalCount = sortedAudio.size
            for ((index, file) in sortedAudio.withIndex()) {
                currentCoroutineContext().ensureActive()
                onProgress(index, totalCount, file.name)

                val metadataResult = metadataReader.read(
                    uri = file.uri,
                    includeEmbeddedCover = coverPath == null,
                )
                val metadata = when (metadataResult) {
                    is MetadataReadResult.Success -> metadataResult.metadata
                    is MetadataReadResult.Failure -> {
                        skippedFiles.add(SkippedFile(file.relativePath, metadataResult.message))
                        continue
                    }
                }

                if (coverPath == null && metadata.embeddedCoverBytes != null) {
                    coverPath = coverCacheManager.saveCover(bookId, metadata.embeddedCoverBytes)
                        ?.also { createdCoverPath = it }
                }

                val trackId = ScanFileRules.deterministicTrackId(bookId, file.relativePath)
                tracks.add(
                    Track(
                        id = trackId,
                        bookId = bookId,
                        fileUri = file.uri.toString(),
                        relativePath = file.relativePath,
                        volumeName = ScanFileRules.extractVolumeName(file.relativePath),
                        title = metadata.title ?: ScanFileRules.stripExtension(file.name).ifBlank { file.name },
                        durationMs = metadata.durationMs,
                        sortOrder = tracks.size,
                    ),
                )
                parsedMetadataList.add(metadata)

                if (ScanFileRules.fileExtension(file.name) in ScanFileRules.MP4_CHAPTER_EXTENSIONS) {
                    val embedded = readMp4Chapters(file.uri)
                    if (embedded.isNotEmpty()) embeddedByTrackId[trackId] = embedded
                }
            }
            onProgress(totalCount, totalCount, "")

            if (tracks.isEmpty()) {
                if (isNewBook && createdCoverPath != null) {
                    coverCacheManager.deleteCover(bookId)
                }
                return@withContext ScanResult.Empty(
                    message = "Не удалось прочитать ни одного аудиофайла в папке",
                    skippedFiles = skippedFiles,
                )
            }

            val chapters = chapterBuilder.build(tracks, embeddedByTrackId)
            val now = clock()
            val book = Book(
                id = bookId,
                title = ScanFileRules.resolveFolderTitle(rootName, parsedMetadataList.map { it.album }),
                author = ScanFileRules.resolveFolderAuthor(parsedMetadataList.map { it.albumArtist }, parsedMetadataList.map { it.artist }),
                rootUri = treeUri.toString(),
                sourceType = SourceType.DIRECTORY,
                coverPath = coverPath,
                totalDurationMs = timelineCalculator.calculateTotalDurationMs(tracks),
                playbackSpeed = defaultPlaybackSpeed,
                addedAt = existingAddedAt ?: now,
                lastPlayedAt = existingLastPlayedAt,
            )
            ScanResult.Success(
                ScannedBookData(
                    book = book,
                    tracks = tracks,
                    chapters = chapters,
                    initialProgress = PlaybackProgress(
                        bookId = bookId,
                        currentTrackId = tracks.first().id,
                        positionMs = 0L,
                        updatedAt = now,
                        isCompleted = false,
                    ),
                    skippedFiles = skippedFiles,
                ),
            )
        } catch (e: CancellationException) {
            if (isNewBook && createdCoverPath != null) {
                withContext(NonCancellable) { coverCacheManager.deleteCover(bookId) }
            }
            throw e
        } catch (e: SecurityException) {
            Log.w(TAG, "Security error scanning folder $treeUri", e)
            ScanResult.PermissionDenied(e.message ?: "Нет доступа к выбранной папке")
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unexpected error scanning folder $treeUri", e)
            ScanResult.Error(e.message ?: "Ошибка сканирования папки")
        }
    }

    private suspend fun collectFilesRecursively(
        directory: DocumentFile,
        parentRelativePath: String,
        depth: Int,
        audioFiles: MutableList<DiscoveredFile>,
        coverCandidates: MutableList<DiscoveredFile>,
    ) {
        currentCoroutineContext().ensureActive()
        val children = try {
            directory.listFiles()
        } catch (e: SecurityException) {
            if (depth == 0) throw e
            Log.w(TAG, "Cannot list subfolder '$parentRelativePath'", e)
            return
        }

        for (child in children) {
            currentCoroutineContext().ensureActive()
            val name = child.name?.takeIf { it.isNotBlank() } ?: continue
            val relativePath = if (parentRelativePath.isEmpty()) name else "$parentRelativePath/$name"

            if (child.isDirectory) {
                if (depth < MAX_RECURSION_DEPTH) {
                    collectFilesRecursively(child, relativePath, depth + 1, audioFiles, coverCandidates)
                }
            } else if (child.isFile) {
                val lowerName = name.lowercase(Locale.ROOT)
                val extension = ScanFileRules.fileExtension(lowerName)
                when {
                    extension in SUPPORTED_AUDIO_EXTENSIONS ->
                        audioFiles.add(DiscoveredFile(child.uri, name, relativePath))
                    lowerName in ScanFileRules.COVER_FILE_PRIORITY ->
                        coverCandidates.add(DiscoveredFile(child.uri, name, relativePath))
                }
            }
        }
    }

    private suspend fun saveFirstFolderCover(
        bookId: String,
        candidates: List<DiscoveredFile>,
    ): String? {
        if (candidates.isEmpty()) return null
        val ordered = candidates.sortedWith(
            compareBy<DiscoveredFile>(
                { it.relativePath.count { ch -> ch == '/' } },
                { ScanFileRules.COVER_FILE_PRIORITY.indexOf(it.name.lowercase(Locale.ROOT)) },
            ).thenComparator { a, b -> naturalSort.comparePaths(a.relativePath, b.relativePath) },
        )
        for (candidate in ordered) {
            currentCoroutineContext().ensureActive()
            val saved = coverCacheManager.saveCover(bookId, candidate.uri)
            if (saved != null) return saved
        }
        return null
    }

    private suspend fun readMp4Chapters(uri: Uri): List<EmbeddedChapter> {
        currentCoroutineContext().ensureActive()
        return try {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                mp4ChapterParser.parse(stream)
            }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Log.w(TAG, "Security error reading MP4 chapters for $uri", e)
            emptyList()
        } catch (e: IOException) {
            Log.w(TAG, "IO error reading MP4 chapters for $uri", e)
            emptyList()
        }
    }

    private data class DiscoveredFile(
        val uri: Uri,
        val name: String,
        val relativePath: String,
    )

    companion object {
        private const val TAG = "SafLibraryScanner"
        const val MAX_RECURSION_DEPTH = 4
        const val UNKNOWN_AUTHOR = ScanFileRules.UNKNOWN_AUTHOR
        val SUPPORTED_AUDIO_EXTENSIONS: Set<String> = ScanFileRules.SUPPORTED_AUDIO_EXTENSIONS
    }
}
