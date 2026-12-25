package com.audiobook.player.data.cover

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class CoverCacheManager(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX,
    private val jpegQuality: Int = DEFAULT_JPEG_QUALITY,
) {

    private val appContext: Context = context.applicationContext
    private val coversDir: File = File(appContext.filesDir, COVERS_DIR_NAME)

    fun getCoverFile(bookId: String): File = File(coversDir, "${sanitizeFileName(bookId)}.jpg")

    suspend fun saveCover(bookId: String, imageBytes: ByteArray): String? =
        withContext(ioDispatcher) {
            if (imageBytes.isEmpty()) return@withContext null
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight)
                }
                val decoded = BitmapFactory.decodeByteArray(
                    imageBytes,
                    0,
                    imageBytes.size,
                    decodeOptions,
                ) ?: return@withContext null

                writeResizedCover(bookId, decoded)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "Failed to save embedded cover for $bookId", e)
                null
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "Out of memory decoding embedded cover for $bookId", e)
                null
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Invalid embedded cover data for $bookId", e)
                null
            }
        }

    suspend fun saveCover(bookId: String, imageUri: Uri): String? = withContext(ioDispatcher) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            appContext.contentResolver.openInputStream(imageUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return@withContext null

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight)
            }
            val decoded = appContext.contentResolver.openInputStream(imageUri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            } ?: return@withContext null

            writeResizedCover(bookId, decoded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Log.w(TAG, "Security error reading cover URI for $bookId", e)
            null
        } catch (e: FileNotFoundException) {
            Log.w(TAG, "Cover file not found for $bookId", e)
            null
        } catch (e: IOException) {
            Log.w(TAG, "IO error saving cover URI for $bookId", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Out of memory decoding cover URI for $bookId", e)
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Invalid cover URI data for $bookId", e)
            null
        }
    }

    suspend fun deleteCover(bookId: String): Boolean = withContext(ioDispatcher) {
        val file = getCoverFile(bookId)
        if (!file.exists()) return@withContext false
        try {
            file.delete()
        } catch (e: SecurityException) {
            Log.w(TAG, "Failed to delete cover for $bookId", e)
            false
        }
    }

    private fun writeResizedCover(bookId: String, source: Bitmap): String? {
        var scaled: Bitmap? = null
        var tempFile: File? = null
        try {
            val outputBitmap = scaleDownIfNeeded(source).also {
                if (it !== source) scaled = it
            }
            if (!coversDir.exists() && !coversDir.mkdirs()) {
                return null
            }

            val targetFile = getCoverFile(bookId)
            val tmp = File(coversDir, "${targetFile.name}.tmp").also { tempFile = it }
            FileOutputStream(tmp).use { out ->
                val compressed = outputBitmap.compress(
                    Bitmap.CompressFormat.JPEG,
                    jpegQuality.coerceIn(1, 100),
                    out,
                )
                if (!compressed) return null
                out.flush()
            }

            if (tmp.renameTo(targetFile)) {
                tempFile = null
                return targetFile.absolutePath
            }
            if (targetFile.exists() && !targetFile.delete()) {
                return null
            }
            return if (tmp.renameTo(targetFile)) {
                tempFile = null
                targetFile.absolutePath
            } else {
                null
            }
        } finally {
            scaled?.let {
                if (!it.isRecycled) it.recycle()
            }
            if (!source.isRecycled) {
                source.recycle()
            }
            tempFile?.let {
                if (it.exists()) it.delete()
            }
        }
    }

    private fun scaleDownIfNeeded(source: Bitmap): Bitmap {
        val safeMax = maxDimensionPx.coerceAtLeast(1)
        val width = source.width
        val height = source.height
        if (width <= safeMax && height <= safeMax) return source

        val scale = safeMax.toFloat() / maxOf(width, height).toFloat()
        val targetWidth = (width * scale).roundToInt().coerceAtLeast(1)
        val targetHeight = (height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
    }

    private fun calculateInSampleSize(width: Int, height: Int): Int {
        val safeMax = maxDimensionPx.coerceAtLeast(1)
        var sampleSize = 1
        while (width / sampleSize >= safeMax * 2 || height / sampleSize >= safeMax * 2) {
            sampleSize *= 2
        }
        return sampleSize
    }

    private fun sanitizeFileName(bookId: String): String {
        val cleaned = bookId.replace(INVALID_FILENAME_CHARS, "_").trim('_')
        return cleaned.ifEmpty { "book" }
    }

    companion object {
        private const val TAG = "CoverCacheManager"
        private const val COVERS_DIR_NAME = "covers"
        const val DEFAULT_MAX_DIMENSION_PX = 600
        const val DEFAULT_JPEG_QUALITY = 85
        private val INVALID_FILENAME_CHARS = Regex("[^A-Za-z0-9_-]")
    }
}
