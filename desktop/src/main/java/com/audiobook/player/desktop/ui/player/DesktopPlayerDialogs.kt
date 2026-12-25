package com.audiobook.player.desktop.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.audiobook.player.desktop.player.DesktopSleepTimerMode
import com.audiobook.player.desktop.ui.common.DesktopTimeFormatter
import com.audiobook.player.domain.model.MAX_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MIN_PLAYBACK_SPEED
import com.audiobook.player.domain.model.PLAYBACK_SPEED_STEP
import kotlin.math.roundToInt

private val SPEED_PRESETS = listOf(0.8f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f)
private val SLEEP_PRESETS_MIN = listOf(15, 30, 45, 60)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopSpeedDialog(currentSpeed: Float, onSelectSpeed: (Float) -> Unit, onDismiss: () -> Unit) {
    var draftSpeed by remember(currentSpeed) { mutableStateOf(currentSpeed) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Скорость воспроизведения") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(DesktopTimeFormatter.formatSpeed(draftSpeed), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                Slider(
                    value = draftSpeed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED),
                    onValueChange = { raw ->
                        val stepped = (raw / PLAYBACK_SPEED_STEP).roundToInt() * PLAYBACK_SPEED_STEP
                        draftSpeed = stepped.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
                    },
                    valueRange = MIN_PLAYBACK_SPEED..MAX_PLAYBACK_SPEED,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (preset in SPEED_PRESETS) {
                        FilterChip(
                            selected = DesktopTimeFormatter.isSameSpeed(draftSpeed, preset),
                            onClick = { draftSpeed = preset },
                            label = { Text(DesktopTimeFormatter.formatSpeed(preset)) },
                        )
                    }
                }
                Text("Тон голоса сохраняется автоматически (mpv audio-pitch-correction).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(onClick = { onSelectSpeed(draftSpeed); onDismiss() }) { Text("Применить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

@Composable
fun DesktopSleepTimerDialog(
    currentMode: DesktopSleepTimerMode,
    onSetMinutes: (Int) -> Unit,
    onSetEndOfChapter: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Таймер сна") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val activeLabel = when (currentMode) {
                    DesktopSleepTimerMode.Off -> "Выключен"
                    is DesktopSleepTimerMode.Countdown -> "Осталось: ${DesktopTimeFormatter.formatTimestamp(currentMode.remainingMs)}"
                    DesktopSleepTimerMode.EndOfChapter -> "Остановится в конце текущей главы"
                }
                Text(activeLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (minutes in SLEEP_PRESETS_MIN) {
                        FilterChip(selected = false, onClick = { onSetMinutes(minutes); onDismiss() }, label = { Text("$minutes м") })
                    }
                }
                FilterChip(selected = currentMode is DesktopSleepTimerMode.EndOfChapter, onClick = { onSetEndOfChapter(); onDismiss() }, label = { Text("До конца главы") })
                if (currentMode !is DesktopSleepTimerMode.Off) {
                    TextButton(onClick = { onCancel(); onDismiss() }) { Text("Выключить таймер") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}

@Composable
fun DesktopAddBookmarkDialog(chapterTitle: String, positionMs: Long, onConfirm: (note: String) -> Unit, onDismiss: () -> Unit) {
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новая закладка") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$chapterTitle • ${DesktopTimeFormatter.formatTimestamp(positionMs)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Заметка (необязательно)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { Button(onClick = { onConfirm(note.trim()); onDismiss() }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
