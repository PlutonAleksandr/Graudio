package com.audiobook.player.desktop.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.audiobook.player.desktop.ui.theme.CoverFallbackEnd
import com.audiobook.player.desktop.ui.theme.CoverFallbackStart
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DesktopCoverImage(
    coverPath: String?,
    title: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    fallbackFontSize: TextUnit = 28.sp,
) {
    var bitmap by remember(coverPath) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(coverPath) {
        bitmap = if (coverPath.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(coverPath)
                    if (file.isFile && file.canRead()) {
                        ImageIO.read(file)?.toComposeImageBitmap()
                    } else {
                        null
                    }
                }.getOrNull()
            }
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape),
        )
    } else {
        Box(
            modifier = modifier
                .clip(shape)
                .background(Brush.linearGradient(listOf(CoverFallbackStart, CoverFallbackEnd))),
            contentAlignment = Alignment.Center,
        ) {
            val initial = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "A"
            Text(
                text = initial,
                color = Color(0xFFF3E5D8),
                fontSize = fallbackFontSize,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.Center),
            )
            Box(Modifier.fillMaxSize())
        }
    }
}
