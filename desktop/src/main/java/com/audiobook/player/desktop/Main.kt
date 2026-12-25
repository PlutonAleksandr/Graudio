package com.audiobook.player.desktop

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.audiobook.player.desktop.di.DesktopContainer
import com.audiobook.player.desktop.ui.DesktopApp
import java.awt.Dimension
import javax.swing.SwingUtilities
import javax.swing.UIManager

fun main() {
    runCatching {
        SwingUtilities.invokeAndWait {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
        }
    }
    application {
        val container = remember { DesktopContainer() }
        val windowState = rememberWindowState(width = 1180.dp, height = 760.dp)
        Window(
            onCloseRequest = {
                container.close()
                exitApplication()
            },
            title = "Аудиокниги",
            state = windowState,
        ) {
            window.minimumSize = Dimension(960, 640)
            DesktopApp(container)
        }
    }
}
