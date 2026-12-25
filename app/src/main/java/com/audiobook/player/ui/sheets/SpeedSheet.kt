package com.audiobook.player.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.audiobook.player.domain.model.MAX_PLAYBACK_SPEED
import com.audiobook.player.domain.model.MIN_PLAYBACK_SPEED
import com.audiobook.player.domain.model.PLAYBACK_SPEED_STEP
import com.audiobook.player.ui.common.TimeFormatter
import kotlin.math.roundToInt

private val SpeedPresets = listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f)
private const val SPEED_SLIDER_STEPS = 34 // (2.50 - 0.75) / 0.05 = 35 intervals

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeedSheet(
    currentSpeed: Float,
    remainingMs: Long,
    isCompleted: Boolean,
    onSpeedChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isDragging by remember { mutableStateOf(false) }
    var dragSpeed by remember { mutableFloatStateOf(currentSpeed) }
    val displayedSpeed = if (isDragging) dragSpeed else currentSpeed

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Скорость воспроизведения",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Start),
            )
            Spacer(modifier = Modifier.height(16.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                FilledTonalIconButton(
                    onClick = {
                        onSpeedChange((currentSpeed - PLAYBACK_SPEED_STEP).coerceAtLeast(MIN_PLAYBACK_SPEED))
                    },
                    enabled = currentSpeed > MIN_PLAYBACK_SPEED + 0.001f,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = "Медленнее",
                    )
                }
                Text(
                    text = TimeFormatter.formatSpeed(displayedSpeed),
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
                FilledTonalIconButton(
                    onClick = {
                        onSpeedChange((currentSpeed + PLAYBACK_SPEED_STEP).coerceAtMost(MAX_PLAYBACK_SPEED))
                    },
                    enabled = currentSpeed < MAX_PLAYBACK_SPEED - 0.001f,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Быстрее",
                    )
                }
            }

            if (!isCompleted && remainingMs > 0L) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = TimeFormatter.formatRemainingLabel(remainingMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            Slider(
                value = displayedSpeed.coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED),
                onValueChange = { raw ->
                    isDragging = true
                    dragSpeed = snapSpeed(raw)
                },
                onValueChangeFinished = {
                    val target = dragSpeed
                    isDragging = false
                    onSpeedChange(target)
                },
                valueRange = MIN_PLAYBACK_SPEED..MAX_PLAYBACK_SPEED,
                steps = SPEED_SLIDER_STEPS,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = TimeFormatter.formatSpeed(MIN_PLAYBACK_SPEED),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Естественный тембр сохраняется",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = TimeFormatter.formatSpeed(MAX_PLAYBACK_SPEED),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SpeedPresets.forEach { preset ->
                    FilterChip(
                        selected = TimeFormatter.isSameSpeed(currentSpeed, preset),
                        onClick = { onSpeedChange(preset) },
                        label = { Text(TimeFormatter.formatSpeed(preset)) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

private fun snapSpeed(raw: Float): Float =
    ((raw * 20f).roundToInt() / 20f).coerceIn(MIN_PLAYBACK_SPEED, MAX_PLAYBACK_SPEED)
