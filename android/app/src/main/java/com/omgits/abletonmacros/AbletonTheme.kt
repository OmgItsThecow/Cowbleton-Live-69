package com.omgits.abletonmacros

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Cowbleton Live 69 synthwave chrome palette (matched to the neon 69 launcher icon).
 * Deep charcoal-navy surfaces with hot magenta, electric cyan, violet, and mint-teal accents.
 */
object AbletonColors {
    val Background = Color(0xFF0F1418)
    val Surface = Color(0xFF171C24)
    val SurfaceRecessed = Color(0xFF0B0E12)
    val SurfaceHeader = Color(0xFF1F2433)
    val Border = Color(0xFF2A3044)
    val BorderActive = Color(0xFF4B5478)

    val TextPrimary = Color(0xFFF0F4FF)
    val TextSecondary = Color(0xFF9EA6BD)
    val TextMuted = Color(0xFF666F88)

    val Amber = Color(0xFFFF2BD6)      // Primary neon magenta (from the 69 emblem)
    val Cyan = Color(0xFF00E5FF)       // Electric chrome cyan (MIDI / Y-axis)
    val Green = Color(0xFF00F5B8)      // Neon mint-teal (Play / clip playing)
    val Yellow = Color(0xFF9B5CFF)     // Synthwave violet (Solo / triggered)
    val Red = Color(0xFFFF3D81)        // Hot-pink red (Arm / record)
}

private val AbletonColorScheme = darkColorScheme(
    primary = AbletonColors.Amber,
    onPrimary = Color.White,
    secondary = AbletonColors.Cyan,
    onSecondary = Color.Black,
    tertiary = AbletonColors.Yellow,
    onTertiary = Color.White,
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
