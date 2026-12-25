package com.audiobook.player.desktop.scanner

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

data class DesktopAudioMetadata(
    val title: String? = null,
    val album: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val durationMs: Long = 0L,
)

interface DesktopAudioProbe {
    fun probe(file: File): DesktopAudioMetadata
}

class FfprobeAudioProbe(
    private val executablePath: String? = findFfprobeExecutable(),
) : DesktopAudioProbe {

    override fun probe(file: File): DesktopAudioMetadata {
        val bin = executablePath ?: return DesktopAudioMetadata()
        var process: Process? = null
        return try {
            process = ProcessBuilder(
                bin,
                "-v", "error",
                "-show_entries", "format=duration:format_tags=title,album,artist,album_artist,TITLE,ALBUM,ARTIST,ALBUM_ARTIST",
                "-of", "json",
                file.absolutePath,
            ).redirectErrorStream(false).start()

            val output = process.inputStream.bufferedReader(Charsets.UTF_8).readText()
            val finished = process.waitFor(10, TimeUnit.SECONDS)
            if (!finished || process.exitValue() != 0 || output.isBlank()) {
                return DesktopAudioMetadata()
            }
            parseJson(output)
        } catch (_: Exception) {
            DesktopAudioMetadata()
        } finally {
            process?.destroyForcibly()
        }
    }

    internal fun parseJson(json: String): DesktopAudioMetadata {
        val root = runCatching { JsonParser.parseString(json).asJsonObject }.getOrNull()
            ?: return DesktopAudioMetadata()
        val format = root.getAsJsonObject("format") ?: return DesktopAudioMetadata()
        val durationSec = format.get("duration")?.takeIf { !it.isJsonNull }?.asString?.toDoubleOrNull()
        val durationMs = durationSec?.takeIf { it.isFinite() && it > 0.0 }?.times(1000.0)?.roundToLong() ?: 0L
        val tags = format.getAsJsonObject("tags")
        return DesktopAudioMetadata(
            title = findTag(tags, "title"),
            album = findTag(tags, "album"),
            artist = findTag(tags, "artist"),
            albumArtist = findTag(tags, "album_artist", "albumartist"),
            durationMs = durationMs,
        )
    }

    private fun findTag(tags: JsonObject?, vararg keys: String): String? {
        if (tags == null) return null
        val lowerTargets = keys.map { it.lowercase(Locale.ROOT) }.toSet()
        for ((key, value) in tags.entrySet()) {
            if (key.lowercase(Locale.ROOT) in lowerTargets && !value.isJsonNull) {
                val str = value.asString.trim()
                if (str.isNotEmpty()) return str
            }
        }
        return null
    }

    companion object {
        fun findFfprobeExecutable(): String? {
            val isWindows = System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT).contains("win")
            val binaryName = if (isWindows) "ffprobe.exe" else "ffprobe"
            val pathEnv = System.getenv("PATH").orEmpty()
            for (dir in pathEnv.split(File.pathSeparator)) {
                if (dir.isBlank()) continue
                val candidate = File(dir, binaryName)
                if (candidate.isFile && (isWindows || candidate.canExecute())) {
                    return candidate.absolutePath
                }
            }
            val common = if (isWindows) {
                listOf(
                    "C:\\Program Files\\ffmpeg\\bin\\ffprobe.exe",
                    "C:\\Program Files\\mpv\\ffprobe.exe",
                    "C:\\ProgramData\\chocolatey\\bin\\ffprobe.exe",
                )
            } else {
                listOf("/usr/bin/ffprobe", "/usr/local/bin/ffprobe", "/snap/bin/ffprobe")
            }
            return common.map(::File).firstOrNull { it.isFile && (isWindows || it.canExecute()) }?.absolutePath
        }
    }
}
