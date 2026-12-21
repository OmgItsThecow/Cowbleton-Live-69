package com.omgits.abletonmacros

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
                        .width(132.dp)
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

                    // Volume
                    Text(
                        text = "VOL ${(track.volume * 100).toInt()}%",
                        color = AbletonColors.TextSecondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    Slider(
                        value = track.volume,
                        onValueChange = { onSetMixer(track.index, "volume", it, false) },
                        onValueChangeFinished = { onSetMixer(track.index, "volume", track.volume, true) },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = AbletonColors.AccentSoft,
                            activeTrackColor = AbletonColors.Amber,
                            inactiveTrackColor = AbletonColors.SurfaceHeader,
                        ),
                    )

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

                    Spacer(modifier = Modifier.height(4.dp))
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
