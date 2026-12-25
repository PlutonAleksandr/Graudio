package com.audiobook.player.desktop.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.audiobook.player.desktop.player.DesktopSleepTimerMode
import com.audiobook.player.desktop.ui.common.DesktopCoverImage
import com.audiobook.player.desktop.ui.common.DesktopIcons
import com.audiobook.player.desktop.ui.common.DesktopTimeFormatter
import com.audiobook.player.domain.model.Bookmark
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.PlayerState
import com.audiobook.player.domain.model.UserSettings
import kotlin.math.abs
import kotlin.math.roundToLong

@Composable
fun DesktopPlayerScreen(
    playerState: PlayerState,
    sleepTimer: DesktopSleepTimerMode,
    bookmarks: List<Bookmark>,
    settings: UserSettings,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekInChapter: (Long) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSelectChapter: (Chapter) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onSetSleepMinutes: (Int) -> Unit,
    onSetSleepEndOfChapter: () -> Unit,
    onCancelSleep: () -> Unit,
    onAddBookmark: (note: String) -> Unit,
    onSelectBookmark: (Bookmark) -> Unit,
    onDeleteBookmark: (Bookmark) -> Unit,
    onGoToLibrary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val book = playerState.book
    if (book == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(DesktopIcons.Headphones, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Книга не выбрана", style = MaterialTheme.typography.titleMedium)
                Button(onClick = onGoToLibrary) { Text("Перейти в библиотеку") }
            }
        }
        return
    }

    var isDragging by remember(playerState.currentChapter?.id) { mutableStateOf(false) }
    var dragFraction by remember(playerState.currentChapter?.id) { mutableStateOf(0f) }
    var pendingTargetMs by remember(playerState.currentChapter?.id) { mutableLongStateOf(-1L) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showBookmarkDialog by remember { mutableStateOf(false) }

    val chapterDuration = playerState.chapterDurationMs.coerceAtLeast(1L)
    val liveChapterPos = playerState.chapterPositionMs
    if (!isDragging && pendingTargetMs >= 0L && abs(liveChapterPos - pendingTargetMs) < 1_500L) {
        pendingTargetMs = -1L
    }
    val displayedChapterPos = when {
        isDragging -> (dragFraction.toDouble() * chapterDuration.toDouble()).roundToLong()
        pendingTargetMs >= 0L -> pendingTargetMs
        else -> liveChapterPos
    }.coerceIn(0L, chapterDuration)
    val sliderFraction = if (isDragging) dragFraction else (displayedChapterPos.toDouble() / chapterDuration.toDouble()).toFloat().coerceIn(0f, 1f)

    Row(modifier = modifier.fillMaxSize().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(
            modifier = Modifier.weight(1.1f).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            DesktopCoverImage(book.coverPath, book.title, Modifier.size(240.dp), cornerRadius = 18.dp, fallbackFontSize = 64.sp)
            Spacer(Modifier.height(18.dp))
            Text(book.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(book.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text(playerState.currentChapter?.title.orEmpty().ifBlank { "Глава" }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(16.dp))

            Slider(
                value = sliderFraction,
                onValueChange = { value -> isDragging = true; dragFraction = value.coerceIn(0f, 1f) },
                onValueChangeFinished = {
                    val target = (dragFraction.toDouble() * chapterDuration.toDouble()).roundToLong()
                    pendingTargetMs = target; isDragging = false
                    onSeekInChapter(target)
                },
                enabled = playerState.chapterDurationMs > 0L,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(DesktopTimeFormatter.formatTimestamp(displayedChapterPos), style = MaterialTheme.typography.bodySmall)
                Text(DesktopTimeFormatter.formatTimestamp(playerState.chapterDurationMs), style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(progress = { playerState.progressFraction.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(4.dp))
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Общий прогресс: ${DesktopTimeFormatter.formatPercent(playerState.progressFraction)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(DesktopTimeFormatter.formatRemainingLabel(playerState.remainingMs, playerState.isCompleted), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(20.dp))
            val rewindSec = DesktopTimeFormatter.formatStepSeconds(settings.rewindStepMs)
            val forwardSec = DesktopTimeFormatter.formatStepSeconds(settings.forwardStepMs)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconButton(onClick = onPrevChapter) { Icon(DesktopIcons.SkipPrevious, contentDescription = "Предыдущая глава", modifier = Modifier.size(28.dp)) }
                OutlinedButton(onClick = { onSeekBy(-settings.rewindStepMs) }) {
                    Icon(DesktopIcons.Replay, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("-${rewindSec}с")
                }
                FilledIconButton(onClick = onTogglePlayPause, modifier = Modifier.size(64.dp)) {
                    Icon(if (playerState.isPlaying) DesktopIcons.Pause else DesktopIcons.Play, contentDescription = if (playerState.isPlaying) "Пауза" else "Воспроизвести", modifier = Modifier.size(34.dp))
                }
                OutlinedButton(onClick = { onSeekBy(settings.forwardStepMs) }) {
                    Text("+${forwardSec}с"); Spacer(Modifier.width(4.dp)); Icon(DesktopIcons.Forward, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onNextChapter) { Icon(DesktopIcons.SkipNext, contentDescription = "Следующая глава", modifier = Modifier.size(28.dp)) }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { showSpeedDialog = true }) { Text("Скорость: ${DesktopTimeFormatter.formatSpeed(playerState.playbackSpeed)}") }
                val sleepLabel = when (sleepTimer) {
                    DesktopSleepTimerMode.Off -> "Таймер сна"
                    is DesktopSleepTimerMode.Countdown -> "Сон: ${DesktopTimeFormatter.formatTimestamp(sleepTimer.remainingMs)}"
                    DesktopSleepTimerMode.EndOfChapter -> "Сон: конец главы"
                }
                OutlinedButton(onClick = { showSleepDialog = true }) { Icon(DesktopIcons.Timer, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(sleepLabel) }
                OutlinedButton(onClick = { showBookmarkDialog = true }) { Icon(DesktopIcons.Bookmark, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Закладка") }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large, modifier = Modifier.weight(0.9f).fillMaxHeight()) {
            Column(modifier = Modifier.fillMaxSize()) {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Оглавление (${playerState.chapters.size})") })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Закладки (${bookmarks.size})") })
                }
                if (selectedTab == 0) ChaptersList(playerState.chapters, playerState.currentChapter?.id, onSelectChapter)
                else BookmarksList(bookmarks, onSelectBookmark, onDeleteBookmark) { showBookmarkDialog = true }
            }
        }
    }

    if (showSpeedDialog) DesktopSpeedDialog(playerState.playbackSpeed, onSetSpeed) { showSpeedDialog = false }
    if (showSleepDialog) DesktopSleepTimerDialog(sleepTimer, onSetSleepMinutes, onSetSleepEndOfChapter, onCancelSleep) { showSleepDialog = false }
    if (showBookmarkDialog) {
        DesktopAddBookmarkDialog(playerState.currentChapter?.title.orEmpty().ifBlank { "Глава" }, playerState.currentPositionMs, onAddBookmark) { showBookmarkDialog = false }
    }
}

@Composable
private fun ChaptersList(chapters: List<Chapter>, currentChapterId: String?, onSelectChapter: (Chapter) -> Unit) {
    val grouped = remember(chapters) {
        val result = mutableListOf<Any>()
        var lastVolume: String? = "\u0000__INIT__"
        for (chapter in chapters.sortedBy { it.orderIndex }) {
            val vol = chapter.volumeName?.takeIf { it.isNotBlank() }
            if (vol != lastVolume) {
                lastVolume = vol
                if (vol != null) result.add(vol)
            }
            result.add(chapter)
        }
        result
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(grouped) { entry ->
            when (entry) {
                is String -> Text(entry, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp, start = 8.dp))
                is Chapter -> {
                    val active = entry.id == currentChapterId
                    Surface(
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth().clickable { onSelectChapter(entry) },
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(entry.title, style = MaterialTheme.typography.bodyMedium, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text(DesktopTimeFormatter.formatTimestamp(entry.durationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookmarksList(bookmarks: List<Bookmark>, onSelect: (Bookmark) -> Unit, onDelete: (Bookmark) -> Unit, onAdd: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        OutlinedButton(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
            Icon(DesktopIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Добавить закладку на текущей позиции")
        }
        Spacer(Modifier.height(8.dp))
        if (bookmarks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Закладок пока нет", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(bookmarks, key = { it.id }) { bm ->
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth().clickable { onSelect(bm) }) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bm.chapterTitle.ifBlank { "Глава" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                if (bm.note.isNotBlank()) Text(bm.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(DesktopTimeFormatter.formatTimestamp(bm.positionMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { onDelete(bm) }) { Icon(DesktopIcons.Delete, contentDescription = "Удалить закладку") }
                        }
                    }
                }
            }
        }
    }
}
