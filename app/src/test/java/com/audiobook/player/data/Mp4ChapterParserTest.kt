package com.audiobook.player.data

import com.audiobook.player.data.scanner.Mp4ChapterParser
import com.audiobook.player.domain.logic.EmbeddedChapter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Mp4ChapterParserTest {

    private val parser = Mp4ChapterParser()

    @Test
    fun parsesVersion1ChplWithMultipleCyrillicAndLatinChapters() {
        val chplPayload = buildChplPayload(
            version = 1,
            entries = listOf(
                0L to "Пролог",
                30_000L to "Глава 1: Начало",
                125_500L to "Chapter 2 — Twist",
            ),
        )
        val mp4 = concat(
            box("ftyp", ByteArray(16) { 0x41 }),
            box("mdat", ByteArray(256) { 0x7F }),
            box(
                "moov",
                concat(
                    box("mvhd", ByteArray(32)),
                    box("udta", box("chpl", chplPayload)),
                ),
            ),
        )

        val chapters = parser.parse(mp4)
        assertEquals(
            listOf(
                EmbeddedChapter(title = "Пролог", startMs = 0L),
                EmbeddedChapter(title = "Глава 1: Начало", startMs = 30_000L),
                EmbeddedChapter(title = "Chapter 2 — Twist", startMs = 125_500L),
            ),
            chapters,
        )
    }

    @Test
    fun parsesVersion0ChplAndSortsOutOfOrderEntries() {
        val chplPayload = buildChplPayload(
            version = 0,
            entries = listOf(
                60_000L to "Second",
                0L to "First",
                15_250L to "Middle\u0000",
            ),
        )
        val mp4 = box("moov", box("udta", box("chpl", chplPayload)))

        val chapters = parser.parse(mp4)
        assertEquals(
            listOf(
                EmbeddedChapter(title = "First", startMs = 0L),
                EmbeddedChapter(title = "Middle", startMs = 15_250L),
                EmbeddedChapter(title = "Second", startMs = 60_000L),
            ),
            chapters,
        )
    }

    @Test
    fun handlesExtended64BitBoxesAndShortSkipsWithoutClosingStream() {
        val chplPayload = buildChplPayload(
            version = 1,
            entries = listOf(
                0L to "Intro",
                45_000L to "Outro",
            ),
        )
        val mp4 = concat(
            extendedBox("mdat", ByteArray(200) { 0x22 }),
            extendedBox(
                "moov",
                box(
                    "udta",
                    concat(
                        box("free", ByteArray(12)),
                        boxWithZeroSize("chpl", chplPayload),
                    ),
                ),
            ),
        )

        val trackingStream = TrackingShortSkipInputStream(ByteArrayInputStream(mp4))
        val chapters = parser.parse(trackingStream)

        assertFalse("Parser must not close caller's InputStream", trackingStream.closed)
        assertEquals(
            listOf(
                EmbeddedChapter(title = "Intro", startMs = 0L),
                EmbeddedChapter(title = "Outro", startMs = 45_000L),
            ),
            chapters,
        )
    }

    @Test
    fun returnsEmptyWhenChplAtomIsMissingOrEmpty() {
        val noChpl = concat(
            box("ftyp", ByteArray(8)),
            box("moov", box("udta", box("meta", ByteArray(16)))),
        )
        assertTrue(parser.parse(noChpl).isEmpty())

        val emptyChpl = box(
            "moov",
            box("udta", box("chpl", buildChplPayload(version = 1, entries = emptyList()))),
        )
        assertTrue(parser.parse(emptyChpl).isEmpty())
    }

    @Test
    fun skipsInvalidFirstChplAndParsesSubsequentValidChpl() {
        val validChpl = buildChplPayload(
            version = 1,
            entries = listOf(5_000L to "Valid"),
        )
        val mp4 = box(
            "moov",
            box(
                "udta",
                concat(
                    box("chpl", byteArrayOf(2, 0, 0, 0, 0, 0, 0, 0, 0)),
                    box("chpl", validChpl),
                ),
            ),
        )

        assertEquals(listOf(EmbeddedChapter("Valid", 5_000L)), parser.parse(mp4))
    }

    @Test
    fun returnsEmptyForNonMp4AndCorruptOrTruncatedBuffers() {
        // Empty and tiny buffers
        assertTrue(parser.parse(ByteArray(0)).isEmpty())
        assertTrue(parser.parse(byteArrayOf(1, 2, 3, 4)).isEmpty())

        // Fake MP3 with ID3 header
        val fakeMp3 = byteArrayOf(0x49, 0x44, 0x33, 0x03, 0x00, 0x00, 0x00, 0x00, 0x00, 0x10)
        assertTrue(parser.parse(fakeMp3).isEmpty())

        // Invalid box size (< 8 and not 0/1)
        val badBoxSize = concat(writeIntBE(4), "moov".toByteArray(Charsets.ISO_8859_1))
        assertTrue(parser.parse(badBoxSize).isEmpty())

        // Extended box size < 16
        val badExtSize = concat(
            writeIntBE(1),
            "mdat".toByteArray(Charsets.ISO_8859_1),
            writeLongBE(10L),
        )
        assertTrue(parser.parse(badExtSize).isEmpty())

        // Declared entry count exceeds remaining chpl bytes
        val truncatedChpl = ByteArrayOutputStream().apply {
            write(1)
            write(byteArrayOf(0, 0, 0))
            write(byteArrayOf(0, 0, 0, 0))
            write(2) // claims 2 chapters
            write(writeLongBE(0L))
            write(10) // claims 10-byte title, only 3 bytes follow
            write("abc".toByteArray(Charsets.UTF_8))
        }.toByteArray()
        val truncatedMp4 = box("moov", box("udta", box("chpl", truncatedChpl)))
        assertTrue(parser.parse(truncatedMp4).isEmpty())

        // Valid buffer cut off mid-title
        val fullMp4 = box(
            "moov",
            box(
                "udta",
                box("chpl", buildChplPayload(1, listOf(0L to "Длинное название главы"))),
            ),
        )
        assertTrue(parser.parse(fullMp4.copyOf(fullMp4.size - 5)).isEmpty())

        // Negative signed timestamp (corrupt high bit set)
        val negativeTsPayload = ByteArrayOutputStream().apply {
            write(1)
            write(byteArrayOf(0, 0, 0))
            write(byteArrayOf(0, 0, 0, 0))
            write(1)
            write(writeLongBE(-1L))
            write(1)
            write('A'.code)
        }.toByteArray()
        assertTrue(parser.parse(box("moov", box("udta", box("chpl", negativeTsPayload)))).isEmpty())
    }

    private fun buildChplPayload(
        version: Int,
        entries: List<Pair<Long, String>>,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(version)
        out.write(byteArrayOf(0, 0, 0))
        if (version == 1) {
            out.write(byteArrayOf(0, 0, 0, 0))
        }
        out.write(entries.size)
        for ((startMs, title) in entries) {
            val titleBytes = title.toByteArray(Charsets.UTF_8)
            out.write(writeLongBE(startMs * 10_000L))
            out.write(titleBytes.size)
            out.write(titleBytes)
        }
        return out.toByteArray()
    }

    private fun box(type: String, payload: ByteArray): ByteArray = concat(
        writeIntBE(8 + payload.size),
        type.toByteArray(Charsets.ISO_8859_1),
        payload,
    )

    private fun extendedBox(type: String, payload: ByteArray): ByteArray = concat(
        writeIntBE(1),
        type.toByteArray(Charsets.ISO_8859_1),
        writeLongBE(16L + payload.size.toLong()),
        payload,
    )

    private fun boxWithZeroSize(type: String, payload: ByteArray): ByteArray = concat(
        writeIntBE(0),
        type.toByteArray(Charsets.ISO_8859_1),
        payload,
    )

    private fun concat(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (part in parts) {
            out.write(part)
        }
        return out.toByteArray()
    }

    private fun writeIntBE(value: Int): ByteArray = byteArrayOf(
        ((value ushr 24) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        (value and 0xFF).toByte(),
    )

    private fun writeLongBE(value: Long): ByteArray = byteArrayOf(
        ((value ushr 56) and 0xFFL).toByte(),
        ((value ushr 48) and 0xFFL).toByte(),
        ((value ushr 40) and 0xFFL).toByte(),
        ((value ushr 32) and 0xFFL).toByte(),
        ((value ushr 24) and 0xFFL).toByte(),
        ((value ushr 16) and 0xFFL).toByte(),
        ((value ushr 8) and 0xFFL).toByte(),
        (value and 0xFFL).toByte(),
    )

    private class TrackingShortSkipInputStream(
        input: InputStream,
    ) : FilterInputStream(input) {
        var closed: Boolean = false
            private set

        override fun skip(n: Long): Long = if (n > 0L) super.skip(minOf(n, 7L)) else 0L

        override fun close() {
            closed = true
            super.close()
        }
    }
}
