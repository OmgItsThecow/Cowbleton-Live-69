package com.omgits.abletonmacros

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Ableton Live 12 "Dark" inspired design tokens.
 * Flat, technical, sharp corners, hairline borders, high-contrast functional accents.
 */
object AbletonColors {
    val Background = Color(0xFF1E1E1E)
    val Surface = Color(0xFF2A2A2A)
    val SurfaceRecessed = Color(0xFF141414)
    val SurfaceHeader = Color(0xFF323232)
    val Border = Color(0xFF3E3E3E)
    val BorderActive = Color(0xFF666666)

    val TextPrimary = Color(0xFFE0E0E0)
    val TextSecondary = Color(0xFF9A9A9A)
    val TextMuted = Color(0xFF6B6B6B)

    val Amber = Color(0xFFFF9A00)      // Live accent / macro active
    val Cyan = Color(0xFF00D3B7)       // MIDI / Y-axis
    val Green = Color(0xFF49C658)      // Play / clip playing
    val Yellow = Color(0xFFFFD000)     // Solo / triggered
    val Red = Color(0xFFFF4757)        // Arm / record
}

private val AbletonColorScheme = darkColorScheme(
    primary = AbletonColors.Amber,
    onPrimary = Color.Black,
    secondary = AbletonColors.Cyan,
    onSecondary = Color.Black,
    background = AbletonColors.Background,
    onBackground = AbletonColors.TextPrimary,
    surface = AbletonColors.Surface,
    onSurface = AbletonColors.TextPrimary,
    surfaceVariant = AbletonColors.SurfaceRecessed,
    onSurfaceVariant = AbletonColors.TextSecondary,
    outline = AbletonColors.Border,
)

private val AbletonShapes = Shapes(
    small = RoundedCornerShape(3.dp),
    medium = RoundedCornerShape(4.dp),
    large = RoundedCornerShape(6.dp),
)

@Composable
fun AbletonLiveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AbletonColorScheme,
        shapes = AbletonShapes,
        content = content,
    )
}
