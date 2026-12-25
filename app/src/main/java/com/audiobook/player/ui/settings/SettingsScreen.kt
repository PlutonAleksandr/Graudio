package com.audiobook.player.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.audiobook.player.domain.model.MAX_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MIN_PLAYBACK_SPEED
import com.audiobook.player.domain.model.ThemeMode
import com.audiobook.player.ui.common.TimeFormatter
import kotlin.math.roundToInt

private val RewindStepOptions = listOf(5_000L, 10_000L, 15_000L, 30_000L)
private val ForwardStepOptions = listOf(10_000L, 15_000L, 30_000L, 45_000L, 60_000L)
private val SmartRewindThresholdOptions = listOf(60_000L, 120_000L, 300_000L, 600_000L)
private val SmartRewindAmountOptions = listOf(5_000L, 10_000L, 15_000L, 30_000L)
private const val SPEED_SLIDER_STEPS = 34

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onNavigateBack: () -> Unit,
    onDefaultSpeedChange: (Float) -> Unit,
    onRewindStepChange: (Long) -> Unit,
    onForwardStepChange: (Long) -> Unit,
    onSmartRewindEnabledChange: (Boolean) -> Unit,
    onSmartRewindThresholdChange: (Long) -> Unit,
    onSmartRewindAmountChange: (Long) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
) {
    val settings = uiState.settings
    var isDraggingSpeed by remember { mutableStateOf(false) }
    var dragSpeed by remember { mutableFloatStateOf(settings.defaultPlaybackSpeed) }
    val shownSpeed = if (isDraggingSpeed) dragSpeed else settings.defaultPlaybackSpeed

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text("Настройки") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Назад",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsCard(title = "Воспроизведение") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Скорость по умолчанию",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = TimeFormatter.formatSpeed(shownSpeed),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Slider(
                    value = shownSpeed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED),
                    onValueChange = { raw ->
                        isDraggingSpeed = true
                        dragSpeed = ((raw * 20f).roundToInt() / 20f)
                            .coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
                    },
                    onValueChangeFinished = {
                        val target = dragSpeed
                        isDraggingSpeed = false
                        onDefaultSpeedChange(target)
                    },
                    valueRange = MIN_PLAYBACK_SPEED..MAX_PLAYBACK_SPEED,
                    steps = SPEED_SLIDER_STEPS,
                )
                Text(
                    text = "Применяется к новым добавленным книгам",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "Перемотка назад",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RewindStepOptions.forEach { stepMs ->
                        FilterChip(
                            selected = settings.rewindStepMs == stepMs,
                            onClick = { onRewindStepChange(stepMs) },
                            label = { Text("-${TimeFormatter.formatStepSeconds(stepMs)} с") },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "Перемотка вперёд",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ForwardStepOptions.forEach { stepMs ->
                        FilterChip(
                            selected = settings.forwardStepMs == stepMs,
                            onClick = { onForwardStepChange(stepMs) },
                            label = { Text("+${TimeFormatter.formatStepSeconds(stepMs)} с") },
                        )
                    }
                }
            }

            SettingsCard(title = "Умный откат после паузы") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Включить умный откат",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = "Автоматически отматывать немного назад после паузы",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.smartRewindEnabled,
                        onCheckedChange = onSmartRewindEnabledChange,
                    )
                }

                if (settings.smartRewindEnabled) {
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "Порог паузы",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SmartRewindThresholdOptions.forEach { thresholdMs ->
                            FilterChip(
                                selected = settings.smartRewindThresholdMs == thresholdMs,
                                onClick = { onSmartRewindThresholdChange(thresholdMs) },
                                label = { Text(TimeFormatter.formatMinutesChip(thresholdMs)) },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Величина отката",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SmartRewindAmountOptions.forEach { amountMs ->
                            FilterChip(
                                selected = settings.smartRewindAmountMs == amountMs,
                                onClick = { onSmartRewindAmountChange(amountMs) },
                                label = { Text("${TimeFormatter.formatStepSeconds(amountMs)} с") },
                            )
                        }
                    }
                }
            }

            SettingsCard(title = "Оформление") {
                Text(
                    text = "Тема приложения",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(modifier = Modifier.height(10.dp))
                val modes = listOf(
                    ThemeMode.SYSTEM to "Системная",
                    ThemeMode.LIGHT to "Светлая",
                    ThemeMode.DARK to "Тёмная",
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = settings.themeMode == mode,
                            onClick = { onThemeModeChange(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = modes.size,
                            ),
                        ) {
                            Text(text = label, maxLines = 1)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}
