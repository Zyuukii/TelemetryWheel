package com.telemetrywheel.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object HudColors {
    val BgDeep = Color(0xFF03090E)
    val BgRadialGlow = Color(0xFF0A2A34)
    val PanelDark = Color(0xCC07121A)
    val PanelElevated = Color(0xE60D1F2B)
    val BorderSubtle = Color(0xFF1A3A4A)
    val BorderGlow = Color(0xFF22E5D7)

    val Cyan = Color(0xFF1EEAE0)
    val CyanDim = Color(0xFF0D4E52)
    val Green = Color(0xFF28E87A)
    val GreenDark = Color(0xFF0B3A22)
    val Red = Color(0xFFFF4658)
    val RedDark = Color(0xFF42101A)
    val Amber = Color(0xFFFFB020)
    val Purple = Color(0xFFD052FF)

    val TextPrimary = Color(0xFFECF8FB)
    val TextSecondary = Color(0xFF8AA8B8)
    val TextMuted = Color(0xFF567382)
}

private val MotorsportColorScheme = darkColorScheme(
    primary = HudColors.Cyan,
    secondary = HudColors.Green,
    tertiary = HudColors.Red,
    background = HudColors.BgDeep,
    surface = HudColors.PanelDark,
    surfaceVariant = HudColors.PanelElevated,
    onPrimary = HudColors.BgDeep,
    onBackground = HudColors.TextPrimary,
    onSurface = HudColors.TextPrimary,
)

@Composable
fun TelemetryWheelTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MotorsportColorScheme,
        content = content,
    )
}
