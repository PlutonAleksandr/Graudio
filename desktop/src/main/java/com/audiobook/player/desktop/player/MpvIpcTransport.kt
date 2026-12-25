package com.audiobook.player.desktop.player

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.Closeable
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.RandomAccessFile
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.Channels
import java.nio.channels.SocketChannel
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

object MpvLocator {
    fun isWindows(osName: String = System.getProperty("os.name").orEmpty()): Boolean =
        osName.lowercase(Locale.ROOT).contains("win")

    fun findExecutable(
        osName: String = System.getProperty("os.name").orEmpty(),
        env: Map<String, String> = System.getenv(),
    ): String? {
        val win = isWindows(osName)
        val binaryName = if (win) "mpv.exe" else "mpv"
        val pathEnv = env["PATH"].orEmpty()
        for (dir in pathEnv.split(File.pathSeparator)) {
            if (dir.isBlank()) continue
            val candidate = File(dir, binaryName)
            if (candidate.isFile && (win || candidate.canExecute())) {
                return candidate.absolutePath
            }
        }
        val candidates = if (win) {
            val localAppData = env["LOCALAPPDATA"].orEmpty()
            val userProfile = env["USERPROFILE"].orEmpty()
            buildList {
                add("C:\\Program Files\\mpv\\mpv.exe")
                add("C:\\Program Files (x86)\\mpv\\mpv.exe")
                if (localAppData.isNotBlank()) add("$localAppData\\Programs\\mpv\\mpv.exe")
                if (userProfile.isNotBlank()) add("$userProfile\\scoop\\shims\\mpv.exe")
                add("C:\\ProgramData\\chocolatey\\bin\\mpv.exe")
            }
        } else {
            listOf("/usr/bin/mpv", "/usr/local/bin/mpv", "/snap/bin/mpv")
        }
        return candidates.map(::File).firstOrNull { it.isFile && (win || it.canExecute()) }?.absolutePath
    }

    fun installInstructions(osName: String = System.getProperty("os.name").orEmpty()): String =
        if (isWindows(osName)) {
            "Для воспроизведения аудио требуется mpv.\n" +
                "Установка на Windows:\n" +
                "• winget install mpv.mpv\n" +
                "• или скачайте с https://mpv.io/installation/ и добавьте папку с mpv.exe в PATH.\n" +
                "После установки нажмите «Проверить mpv» в Настройках."
        } else {
            "Для воспроизведения аудио требуется mpv.\n" +
                "Установка на Linux:\n" +
                "• Debian/Ubuntu: sudo apt install mpv\n" +
                "• Fedora: sudo dnf install mpv\n" +
                "• Arch: sudo pacman -S mpv\n" +
                "После установки нажмите «Проверить mpv» в Настройках."
        }
}

class MpvIpcProcess(
    private val executablePath: String,
    private val gson: Gson = Gson(),
) : Closeable {

    private val isWindows = MpvLocator.isWindows()
    private val ipcPath: String = if (isWindows) {
        "\\\\.\\pipe\\audiobook-player-${UUID.randomUUID()}"
    } else {
        "/tmp/audiobook-player-${UUID.randomUUID()}.sock"
    }

    private val requestId = AtomicLong(1L)
    private val eofObserved = AtomicBoolean(false)
    private val lock = Any()

    private var process: Process? = null
    private var unixChannel: SocketChannel? = null
    private var unixReader: BufferedReader? = null
    private var unixWriter: BufferedWriter? = null
    private var pipeFile: RandomAccessFile? = null

    val isAlive: Boolean
        get() = process?.isAlive == true

    fun start() {
        synchronized(lock) {
            if (isAlive) return
            if (!isWindows) {
                runCatching { Files.deleteIfExists(Path.of(ipcPath)) }
            }
            val args = listOf(
                executablePath,
                "--no-config",
                "--idle=yes",
                "--no-video",
                "--no-terminal",
                "--really-quiet",
                "--keep-open=no",
                "--audio-pitch-correction=yes",
                "--input-ipc-server=$ipcPath",
            )
            process = ProcessBuilder(args)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            connectWithRetry()
        }
    }

    private fun connectWithRetry() {
        var lastError: Exception? = null
        repeat(40) {
            try {
                if (isWindows) {
                    pipeFile = RandomAccessFile(ipcPath, "rw")
                } else {
                    val channel = SocketChannel.open(StandardProtocolFamily.UNIX)
                    channel.connect(UnixDomainSocketAddress.of(Path.of(ipcPath)))
                    unixChannel = channel
                    unixReader = BufferedReader(InputStreamReader(Channels.newInputStream(channel), StandardCharsets.UTF_8))
                    unixWriter = BufferedWriter(OutputStreamWriter(Channels.newOutputStream(channel), StandardCharsets.UTF_8))
                }
                return
            } catch (e: Exception) {
                lastError = e
                Thread.sleep(50L)
            }
        }
        close()
        throw IllegalStateException("Не удалось подключиться к mpv IPC: ${lastError?.message}")
    }

    fun consumeEofEvent(): Boolean = eofObserved.getAndSet(false)

    fun sendCommand(vararg command: Any?): JsonObject? {
        synchronized(lock) {
            if (!isAlive) return null
            val id = requestId.getAndIncrement()
            val payload = gson.toJson(mapOf("command" to command.toList(), "request_id" to id)) + "\n"
            return try {
                writeLine(payload)
                readMatchingResponse(id)
            } catch (_: Exception) {
                null
            }
        }
    }

    fun getDoubleProperty(name: String): Double? {
        val resp = sendCommand("get_property", name) ?: return null
        if (resp.get("error")?.asString != "success") return null
        val data: JsonElement = resp.get("data") ?: return null
        return if (data.isJsonNull) null else runCatching { data.asDouble }.getOrNull()
    }

    fun getBooleanProperty(name: String): Boolean? {
        val resp = sendCommand("get_property", name) ?: return null
        if (resp.get("error")?.asString != "success") return null
        val data: JsonElement = resp.get("data") ?: return null
        return if (data.isJsonNull) null else runCatching { data.asBoolean }.getOrNull()
    }

    private fun writeLine(line: String) {
        val pipe = pipeFile
        if (pipe != null) {
            pipe.write(line.toByteArray(StandardCharsets.UTF_8))
        } else {
            val writer = unixWriter ?: error("IPC writer is closed")
            writer.write(line)
            writer.flush()
        }
    }

    private fun readMatchingResponse(expectedId: Long): JsonObject? {
        repeat(64) {
            val line = readLine() ?: return null
            if (line.isBlank()) return@repeat
            val obj = runCatching { JsonParser.parseString(line).asJsonObject }.getOrNull() ?: return@repeat
            if (obj.has("event")) {
                val event = obj.get("event")?.asString
                val reason = obj.get("reason")?.asString
                if (event == "end-file" && reason == "eof") {
                    eofObserved.set(true)
                }
            }
            val id = obj.get("request_id")?.takeIf { !it.isJsonNull }?.asLong
            if (id == expectedId) {
                return obj
            }
        }
        return null
    }

    private fun readLine(): String? {
        val pipe = pipeFile ?: return unixReader?.readLine()
        // Read raw UTF-8 bytes up to '\n' instead of ISO-8859-1 RandomAccessFile.readLine().
        val bytes = ArrayList<Byte>(128)
        while (true) {
            val b = pipe.read()
            if (b == -1) return if (bytes.isEmpty()) null else String(bytes.toByteArray(), StandardCharsets.UTF_8)
            if (b == '\n'.code) return String(bytes.toByteArray(), StandardCharsets.UTF_8)
            if (b != '\r'.code) bytes.add(b.toByte())
        }
    }

    override fun close() {
        synchronized(lock) {
            runCatching {
                val pipe = pipeFile
                val writer = unixWriter
                if (isAlive && (pipe != null || writer != null)) {
                    writeLine("{\"command\":[\"quit\"]}\n")
                }
            }
            runCatching { pipeFile?.close() }
            runCatching { unixReader?.close() }
            runCatching { unixWriter?.close() }
            runCatching { unixChannel?.close() }
            pipeFile = null
            unixReader = null
            unixWriter = null
            unixChannel = null
            runCatching {
                process?.let { proc ->
                    proc.destroy()
                    Thread.sleep(50L)
                    if (proc.isAlive) proc.destroyForcibly()
                }
            }
            process = null
            if (!isWindows) {
                runCatching { Files.deleteIfExists(Path.of(ipcPath)) }
            }
        }
    }
}
