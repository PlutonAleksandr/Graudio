package com.audiobook.player.desktop

import com.audiobook.player.desktop.scanner.DesktopAudioMetadata
import com.audiobook.player.desktop.scanner.DesktopAudioProbe
import com.audiobook.player.desktop.scanner.DesktopLibraryScanner
import com.audiobook.player.desktop.scanner.DesktopScanResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopLibraryScannerTest {

    private val fakeProbe = object : DesktopAudioProbe {
        override fun probe(file: File): DesktopAudioMetadata = DesktopAudioMetadata(
            title = null,
            album = "Тестовая книга",
            artist = "Тестовый автор",
            durationMs = 60_000L,
        )
    }

    @Test
    fun scansFolderWithNaturalSortDepthLimitAndCoverPriority() = runBlocking {
        val root = Files.createTempDirectory("audiobook-scan-test").toFile()
        try {
            File(root, "front.jpg").writeBytes(byteArrayOf(1))
            File(root, "cover.png").writeBytes(byteArrayOf(2))
            File(root, "Том 1").apply { mkdirs() }.let { v1 ->
                File(v1, "Глава 10.mp3").writeBytes(byteArrayOf(1))
                File(v1, "Глава 2.mp3").writeBytes(byteArrayOf(1))
            }
            // Depth 5 (should be ignored because maxDepth = 4)
            File(root, "d1/d2/d3/d4/d5").apply { mkdirs() }.let { deep ->
                File(deep, "deep.mp3").writeBytes(byteArrayOf(1))
            }

            val scanner = DesktopLibraryScanner(audioProbe = fakeProbe)
            val result = scanner.importFolder(root)
            assertTrue(result is DesktopScanResult.Success)
            val data = (result as DesktopScanResult.Success).data
            assertEquals(2, data.tracks.size)
            assertEquals("Глава 2", data.tracks[0].title)
            assertEquals("Глава 10", data.tracks[1].title)
            assertEquals("Том 1", data.tracks[0].volumeName)
            assertTrue(data.book.coverPath!!.endsWith("cover.png"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun parsesEmbeddedChplChaptersFromSingleM4b() = runBlocking {
        val root = Files.createTempDirectory("audiobook-m4b-test").toFile()
        try {
            val m4b = File(root, "book.m4b")
            m4b.writeBytes(buildMp4WithChpl(listOf(0L to "Пролог", 30_000L to "Глава 1")))

            val scanner = DesktopLibraryScanner(audioProbe = fakeProbe)
            val result = scanner.importSingleFile(m4b)
            assertTrue(result is DesktopScanResult.Success)
            val chapters = (result as DesktopScanResult.Success).data.chapters
            assertEquals(2, chapters.size)
            assertEquals("Пролог", chapters[0].title)
            assertEquals("Глава 1", chapters[1].title)
            assertEquals(30_000L, chapters[1].startMs)
        } finally {
            root.deleteRecursively()
        }
    }

    private fun buildMp4WithChpl(entries: List<Pair<Long, String>>): ByteArray {
        val chplPayload = ByteArrayOutputStream().apply {
            write(byteArrayOf(1, 0, 0, 0, 0, 0, 0, 0)) // version/flags + reserved
            write(entries.size)
            for ((ms, title) in entries) {
                val ticks = ms * 10_000L
                for (shift in 56 downTo 0 step 8) {
                    write(((ticks ushr shift) and 0xFF).toInt())
                }
                val titleBytes = title.toByteArray(Charsets.UTF_8)
                write(titleBytes.size)
                write(titleBytes)
            }
        }.toByteArray()
        return box("moov", box("udta", box("chpl", chplPayload)))
    }

    private fun box(type: String, payload: ByteArray): ByteArray {
        val size = 8 + payload.size
        return ByteArrayOutputStream().apply {
            write((size ushr 24) and 0xFF)
            write((size ushr 16) and 0xFF)
            write((size ushr 8) and 0xFF)
            write(size and 0xFF)
            write(type.toByteArray(Charsets.US_ASCII))
            write(payload)
        }.toByteArray()
    }
}
