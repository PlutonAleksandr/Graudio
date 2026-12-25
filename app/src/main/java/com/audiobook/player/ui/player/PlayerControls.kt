package com.audiobook.player.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.audiobook.player.ui.common.BookCoverImage
import com.audiobook.player.ui.common.TimeFormatter

@Composable
fun PlayerErrorBanner(
    message: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Скрыть сообщение",
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun PlayerCoverAndInfo(
    bookTitle: String,
    bookAuthor: String,
    volumeName: String?,
    chapterTitle: String,
    coverPath: String?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .widthIn(max = 310.dp)
                .aspectRatio(1f)
                .shadow(elevation = 14.dp, shape = RoundedCornerShape(20.dp)),
        ) {
            BookCoverImage(
                coverPath = coverPath,
                contentDescription = bookTitle,
                shape = RoundedCornerShape(20.dp),
                iconSize = 72.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
            )
        }
        Spacer(modifier = Modifier.height(22.dp))
        Text(
            text = bookTitle,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = bookAuthor,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!volumeName.isNullOrBlank() || chapterTitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            val chapterLine = buildString {
                if (!volumeName.isNullOrBlank()) {
                    append(volumeName)
                    if (chapterTitle.isNotBlank()) append(" • ")
                }
                append(chapterTitle)
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            ) {
                Text(
                    text = chapterLine,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
fun ChapterSeekSection(
    chapterId: String?,
    chapterPositionMs: Long,
    chapterDurationMs: Long,
    progressFraction: Double,
    remainingMs: Long,
    isCompleted: Boolean,
    playbackSpeed: Float,
    onSeekToChapterPosition: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeDuration = chapterDurationMs.coerceAtLeast(1L).toFloat()
    var isDragging by remember(chapterId) { mutableStateOf(false) }
    var dragPositionMs by remember(chapterId) { mutableFloatStateOf(0f) }

    val sliderValue = if (isDragging) {
        dragPositionMs.coerceIn(0f, safeDuration)
    } else {
        chapterPositionMs.toFloat().coerceIn(0f, safeDuration)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Slider(
            value = if (chapterDurationMs > 0L) sliderValue else 0f,
            onValueChange = { value ->
                isDragging = true
                dragPositionMs = value
            },
            onValueChangeFinished = {
                val targetMs = dragPositionMs.toLong().coerceIn(0L, chapterDurationMs)
                onSeekToChapterPosition(targetMs)
                isDragging = false
            },
            valueRange = 0f..safeDuration,
            enabled = chapterDurationMs > 0L,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = TimeFormatter.formatTimestamp(
                    if (isDragging) dragPositionMs.toLong() else chapterPositionMs,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = TimeFormatter.formatTimestamp(chapterDurationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        LinearProgressIndicator(
            progress = { progressFraction.toFloat().coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Книга: ${TimeFormatter.formatPercent(progressFraction)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val remainingText = buildString {
                append(TimeFormatter.formatRemainingLabel(remainingMs, isCompleted))
                if (!isCompleted && remainingMs > 0L && !TimeFormatter.isSameSpeed(playbackSpeed, 1.0f)) {
                    append(" (${TimeFormatter.formatSpeed(playbackSpeed)})")
                }
            }
            Text(
                text = remainingText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
