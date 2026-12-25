package com.audiobook.player.data.scanner

import com.audiobook.player.domain.logic.EmbeddedChapter
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Pure Kotlin parser for Nero `chpl` chapter atoms located at `moov -> udta -> chpl`
 * inside MP4/M4B/M4A containers. Never loads the full file into memory and never closes
 * the caller-provided [InputStream].
 */
class Mp4ChapterParser {

    fun parse(bytes: ByteArray): List<EmbeddedChapter> {
        if (bytes.size < MIN_BOX_SIZE) return emptyList()
        return ByteArrayInputStream(bytes).use(::parse)
    }

    fun parse(inputStream: InputStream): List<EmbeddedChapter> = try {
        val stream = BoxStream(inputStream)
        findChaptersInTopLevel(stream)
    } catch (_: Exception) {
        emptyList()
    }

    private fun findChaptersInTopLevel(stream: BoxStream): List<EmbeddedChapter> {
        while (true) {
            val box = stream.readBoxHeader(maxRemaining = Long.MAX_VALUE) ?: return emptyList()
            if (!box.hasPrintableAsciiType) return emptyList()

            if (box.type == BOX_MOOV) {
                val chapters = findChaptersInContainer(
                    stream = stream,
                    containerPayloadSize = box.payloadSize,
                    targetChildType = BOX_UDTA,
                ) { udtaPayloadSize ->
                    findChaptersInContainer(
                        stream = stream,
                        containerPayloadSize = udtaPayloadSize,
                        targetChildType = BOX_CHPL,
                        onTarget = { chplPayloadSize -> readAndParseChpl(stream, chplPayloadSize) },
                    )
                }
                if (chapters.isNotEmpty()) return chapters
                if (box.payloadSize == Long.MAX_VALUE) return emptyList()
            } else {
                if (box.payloadSize == Long.MAX_VALUE) return emptyList()
                if (!stream.skipFully(box.payloadSize)) return emptyList()
            }
        }
    }

    private fun findChaptersInContainer(
        stream: BoxStream,
        containerPayloadSize: Long,
        targetChildType: String,
        onTarget: (payloadSize: Long) -> List<EmbeddedChapter>,
    ): List<EmbeddedChapter> {
        val containerEnd = safeEnd(stream.position, containerPayloadSize)

        while (containerEnd == Long.MAX_VALUE || containerEnd - stream.position >= MIN_BOX_SIZE) {
            val maxRemaining = if (containerEnd == Long.MAX_VALUE) {
                Long.MAX_VALUE
            } else {
                containerEnd - stream.position
            }
            val box = stream.readBoxHeader(maxRemaining) ?: return emptyList()
            val childEnd = safeEnd(stream.position, box.payloadSize)

            if (box.type == targetChildType) {
                val result = onTarget(box.payloadSize)
                if (result.isNotEmpty()) return result
            }

            if (childEnd == Long.MAX_VALUE) {
                return emptyList()
            }
            val unread = childEnd - stream.position
            if (unread > 0L && !stream.skipFully(unread)) {
                return emptyList()
            }
        }

        if (containerEnd != Long.MAX_VALUE && containerEnd > stream.position) {
            stream.skipFully(containerEnd - stream.position)
        }
        return emptyList()
    }

    private fun readAndParseChpl(
        stream: BoxStream,
        payloadSize: Long,
    ): List<EmbeddedChapter> {
        val payload = if (payloadSize == Long.MAX_VALUE) {
            stream.readBoundedUntilEof(MAX_CHPL_BYTES)
        } else {
            if (payloadSize < MIN_CHPL_PAYLOAD_BYTES || payloadSize > MAX_CHPL_BYTES) {
                if (payloadSize > 0L) stream.skipFully(payloadSize)
                return emptyList()
            }
            stream.readExact(payloadSize.toInt())
        } ?: return emptyList()

        return parseChplPayload(payload)
    }

    private fun parseChplPayload(payload: ByteArray): List<EmbeddedChapter> {
        if (payload.size < MIN_CHPL_PAYLOAD_BYTES) return emptyList()

        val version = payload[0].toInt() and 0xFF
        var offset = when (version) {
            0 -> 4
            1 -> {
                if (payload.size < MIN_CHPL_V1_PAYLOAD_BYTES) return emptyList()
                8
            }
            else -> return emptyList()
        }

        val entryCount = payload[offset].toInt() and 0xFF
        offset += 1
        if (entryCount == 0) return emptyList()

        val chapters = ArrayList<EmbeddedChapter>(entryCount)
        for (i in 0 until entryCount) {
            if (offset + ENTRY_FIXED_BYTES > payload.size) return emptyList()

            val start100ns = readLongBE(payload, offset)
            offset += 8
            if (start100ns < 0L) return emptyList()

            val titleLength = payload[offset].toInt() and 0xFF
            offset += 1
            if (offset + titleLength > payload.size) return emptyList()

            val title = String(payload, offset, titleLength, Charsets.UTF_8)
                .trimEnd('\u0000')
                .trim()
            offset += titleLength

            chapters.add(
                EmbeddedChapter(
                    title = title,
                    startMs = start100ns / TICKS_PER_MS,
                ),
            )
        }

        return chapters.sortedBy { it.startMs }
    }

    private data class BoxHeader(
        val type: String,
        val payloadSize: Long,
        val hasPrintableAsciiType: Boolean,
    )

    private class BoxStream(private val input: InputStream) {
        var position: Long = 0L
            private set

        private val headerBuffer = ByteArray(MIN_BOX_SIZE)
        private val extendedSizeBuffer = ByteArray(8)
        private val skipScratch = ByteArray(SKIP_BUFFER_BYTES)

        fun readBoxHeader(maxRemaining: Long): BoxHeader? {
            if (maxRemaining != Long.MAX_VALUE && maxRemaining < MIN_BOX_SIZE) return null
            if (!fillBuffer(headerBuffer, MIN_BOX_SIZE)) return null

            val size32 = readUInt32BE(headerBuffer, 0)
            val printableType = isPrintableAscii(headerBuffer, 4, 4)
            val type = String(headerBuffer, 4, 4, Charsets.ISO_8859_1)

            val headerSize: Long
            val boxSize: Long
            when {
                size32 == 1L -> {
                    if (maxRemaining != Long.MAX_VALUE && maxRemaining < EXTENDED_HEADER_SIZE) {
                        return null
                    }
                    if (!fillBuffer(extendedSizeBuffer, 8)) return null
                    val extendedSize = readLongBE(extendedSizeBuffer, 0)
                    if (extendedSize < EXTENDED_HEADER_SIZE) return null
                    headerSize = EXTENDED_HEADER_SIZE
                    boxSize = extendedSize
                }
                size32 == 0L -> {
                    headerSize = MIN_BOX_SIZE.toLong()
                    boxSize = maxRemaining
                }
                size32 < MIN_BOX_SIZE -> return null
                else -> {
                    headerSize = MIN_BOX_SIZE.toLong()
                    boxSize = size32
                }
            }

            if (maxRemaining != Long.MAX_VALUE && boxSize > maxRemaining) return null
            val payloadSize = if (boxSize == Long.MAX_VALUE) {
                Long.MAX_VALUE
            } else {
                boxSize - headerSize
            }
            return BoxHeader(
                type = type,
                payloadSize = payloadSize,
                hasPrintableAsciiType = printableType,
            )
        }

        fun readExact(length: Int): ByteArray? {
            if (length < 0) return null
            val buffer = ByteArray(length)
            return if (fillBuffer(buffer, length)) buffer else null
        }

        fun readBoundedUntilEof(maxBytes: Int): ByteArray? {
            val output = ByteArrayOutputStream(minOf(256, maxBytes))
            val chunk = ByteArray(minOf(SKIP_BUFFER_BYTES, maxBytes))
            var totalRead = 0
            while (true) {
                val read = input.read(chunk)
                if (read == -1) break
                if (read == 0) continue
                position += read
                if (read > maxBytes - totalRead) return null
                output.write(chunk, 0, read)
                totalRead += read
            }
            return output.toByteArray()
        }

        fun skipFully(count: Long): Boolean {
            var remaining = count
            while (remaining > 0L) {
                val skipped = input.skip(remaining)
                if (skipped > 0L) {
                    position += skipped
                    remaining -= skipped
                } else {
                    val toRead = minOf(remaining, skipScratch.size.toLong()).toInt()
                    val read = input.read(skipScratch, 0, toRead)
                    if (read == -1) return false
                    if (read > 0) {
                        position += read
                        remaining -= read
                    }
                }
            }
            return true
        }

        private fun fillBuffer(buffer: ByteArray, length: Int): Boolean {
            var offset = 0
            while (offset < length) {
                val read = input.read(buffer, offset, length - offset)
                if (read == -1) return false
                position += read
                offset += read
            }
            return true
        }
    }

    companion object {
        private const val BOX_MOOV = "moov"
        private const val BOX_UDTA = "udta"
        private const val BOX_CHPL = "chpl"

        private const val MIN_BOX_SIZE = 8
        private const val EXTENDED_HEADER_SIZE = 16L
        private const val MIN_CHPL_PAYLOAD_BYTES = 5
        private const val MIN_CHPL_V1_PAYLOAD_BYTES = 9
        private const val ENTRY_FIXED_BYTES = 9
        private const val MAX_CHPL_BYTES = 1 * 1024 * 1024
        private const val SKIP_BUFFER_BYTES = 8 * 1024
        private const val TICKS_PER_MS = 10_000L

        private fun readUInt32BE(bytes: ByteArray, offset: Int): Long =
            ((bytes[offset].toLong() and 0xFFL) shl 24) or
                ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
                ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
                (bytes[offset + 3].toLong() and 0xFFL)

        private fun readLongBE(bytes: ByteArray, offset: Int): Long =
            ((bytes[offset].toLong() and 0xFFL) shl 56) or
                ((bytes[offset + 1].toLong() and 0xFFL) shl 48) or
                ((bytes[offset + 2].toLong() and 0xFFL) shl 40) or
                ((bytes[offset + 3].toLong() and 0xFFL) shl 32) or
                ((bytes[offset + 4].toLong() and 0xFFL) shl 24) or
                ((bytes[offset + 5].toLong() and 0xFFL) shl 16) or
                ((bytes[offset + 6].toLong() and 0xFFL) shl 8) or
                (bytes[offset + 7].toLong() and 0xFFL)

        private fun safeEnd(position: Long, payloadSize: Long): Long =
            if (payloadSize == Long.MAX_VALUE || payloadSize > Long.MAX_VALUE - position) {
                Long.MAX_VALUE
            } else {
                position + payloadSize
            }

        private fun isPrintableAscii(bytes: ByteArray, offset: Int, length: Int): Boolean {
            for (i in offset until offset + length) {
                val value = bytes[i].toInt() and 0xFF
                if (value !in 0x20..0x7E) return false
            }
            return true
        }
    }
}
