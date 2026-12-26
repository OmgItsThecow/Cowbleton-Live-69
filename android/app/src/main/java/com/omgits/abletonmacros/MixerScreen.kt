package com.omgits.abletonmacros

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

private val MixerButtonShape = RoundedCornerShape(10.dp)
private val MixerStripShape = RoundedCornerShape(14.dp)
private val MixerAccentBarShape = RoundedCornerShape(2.dp)
private val MixerToggleShape = RoundedCornerShape(8.dp)
private val MidiBorderColor = AbletonColors.Cyan.copy(alpha = 0.45f)
private val AudioBorderColor = AbletonColors.Green.copy(alpha = 0.45f)
private val ReturnDividerColor = AbletonColors.BorderActive.copy(alpha = 0.55f)
private val MasterBorderColor = AbletonColors.AccentSoft.copy(alpha = 0.65f)
private val FaderTickColor = AbletonColors.BorderActive.copy(alpha = 0.45f)
private val UnityTickColor = AbletonColors.AccentSoft.copy(alpha = 0.85f)
private val FineChipBgActive = AbletonColors.Cyan.copy(alpha = 0.22f)
private val MasterHeaderBrush = Brush.horizontalGradient(
    colors = listOf(AbletonColors.Violet, AbletonColors.Amber, AbletonColors.AccentSoft)
)

fun volumeToDbLabel(vol: Float): String {
    val v = vol.coerceIn(0f, 1f)
    if (v <= 0.002f) return "-∞ dB"
    return if (v >= 0.85f) {
        val db = ((v - 0.85f) / 0.15f) * 6.0f
        String.format(Locale.US, "+%.1f dB", db)
    } else {
        val norm = (v / 0.85f).toDouble()
        val db = (20.0 * log10(norm * norm)).coerceAtLeast(-60.0)
        if (db > -0.05) "0.0 dB" else String.format(Locale.US, "%.1f dB", db)
    }
}

@Composable
fun MixerScreen(
    tracksHolder: ImmutableListHolder<AbletonTrack>,
    returnTracksHolder: ImmutableListHolder<ReturnTrack> = ImmutableListHolder(),
    selectedTrackIndex: Int,
    masterVolume: Float = 0.85f,
    cueVolume: Float = 0.85f,
    strings: AppStrings = SpanishStrings,
    onSelectTrack: (Int) -> Unit,
    onCreateTrack: (String) -> Unit,
    onSetMixer: (Int, String, Any, Boolean) -> Unit,
    onSetReturn: (Int, String, Any, Boolean) -> Unit = { _, _, _, _ -> },
    onSetMaster: (String, Float, Boolean) -> Unit = { _, _, _ -> },
) {
    val tracks = tracksHolder.items
    val returnTracks = returnTracksHolder.items
    val vScroll = rememberScrollState()
    var fineMode by remember { mutableStateOf(false) }

    // Scrollable channel strips (lazy) + Add Track card + pinned Master strip on the right
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(vScroll),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(tracks, key = { "track:${it.index}" }) { track ->
                MixerTrackStrip(
                    track = track,
                    isSelected = track.index == selectedTrackIndex,
                    fineMode = fineMode,
                    strings = strings,
                    onSelectTrack = onSelectTrack,
                    onSetMixer = onSetMixer,
                )
            }

            if (returnTracks.isNotEmpty()) {
                item(key = "return_divider") {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(370.dp)
                            .background(ReturnDividerColor)
                    )
                }
                items(returnTracks, key = { "return:${it.index}" }) { ret ->
                    ReturnTrackStrip(
                        ret = ret,
                        fineMode = fineMode,
                        strings = strings,
                        onSetReturn = onSetReturn,
                    )
                }
            }

            item(key = "add_track_card") {
                AddTrackStrip(
                    strings = strings,
                    onCreateTrack = onCreateTrack,
                )
            }
        }

        MasterStrip(
            masterVolume = masterVolume,
            cueVolume = cueVolume,
            fineMode = fineMode,
            onToggleFineMode = { fineMode = !fineMode },
            strings = strings,
            onSetMaster = onSetMaster,
        )
    }
}

@Composable
private fun AddTrackStrip(
    strings: AppStrings,
    onCreateTrack: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .width(100.dp)
            .clip(MixerStripShape)
            .background(AbletonColors.SurfaceRecessed)
            .border(1.dp, AbletonColors.Border, MixerStripShape)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = strings.addTrackTitle,
            color = AbletonColors.TextMuted,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
            maxLines = 1,
        )
        Button(
            onClick = { onCreateTrack("midi") },
            shape = MixerButtonShape,
            colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.SurfaceHeader),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MidiBorderColor, MixerButtonShape),
        ) {
            Text(strings.midiShort, color = AbletonColors.Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Button(
            onClick = { onCreateTrack("audio") },
            shape = MixerButtonShape,
            colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.SurfaceHeader),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, AudioBorderColor, MixerButtonShape),
        ) {
            Text(strings.audioShort, color = AbletonColors.Green, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun MixerTrackStrip(
    track: AbletonTrack,
    isSelected: Boolean,
    fineMode: Boolean,
    strings: AppStrings,
    onSelectTrack: (Int) -> Unit,
    onSetMixer: (Int, String, Any, Boolean) -> Unit,
) {
    val stripColor = remember(track.colorHex) {
        runCatching {
            Color(android.graphics.Color.parseColor(track.colorHex))
        }.getOrDefault(AbletonColors.Amber)
    }

    Column(
        modifier = Modifier
            .width(126.dp)
            .clip(MixerStripShape)
            .background(AbletonColors.Surface)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) AbletonColors.Amber else AbletonColors.Border,
                shape = MixerStripShape,
            )
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(MixerAccentBarShape)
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

        Spacer(modifier = Modifier.height(8.dp))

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

        Spacer(modifier = Modifier.height(8.dp))

        // Sends A / B mini knobs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            MiniKnob(
                label = strings.sendALabel,
                value = track.sendA,
                accentColor = AbletonColors.Cyan,
                fineMode = fineMode,
                onValueChange = { onSetMixer(track.index, "send_a", it, false) },
                onValueChangeFinished = { onSetMixer(track.index, "send_a", it, true) },
            )
            MiniKnob(
                label = strings.sendBLabel,
                value = track.sendB,
                accentColor = AbletonColors.Violet,
                fineMode = fineMode,
                onValueChange = { onSetMixer(track.index, "send_b", it, false) },
                onValueChangeFinished = { onSetMixer(track.index, "send_b", it, true) },
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Pan mini knob (vertical drag avoids horizontal scroll conflict, haptic detent at center)
        val panLabel = when {
            track.pan < -0.05f -> "L ${(-track.pan * 50).toInt()}"
            track.pan > 0.05f -> "R ${(track.pan * 50).toInt()}"
            else -> "C"
        }
        MiniKnob(
            label = "PAN $panLabel",
            value = ((track.pan + 1f) / 2f).coerceIn(0f, 1f),
            accentColor = AbletonColors.AccentSoft,
            defaultReset = 0.5f,
            detentValue = 0.5f,
            fineMode = fineMode,
            onValueChange = { onSetMixer(track.index, "pan", it * 2f - 1f, false) },
            onValueChangeFinished = { onSetMixer(track.index, "pan", it * 2f - 1f, true) },
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Vertical Volume Fader (extra travel + 0 dB haptic detent)
        Text(
            text = volumeToDbLabel(track.volume),
            color = AbletonColors.AccentSoft,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
        )
        Spacer(modifier = Modifier.height(6.dp))
        VerticalFader(
            value = track.volume,
            accentColor = AbletonColors.Amber,
            heightDp = 196,
            fineMode = fineMode,
            onValueChange = { onSetMixer(track.index, "volume", it, false) },
            onValueChangeFinished = { onSetMixer(track.index, "volume", it, true) },
        )

        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = { onSelectTrack(track.index) },
            shape = MixerButtonShape,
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

@Composable
private fun ReturnTrackStrip(
    ret: ReturnTrack,
    fineMode: Boolean,
    strings: AppStrings,
    onSetReturn: (Int, String, Any, Boolean) -> Unit,
) {
    val retColor = remember(ret.colorHex) {
        runCatching {
            Color(android.graphics.Color.parseColor(ret.colorHex))
        }.getOrDefault(AbletonColors.Violet)
    }
    val retBorderColor = remember(retColor) { retColor.copy(alpha = 0.5f) }

    Column(
        modifier = Modifier
            .width(104.dp)
            .clip(MixerStripShape)
            .background(AbletonColors.Surface)
            .border(1.dp, retBorderColor, MixerStripShape)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(MixerAccentBarShape)
                .background(retColor)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = ret.name,
            color = AbletonColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = strings.returnLabel,
            color = retColor,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            MixerToggle("M", ret.mute, AbletonColors.Amber, Modifier.weight(1f)) {
                onSetReturn(ret.index, "mute", !ret.mute, true)
            }
            MixerToggle("S", ret.solo, AbletonColors.Violet, Modifier.weight(1f)) {
                onSetReturn(ret.index, "solo", !ret.solo, true)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val panLabel = when {
            ret.pan < -0.05f -> "L ${(-ret.pan * 50).toInt()}"
            ret.pan > 0.05f -> "R ${(ret.pan * 50).toInt()}"
            else -> "C"
        }
        MiniKnob(
            label = "PAN $panLabel",
            value = ((ret.pan + 1f) / 2f).coerceIn(0f, 1f),
            accentColor = retColor,
            defaultReset = 0.5f,
            detentValue = 0.5f,
            fineMode = fineMode,
            onValueChange = { onSetReturn(ret.index, "pan", it * 2f - 1f, false) },
            onValueChangeFinished = { onSetReturn(ret.index, "pan", it * 2f - 1f, true) },
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = volumeToDbLabel(ret.volume),
            color = retColor,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
        )
        Spacer(modifier = Modifier.height(6.dp))
        VerticalFader(
            value = ret.volume,
            accentColor = retColor,
            heightDp = 196,
            fineMode = fineMode,
            onValueChange = { onSetReturn(ret.index, "volume", it, false) },
            onValueChangeFinished = { onSetReturn(ret.index, "volume", it, true) },
        )
    }
}

@Composable
private fun MasterStrip(
    masterVolume: Float,
    cueVolume: Float,
    fineMode: Boolean,
    onToggleFineMode: () -> Unit,
    strings: AppStrings,
    onSetMaster: (String, Float, Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .width(92.dp)
            .clip(MixerStripShape)
            .background(AbletonColors.Surface)
            .border(1.5.dp, MasterBorderColor, MixerStripShape)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(MixerAccentBarShape)
                .background(MasterHeaderBrush)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = strings.masterTitle,
            color = AbletonColors.AccentSoft,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
        )
        Text(
            text = "MAIN",
            color = AbletonColors.TextMuted,
            fontSize = 9.sp,
            letterSpacing = 0.8.sp,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MixerToggleShape)
                .background(if (fineMode) FineChipBgActive else AbletonColors.SurfaceHeader)
                .border(
                    width = 1.dp,
                    color = if (fineMode) AbletonColors.Cyan else AbletonColors.Border,
                    shape = MixerToggleShape,
                )
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleFineMode()
                }
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = strings.fineMode,
                color = if (fineMode) AbletonColors.Cyan else AbletonColors.TextSecondary,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        MiniKnob(
            label = strings.cueLabel,
            value = cueVolume,
            accentColor = AbletonColors.Cyan,
            fineMode = fineMode,
            onValueChange = { onSetMaster("cue", it, false) },
            onValueChangeFinished = { onSetMaster("cue", it, true) },
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = volumeToDbLabel(masterVolume),
            color = AbletonColors.AccentSoft,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        VerticalFader(
            value = masterVolume,
            accentColor = AbletonColors.AccentSoft,
            heightDp = 228,
            fineMode = fineMode,
            onValueChange = { onSetMaster("volume", it, false) },
            onValueChangeFinished = { onSetMaster("volume", it, true) },
        )
    }
}

@Composable
private fun MiniKnob(
    label: String,
    value: Float,
    accentColor: Color,
    defaultReset: Float = 0f,
    detentValue: Float? = null,
    fineMode: Boolean = false,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
) {
    val currentValue by rememberUpdatedState(value)
    val currentFine by rememberUpdatedState(fineMode)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val haptics = LocalHapticFeedback.current

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnChange(defaultReset)
                        currentOnFinished(defaultReset)
                    },
                )
            }
            .pointerInput(detentValue) {
                detectVerticalDragGestures(
                    onDragEnd = { currentOnFinished(currentValue) },
                    onDragCancel = { currentOnFinished(currentValue) },
                ) { _, dragAmount ->
                    val prev = currentValue
                    val divisor = if (currentFine) 800f else 200f
                    val next = (prev - dragAmount / divisor).coerceIn(0f, 1f)
                    if (detentValue != null && ((prev < detentValue && next >= detentValue) || (prev > detentValue && next <= detentValue))) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    currentOnChange(next)
                }
            }
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Canvas(modifier = Modifier.size(34.dp)) {
            val strokeW = 3.2.dp.toPx()
            val stroke = Stroke(width = strokeW, cap = StrokeCap.Round)
            val arcSize = size.minDimension - strokeW
            val topLeft = Offset(strokeW / 2f, strokeW / 2f)
            val clamped = value.coerceIn(0f, 1f)
            val startAngle = 135f
            val sweepTotal = 270f
            val cx = size.width / 2f
            val cy = size.height / 2f
            val r = arcSize / 2f

            drawCircle(AbletonColors.SurfaceRecessed, radius = r - strokeW * 0.7f, center = Offset(cx, cy))
            drawArc(
                color = AbletonColors.SurfaceHeader,
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = topLeft,
                size = Size(arcSize, arcSize),
                style = stroke,
            )
            if (clamped > 0.005f) {
                drawArc(
                    color = accentColor,
                    startAngle = startAngle,
                    sweepAngle = sweepTotal * clamped,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(arcSize, arcSize),
                    style = stroke,
                )
            }
            val angleRad = Math.toRadians((startAngle + sweepTotal * clamped).toDouble())
            drawLine(
                color = AbletonColors.TextPrimary,
                start = Offset(cx, cy),
                end = Offset(
                    cx + (r * 0.72f * cos(angleRad)).toFloat(),
                    cy + (r * 0.72f * sin(angleRad)).toFloat(),
                ),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        Text(
            text = label,
            color = AbletonColors.TextMuted,
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp,
        )
    }
}

@Composable
private fun VerticalFader(
    value: Float,
    accentColor: Color,
    heightDp: Int = 196,
    fineMode: Boolean = false,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentValue by rememberUpdatedState(value)
    val currentFine by rememberUpdatedState(fineMode)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val haptics = LocalHapticFeedback.current

    val fillBrush = remember(accentColor) {
        Brush.verticalGradient(colors = listOf(AbletonColors.AccentSoft, accentColor, AbletonColors.Violet))
    }

    Box(
        modifier = modifier
            .width(56.dp)
            .height(heightDp.dp)
            .clip(MixerButtonShape)
            .background(AbletonColors.SurfaceRecessed)
            .border(1.dp, AbletonColors.Border, MixerButtonShape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnChange(0.85f)
                        currentOnFinished(0.85f)
                    },
                    onTap = { offset ->
                        if (!currentFine) {
                            val frac = (1f - (offset.y / size.height.toFloat())).coerceIn(0f, 1f)
                            currentOnChange(frac)
                            currentOnFinished(frac)
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { currentOnFinished(currentValue) },
                    onDragCancel = { currentOnFinished(currentValue) },
                ) { change, dragAmount ->
                    change.consume()
                    val prev = currentValue
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val next = if (currentFine) {
                        (prev - dragAmount / (h * 4f)).coerceIn(0f, 1f)
                    } else {
                        (1f - (change.position.y / h)).coerceIn(0f, 1f)
                    }
                    // Haptic detent when crossing 0.0 dB (unity gain = 0.85f)
                    if ((prev < 0.85f && next >= 0.85f) || (prev > 0.85f && next <= 0.85f)) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    currentOnChange(next)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .width(56.dp)
                .height(heightDp.dp)
                .padding(vertical = 12.dp)
        ) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val clamped = value.coerceIn(0f, 1f)
            val tickStroke = 1.dp.toPx()
            val tickOuter = 16.dp.toPx()
            val tickInner = 9.dp.toPx()

            // Subtle scale ticks + highlighted 0 dB unity mark (0.85f)
            for (i in 0..4) {
                val ty = h * (i / 4f)
                drawLine(FaderTickColor, Offset(cx - tickOuter, ty), Offset(cx - tickInner, ty), strokeWidth = tickStroke)
                drawLine(FaderTickColor, Offset(cx + tickInner, ty), Offset(cx + tickOuter, ty), strokeWidth = tickStroke)
            }
            val unityY = (1f - 0.85f) * h
            drawLine(UnityTickColor, Offset(cx - tickOuter - 2.dp.toPx(), unityY), Offset(cx - tickInner, unityY), strokeWidth = 1.5.dp.toPx())
            drawLine(UnityTickColor, Offset(cx + tickInner, unityY), Offset(cx + tickOuter + 2.dp.toPx(), unityY), strokeWidth = 1.5.dp.toPx())

            // Recessed track slot
            val trackW = 6.dp.toPx()
            val trackCorner = CornerRadius(trackW / 2f, trackW / 2f)
            drawRoundRect(
                color = AbletonColors.SurfaceHeader,
                topLeft = Offset(cx - trackW / 2f, 0f),
                size = Size(trackW, h),
                cornerRadius = trackCorner,
            )

            // Active filled bar from bottom
            val thumbY = (1f - clamped) * h
            val fillH = (h - thumbY).coerceAtLeast(0f)
            if (fillH > 0f) {
                drawRoundRect(
                    brush = fillBrush,
                    topLeft = Offset(cx - trackW / 2f, thumbY),
                    size = Size(trackW, fillH),
                    cornerRadius = trackCorner,
                )
            }

            // Fader cap
            val capW = 30.dp.toPx()
            val capH = 14.dp.toPx()
            val capTop = (thumbY - capH / 2f).coerceIn(-capH / 4f, h - capH * 0.75f)
            val capCorner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            drawRoundRect(
                color = AbletonColors.TextPrimary,
                topLeft = Offset(cx - capW / 2f, capTop),
                size = Size(capW, capH),
                cornerRadius = capCorner,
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
        shape = MixerToggleShape,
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
