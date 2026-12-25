package com.audiobook.player.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.audiobook.player.R
import com.audiobook.player.player.SleepTimerMode
import com.audiobook.player.ui.common.TimeFormatter

@Composable
fun TransportControlsRow(
    isPlaying: Boolean,
    isBuffering: Boolean,
    rewindStepMs: Long,
    forwardStepMs: Long,
    hasPreviousChapter: Boolean,
    hasNextChapter: Boolean,
    onPreviousChapter: () -> Unit,
    onRewind: () -> Unit,
    onPlayPause: () -> Unit,
    onForward: () -> Unit,
    onNextChapter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rewindSeconds = TimeFormatter.formatStepSeconds(rewindStepMs)
    val forwardSeconds = TimeFormatter.formatStepSeconds(forwardStepMs)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onPreviousChapter,
            enabled = hasPreviousChapter,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipPrevious,
                contentDescription = "Предыдущая глава",
                modifier = Modifier.size(32.dp),
            )
        }

        SeekStepButton(
            isForward = false,
            seconds = rewindSeconds,
            onClick = onRewind,
        )

        FilledIconButton(
            onClick = onPlayPause,
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier.size(72.dp),
        ) {
            if (isBuffering && !isPlaying) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(30.dp),
                )
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Пауза" else "Воспроизвести",
                    modifier = Modifier.size(40.dp),
                )
            }
        }

        SeekStepButton(
            isForward = true,
            seconds = forwardSeconds,
            onClick = onForward,
        )

        IconButton(
            onClick = onNextChapter,
            enabled = hasNextChapter,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SkipNext,
                contentDescription = "Следующая глава",
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

@Composable
private fun SeekStepButton(
    isForward: Boolean,
    seconds: Int,
    onClick: () -> Unit,
) {
    val label = if (isForward) "+$seconds с" else "-$seconds с"
    val usePresetIcon = (!isForward && seconds == 15) || (isForward && seconds == 30)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        if (usePresetIcon) {
            Icon(
                painter = painterResource(
                    id = if (isForward) R.drawable.ic_forward_30 else R.drawable.ic_replay_15,
                ),
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(32.dp),
            )
        } else {
            Icon(
                imageVector = if (isForward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(30.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun PlayerBottomToolbar(
    playbackSpeed: Float,
    sleepTimerMode: SleepTimerMode,
    sleepTimerRemainingMs: Long?,
    bookmarksCount: Int,
    onSpeedClick: () -> Unit,
    onSleepTimerClick: () -> Unit,
    onChaptersClick: () -> Unit,
    onBookmarksClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val timerActive = sleepTimerMode != SleepTimerMode.Off
    val timerLabel = when {
        sleepTimerMode == SleepTimerMode.EndOfChapter -> "Глава"
        timerActive && sleepTimerRemainingMs != null ->
            TimeFormatter.formatTimestamp(sleepTimerRemainingMs)
        else -> "Таймер"
    }
    val bookmarksLabel = if (bookmarksCount > 0) "Закл. ($bookmarksCount)" else "Закладки"

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            ToolbarItem(
                icon = Icons.Rounded.Speed,
                label = TimeFormatter.formatSpeed(playbackSpeed),
                highlighted = !TimeFormatter.isSameSpeed(playbackSpeed, 1.0f),
                onClick = onSpeedClick,
                modifier = Modifier.weight(1f),
            )
            ToolbarItem(
                icon = Icons.Rounded.Bedtime,
                label = timerLabel,
                highlighted = timerActive,
                onClick = onSleepTimerClick,
                modifier = Modifier.weight(1f),
            )
            ToolbarItem(
                icon = Icons.AutoMirrored.Rounded.FormatListBulleted,
                label = "Главы",
                highlighted = false,
                onClick = onChaptersClick,
                modifier = Modifier.weight(1f),
            )
            ToolbarItem(
                icon = Icons.Rounded.Bookmarks,
                label = bookmarksLabel,
                highlighted = false,
                onClick = onBookmarksClick,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ToolbarItem(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = if (highlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
