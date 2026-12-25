package com.audiobook.player.desktop.ui.common

import com.audiobook.player.data.scanner.ScanFileRules
import java.io.File
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

object DesktopFileChoosers {
    suspend fun pickAudioFile(initialDir: File? = null): File? = suspendCancellableCoroutine { cont ->
        SwingUtilities.invokeLater {
            val chooser = JFileChooser(initialDir).apply {
                dialogTitle = "Выберите аудиокнигу"
                fileSelectionMode = JFileChooser.FILES_ONLY
                isMultiSelectionEnabled = false
                val exts = ScanFileRules.SUPPORTED_AUDIO_EXTENSIONS.toTypedArray()
                fileFilter = FileNameExtensionFilter("Аудиофайлы (${exts.joinToString(", ")})", *exts)
            }
            val result = chooser.showOpenDialog(null)
            if (cont.isActive) {
                cont.resume(if (result == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null)
            }
        }
    }

    suspend fun pickAudioFolder(initialDir: File? = null): File? = suspendCancellableCoroutine { cont ->
        SwingUtilities.invokeLater {
            val chooser = JFileChooser(initialDir).apply {
                dialogTitle = "Выберите папку с аудиокнигой"
                fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                isAcceptAllFileFilterUsed = false
            }
            val result = chooser.showOpenDialog(null)
            if (cont.isActive) {
                cont.resume(if (result == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null)
            }
        }
    }
}
