package com.app.stix.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object StixColors {
    // Obsidian neutral ramp matching the locked Stix icon (#121316)
    val Background = Color(0xFF0E1012)
    val Surface = Color(0xFF15181C)
    val SurfaceRaised = Color(0xFF1D2127)
    val Hairline = Color(0x14FFFFFF) // 8% white quiet hairline border
    val HairlineStrong = Color(0x24FFFFFF)

    // Three strict text roles
    val TextPrimary = Color(0xFFF2F4F7)
    val TextSecondary = Color(0xFF9AA2AE)
    val TextMuted = Color(0xFF666F7D)

    // Single brand accent from locked icon (Emerald Mint)
    val Accent = Color(0xFF2EE68A)
    val AccentSoft = Color(0xFF9DF7C8)
    val AccentTint = Color(0x1A2EE68A)
    val OnAccent = Color(0xFF0E1012)

    // Muted semantic red
    val Danger = Color(0xFFE05D5A)
    val DangerTint = Color(0x1AE05D5A)
}

private val StixDarkScheme = darkColorScheme(
    primary = StixColors.Accent,
    onPrimary = StixColors.OnAccent,
    background = StixColors.Background,
    onBackground = StixColors.TextPrimary,
    surface = StixColors.Surface,
    onSurface = StixColors.TextPrimary,
    surfaceVariant = StixColors.SurfaceRaised,
    onSurfaceVariant = StixColors.TextSecondary,
    outline = StixColors.Hairline,
    error = StixColors.Danger,
    onError = StixColors.TextPrimary
)

private val StixTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        color = StixColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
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
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = StixColors.TextPrimary
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = StixColors.TextMuted
    )
)

@Composable
fun StixTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StixDarkScheme,
        typography = StixTypography,
        content = content
    )
}
