package com.audiobook.player.data.scanner

import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.Track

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
