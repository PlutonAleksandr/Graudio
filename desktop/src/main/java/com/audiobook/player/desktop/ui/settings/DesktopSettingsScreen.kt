package com.audiobook.player.desktop.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.audiobook.player.desktop.player.AudioBackendStatus
import com.audiobook.player.desktop.ui.common.DesktopTimeFormatter
import com.audiobook.player.domain.model.MAX_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MIN_PLAYBACK_SPEED
import com.audiobook.player.domain.model.PLAYBACK_SPEED_STEP
import com.audiobook.player.domain.model.ThemeMode
import com.audiobook.player.domain.model.UserSettings
import kotlin.math.roundToInt

private val REWIND_STEPS_MS = listOf(5_000L, 10_000L, 15_000L, 30_000L, 60_000L)
private val FORWARD_STEPS_MS = listOf(10_000L, 15_000L, 30_000L, 45_000L, 60_000L)
private val SMART_THRESHOLDS_MS = listOf(30_000L, 60_000L, 120_000L, 300_000L)
private val SMART_AMOUNTS_MS = listOf(5_000L, 10_000L, 15_000L, 30_000L)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopSettingsScreen(
    settings: UserSettings,
    libraryFilePath: String,
    backendStatus: AudioBackendStatus,
    onUpdateSettings: (UserSettings) -> Unit,
    onRecheckBackend: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Настройки", style = MaterialTheme.typography.headlineSmall)

        SettingsSection("Внешний вид") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeChip("Системная", ThemeMode.SYSTEM, settings.themeMode) { onUpdateSettings(settings.copy(themeMode = it)) }
                ThemeChip("Светлая", ThemeMode.LIGHT, settings.themeMode) { onUpdateSettings(settings.copy(themeMode = it)) }
                ThemeChip("Тёмная", ThemeMode.DARK, settings.themeMode) { onUpdateSettings(settings.copy(themeMode = it)) }
            }
        }

        SettingsSection("Скорость по умолчанию: ${DesktopTimeFormatter.formatSpeed(settings.defaultPlaybackSpeed)}") {
            Slider(
                value = settings.defaultPlaybackSpeed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED),
                onValueChange = { raw ->
                    val stepped = (raw / PLAYBACK_SPEED_STEP).roundToInt() * PLAYBACK_SPEED_STEP
                    onUpdateSettings(settings.copy(defaultPlaybackSpeed = stepped.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)))
                },
                valueRange = MIN_PLAYBACK_SPEED..MAX_PLAYBACK_SPEED,
            )
        }

        SettingsSection("Шаги перемотки") {
            Text("Назад", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (step in REWIND_STEPS_MS) {
                    FilterChip(
                        selected = settings.rewindStepMs == step,
                        onClick = { onUpdateSettings(settings.copy(rewindStepMs = step)) },
                        label = { Text("${DesktopTimeFormatter.formatStepSeconds(step)} с") },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Вперёд", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (step in FORWARD_STEPS_MS) {
                    FilterChip(
                        selected = settings.forwardStepMs == step,
                        onClick = { onUpdateSettings(settings.copy(forwardStepMs = step)) },
                        label = { Text("${DesktopTimeFormatter.formatStepSeconds(step)} с") },
                    )
                }
            }
        }

        SettingsSection("Умный откат после паузы") {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Откатывать назад при возобновлении после длинной паузы", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = settings.smartRewindEnabled, onCheckedChange = { onUpdateSettings(settings.copy(smartRewindEnabled = it)) })
            }
            if (settings.smartRewindEnabled) {
                Text("Порог паузы", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (threshold in SMART_THRESHOLDS_MS) {
                        FilterChip(
                            selected = settings.smartRewindThresholdMs == threshold,
                            onClick = { onUpdateSettings(settings.copy(smartRewindThresholdMs = threshold)) },
                            label = { Text(DesktopTimeFormatter.formatMinutesChip(threshold)) },
                        )
                    }
                }
                Text("Размер отката", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (amount in SMART_AMOUNTS_MS) {
                        FilterChip(
                            selected = settings.smartRewindAmountMs == amount,
                            onClick = { onUpdateSettings(settings.copy(smartRewindAmountMs = amount)) },
                            label = { Text("${DesktopTimeFormatter.formatStepSeconds(amount)} с") },
                        )
                    }
                }
            }
        }

        SettingsSection("Аудиодвижок (mpv) и хранение") {
            val statusText = when (backendStatus) {
                AudioBackendStatus.Ready -> "mpv найден и готов к воспроизведению."
                is AudioBackendStatus.Missing -> "${backendStatus.title}\n${backendStatus.instructions}"
                is AudioBackendStatus.Error -> "Ошибка аудиодвижка: ${backendStatus.message}"
            }
            Text(statusText, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = onRecheckBackend) { Text("Проверить mpv") }
            Spacer(Modifier.height(8.dp))
            Text("Файл библиотеки: $libraryFilePath", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun ThemeChip(label: String, mode: ThemeMode, selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    FilterChip(selected = mode == selected, onClick = { onSelect(mode) }, label = { Text(label) })
}
