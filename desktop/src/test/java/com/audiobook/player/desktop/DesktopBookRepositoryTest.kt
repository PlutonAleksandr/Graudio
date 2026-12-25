package com.audiobook.player.desktop

import com.audiobook.player.desktop.data.DesktopBookRepository
import com.audiobook.player.desktop.data.DesktopJsonStore
import com.audiobook.player.desktop.data.DesktopSettingsRepository
import com.audiobook.player.domain.model.Book
import com.audiobook.player.domain.model.BookStatus
import com.audiobook.player.domain.model.Bookmark
import com.audiobook.player.domain.model.Chapter
import com.audiobook.player.domain.model.PlaybackProgress
import com.audiobook.player.domain.model.SourceType
import com.audiobook.player.domain.model.ThemeMode
import com.audiobook.player.domain.model.Track
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopBookRepositoryTest {

    @Test
    fun savesProgressBookmarksAndPreservesStateOnRescan() = runBlocking {
        val dir = Files.createTempDirectory("audiobook-repo-test")
        try {
            val store = DesktopJsonStore(dir.resolve("library.json"))
            val repo = DesktopBookRepository(store)
            val settingsRepo = DesktopSettingsRepository(store)

            val book = Book("b1", "Книга", "Автор", "/books/b1", SourceType.DIRECTORY, null, 100_000L, 1.25f, 10L, null)
            val track1 = Track("t1", "b1", "/books/b1/01.mp3", "01.mp3", null, "01", 60_000L, 0)
            val track2 = Track("t2", "b1", "/books/b1/02.mp3", "02.mp3", null, "02", 40_000L, 1)
            val ch1 = Chapter("c1", "b1", "t1", null, "Глава 1", 0L, 60_000L, 0)
            val ch2 = Chapter("c2", "b1", "t2", null, "Глава 2", 0L, 40_000L, 1)
            val initial = PlaybackProgress("b1", "t1", 0L, 10L, false)

            repo.saveBook(book, listOf(track1, track2), listOf(ch1, ch2), initial)
            repo.saveProgress(PlaybackProgress("b1", "t1", 50_000L, 20L, false))
            repo.addBookmark(Bookmark("bm1", "b1", "t1", 50_000L, "Глава 1", "Важно", 30L))
            settingsRepo.setThemeMode(ThemeMode.LIGHT)

            val list = repo.observeBooks().first()
            assertEquals(1, list.size)
            assertEquals(BookStatus.IN_PROGRESS, list.first().status)
            assertEquals(0.5, list.first().progressFraction, 0.001)

            // Rescan keeps addedAt, playbackSpeed, progress, and bookmarks
            val rescannedBook = book.copy(title = "Книга (обн.)", playbackSpeed = 1.0f, addedAt = 999L)
            repo.replaceBookContents(rescannedBook, listOf(track1, track2), listOf(ch1, ch2))
            val after = repo.getBook("b1")!!
            assertEquals("Книга (обн.)", after.title)
            assertEquals(10L, after.addedAt)
            assertEquals(1.25f, after.playbackSpeed, 0.001f)
            assertEquals(50_000L, repo.getProgress("b1")!!.positionMs)
            assertEquals(1, repo.observeBookmarks("b1").first().size)
            assertEquals(ThemeMode.LIGHT, settingsRepo.getSettings().themeMode)

            repo.deleteBook("b1")
            assertNull(repo.getBook("b1"))
            assertTrue(repo.observeBooks().first().isEmpty())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
