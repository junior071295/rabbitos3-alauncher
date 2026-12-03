package com.rabbitos3.launcher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object RabbitColors {
    val Orange = Color(0xFFFF4D00)
    val OrangeMuted = Color(0x33FF4D00)
    val Black = Color(0xFF000000)
    val Surface = Color(0xFF0E0E0E)
    val SurfaceElevated = Color(0xFF171717)
    val Border = Color(0xFF262626)
    val BorderStrong = Color(0xFF3A3A3A)
    val TextPrimary = Color(0xFFF4F4F4)
    val TextSecondary = Color(0xFF9A9A9A)
    val TextMuted = Color(0xFF606060)
    val Online = Color(0xFF22C55E)
    val Danger = Color(0xFFEF4444)
    val DangerMuted = Color(0x2AEF4444)
}

private val RabbitDarkScheme = darkColorScheme(
    primary = RabbitColors.Orange,
    onPrimary = RabbitColors.Black,
    background = RabbitColors.Black,
    onBackground = RabbitColors.TextPrimary,
    surface = RabbitColors.Surface,
    onSurface = RabbitColors.TextPrimary,
    surfaceVariant = RabbitColors.SurfaceElevated,
    onSurfaceVariant = RabbitColors.TextSecondary,
    outline = RabbitColors.Border,
    error = RabbitColors.Danger
)

private val RabbitTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        letterSpacing = (-0.5).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.4.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.6.sp
    )
)

@Composable
fun RabbitOS3Theme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RabbitDarkScheme,
        typography = RabbitTypography,
        content = content
    )
}
