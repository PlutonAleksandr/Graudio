package com.audiobook.player

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.audiobook.player.domain.model.UserSettings
import com.audiobook.player.ui.navigation.AppNavGraph
import com.audiobook.player.ui.navigation.SafPickerResult
import com.audiobook.player.ui.theme.AudiobookPlayerTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

class MainActivity : ComponentActivity() {

    private val safResultsChannel = Channel<SafPickerResult>(Channel.BUFFERED)
    private var pendingRebindBookId: String? = null

    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        val rebindBookId = pendingRebindBookId
        pendingRebindBookId = null
        if (uri == null) return@registerForActivityResult
        val persisted = takePersistableReadPermission(uri)
        val result = if (rebindBookId != null) {
            SafPickerResult.RebindFile(
                bookId = rebindBookId,
                uri = uri,
                permissionWarning = !persisted,
            )
        } else {
            SafPickerResult.AddFile(
                uri = uri,
                permissionWarning = !persisted,
            )
        }
        safResultsChannel.trySend(result)
    }

    private val openDocumentTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        val rebindBookId = pendingRebindBookId
        pendingRebindBookId = null
        if (uri == null) return@registerForActivityResult
        val persisted = takePersistableReadPermission(uri)
        val result = if (rebindBookId != null) {
            SafPickerResult.RebindFolder(
                bookId = rebindBookId,
                uri = uri,
                permissionWarning = !persisted,
            )
        } else {
            SafPickerResult.AddFolder(
                uri = uri,
                permissionWarning = !persisted,
            )
        }
        safResultsChannel.trySend(result)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            Log.i(TAG, "POST_NOTIFICATIONS permission denied")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingRebindBookId = savedInstanceState?.getString(KEY_PENDING_REBIND_BOOK_ID)

        if (savedInstanceState == null) {
            requestNotificationPermissionIfNeeded()
        }

        val container = (application as AudiobookApp).container
        val safResults = safResultsChannel.receiveAsFlow()

        setContent {
            val settings by container.settingsRepository.observeSettings()
                .collectAsStateWithLifecycle(initialValue = UserSettings())

            AudiobookPlayerTheme(themeMode = settings.themeMode) {
                AppNavGraph(
                    container = container,
                    safResults = safResults,
                    onPickFile = {
                        pendingRebindBookId = null
                        openDocumentLauncher.launch(AUDIO_MIME_TYPES)
                    },
                    onPickFolder = {
                        pendingRebindBookId = null
                        openDocumentTreeLauncher.launch(null)
                    },
                    onRebindFile = { bookId ->
                        pendingRebindBookId = bookId
                        openDocumentLauncher.launch(AUDIO_MIME_TYPES)
                    },
                    onRebindFolder = { bookId ->
                        pendingRebindBookId = bookId
                        openDocumentTreeLauncher.launch(null)
                    },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_PENDING_REBIND_BOOK_ID, pendingRebindBookId)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun takePersistableReadPermission(uri: Uri): Boolean = try {
        contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
        true
    } catch (e: SecurityException) {
        Log.w(TAG, "Unable to take persistable URI permission for $uri", e)
        false
    }

    companion object {
        private const val TAG = "MainActivity"
        private const val KEY_PENDING_REBIND_BOOK_ID = "pending_rebind_book_id"
        private val AUDIO_MIME_TYPES = arrayOf(
            "audio/*",
            "application/mp4",
            "video/mp4",
            "application/ogg",
            "application/octet-stream",
        )
    }
}
