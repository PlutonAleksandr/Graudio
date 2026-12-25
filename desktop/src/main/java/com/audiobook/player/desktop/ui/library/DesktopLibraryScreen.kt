package com.audiobook.player.desktop.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.audiobook.player.desktop.ui.common.DesktopCoverImage
import com.audiobook.player.desktop.ui.common.DesktopIcons
import com.audiobook.player.desktop.ui.common.DesktopTimeFormatter
import com.audiobook.player.domain.model.BookFilter
import com.audiobook.player.domain.model.BookStatus
import com.audiobook.player.domain.model.BookWithProgress

@Composable
fun DesktopLibraryScreen(
    books: List<BookWithProgress>,
    activeBookId: String?,
    importStatus: String?,
    isImporting: Boolean,
    onImportFile: () -> Unit,
    onImportFolder: () -> Unit,
    onOpenBook: (BookWithProgress) -> Unit,
    onRescanBook: (BookWithProgress) -> Unit,
    onDeleteBook: (BookWithProgress) -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(BookFilter.ALL) }
    var bookToDelete by remember { mutableStateOf<BookWithProgress?>(null) }

    val filteredBooks = remember(books, searchQuery, selectedFilter) {
        val q = searchQuery.trim().lowercase()
        books.filter { item ->
            selectedFilter.matches(item.status) &&
                (q.isEmpty() || item.book.title.lowercase().contains(q) || item.book.author.lowercase().contains(q))
        }
    }

    Column(modifier = modifier.fillMaxSize().padding(20.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Библиотека", style = MaterialTheme.typography.headlineSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onImportFile, enabled = !isImporting) {
                    Icon(DesktopIcons.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Добавить файл")
                }
                Button(onClick = onImportFolder, enabled = !isImporting) {
                    Icon(DesktopIcons.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Добавить папку")
                }
            }
        }

        if (isImporting && importStatus != null) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            Text(importStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Поиск по названию или автору") },
            leadingIcon = { Icon(DesktopIcons.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterItem("Все", BookFilter.ALL, selectedFilter) { selectedFilter = it }
            FilterItem("В процессе", BookFilter.IN_PROGRESS, selectedFilter) { selectedFilter = it }
            FilterItem("Новые", BookFilter.NEW, selectedFilter) { selectedFilter = it }
            FilterItem("Завершённые", BookFilter.COMPLETED, selectedFilter) { selectedFilter = it }
        }

        Spacer(Modifier.height(14.dp))
        if (filteredBooks.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(DesktopIcons.Library, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                    Text(if (books.isEmpty()) "Библиотека пока пуста" else "Ничего не найдено", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (books.isEmpty()) "Добавьте аудиофайл (.m4b, .mp3, .m4a, .opus, .ogg, .flac, .wav) или папку с книгой."
                        else "Попробуйте изменить поиск или фильтр.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(filteredBooks, key = { it.book.id }) { item ->
                    DesktopBookCard(
                        item = item,
                        isActive = item.book.id == activeBookId,
                        onOpen = { onOpenBook(item) },
                        onRescan = { onRescanBook(item) },
                        onDelete = { bookToDelete = item },
                    )
                }
            }
        }
    }

    val pendingDelete = bookToDelete
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { bookToDelete = null },
            title = { Text("Удалить книгу?") },
            text = { Text("Книга «${pendingDelete.book.title}» будет удалена из библиотеки. Файлы на диске останутся нетронутыми.") },
            confirmButton = {
                Button(onClick = { bookToDelete = null; onDeleteBook(pendingDelete) }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { bookToDelete = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun FilterItem(label: String, filter: BookFilter, selected: BookFilter, onSelect: (BookFilter) -> Unit) {
    FilterChip(selected = selected == filter, onClick = { onSelect(filter) }, label = { Text(label) })
}

@Composable
private fun DesktopBookCard(
    item: BookWithProgress,
    isActive: Boolean,
    onOpen: () -> Unit,
    onRescan: () -> Unit,
    onDelete: () -> Unit,
) {
    val containerColor = if (isActive) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            DesktopCoverImage(item.book.coverPath, item.book.title, Modifier.size(68.dp), cornerRadius = 10.dp, fallbackFontSize = 24.sp)
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.book.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(8.dp))
                if (item.book.totalDurationMs > 0L) {
                    LinearProgressIndicator(progress = { item.progressFraction.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(5.dp))
                    Spacer(Modifier.height(4.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val statusLabel = when (item.status) {
                        BookStatus.NEW -> "Новая"
                        BookStatus.IN_PROGRESS -> DesktopTimeFormatter.formatPercent(item.progressFraction)
                        BookStatus.COMPLETED -> "Завершена"
                    }
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
                        Text(statusLabel, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                    Text(
                        if (item.book.totalDurationMs > 0L) {
                            DesktopTimeFormatter.formatRemainingLabel(item.remainingMs, item.status == BookStatus.COMPLETED)
                        } else "Длительность определится при запуске",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = onOpen) { Icon(DesktopIcons.Play, contentDescription = "Слушать") }
            IconButton(onClick = onRescan) { Icon(DesktopIcons.Refresh, contentDescription = "Пересканировать") }
            IconButton(onClick = onDelete) { Icon(DesktopIcons.Delete, contentDescription = "Удалить") }
        }
    }
}
