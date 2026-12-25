package com.audiobook.player.desktop.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Compact built-in vector icons so :desktop avoids the ~45 MB material-icons-extended artifact. */
object DesktopIcons {
    private fun filledIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

    private fun solidPath(builder: ImageVector.Builder, draw: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) {
        builder.path(fill = SolidColor(Color.Black), pathBuilder = draw)
    }

    private fun strokePath(builder: ImageVector.Builder, width: Float = 2f, draw: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) {
        builder.path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = draw,
        )
    }

    val Library: ImageVector by lazy {
        filledIcon("Library") {
            strokePath(this) {
                moveTo(4f, 5f); lineTo(4f, 19f)
                moveTo(9f, 5f); lineTo(9f, 19f)
                moveTo(14f, 6f); lineTo(19f, 19f)
                moveTo(3f, 19f); lineTo(21f, 19f)
            }
        }
    }

    val Headphones: ImageVector by lazy {
        filledIcon("Headphones") {
            strokePath(this) {
                moveTo(4f, 15f); curveTo(4f, 9f, 7.5f, 5f, 12f, 5f); curveTo(16.5f, 5f, 20f, 9f, 20f, 15f)
                moveTo(4f, 14f); lineTo(6f, 14f); lineTo(6f, 19f); lineTo(4f, 19f); close()
                moveTo(18f, 14f); lineTo(20f, 14f); lineTo(20f, 19f); lineTo(18f, 19f); close()
            }
        }
    }

    val Settings: ImageVector by lazy {
        filledIcon("Settings") {
            strokePath(this) {
                moveTo(12f, 8.5f); curveTo(13.9f, 8.5f, 15.5f, 10.1f, 15.5f, 12f)
                curveTo(15.5f, 13.9f, 13.9f, 15.5f, 12f, 15.5f)
                curveTo(10.1f, 15.5f, 8.5f, 13.9f, 8.5f, 12f)
                curveTo(8.5f, 10.1f, 10.1f, 8.5f, 12f, 8.5f); close()
                moveTo(12f, 3f); lineTo(12f, 6f)
                moveTo(12f, 18f); lineTo(12f, 21f)
                moveTo(3f, 12f); lineTo(6f, 12f)
                moveTo(18f, 12f); lineTo(21f, 12f)
                moveTo(5.6f, 5.6f); lineTo(7.8f, 7.8f)
                moveTo(16.2f, 16.2f); lineTo(18.4f, 18.4f)
                moveTo(18.4f, 5.6f); lineTo(16.2f, 7.8f)
                moveTo(7.8f, 16.2f); lineTo(5.6f, 18.4f)
            }
        }
    }

    val Play: ImageVector by lazy {
        filledIcon("Play") {
            solidPath(this) { moveTo(7f, 5f); lineTo(19f, 12f); lineTo(7f, 19f); close() }
        }
    }

    val Pause: ImageVector by lazy {
        filledIcon("Pause") {
            solidPath(this) {
                moveTo(6f, 5f); lineTo(10f, 5f); lineTo(10f, 19f); lineTo(6f, 19f); close()
                moveTo(14f, 5f); lineTo(18f, 5f); lineTo(18f, 19f); lineTo(14f, 19f); close()
            }
        }
    }

    val SkipPrevious: ImageVector by lazy {
        filledIcon("SkipPrevious") {
            solidPath(this) {
                moveTo(6f, 6f); lineTo(8.5f, 6f); lineTo(8.5f, 18f); lineTo(6f, 18f); close()
                moveTo(18f, 6f); lineTo(9.5f, 12f); lineTo(18f, 18f); close()
            }
        }
    }

    val SkipNext: ImageVector by lazy {
        filledIcon("SkipNext") {
            solidPath(this) {
                moveTo(15.5f, 6f); lineTo(18f, 6f); lineTo(18f, 18f); lineTo(15.5f, 18f); close()
                moveTo(6f, 6f); lineTo(14.5f, 12f); lineTo(6f, 18f); close()
            }
        }
    }

    val Replay: ImageVector by lazy {
        filledIcon("Replay") {
            strokePath(this) {
                moveTo(12f, 5f); curveTo(16.4f, 5f, 20f, 8.6f, 20f, 13f)
                curveTo(20f, 17.4f, 16.4f, 21f, 12f, 21f)
                curveTo(7.6f, 21f, 4f, 17.4f, 4f, 13f)
                moveTo(12f, 5f); lineTo(8f, 5f)
                moveTo(10f, 2.5f); lineTo(7f, 5f); lineTo(10f, 7.5f)
            }
        }
    }

    val Forward: ImageVector by lazy {
        filledIcon("Forward") {
            strokePath(this) {
                moveTo(12f, 5f); curveTo(7.6f, 5f, 4f, 8.6f, 4f, 13f)
                curveTo(4f, 17.4f, 7.6f, 21f, 12f, 21f)
                curveTo(16.4f, 21f, 20f, 17.4f, 20f, 13f)
                moveTo(12f, 5f); lineTo(16f, 5f)
                moveTo(14f, 2.5f); lineTo(17f, 5f); lineTo(14f, 7.5f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        filledIcon("Refresh") {
            strokePath(this) {
                moveTo(19f, 12f); curveTo(19f, 15.9f, 15.9f, 19f, 12f, 19f)
                curveTo(8.1f, 19f, 5f, 15.9f, 5f, 12f)
                curveTo(5f, 8.1f, 8.1f, 5f, 12f, 5f)
                lineTo(17f, 5f)
                moveTo(14.5f, 2.5f); lineTo(17.5f, 5f); lineTo(14.5f, 7.5f)
            }
        }
    }

    val Delete: ImageVector by lazy {
        filledIcon("Delete") {
            strokePath(this) {
                moveTo(5f, 7f); lineTo(19f, 7f)
                moveTo(9f, 7f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f)
                moveTo(7f, 7f); lineTo(8f, 20f); lineTo(16f, 20f); lineTo(17f, 7f)
            }
        }
    }

    val Bookmark: ImageVector by lazy {
        filledIcon("Bookmark") {
            strokePath(this) {
                moveTo(6f, 4f); lineTo(18f, 4f); lineTo(18f, 20f); lineTo(12f, 16f); lineTo(6f, 20f); close()
            }
        }
    }

    val Add: ImageVector by lazy {
        filledIcon("Add") {
            strokePath(this) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }
    }

    val Folder: ImageVector by lazy {
        filledIcon("Folder") {
            strokePath(this) {
                moveTo(3f, 6f); lineTo(9f, 6f); lineTo(11f, 8f); lineTo(21f, 8f)
                lineTo(21f, 18f); lineTo(3f, 18f); close()
            }
        }
    }

    val AudioFile: ImageVector by lazy {
        filledIcon("AudioFile") {
            strokePath(this) {
                moveTo(6f, 3f); lineTo(14f, 3f); lineTo(18f, 7f); lineTo(18f, 21f); lineTo(6f, 21f); close()
                moveTo(14f, 3f); lineTo(14f, 7f); lineTo(18f, 7f)
                moveTo(10f, 16f); lineTo(14f, 14f); lineTo(14f, 10f)
            }
        }
    }

    val Search: ImageVector by lazy {
        filledIcon("Search") {
            strokePath(this) {
                moveTo(11f, 4f); curveTo(14.9f, 4f, 18f, 7.1f, 18f, 11f)
                curveTo(18f, 14.9f, 14.9f, 18f, 11f, 18f)
                curveTo(7.1f, 18f, 4f, 14.9f, 4f, 11f)
                curveTo(4f, 7.1f, 7.1f, 4f, 11f, 4f); close()
                moveTo(16f, 16f); lineTo(20.5f, 20.5f)
            }
        }
    }

    val Timer: ImageVector by lazy {
        filledIcon("Timer") {
            strokePath(this) {
                moveTo(9f, 3f); lineTo(15f, 3f)
                moveTo(12f, 6f); curveTo(16.4f, 6f, 20f, 9.6f, 20f, 14f)
                curveTo(20f, 18.4f, 16.4f, 21f, 12f, 21f)
                curveTo(7.6f, 21f, 4f, 18.4f, 4f, 14f)
                curveTo(4f, 9.6f, 7.6f, 6f, 12f, 6f); close()
                moveTo(12f, 10f); lineTo(12f, 14f); lineTo(15f, 15.5f)
            }
        }
    }
}
