package com.omgits.abletonmacros

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun RotaryKnob(
    label: String,
    value: Float,
    displayValue: String,
    accentColor: Color = AbletonColors.Amber,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val currentValue by rememberUpdatedState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(AbletonColors.Surface)
            .border(1.dp, AbletonColors.Border, RoundedCornerShape(4.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        currentOnValueChange(0.5f)
                        currentOnFinished()
                    },
                )
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { currentOnFinished() },
                    onDragCancel = { currentOnFinished() },
                ) { _, dragAmount ->
                    val delta = -dragAmount / 280f
                    currentOnValueChange((currentValue + delta).coerceIn(0f, 1f))
                }
            }
            .padding(vertical = 10.dp, horizontal = 8.dp),
    ) {
        Text(
            text = label.uppercase(),
            color = AbletonColors.TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Canvas(modifier = Modifier.size(84.dp)) {
            val strokeWidth = 5.dp.toPx()
            val arcSize = size.minDimension - strokeWidth
            val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
            val startAngle = 135f
            val sweepTotal = 270f
            val clamped = value.coerceIn(0f, 1f)
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerR = arcSize / 2f

            // Recessed dial face
            drawCircle(
                color = AbletonColors.SurfaceRecessed,
                radius = outerR - strokeWidth * 0.9f,
                center = Offset(cx, cy),
            )

            // Outer ring track (sharp Butt cap like Ableton Live)
            drawArc(
                color = Color(0xFF3A3A3A),
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = topLeft,
                size = Size(arcSize, arcSize),
                style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
            )

            // Active value arc
            drawArc(
                color = accentColor,
                startAngle = startAngle,
                sweepAngle = sweepTotal * clamped,
                useCenter = false,
                topLeft = topLeft,
                size = Size(arcSize, arcSize),
                style = Stroke(width = strokeWidth, cap = StrokeCap.Butt),
            )

            // Radial needle pointer (Live Macro dial style)
            val angleRad = Math.toRadians((startAngle + sweepTotal * clamped).toDouble())
            val innerX = cx + (outerR * 0.28f * cos(angleRad)).toFloat()
            val innerY = cy + (outerR * 0.28f * sin(angleRad)).toFloat()
            val tipX = cx + (outerR * 0.78f * cos(angleRad)).toFloat()
            val tipY = cy + (outerR * 0.78f * sin(angleRad)).toFloat()
            drawLine(
                color = AbletonColors.TextPrimary,
                start = Offset(innerX, innerY),
                end = Offset(tipX, tipY),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Square,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = displayValue,
            color = accentColor,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
        )
    }
}
