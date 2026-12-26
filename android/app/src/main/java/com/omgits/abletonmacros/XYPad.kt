package com.omgits.abletonmacros

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val XyPadShape = RoundedCornerShape(14.dp)
private val XyCrosshairYColor = AbletonColors.Cyan.copy(alpha = 0.45f)
private val XyHaloOuterColor = AbletonColors.Violet.copy(alpha = 0.22f)

@Composable
fun XYPad(
    xLabel: String,
    yLabel: String,
    xValue: Float,
    yValue: Float,
    accentColor: Color = AbletonColors.Amber,
    onValuesChange: (Float, Float) -> Unit,
    onValuesChangeFinished: (Float, Float) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val currentOnValuesChange by rememberUpdatedState(onValuesChange)
    val currentOnFinished by rememberUpdatedState(onValuesChangeFinished)
    val crosshairXColor = remember(accentColor) { accentColor.copy(alpha = 0.45f) }
    val haloInnerColor = remember(accentColor) { accentColor.copy(alpha = 0.32f) }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "X · $xLabel ${(xValue * 100).toInt()}%",
                color = AbletonColors.AccentSoft,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "Y · $yLabel ${(yValue * 100).toInt()}%",
                color = AbletonColors.Cyan,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(XyPadShape)
                .background(AbletonColors.SurfaceRecessed)
                .border(1.dp, AbletonColors.Border, XyPadShape)
                .pointerInput(Unit) {
                    // Track active pointerId independently for smooth multi-touch alongside sibling controls
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pointerId = down.id
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        var lastX = (down.position.x / w).coerceIn(0f, 1f)
                        var lastY = (1f - down.position.y / h).coerceIn(0f, 1f)
                        down.consume()
                        currentOnValuesChange(lastX, lastY)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                currentOnFinished(lastX, lastY)
                                break
                            }
                            change.consume()
                            lastX = (change.position.x / w).coerceIn(0f, 1f)
                            lastY = (1f - change.position.y / h).coerceIn(0f, 1f)
                            currentOnValuesChange(lastX, lastY)
                        }
                    }
                }
                .padding(2.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Subtle 4x4 grid
                val gridColor = AbletonColors.SurfaceHeader
                for (i in 1..3) {
                    val fx = w * (i / 4f)
                    val fy = h * (i / 4f)
                    drawLine(gridColor, Offset(fx, 0f), Offset(fx, h), strokeWidth = 1.dp.toPx())
                    drawLine(gridColor, Offset(0f, fy), Offset(w, fy), strokeWidth = 1.dp.toPx())
                }

                val px = xValue.coerceIn(0f, 1f) * w
                val py = (1f - yValue.coerceIn(0f, 1f)) * h

                // Crosshair
                val crossStroke = 1.5.dp.toPx()
                drawLine(crosshairXColor, Offset(px, 0f), Offset(px, h), strokeWidth = crossStroke)
                drawLine(XyCrosshairYColor, Offset(0f, py), Offset(w, py), strokeWidth = crossStroke)

                // Layered puck with soft orchid-violet halo
                drawCircle(XyHaloOuterColor, radius = 28.dp.toPx(), center = Offset(px, py))
                drawCircle(haloInnerColor, radius = 18.dp.toPx(), center = Offset(px, py))
                drawCircle(Color.White, radius = 8.dp.toPx(), center = Offset(px, py))
                drawCircle(accentColor, radius = 4.5.dp.toPx(), center = Offset(px, py))
            }
        }
    }
}
