package com.audiobook.player.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

internal class MediaControllerConnector(
    context: Context,
    private val playerListener: Player.Listener,
    private val onConnected: (MediaController) -> Unit,
) {
    private val appContext: Context = context.applicationContext
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var isReleased = false

    val current: MediaController?
        get() = mediaController

    suspend fun getOrConnect(): MediaController {
        check(!isReleased) { "MediaControllerConnector is released" }
        mediaController?.let { return it }

        val future = controllerFuture ?: run {
            val token = SessionToken(
                appContext,
                ComponentName(appContext, AudiobookPlaybackService::class.java),
            )
            MediaController.Builder(appContext, token).buildAsync().also {
                controllerFuture = it
            }
        }

        return suspendCancellableCoroutine { continuation ->
            future.addListener(
                {
                    try {
                        val controller = future.get()
                        if (isReleased) {
                            MediaController.releaseFuture(future)
                            continuation.cancel()
                            return@addListener
                        }
                        if (mediaController !== controller) {
                            mediaController?.removeListener(playerListener)
                            mediaController = controller
                            controller.addListener(playerListener)
                            onConnected(controller)
                        }
                        continuation.resume(controller)
                    } catch (e: CancellationException) {
                        continuation.cancel(e)
                    } catch (e: Exception) {
                        controllerFuture = null
                        continuation.resumeWithException(e)
                    }
                },
                ContextCompat.getMainExecutor(appContext),
            )
        }
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
    }
}
