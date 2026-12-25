package com.audiobook.player.desktop

import com.audiobook.player.desktop.data.DesktopDataPaths
import com.audiobook.player.desktop.data.DesktopJsonStore
import com.audiobook.player.desktop.data.StoredSettings
import com.audiobook.player.domain.model.ThemeMode
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopJsonStoreTest {

    @Test
    fun resolvesWindowsAndLinuxPaths() {
        val win = DesktopDataPaths.resolveDefault(
            osName = "Windows 11",
            env = mapOf("APPDATA" to "C:\\Users\\demo\\AppData\\Roaming"),
            userHome = "C:\\Users\\demo",
        )
        assertTrue(win.libraryFile.toString().contains("AudiobookPlayer"))
        assertTrue(win.libraryFile.toString().endsWith("library.json"))

        val linux = DesktopDataPaths.resolveDefault(
            osName = "Linux",
            env = emptyMap(),
            userHome = "/home/demo",
        )
        assertEquals("/home/demo/.local/share/audiobook-player/library.json", linux.libraryFile.toString())
    }

    @Test
    fun writesAtomicallyAndPersistsAcrossInstances() = runBlocking {
        val dir = Files.createTempDirectory("audiobook-store-test")
        try {
            val file = dir.resolve("library.json")
            val store1 = DesktopJsonStore(file)
            store1.update { snap ->
                snap.copy(settings = StoredSettings(defaultPlaybackSpeed = 1.5f, themeMode = ThemeMode.DARK.name))
            }
            assertTrue(Files.exists(file))
            assertFalse(Files.exists(dir.resolve("library.json.tmp")))

            val store2 = DesktopJsonStore(file)
            val loaded = store2.read()
            assertEquals(1.5f, loaded.settings.defaultPlaybackSpeed, 0.001f)
            assertEquals(ThemeMode.DARK.name, loaded.settings.themeMode)
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun recoversFromCorruptedJson() = runBlocking {
        val dir = Files.createTempDirectory("audiobook-corrupt-test")
        try {
            val file = dir.resolve("library.json")
            Files.writeString(file, "{broken json")
            val store = DesktopJsonStore(file)
            assertTrue(store.read().books.isEmpty())
            assertTrue(Files.list(dir).anyMatch { it.fileName.toString().startsWith("library.json.broken-") })
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
