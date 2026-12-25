package com.audiobook.player.data.scanner

import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.Track
import java.util.Locale
import java.util.UUID

data class SkippedFile(
    val relativePath: String,
    val reason: String,
)

data class ScannedBookData(
    val book: Book,
    val tracks: List<Track>,
    val chapters: List<Chapter>,
    val initialProgress: PlaybackProgress,
    val skippedFiles: List<SkippedFile> = emptyList(),
)

sealed class ScanResult {
    data class Success(val data: ScannedBookData) : ScanResult()
    data class Empty(
        val message: String,
        val skippedFiles: List<SkippedFile> = emptyList(),
    ) : ScanResult()
    data class PermissionDenied(val message: String) : ScanResult()
    data class Error(
        val message: String,
        val skippedFiles: List<SkippedFile> = emptyList(),
    ) : ScanResult()
}

internal object ScanFileRules {
    const val UNKNOWN_AUTHOR = "Неизвестный автор"
    const val DEFAULT_BOOK_TITLE = "Аудиокнига"

    val SUPPORTED_AUDIO_EXTENSIONS: Set<String> = setOf(
        "m4b",
        "mp3",
        "m4a",
        "opus",
        "ogg",
        "flac",
        "wav",
    )

    val MP4_CHAPTER_EXTENSIONS: Set<String> = setOf("m4b", "m4a")

    val COVER_FILE_PRIORITY: List<String> = listOf(
        "cover.jpg",
        "cover.png",
        "folder.jpg",
        "front.jpg",
    )

    private val SUPPORTED_MIME_TYPES: Set<String> = setOf(
        "audio/mp4",
        "audio/x-m4a",
        "audio/x-m4b",
        "audio/mpeg",
        "audio/mp3",
        "audio/opus",
        "audio/ogg",
        "audio/flac",
        "audio/x-flac",
        "audio/wav",
        "audio/x-wav",
    )

    private val MP4_MIME_TYPES: Set<String> = setOf(
        "audio/mp4",
        "audio/x-m4a",
        "audio/x-m4b",
    )

    fun fileExtension(fileName: String): String =
        fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun stripExtension(fileName: String): String {
        val dotIndex = fileName.lastIndexOf('.')
        return if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
    }

    fun isSupportedMimeType(mimeType: String?): Boolean =
        mimeType != null && mimeType.lowercase(Locale.ROOT) in SUPPORTED_MIME_TYPES

    fun isMp4MimeType(mimeType: String?): Boolean =
        mimeType != null && mimeType.lowercase(Locale.ROOT) in MP4_MIME_TYPES

    fun extractVolumeName(relativePath: String): String? {
        val lastSlash = relativePath.lastIndexOf('/')
        if (lastSlash <= 0) return null
        return relativePath.substring(0, lastSlash)
            .split('/')
            .filter { it.isNotBlank() }
            .joinToString(" / ")
            .ifBlank { null }
    }

    fun resolveFolderTitle(
        rootName: String,
        metadataList: List<AudioMetadata>,
    ): String {
        val distinctAlbums = metadataList.map { it.album?.trim() }.toSet()
        val singleCommonAlbum = distinctAlbums.singleOrNull()?.takeIf { !it.isNullOrBlank() }
        return singleCommonAlbum ?: rootName
    }

    fun resolveFolderAuthor(metadataList: List<AudioMetadata>): String {
        val albumArtist = metadataList.firstNotNullOfOrNull { it.albumArtist }
        if (albumArtist != null) return albumArtist
        val artist = metadataList.firstNotNullOfOrNull { it.artist }
        return artist ?: UNKNOWN_AUTHOR
    }

    fun deterministicTrackId(bookId: String, relativePath: String): String =
        UUID.nameUUIDFromBytes("$bookId\u0000$relativePath".toByteArray(Charsets.UTF_8)).toString()
}
