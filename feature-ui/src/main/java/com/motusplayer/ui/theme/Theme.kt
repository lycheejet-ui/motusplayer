package com.motusplayer.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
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
import com.motusplayer.core.model.ThemeMode

private val MintPrimaryLight = Color(0xFF0F766E)
private val MintContainerLight = Color(0xFFCCFBF1)
private val MintOnContainerLight = Color(0xFF042F2E)
private val SlateSecondaryLight = Color(0xFF334155)

private val MintPrimaryDark = Color(0xFF6EE7D8)
private val MintOnPrimaryDark = Color(0xFF042622)
private val MintContainerDark = Color(0xFF114B46)
private val MintOnContainerDark = Color(0xFFD6FFF9)

private val LightColors = lightColorScheme(
    primary = MintPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = MintContainerLight,
    onPrimaryContainer = MintOnContainerLight,
    secondary = SlateSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFFD97706),
    background = Color(0xFFF7F9F8),
    onBackground = Color(0xFF111417),
    surface = Color(0xFFF7F9F8),
    onSurface = Color(0xFF111417),
    surfaceVariant = Color(0xFFE6ECE9),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F5F3),
    surfaceContainer = Color(0xFFEAEFEA),
    surfaceContainerHigh = Color(0xFFE2E8E5),
    outlineVariant = Color(0xFFCBD5E1)
)

private val DarkColors = darkColorScheme(
    primary = MintPrimaryDark,
    onPrimary = MintOnPrimaryDark,
    primaryContainer = MintContainerDark,
    onPrimaryContainer = MintOnContainerDark,
    secondary = Color(0xFFA0AEC0),
    onSecondary = Color(0xFF0B1018),
    secondaryContainer = Color(0xFF192130),
    onSecondaryContainer = Color(0xFFE6ECF5),
    tertiary = Color(0xFFE5C17B),
    background = Color(0xFF080A0F),
    onBackground = Color(0xFFF3F6FA),
    surface = Color(0xFF080A0F),
    onSurface = Color(0xFFF3F6FA),
    surfaceVariant = Color(0xFF1A202C),
    onSurfaceVariant = Color(0xFF9AA5B5),
    surfaceContainerLowest = Color(0xFF05070B),
    surfaceContainerLow = Color(0xFF10141D),
    surfaceContainer = Color(0xFF151A25),
    surfaceContainerHigh = Color(0xFF1D2433),
    outlineVariant = Color(0xFF232B3B)
)

private val MotusTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.5).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

/** 播放器沉浸影院专用高对比色（Obsidian Cinema 3.0 玻璃态） */
object PlayerColors {
    val accent = Color(0xFF6EE7D8)
    val gold = Color(0xFFE5C17B)
    val scrimTop = Color(0xCC05070B)
    val scrimBottom = Color(0xE005070B)
    val glassSurface = Color(0xE30C1018)
    val glassBorder = Color(0x28FFFFFF)
    val glassChip = Color(0x2BFFFFFF)
    val text = Color.White
    val textSecondary = Color(0xCCFFFFFF)
    val lockActive = Color(0xFF6EE7D8)
    val badgeBg = Color(0xCC07090D)
}

@Composable
fun MotusTheme(
    mode: ThemeMode,
    amoledDark: Boolean = false,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        dark -> DarkColors
        else -> LightColors
    }

    val finalScheme = if (dark && amoledDark) {
        baseScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0E1013),
            surfaceContainer = Color(0xFF15181C),
            surfaceContainerHigh = Color(0xFF1D2127)
        )
    } else {
        baseScheme
    }

    MaterialTheme(
        colorScheme = finalScheme,
        typography = MotusTypography,
        content = content
    )
}
