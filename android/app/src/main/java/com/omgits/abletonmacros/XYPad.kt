package com.omgits.abletonmacros

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
    val currentX by rememberUpdatedState(xValue)
    val currentY by rememberUpdatedState(yValue)
    val currentOnValuesChange by rememberUpdatedState(onValuesChange)
    val currentOnFinished by rememberUpdatedState(onValuesChangeFinished)
    val padShape = RoundedCornerShape(14.dp)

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
                .clip(padShape)
                .background(AbletonColors.SurfaceRecessed)
                .border(1.dp, AbletonColors.Border, padShape)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        val ny = (1f - offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                        currentOnValuesChange(nx, ny)
                        currentOnFinished(nx, ny)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = { currentOnFinished(currentX, currentY) },
                        onDragCancel = { currentOnFinished(currentX, currentY) },
                    ) { change, _ ->
                        change.consume()
                        val nx = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        val ny = (1f - change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                        currentOnValuesChange(nx, ny)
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
                drawLine(accentColor.copy(alpha = 0.45f), Offset(px, 0f), Offset(px, h), strokeWidth = 1.5.dp.toPx())
                drawLine(AbletonColors.Cyan.copy(alpha = 0.45f), Offset(0f, py), Offset(w, py), strokeWidth = 1.5.dp.toPx())

                // Layered puck with soft orchid-violet halo
                drawCircle(AbletonColors.Violet.copy(alpha = 0.22f), radius = 28.dp.toPx(), center = Offset(px, py))
                drawCircle(accentColor.copy(alpha = 0.32f), radius = 18.dp.toPx(), center = Offset(px, py))
                drawCircle(Color.White, radius = 8.dp.toPx(), center = Offset(px, py))
                drawCircle(accentColor, radius = 4.5.dp.toPx(), center = Offset(px, py))
            }
        }
    }
}
