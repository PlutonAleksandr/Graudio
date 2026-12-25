package com.audiobook.player.ui.sheets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BedtimeOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.audiobook.player.player.SleepTimerMode
import com.audiobook.player.ui.common.TimeFormatter

private val TimerPresetMinutes = listOf(15, 30, 45, 60)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(
    activeMode: SleepTimerMode,
    remainingMs: Long?,
    isFadingOut: Boolean,
    hasActiveChapter: Boolean,
    onSelectMode: (SleepTimerMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Text(
                text = "Таймер сна",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))

            if (activeMode != SleepTimerMode.Off) {
                ActiveTimerBanner(
                    activeMode = activeMode,
                    remainingMs = remainingMs,
                    isFadingOut = isFadingOut,
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            HorizontalDivider()
            Spacer(modifier = Modifier.height(6.dp))

            TimerOptionRow(
                icon = Icons.Rounded.BedtimeOff,
                label = "Выкл",
                selected = activeMode == SleepTimerMode.Off,
                onClick = {
                    onSelectMode(SleepTimerMode.Off)
                    onDismiss()
                },
            )
            TimerPresetMinutes.forEach { minutes ->
                val durationMs = minutes * 60_000L
                val selected = activeMode is SleepTimerMode.Timed && activeMode.durationMs == durationMs
                TimerOptionRow(
                    icon = Icons.Rounded.Timer,
                    label = "$minutes мин",
                    selected = selected,
                    onClick = {
                        onSelectMode(SleepTimerMode.Timed(durationMs))
                        onDismiss()
                    },
                )
            }
            TimerOptionRow(
                icon = Icons.Rounded.AutoStories,
                label = "До конца главы",
                selected = activeMode == SleepTimerMode.EndOfChapter,
                enabled = hasActiveChapter,
                onClick = {
                    onSelectMode(SleepTimerMode.EndOfChapter)
                    onDismiss()
                },
            )
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun ActiveTimerBanner(
    activeMode: SleepTimerMode,
    remainingMs: Long?,
    isFadingOut: Boolean,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Bedtime,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                val titleText = when {
                    activeMode == SleepTimerMode.EndOfChapter && remainingMs != null ->
                        "До конца главы • ${TimeFormatter.formatTimestamp(remainingMs)}"
                    activeMode == SleepTimerMode.EndOfChapter ->
                        "Остановится в конце главы"
                    remainingMs != null ->
                        "Осталось ${TimeFormatter.formatTimestamp(remainingMs)}"
                    else -> "Таймер активен"
                }
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                if (isFadingOut) {
                    Text(
                        text = "Плавное затухание громкости…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}

@Composable
private fun TimerOptionRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = contentColor,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Выбрано",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
