package com.omgits.abletonmacros

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Cowbleton Live 69 synthwave palette — deep obsidian-indigo surfaces
 * with orchid-pink (pink-leaning purple), violet, cyan, and mint accents.
 */
object AbletonColors {
    val Background = Color(0xFF0C0F16)
    val Surface = Color(0xFF151926)
    val SurfaceRecessed = Color(0xFF090B11)
    val SurfaceHeader = Color(0xFF1E2336)
    val Border = Color(0xFF282F47)
    val BorderActive = Color(0xFF535D82)

    val TextPrimary = Color(0xFFF1F4FF)
    val TextSecondary = Color(0xFF9AA3BE)
    val TextMuted = Color(0xFF636C87)

    // Primary orchid-pink (leans pink, softened toward purple)
    val Amber = Color(0xFFD946EF)          // Primary accent (knobs, active tabs, mute)
    val AccentSoft = Color(0xFFE879F9)     // Luminous soft orchid highlight
    val AccentDim = Color(0xFF2E1B3D)      // Tinted orchid-purple button/badge fill
    val Violet = Color(0xFF9B6BFF)         // Synthwave purple (solo, scenes, gradient start)
    val Cyan = Color(0xFF22D3EE)           // Electric cyan (MIDI / Y-axis)
    val Green = Color(0xFF10E8A8)          // Neon mint-teal (Play / clip playing)
    val Yellow = Color(0xFFB388FF)         // Triggered clip / secondary highlight
    val Red = Color(0xFFF43F7E)            // Rose-crimson (Arm / record)
}

private val AbletonColorScheme = darkColorScheme(
    primary = AbletonColors.Amber,
    onPrimary = Color.White,
    secondary = AbletonColors.Cyan,
    onSecondary = Color.Black,
    tertiary = AbletonColors.Violet,
    onTertiary = Color.White,
    background = AbletonColors.Background,
    onBackground = AbletonColors.TextPrimary,
    surface = AbletonColors.Surface,
    onSurface = AbletonColors.TextPrimary,
    surfaceVariant = AbletonColors.SurfaceHeader,
    onSurfaceVariant = AbletonColors.TextSecondary,
    outline = AbletonColors.Border,
)

private val AbletonShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
)

@Composable
fun AbletonLiveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AbletonColorScheme,
        shapes = AbletonShapes,
        content = content,
    )
}
