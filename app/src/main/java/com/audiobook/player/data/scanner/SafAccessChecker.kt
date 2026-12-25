package com.audiobook.player.data.scanner

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.SourceType
import java.io.FileNotFoundException
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Checks whether a book's persisted SAF URI is still accessible without blocking Main.
 */
class SafAccessChecker(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext: Context = context.applicationContext

    suspend fun isBookAccessible(book: Book): Boolean = withContext(ioDispatcher) {
        val uri = try {
            Uri.parse(book.rootUri)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Invalid book URI for ${book.id}", e)
            return@withContext false
        }

        try {
            when (book.sourceType) {
                SourceType.SINGLE_FILE -> checkSingleFile(uri)
                SourceType.DIRECTORY -> checkDirectory(uri)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Log.w(TAG, "Permission lost for ${book.rootUri}", e)
            false
        } catch (e: FileNotFoundException) {
            Log.w(TAG, "File missing for ${book.rootUri}", e)
            false
        } catch (e: IOException) {
            Log.w(TAG, "IO error checking ${book.rootUri}", e)
            false
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Illegal URI argument for ${book.rootUri}", e)
            false
        }
    }

    private fun checkSingleFile(uri: Uri): Boolean {
        appContext.contentResolver.openAssetFileDescriptor(uri, "r")?.use {
            return true
        }
        val doc = DocumentFile.fromSingleUri(appContext, uri) ?: return false
        return doc.exists() && doc.canRead()
    }

    private fun checkDirectory(uri: Uri): Boolean {
        val tree = DocumentFile.fromTreeUri(appContext, uri) ?: return false
        return tree.exists() && tree.canRead()
    }

    companion object {
        private const val TAG = "SafAccessChecker"
    }
}
