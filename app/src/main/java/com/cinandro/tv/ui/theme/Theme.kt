@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.cinandro.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme

object CinandroColors {
    // 60-30-10 Dark TV Palette
    val Background = Color(0xFF0B0E14)       // 60% Deep Obsidian Canvas
    val Surface = Color(0xFF141923)          // 30% Structural Dark Slate
    val SurfaceFocused = Color(0xFF1C2331)   // Elevated Focus Surface
    val HairlineBorder = Color(0xFF262F40)   // Subtle 1dp Structural Border
    val PrimaryAmber = Color(0xFFF59E0B)     // 10% Cinema Amber Focus/CTA Accent
    val PrimaryAmberDim = Color(0xFFD97706)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
    val EmeraldWatched = Color(0xFF10B981)
    val CrimsonAlert = Color(0xFFEF4444)
    val ScrimBottom = Color(0xE60B0E14)
}

object TvOverscan {
    val Horizontal = 48.dp
    val Vertical = 27.dp
    val SectionGap = 28.dp
    val CardGap = 18.dp
}

private val CinandroDarkColorScheme = darkColorScheme(
    primary = CinandroColors.PrimaryAmber,
    onPrimary = Color(0xFF0B0E14),
    primaryContainer = Color(0xFF3A280A),
    onPrimaryContainer = Color(0xFFFDE68A),
    secondary = CinandroColors.EmeraldWatched,
    onSecondary = Color(0xFF042F2E),
    background = CinandroColors.Background,
    onBackground = CinandroColors.TextPrimary,
    surface = CinandroColors.Surface,
    onSurface = CinandroColors.TextPrimary,
    surfaceVariant = CinandroColors.SurfaceFocused,
    onSurfaceVariant = CinandroColors.TextSecondary,
    error = CinandroColors.CrimsonAlert,
    onError = Color.White,
    border = CinandroColors.HairlineBorder
)

val CinandroTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.1.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.15.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.15.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.2.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.2.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun CinandroTvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CinandroDarkColorScheme,
        typography = CinandroTypography,
        content = content
    )
}
