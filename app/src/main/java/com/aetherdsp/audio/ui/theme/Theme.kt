package com.aetherdsp.audio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object AetherColors {
    val Background = Color(0xFF0B0E14)
    val Surface = Color(0xFF131923)
    val SurfaceElevated = Color(0xFF1B2332)
    val Border = Color(0xFF253146)

    val Cyan = Color(0xFF38BDF8)
    val CyanDeep = Color(0xFF0284C7)
    val Amber = Color(0xFFF59E0B)
    val Emerald = Color(0xFF10B981)
    val Coral = Color(0xFFFB7185)
    val Violet = Color(0xFFA78BFA)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

private val AetherDarkScheme = darkColorScheme(
    primary = AetherColors.Cyan,
    onPrimary = Color(0xFF041421),
    primaryContainer = Color(0xFF0D2E46),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = AetherColors.Amber,
    onSecondary = Color(0xFF231502),
    secondaryContainer = Color(0xFF3A2506),
    onSecondaryContainer = Color(0xFFFDE68A),
    tertiary = AetherColors.Emerald,
    background = AetherColors.Background,
    onBackground = AetherColors.TextPrimary,
    surface = AetherColors.Surface,
    onSurface = AetherColors.TextPrimary,
    surfaceVariant = AetherColors.SurfaceElevated,
    onSurfaceVariant = AetherColors.TextSecondary,
    outline = AetherColors.Border
)

private val AetherTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.2.sp
    )
)

@Composable
fun AetherTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AetherDarkScheme,
        typography = AetherTypography,
        content = content
    )
}
