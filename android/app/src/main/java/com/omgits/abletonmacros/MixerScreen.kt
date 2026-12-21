package com.omgits.abletonmacros

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun MixerScreen(
    tracks: List<AbletonTrack>,
    selectedTrackIndex: Int,
    strings: AppStrings = SpanishStrings,
    onSelectTrack: (Int) -> Unit,
    onCreateTrack: (String) -> Unit,
    onSetMixer: (Int, String, Any, Boolean) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Track creation bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { onCreateTrack("midi") },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.SurfaceHeader),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, AbletonColors.Cyan.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
            ) {
                Text(strings.addMidiTrack, color = AbletonColors.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Button(
                onClick = { onCreateTrack("audio") },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.SurfaceHeader),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .border(1.dp, AbletonColors.Green.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
            ) {
                Text(strings.addAudioTrack, color = AbletonColors.Green, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Scrollable horizontal + vertical channel strips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            tracks.forEach { track ->
                val isSelected = track.index == selectedTrackIndex
                val stripColor = remember(track.colorHex) {
                    runCatching {
                        Color(android.graphics.Color.parseColor(track.colorHex))
                    }.getOrDefault(AbletonColors.Amber)
                }

                Column(
                    modifier = Modifier
                        .width(126.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AbletonColors.Surface)
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) AbletonColors.Amber else AbletonColors.Border,
                            shape = RoundedCornerShape(14.dp),
                        )
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(stripColor)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = track.name,
                        color = AbletonColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = track.type.uppercase(),
                        color = AbletonColors.TextMuted,
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // M / S / R toggles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        MixerToggle("M", track.mute, AbletonColors.Amber, Modifier.weight(1f)) {
                            onSetMixer(track.index, "mute", !track.mute, true)
                        }
                        MixerToggle("S", track.solo, AbletonColors.Violet, Modifier.weight(1f)) {
                            onSetMixer(track.index, "solo", !track.solo, true)
                        }
                        MixerToggle("R", track.arm, AbletonColors.Red, Modifier.weight(1f)) {
                            onSetMixer(track.index, "arm", !track.arm, true)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Pan
                    val panLabel = when {
                        track.pan < -0.05f -> "L ${(-track.pan * 50).toInt()}"
                        track.pan > 0.05f -> "R ${(track.pan * 50).toInt()}"
                        else -> "C"
                    }
                    Text(
                        text = "PAN $panLabel",
                        color = AbletonColors.TextSecondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    Slider(
                        value = track.pan,
                        onValueChange = { onSetMixer(track.index, "pan", it, false) },
                        onValueChangeFinished = { onSetMixer(track.index, "pan", track.pan, true) },
                        valueRange = -1f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = AbletonColors.TextPrimary,
                            activeTrackColor = AbletonColors.Violet,
                            inactiveTrackColor = AbletonColors.SurfaceHeader,
                        ),
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    // Vertical Volume Fader
                    Text(
                        text = "VOL ${(track.volume * 100).toInt()}%",
                        color = AbletonColors.AccentSoft,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    VerticalFader(
                        value = track.volume,
                        accentColor = AbletonColors.Amber,
                        onValueChange = { onSetMixer(track.index, "volume", it, false) },
                        onValueChangeFinished = { onSetMixer(track.index, "volume", it, true) },
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { onSelectTrack(track.index) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSelected) AbletonColors.Amber else AbletonColors.SurfaceHeader
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.fillMaxWidth().height(34.dp),
                    ) {
                        Text(
                            text = if (isSelected) strings.trackActive else strings.trackMacros,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VerticalFader(
    value: Float,
    accentColor: Color,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val haptics = LocalHapticFeedback.current

    val fillBrush = remember(accentColor) {
        Brush.verticalGradient(colors = listOf(AbletonColors.AccentSoft, accentColor, AbletonColors.Violet))
    }

    Box(
        modifier = modifier
            .width(56.dp)
            .height(168.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(AbletonColors.SurfaceRecessed)
            .border(1.dp, AbletonColors.Border, RoundedCornerShape(10.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnChange(0.85f)
                        currentOnFinished(0.85f)
                    },
                    onTap = { offset ->
                        val frac = (1f - (offset.y / size.height.toFloat())).coerceIn(0f, 1f)
                        currentOnChange(frac)
                        currentOnFinished(frac)
                    },
                )
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { currentOnFinished(currentValue) },
                    onDragCancel = { currentOnFinished(currentValue) },
                ) { change, _ ->
                    change.consume()
                    val frac = (1f - (change.position.y / size.height.toFloat())).coerceIn(0f, 1f)
                    currentOnChange(frac)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .width(56.dp)
                .height(168.dp)
                .padding(vertical = 12.dp)
        ) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val clamped = value.coerceIn(0f, 1f)

            // Subtle scale ticks
            val tickColor = AbletonColors.BorderActive.copy(alpha = 0.45f)
            for (i in 0..4) {
                val ty = h * (i / 4f)
                drawLine(tickColor, Offset(cx - 16.dp.toPx(), ty), Offset(cx - 9.dp.toPx(), ty), strokeWidth = 1.dp.toPx())
                drawLine(tickColor, Offset(cx + 9.dp.toPx(), ty), Offset(cx + 16.dp.toPx(), ty), strokeWidth = 1.dp.toPx())
            }

            // Recessed track slot
            val trackW = 6.dp.toPx()
            drawRoundRect(
                color = AbletonColors.SurfaceHeader,
                topLeft = Offset(cx - trackW / 2f, 0f),
                size = Size(trackW, h),
                cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
            )

            // Active filled bar from bottom
            val thumbY = (1f - clamped) * h
            val fillH = (h - thumbY).coerceAtLeast(0f)
            if (fillH > 0f) {
                drawRoundRect(
                    brush = fillBrush,
                    topLeft = Offset(cx - trackW / 2f, thumbY),
                    size = Size(trackW, fillH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f),
                )
            }

            // Fader cap
            val capW = 30.dp.toPx()
            val capH = 14.dp.toPx()
            val capTop = (thumbY - capH / 2f).coerceIn(-capH / 4f, h - capH * 0.75f)
            drawRoundRect(
                color = AbletonColors.TextPrimary,
                topLeft = Offset(cx - capW / 2f, capTop),
                size = Size(capW, capH),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            )
            // Center groove on cap
            drawLine(
                color = AbletonColors.Amber,
                start = Offset(cx - capW * 0.34f, capTop + capH / 2f),
                end = Offset(cx + capW * 0.34f, capTop + capH / 2f),
                strokeWidth = 2.dp.toPx(),
            )
        }
    }
}

@Composable
private fun MixerToggle(
    label: String,
    active: Boolean,
    activeColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (active) activeColor else AbletonColors.SurfaceHeader
        ),
        contentPadding = PaddingValues(0.dp),
        modifier = modifier.height(30.dp),
    ) {
        Text(
            text = label,
            color = if (active) Color.White else AbletonColors.TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
