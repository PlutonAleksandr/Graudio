package com.audiobook.player.desktop.data

import java.nio.file.Path
import java.nio.file.Paths
import java.util.Locale

data class DesktopDataPaths(
    val baseDir: Path,
    val libraryFile: Path,
) {
    companion object {
        private const val LIBRARY_FILE_NAME = "library.json"

        fun resolveDefault(
            osName: String = System.getProperty("os.name").orEmpty(),
            env: Map<String, String> = System.getenv(),
            userHome: String = System.getProperty("user.home").orEmpty(),
        ): DesktopDataPaths {
            val lowerOs = osName.lowercase(Locale.ROOT)
            val baseDir = when {
                lowerOs.contains("win") -> {
                    val appData = env["APPDATA"]?.takeIf { it.isNotBlank() }
                    if (appData != null) {
                        Paths.get(appData, "AudiobookPlayer")
                    } else {
                        Paths.get(userHome, "AppData", "Roaming", "AudiobookPlayer")
                    }
                }
                else -> {
                    val xdgData = env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() }
                    if (xdgData != null) {
                        Paths.get(xdgData, "audiobook-player")
                    } else {
                        Paths.get(userHome, ".local", "share", "audiobook-player")
                    }
                }
            }
            return DesktopDataPaths(
                baseDir = baseDir,
                libraryFile = baseDir.resolve(LIBRARY_FILE_NAME),
            )
        }
    }
}
