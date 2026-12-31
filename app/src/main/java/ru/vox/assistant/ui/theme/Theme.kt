package ru.vox.assistant.ui.theme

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

private val Forest = Color(0xFF0B1C17)
private val Moss = Color(0xFF172E29)
private val Leaf = Color(0xFF50E3AB)
private val Mist = Color(0xFFE7F6EF)
private val Amber = Color(0xFFF0B429)

internal val VoxDarkColors = darkColorScheme(
    primary = Leaf,
    onPrimary = Forest,
    primaryContainer = Color(0xFF164C39),
    onPrimaryContainer = Color(0xFFC1FFE0),
    secondaryContainer = Color(0xFF254D40),
    onSecondaryContainer = Color(0xFFCBF8E3),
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
    surfaceContainer = Color(0xFF172E29),
    surfaceContainerHigh = Color(0xFF1B3530),
    surfaceContainerHighest = Color(0xFF1E4338),
    outline = Color(0xFF4A7A68),
    outlineVariant = Color(0xFF3D5C50),
)

internal val VoxLightColors = lightColorScheme(
    primary = Color(0xFF00734E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC6F9DF),
    onPrimaryContainer = Color(0xFF003823),
    secondary = Color(0xFF805500),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8F2E6),
    onSecondaryContainer = Color(0xFF143E30),
    background = Color(0xFFF4F7F9),
    onBackground = Forest,
    surface = Color.White,
    onSurface = Forest,
    surfaceVariant = Color(0xFFE6EFEC),
    onSurfaceVariant = Color(0xFF435751),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF9FCFB),
    surfaceContainerHighest = Color(0xFFE1EEE9),
    outline = Color(0xFF657972),
    outlineVariant = Color(0xFFCADBD5),
)

private val VoxTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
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
fun VoxTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) VoxDarkColors else VoxLightColors,
        typography = VoxTypography,
        content = content,
    )
}
