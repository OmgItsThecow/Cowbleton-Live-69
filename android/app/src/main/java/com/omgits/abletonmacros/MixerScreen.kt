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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun MixerScreen(
    tracks: List<AbletonTrack>,
    selectedTrackIndex: Int,
    onSelectTrack: (Int) -> Unit,
    onCreateTrack: (String) -> Unit,
    onSetMixer: (Int, String, Any) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Track creation bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { onCreateTrack("midi") },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E5FF)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text("+ Canal MIDI", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Button(
                onClick = { onCreateTrack("audio") },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00F5B8)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text("+ Canal Audio", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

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
                    }.getOrDefault(Color(0xFFFF2BD6))
                }

                Column(
                    modifier = Modifier
                        .width(126.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF171C24))
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) stripColor else Color(0xFF262C3D),
                            shape = RoundedCornerShape(12.dp),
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
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = track.name,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                    Text(
                        text = track.type.uppercase(),
                        color = Color(0xFF8E8E96),
                        fontSize = 10.sp,
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // M / S / R toggles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        MixerToggle("M", track.mute, Color(0xFFFF2BD6), Modifier.weight(1f)) {
                            onSetMixer(track.index, "mute", !track.mute)
                        }
                        MixerToggle("S", track.solo, Color(0xFF9B5CFF), Modifier.weight(1f)) {
                            onSetMixer(track.index, "solo", !track.solo)
                        }
                        MixerToggle("R", track.arm, Color(0xFFFF3D81), Modifier.weight(1f)) {
                            onSetMixer(track.index, "arm", !track.arm)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Volume
                    Text(
                        text = "VOL ${(track.volume * 100).toInt()}%",
                        color = Color(0xFFCCCCCC),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    Slider(
                        value = track.volume,
                        onValueChange = { onSetMixer(track.index, "volume", it) },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(thumbColor = stripColor, activeTrackColor = stripColor),
                    )

                    // Pan
                    val panLabel = when {
                        track.pan < -0.05f -> "L ${(-track.pan * 50).toInt()}"
                        track.pan > 0.05f -> "R ${(track.pan * 50).toInt()}"
                        else -> "C"
                    }
                    Text(
                        text = "PAN $panLabel",
                        color = Color(0xFF9E9EA6),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    Slider(
                        value = track.pan,
                        onValueChange = { onSetMixer(track.index, "pan", it) },
                        valueRange = -1f..1f,
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color(0xFF56607E)),
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = { onSelectTrack(track.index) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSelected) stripColor else Color(0xFF262C3D)
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (isSelected) "Activo" else "Macros",
                            color = if (isSelected) Color.Black else Color.White,
                            fontSize = 11.sp,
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
        colors = ButtonDefaults.buttonColors(
            containerColor = if (active) activeColor else Color(0xFF1F2433)
        ),
        contentPadding = PaddingValues(0.dp),
        modifier = modifier.height(30.dp),
    ) {
        Text(
            text = label,
            color = if (active) Color.Black else Color(0xFFCCCCCC),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
