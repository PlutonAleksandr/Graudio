package com.audiobook.player.data.scanner

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AudioMetadata(
    val title: String? = null,
    val album: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val durationMs: Long = 0L,
    val embeddedCoverBytes: ByteArray? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioMetadata) return false
        return title == other.title &&
            album == other.album &&
            artist == other.artist &&
            albumArtist == other.albumArtist &&
            durationMs == other.durationMs &&
            embeddedCoverBytes.contentEquals(other.embeddedCoverBytes)
    }

    override fun hashCode(): Int {
        var result = title?.hashCode() ?: 0
        result = 31 * result + (album?.hashCode() ?: 0)
        result = 31 * result + (artist?.hashCode() ?: 0)
        result = 31 * result + (albumArtist?.hashCode() ?: 0)
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + (embeddedCoverBytes?.contentHashCode() ?: 0)
        return result
    }
}

enum class MetadataFailureReason {
    SECURITY_ERROR,
    CORRUPT_OR_UNSUPPORTED,
}

sealed class MetadataReadResult {
    data class Success(val metadata: AudioMetadata) : MetadataReadResult()
    data class Failure(
        val reason: MetadataFailureReason,
        val message: String,
    ) : MetadataReadResult()
}

class AudioMetadataReader(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    private val appContext: Context = context.applicationContext

    suspend fun read(
        uri: Uri,
        includeEmbeddedCover: Boolean = true,
    ): MetadataReadResult = withContext(ioDispatcher) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(appContext, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
            val title = retriever.extractClean(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val album = retriever.extractClean(MediaMetadataRetriever.METADATA_KEY_ALBUM)
            val artist = retriever.extractClean(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val albumArtist = retriever.extractClean(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            val coverBytes = if (includeEmbeddedCover) {
                runCatching { retriever.embeddedPicture }.getOrNull()?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            MetadataReadResult.Success(
                AudioMetadata(
                    title = title,
                    album = album,
                    artist = artist,
                    albumArtist = albumArtist,
                    durationMs = durationMs,
                    embeddedCoverBytes = coverBytes,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Log.w(TAG, "Security error reading metadata for $uri", e)
            MetadataReadResult.Failure(
                reason = MetadataFailureReason.SECURITY_ERROR,
                message = e.message ?: "Нет доступа к файлу",
            )
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Invalid media source $uri", e)
            MetadataReadResult.Failure(
                reason = MetadataFailureReason.CORRUPT_OR_UNSUPPORTED,
                message = e.message ?: "Повреждённый или неподдерживаемый файл",
            )
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to read metadata for $uri", e)
            MetadataReadResult.Failure(
                reason = MetadataFailureReason.CORRUPT_OR_UNSUPPORTED,
                message = e.message ?: "Не удалось прочитать метаданные файла",
            )
        } finally {
            runCatching { retriever.release() }
                .onFailure { Log.w(TAG, "Failed to release MediaMetadataRetriever", it) }
        }
    }

    private fun MediaMetadataRetriever.extractClean(keyCode: Int): String? =
        extractMetadata(keyCode)?.trim()?.ifBlank { null }

    companion object {
        private const val TAG = "AudioMetadataReader"
    }
}
