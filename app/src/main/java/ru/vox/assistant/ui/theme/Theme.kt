package ru.vox.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Forest = Color(0xFF0B1C17)
private val Moss = Color(0xFF16352C)
private val Leaf = Color(0xFF3DDC97)
private val Mist = Color(0xFFE7F6EF)
private val Amber = Color(0xFFF0B429)

private val VoxDarkColors = darkColorScheme(
    primary = Leaf,
    onPrimary = Forest,
    secondary = Amber,
    onSecondary = Forest,
    background = Forest,
    onBackground = Mist,
    surface = Moss,
    onSurface = Mist,
    surfaceVariant = Color(0xFF1E4338),
    onSurfaceVariant = Color(0xFFB7D7C8),
    // Elevated cards / bubbles / floating chrome — forest family only (not Telegram blue).
    surfaceContainerLowest = Color(0xFF081511),
    surfaceContainerLow = Color(0xFF122821),
    surfaceContainer = Color(0xFF16352C),
    surfaceContainerHigh = Color(0xFF1A3D32),
    surfaceContainerHighest = Color(0xFF1E4338),
    outline = Color(0xFF4A7A68),
    outlineVariant = Color(0xFF3D5C50),
)

private val VoxTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
    ),
)

@Composable
fun VoxTheme(content: @Composable () -> Unit) {
    // Product direction is a dark forest palette for OLED / night use with TalkBack.
    val colors = VoxDarkColors
    MaterialTheme(
        colorScheme = colors,
        typography = VoxTypography,
        content = content,
    )
}
