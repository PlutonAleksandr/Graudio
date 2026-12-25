package com.audiobook.player.desktop.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.audiobook.player.domain.model.ThemeMode

val CoverFallbackStart = Color(0xFF5C3A2E)
val CoverFallbackEnd = Color(0xFF2D232A)

private val DesktopLightColors = lightColorScheme(
    primary = Color(0xFF8C4A27),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBCB),
    onPrimaryContainer = Color(0xFF341100),
    secondary = Color(0xFF5D5E6B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE2E1F1),
    onSecondaryContainer = Color(0xFF1A1B26),
    tertiary = Color(0xFF3E6656),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC0ECD8),
    onTertiaryContainer = Color(0xFF002116),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFCF9F5),
    onBackground = Color(0xFF1F1B17),
    surface = Color(0xFFFCF9F5),
    onSurface = Color(0xFF1F1B17),
    surfaceVariant = Color(0xFFF0E4DA),
    onSurfaceVariant = Color(0xFF52443C),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F2EC),
    surfaceContainer = Color(0xFFF1ECE6),
    surfaceContainerHigh = Color(0xFFEBE6E0),
    surfaceContainerHighest = Color(0xFFE5DFD9),
    outline = Color(0xFF85746B),
    outlineVariant = Color(0xFFD7C3B8),
)

private val DesktopDarkColors = darkColorScheme(
    primary = Color(0xFFFFB691),
    onPrimary = Color(0xFF542100),
    primaryContainer = Color(0xFF6F3513),
    onPrimaryContainer = Color(0xFFFFDBCB),
    secondary = Color(0xFFC6C5D4),
    onSecondary = Color(0xFF2F303B),
    secondaryContainer = Color(0xFF454652),
    onSecondaryContainer = Color(0xFFE2E1F1),
    tertiary = Color(0xFFA5D0BC),
    onTertiary = Color(0xFF0C3729),
    tertiaryContainer = Color(0xFF264E3F),
    onTertiaryContainer = Color(0xFFC0ECD8),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF161310),
    onBackground = Color(0xFFEAE1DA),
    surface = Color(0xFF161310),
    onSurface = Color(0xFFEAE1DA),
    surfaceVariant = Color(0xFF4E423A),
    onSurfaceVariant = Color(0xFFD4C3B8),
    surfaceContainerLowest = Color(0xFF100E0B),
    surfaceContainerLow = Color(0xFF1F1B17),
    surfaceContainer = Color(0xFF231F1B),
    surfaceContainerHigh = Color(0xFF2E2925),
    surfaceContainerHighest = Color(0xFF39342F),
    outline = Color(0xFF9C8D84),
    outlineVariant = Color(0xFF52443C),
)

private val DesktopTypography = Typography(
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)

@Composable
fun DesktopAudiobookTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DesktopDarkColors else DesktopLightColors,
        typography = DesktopTypography,
        content = content,
    )
}
