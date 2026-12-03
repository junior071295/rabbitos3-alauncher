package com.rabbitos3.launcher.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.rabbitos3.launcher.data.ThemeMode
import com.rabbitos3.launcher.data.ThemePalette

// ── Curated Modern Material 3 Expressive Palettes ──

private val CobaltDark = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF062E6F),
    primaryContainer = Color(0xFF1B3A7A),
    onPrimaryContainer = Color(0xFFD3E3FD),
    secondary = Color(0xFF80D8FF),
    onSecondary = Color(0xFF003547),
    secondaryContainer = Color(0xFF0E3B4E),
    onSecondaryContainer = Color(0xFFC2EBFF),
    tertiary = Color(0xFF7BE8B3),
    onTertiary = Color(0xFF003823),
    tertiaryContainer = Color(0xFF0E442F),
    onTertiaryContainer = Color(0xFFB5F7D5),
    background = Color(0xFF0D1017),
    onBackground = Color(0xFFE6EAF2),
    surface = Color(0xFF0D1017),
    onSurface = Color(0xFFE6EAF2),
    surfaceVariant = Color(0xFF1D2330),
    onSurfaceVariant = Color(0xFFA7B1C4),
    surfaceContainerLowest = Color(0xFF080A0F),
    surfaceContainerLow = Color(0xFF131822),
    surfaceContainer = Color(0xFF171D29),
    surfaceContainerHigh = Color(0xFF202736),
    surfaceContainerHighest = Color(0xFF2A3244),
    outline = Color(0xFF424C61),
    outlineVariant = Color(0xFF262E3F),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF531316),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val CobaltLight = lightColorScheme(
    primary = Color(0xFF2B59C3),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE6FF),
    onPrimaryContainer = Color(0xFF07215B),
    secondary = Color(0xFF006783),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC0ECFF),
    onSecondaryContainer = Color(0xFF001F2A),
    tertiary = Color(0xFF0B6E4F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFB7F2D7),
    onTertiaryContainer = Color(0xFF002116),
    background = Color(0xFFF6F8FC),
    onBackground = Color(0xFF161B26),
    surface = Color(0xFFF6F8FC),
    onSurface = Color(0xFF161B26),
    surfaceVariant = Color(0xFFE2E7F2),
    onSurfaceVariant = Color(0xFF465066),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEEF2FA),
    surfaceContainer = Color(0xFFE7ECF6),
    surfaceContainerHigh = Color(0xFFDFE5F2),
    surfaceContainerHighest = Color(0xFFD6DEED),
    outline = Color(0xFF727C93),
    outlineVariant = Color(0xFFC7D0E2)
)

private val CoralDark = darkColorScheme(
    primary = Color(0xFFFFB49A),
    onPrimary = Color(0xFF5B1B05),
    primaryContainer = Color(0xFF7A2D12),
    onPrimaryContainer = Color(0xFFFFDBCF),
    secondary = Color(0xFFF3C382),
    onSecondary = Color(0xFF462A00),
    secondaryContainer = Color(0xFF5A3B0E),
    onSecondaryContainer = Color(0xFFFFDFB8),
    tertiary = Color(0xFF9CD6B5),
    onTertiary = Color(0xFF093822),
    tertiaryContainer = Color(0xFF1D4F37),
    onTertiaryContainer = Color(0xFFB8F2D0),
    background = Color(0xFF130F0E),
    onBackground = Color(0xFFF2E7E4),
    surface = Color(0xFF130F0E),
    onSurface = Color(0xFFF2E7E4),
    surfaceVariant = Color(0xFF29201D),
    onSurfaceVariant = Color(0xFFC5B1AA),
    surfaceContainerLowest = Color(0xFF0D0A09),
    surfaceContainerLow = Color(0xFF1B1513),
    surfaceContainer = Color(0xFF211A18),
    surfaceContainerHigh = Color(0xFF2B221F),
    surfaceContainerHighest = Color(0xFF362B28),
    outline = Color(0xFF61514C),
    outlineVariant = Color(0xFF392E2B)
)

private val CoralLight = lightColorScheme(
    primary = Color(0xFFC4461B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBD0),
    onPrimaryContainer = Color(0xFF3D0E00),
    secondary = Color(0xFF835418),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDDB7),
    onSecondaryContainer = Color(0xFF2B1700),
    tertiary = Color(0xFF1F6A4A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFA9F2CE),
    onTertiaryContainer = Color(0xFF002114),
    background = Color(0xFFFFF8F6),
    onBackground = Color(0xFF221A18),
    surface = Color(0xFFFFF8F6),
    onSurface = Color(0xFF221A18),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBF0EC),
    surfaceContainer = Color(0xFFF5E8E3),
    surfaceContainerHigh = Color(0xFFEFDFD9),
    surfaceContainerHighest = Color(0xFFE9D7D0),
    outline = Color(0xFF85736E),
    outlineVariant = Color(0xFFD8C2BC)
)

private val SageDark = darkColorScheme(
    primary = Color(0xFF8CDDB3),
    onPrimary = Color(0xFF003822),
    primaryContainer = Color(0xFF115137),
    onPrimaryContainer = Color(0xFFA9F9CE),
    secondary = Color(0xFFB3CCC0),
    onSecondary = Color(0xFF1F352B),
    secondaryContainer = Color(0xFF314B40),
    onSecondaryContainer = Color(0xFFCFE8DB),
    tertiary = Color(0xFFA5CCEA),
    onTertiary = Color(0xFF09344B),
    tertiaryContainer = Color(0xFF224B63),
    onTertiaryContainer = Color(0xFFC6E7FF),
    background = Color(0xFF0D1411),
    onBackground = Color(0xFFE3ECE7),
    surface = Color(0xFF0D1411),
    onSurface = Color(0xFFE3ECE7),
    surfaceVariant = Color(0xFF1E2924),
    onSurfaceVariant = Color(0xFFA6B9B0),
    surfaceContainerLowest = Color(0xFF080D0B),
    surfaceContainerLow = Color(0xFF131C18),
    surfaceContainer = Color(0xFF18221D),
    surfaceContainerHigh = Color(0xFF212D27),
    surfaceContainerHighest = Color(0xFF2B3831),
    outline = Color(0xFF4B5E55),
    outlineVariant = Color(0xFF2A3831)
)

private val SageLight = lightColorScheme(
    primary = Color(0xFF126B49),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA9F5CE),
    onPrimaryContainer = Color(0xFF002113),
    secondary = Color(0xFF4A6357),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCE8D9),
    onSecondaryContainer = Color(0xFF072016),
    tertiary = Color(0xFF2F6380),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC7E7FF),
    onTertiaryContainer = Color(0xFF001E2E),
    background = Color(0xFFF5FBF7),
    onBackground = Color(0xFF161D19),
    surface = Color(0xFFF5FBF7),
    onSurface = Color(0xFF161D19),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEBF4EE),
    surfaceContainer = Color(0xFFE3EFE8),
    surfaceContainerHigh = Color(0xFFDCE8E0),
    surfaceContainerHighest = Color(0xFFD4E2D9),
    outline = Color(0xFF6F7E76),
    outlineVariant = Color(0xFFBFD0C6)
)

private val AmoledDark = darkColorScheme(
    primary = Color(0xFF9AC5FF),
    onPrimary = Color(0xFF002D5E),
    primaryContainer = Color(0xFF183666),
    onPrimaryContainer = Color(0xFFD5E6FF),
    secondary = Color(0xFF7CEEC2),
    onSecondary = Color(0xFF003826),
    secondaryContainer = Color(0xFF0B4633),
    onSecondaryContainer = Color(0xFFB5FBE0),
    tertiary = Color(0xFFDAB8FF),
    onTertiary = Color(0xFF3E186B),
    tertiaryContainer = Color(0xFF4E267E),
    onTertiaryContainer = Color(0xFFF1E0FF),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF3F4F6),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF15171C),
    onSurfaceVariant = Color(0xFFA0A7B4),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0B0C0F),
    surfaceContainer = Color(0xFF121418),
    surfaceContainerHigh = Color(0xFF1A1D24),
    surfaceContainerHighest = Color(0xFF232730),
    outline = Color(0xFF3E4452),
    outlineVariant = Color(0xFF222630)
)

private val ExpressiveTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.8).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.3.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        letterSpacing = 0.4.sp
    )
)

@Composable
fun isEffectiveDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun JustinTheme(
    palette: ThemePalette,
    mode: ThemeMode,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val dark = isEffectiveDarkTheme(mode)

    val colorScheme: ColorScheme = when (palette) {
        ThemePalette.DYNAMIC -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (dark) CobaltDark else CobaltLight
            }
        }
        ThemePalette.COBALT -> if (dark) CobaltDark else CobaltLight
        ThemePalette.CORAL -> if (dark) CoralDark else CoralLight
        ThemePalette.SAGE -> if (dark) SageDark else SageLight
        ThemePalette.AMOLED -> if (dark) AmoledDark else CobaltLight
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ExpressiveTypography,
        content = content
    )
}
