package com.app.stix.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object StixColors {
    // Material 3 Expressive Obsidian surface container ladder (matching locked icon #121316)
    val Background = Color(0xFF0E1012)
    val SurfaceLowest = Color(0xFF090B0D)
    val SurfaceLow = Color(0xFF14171B)
    val Surface = Color(0xFF1A1E24)
    val SurfaceHigh = Color(0xFF22272F)
    val SurfaceHighest = Color(0xFF2B313B)

    val Outline = Color(0x26FFFFFF)
    val OutlineVariant = Color(0x14FFFFFF)

    // Clear text hierarchy
    val TextPrimary = Color(0xFFF3F5F8)
    val TextSecondary = Color(0xFFA4ADB9)
    val TextMuted = Color(0xFF727C8A)

    // Primary brand accent (Emerald Mint from locked Stix icon)
    val Accent = Color(0xFF2EE68A)
    val AccentSoft = Color(0xFF9DF7C8)
    val AccentContainer = Color(0xFF123D28)
    val OnAccent = Color(0xFF062113)

    // Secondary / Video cool tint (restrained, harmonious with obsidian + mint)
    val VideoAccent = Color(0xFF7DD3FC)
    val VideoContainer = Color(0xFF142D3B)

    // Warm Audio tint (amber-mint harmony for Sound badge)
    val AudioAccent = Color(0xFF34F59B)
    val AudioContainer = Color(0xFF113825)

    // Semantic danger
    val Danger = Color(0xFFFF6B6B)
    val DangerContainer = Color(0xFF3B1A1C)
    val OnDanger = Color(0xFF2A090B)
}

private val StixExpressiveDarkScheme = darkColorScheme(
    primary = StixColors.Accent,
    onPrimary = StixColors.OnAccent,
    primaryContainer = StixColors.AccentContainer,
    onPrimaryContainer = StixColors.AccentSoft,
    secondary = StixColors.VideoAccent,
    onSecondary = Color(0xFF072330),
    secondaryContainer = StixColors.VideoContainer,
    onSecondaryContainer = Color(0xFFCCEEFF),
    tertiary = StixColors.AudioAccent,
    onTertiary = StixColors.OnAccent,
    tertiaryContainer = StixColors.AudioContainer,
    onTertiaryContainer = StixColors.AccentSoft,
    background = StixColors.Background,
    onBackground = StixColors.TextPrimary,
    surface = StixColors.Background,
    onSurface = StixColors.TextPrimary,
    surfaceVariant = StixColors.SurfaceHigh,
    onSurfaceVariant = StixColors.TextSecondary,
    surfaceContainerLowest = StixColors.SurfaceLowest,
    surfaceContainerLow = StixColors.SurfaceLow,
    surfaceContainer = StixColors.Surface,
    surfaceContainerHigh = StixColors.SurfaceHigh,
    surfaceContainerHighest = StixColors.SurfaceHighest,
    outline = StixColors.Outline,
    outlineVariant = StixColors.OutlineVariant,
    error = StixColors.Danger,
    onError = StixColors.OnDanger,
    errorContainer = StixColors.DangerContainer,
    onErrorContainer = Color(0xFFFFDAD8)
)

private val StixExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private val StixExpressiveTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp,
        color = StixColors.TextPrimary
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
        color = StixColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        color = StixColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = StixColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = StixColors.TextSecondary
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = StixColors.TextPrimary
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = StixColors.TextPrimary
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = StixColors.TextMuted
    )
)

@Composable
fun StixTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StixExpressiveDarkScheme,
        shapes = StixExpressiveShapes,
        typography = StixExpressiveTypography,
        content = content
    )
}
