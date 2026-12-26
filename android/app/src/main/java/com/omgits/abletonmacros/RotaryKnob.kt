package com.omgits.abletonmacros

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val KnobCardShape = RoundedCornerShape(12.dp)
private val KnobFavShape = RoundedCornerShape(6.dp)
private val KnobRimColor = AbletonColors.Border.copy(alpha = 0.6f)

@Composable
fun RotaryKnob(
    label: String,
    value: Float,
    displayValue: String,
    accentColor: Color = AbletonColors.Amber,
    enabled: Boolean = true,
    fineMode: Boolean = false,
    pointerKey: String = "",
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onDragStateChange: (Boolean) -> Unit = {},
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val currentValue by rememberUpdatedState(value)
    val currentFine by rememberUpdatedState(fineMode)
    val currentOnDragStateChange by rememberUpdatedState(onDragStateChange)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val haptics = LocalHapticFeedback.current

    val arcBrush = remember(accentColor, enabled) {
        if (enabled) {
            Brush.linearGradient(
                colors = listOf(AbletonColors.Violet, accentColor, AbletonColors.AccentSoft)
            )
        } else {
            Brush.linearGradient(colors = listOf(AbletonColors.TextMuted, AbletonColors.TextMuted))
        }
    }
    val glowColor = remember(accentColor) { accentColor.copy(alpha = 0.22f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(KnobCardShape)
            .background(AbletonColors.Surface)
            .border(1.dp, AbletonColors.Border, KnobCardShape)
            .pointerInput(pointerKey) {
                detectTapGestures(
                    onDoubleTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnValueChange(0.5f)
                        currentOnFinished(0.5f)
                    },
                )
            }
            .pointerInput(pointerKey) {
                // Track each knob's own pointerId so multiple fingers can turn knobs simultaneously
                // and lock parent LazyVerticalGrid scrolling while actively dragging a knob.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    var localVal = currentValue
                    var dragged = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                if (dragged) {
                                    currentOnFinished(localVal)
                                }
                                break
                            }
                            val dy = change.positionChange().y
                            if (dragged || abs(dy) > 1.5f) {
                                if (!dragged) {
                                    dragged = true
                                    currentOnDragStateChange(true)
                                }
                                change.consume()
                                val divisor = if (currentFine) 1120f else 280f
                                localVal = (localVal - dy / divisor).coerceIn(0f, 1f)
                                currentOnValueChange(localVal)
                            }
                        }
                    } finally {
                        if (dragged) {
                            currentOnDragStateChange(false)
                        }
                    }
                }
            }
            .padding(vertical = 12.dp, horizontal = 10.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = label.uppercase(),
                color = AbletonColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.7.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (onToggleFavorite != null) Modifier.padding(horizontal = 18.dp) else Modifier,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Canvas(modifier = Modifier.size(86.dp)) {
                val strokeWidth = 5.5.dp.toPx()
                val arcSize = size.minDimension - strokeWidth - 4.dp.toPx()
                val pad = (size.minDimension - arcSize) / 2f
                val topLeft = Offset(pad, pad)
                val startAngle = 135f
                val sweepTotal = 270f
                val clamped = value.coerceIn(0f, 1f)
                val cx = size.width / 2f
                val cy = size.height / 2f
                val outerR = arcSize / 2f

                // Recessed dial face with subtle rim
                val arcStroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                drawCircle(
                    color = AbletonColors.SurfaceRecessed,
                    radius = outerR - strokeWidth * 0.85f,
                    center = Offset(cx, cy),
                )
                drawCircle(
                    color = KnobRimColor,
                    radius = outerR - strokeWidth * 0.85f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.dp.toPx()),
                )

                // Outer ring track
                drawArc(
                    color = AbletonColors.SurfaceHeader,
                    startAngle = startAngle,
                    sweepAngle = sweepTotal,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(arcSize, arcSize),
                    style = arcStroke,
                )

                // Soft glow under active arc
                if (enabled && clamped > 0.005f) {
                    drawArc(
                        color = glowColor,
                        startAngle = startAngle,
                        sweepAngle = sweepTotal * clamped,
                        useCenter = false,
                        topLeft = topLeft,
                        size = Size(arcSize, arcSize),
                        style = Stroke(width = strokeWidth + 4.dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                // Active value arc (violet -> orchid-pink gradient)
                if (clamped > 0.001f) {
                    drawArc(
                        brush = arcBrush,
                        startAngle = startAngle,
                        sweepAngle = sweepTotal * clamped,
                        useCenter = false,
                        topLeft = topLeft,
                        size = Size(arcSize, arcSize),
                        style = arcStroke,
                    )
                }

                // Radial needle pointer
                val angleRad = Math.toRadians((startAngle + sweepTotal * clamped).toDouble())
                val innerX = cx + (outerR * 0.26f * cos(angleRad)).toFloat()
                val innerY = cy + (outerR * 0.26f * sin(angleRad)).toFloat()
                val tipX = cx + (outerR * 0.74f * cos(angleRad)).toFloat()
                val tipY = cy + (outerR * 0.74f * sin(angleRad)).toFloat()
                drawLine(
                    color = if (enabled) AbletonColors.TextPrimary else AbletonColors.TextMuted,
                    start = Offset(innerX, innerY),
                    end = Offset(tipX, tipY),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = displayValue,
                color = if (enabled) AbletonColors.AccentSoft else AbletonColors.TextMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (onToggleFavorite != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(KnobFavShape)
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleFavorite()
                    }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (isFavorite) "★" else "☆",
                    color = if (isFavorite) AbletonColors.AccentSoft else AbletonColors.TextMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
