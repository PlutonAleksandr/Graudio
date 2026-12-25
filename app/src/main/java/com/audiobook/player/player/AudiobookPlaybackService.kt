package com.audiobook.player.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.audiobook.player.AudiobookApp
import com.audiobook.player.MainActivity
import com.audiobook.player.R
import com.audiobook.player.di.AppContainer
import com.audiobook.player.domain.model.DEFAULT_FORWARD_STEP_MS
import com.audiobook.player.domain.model.DEFAULT_REWIND_STEP_MS
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class AudiobookPlaybackService : MediaSessionService() {

    private lateinit var appContainer: AppContainer
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var progressAutoSaver: ProgressAutoSaver? = null

    private val rewindCommand = SessionCommand(ACTION_REWIND_15S, Bundle.EMPTY)
    private val forwardCommand = SessionCommand(ACTION_FORWARD_30S, Bundle.EMPTY)

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val player = exoPlayer ?: return
            if (isPlaying) {
                progressAutoSaver?.start()
            } else {
                progressAutoSaver?.stop()
                if (player.playerError == null && player.playbackState != Player.STATE_IDLE) {
                    launchSaveNow()
                }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val player = exoPlayer ?: return
            val shouldSave = !playWhenReady &&
                player.playerError == null &&
                player.playbackState != Player.STATE_IDLE &&
                (
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS ||
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY ||
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
                    )
            if (shouldSave) {
                launchSaveNow()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (mediaItem != null && reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                launchSaveNow()
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            val player = exoPlayer ?: return
            if (
                reason == Player.DISCONTINUITY_REASON_SEEK &&
                player.playerError == null &&
                player.playbackState != Player.STATE_IDLE &&
                player.currentMediaItem != null
            ) {
                launchSaveNow()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                progressAutoSaver?.stop()
                val endedSnapshot = captureProgressSnapshot(isEnded = true) ?: return
                serviceScope.launch {
                    progressAutoSaver?.saveNow(snapshotOverride = endedSnapshot)
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            progressAutoSaver?.stop()
        }
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val baseResult = super.onConnect(session, controller)
            val sessionCommands = baseResult.availableSessionCommands.buildUpon()
                .add(rewindCommand)
                .add(forwardCommand)
                .build()
            val playerCommands = if (session.isMediaNotificationController(controller)) {
                baseResult.availablePlayerCommands.buildUpon()
                    .remove(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .remove(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .remove(Player.COMMAND_SEEK_TO_NEXT)
                    .remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .build()
            } else {
                baseResult.availablePlayerCommands
            }
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(sessionCommands)
                .setAvailablePlayerCommands(playerCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                ACTION_REWIND_15S -> {
                    session.player.seekBack()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                ACTION_FORWARD_30S -> {
                    session.player.seekForward()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    override fun onCreate() {
        super.onCreate()
        appContainer = (application as AudiobookApp).container

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(DEFAULT_REWIND_STEP_MS)
            .setSeekForwardIncrementMs(DEFAULT_FORWARD_STEP_MS)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.addListener(playerListener)
        exoPlayer = player

        progressAutoSaver = ProgressAutoSaver(
            scope = serviceScope,
            bookRepository = appContainer.bookRepository,
            timelineCalculator = appContainer.timelineCalculator,
            ioDispatcher = appContainer.ioDispatcher,
            snapshotProvider = { captureProgressSnapshot(isEnded = false) },
        )

        val rewindButton = buildSeekButton(
            command = rewindCommand,
            displayName = getString(R.string.playback_rewind_15),
            iconResId = R.drawable.ic_replay_15,
            compactViewIndex = 0,
        )
        val forwardButton = buildSeekButton(
            command = forwardCommand,
            displayName = getString(R.string.playback_forward_30),
            iconResId = R.drawable.ic_forward_30,
            compactViewIndex = 2,
        )

        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivity)
            .setCallback(sessionCallback)
            .setCustomLayout(ImmutableList.of(rewindButton, forwardButton))
            .build()

        setMediaNotificationProvider(
            AudiobookNotificationProvider(
                context = this,
                rewindButton = rewindButton,
                forwardButton = forwardButton,
            ),
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        val isPlaybackOngoing = player != null &&
            player.playWhenReady &&
            player.mediaItemCount > 0 &&
            player.playbackState != Player.STATE_IDLE &&
            player.playbackState != Player.STATE_ENDED

        if (!isPlaybackOngoing) {
            saveSnapshotOnAppScope(isEnded = player?.playbackState == Player.STATE_ENDED)
            stopSelf()
        }
    }

    override fun onDestroy() {
        progressAutoSaver?.stop()
        saveSnapshotOnAppScope(isEnded = exoPlayer?.playbackState == Player.STATE_ENDED)

        exoPlayer?.removeListener(playerListener)
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        exoPlayer = null
        progressAutoSaver = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun launchSaveNow() {
        serviceScope.launch {
            progressAutoSaver?.saveNow()
        }
    }

    private fun saveSnapshotOnAppScope(isEnded: Boolean) {
        val player = exoPlayer ?: return
        if (player.playerError != null) return
        val snapshot = captureProgressSnapshot(isEnded = isEnded) ?: return
        val saver = progressAutoSaver ?: return
        appContainer.applicationScope.launch(appContainer.ioDispatcher) {
            saver.persistSnapshot(snapshot)
        }
    }

    private fun captureProgressSnapshot(isEnded: Boolean): ProgressSnapshot? {
        val player = exoPlayer ?: return null
        val item = player.currentMediaItem ?: return null
        val extras = item.mediaMetadata.extras ?: return null
        val bookId = extras.getString(EXTRA_BOOK_ID)?.takeIf { it.isNotBlank() } ?: return null
        val trackId = item.mediaId.takeIf { it.isNotBlank() } ?: return null
        val totalDurationMs = extras.getLong(EXTRA_TOTAL_DURATION_MS, 0L)
        return ProgressSnapshot(
            bookId = bookId,
            trackId = trackId,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            totalDurationMs = totalDurationMs,
            isPlaybackEnded = isEnded,
        )
    }

    private fun buildSeekButton(
        command: SessionCommand,
        displayName: String,
        iconResId: Int,
        compactViewIndex: Int,
    ): CommandButton {
        val extras = Bundle().apply {
            putInt(DefaultMediaNotificationProvider.COMMAND_KEY_COMPACT_VIEW_INDEX, compactViewIndex)
        }
        return CommandButton.Builder()
            .setSessionCommand(command)
            .setDisplayName(displayName)
            .setIconResId(iconResId)
            .setEnabled(true)
            .setExtras(extras)
            .build()
    }

    private class AudiobookNotificationProvider(
        context: AudiobookPlaybackService,
        private val rewindButton: CommandButton,
        private val forwardButton: CommandButton,
    ) : DefaultMediaNotificationProvider(context) {

        override fun getMediaButtons(
            session: MediaSession,
            playerCommands: Player.Commands,
            customLayout: ImmutableList<CommandButton>,
            showPauseButton: Boolean,
        ): ImmutableList<CommandButton> {
            val defaults = super.getMediaButtons(session, playerCommands, customLayout, showPauseButton)
            val playPauseButton = defaults.firstOrNull {
                it.playerCommand == Player.COMMAND_PLAY_PAUSE
            }
            val builder = ImmutableList.builder<CommandButton>()
            builder.add(rewindButton)
            if (playPauseButton != null) {
                builder.add(playPauseButton)
            }
            builder.add(forwardButton)
            return builder.build()
        }

        override fun addNotificationActions(
            mediaSession: MediaSession,
            mediaButtons: ImmutableList<CommandButton>,
            builder: NotificationCompat.Builder,
            actionFactory: MediaNotification.ActionFactory,
        ): IntArray {
            super.addNotificationActions(mediaSession, mediaButtons, builder, actionFactory)
            return IntArray(minOf(mediaButtons.size, 3)) { it }
        }
    }
}
