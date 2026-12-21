package com.omgits.abletonmacros

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ClipsScreen(
    tracks: List<AbletonTrack>,
    scenes: List<AbletonScene>,
    onFireClip: (Int, Int) -> Unit,
    onStopTrack: (Int) -> Unit,
    onFireScene: (Int) -> Unit,
) {
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(vScroll)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Horizontally scrollable track columns
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(hScroll),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Track headers + clip columns
                tracks.forEach { track ->
                    val stripColor = remember(track.colorHex) {
                        runCatching {
                            Color(android.graphics.Color.parseColor(track.colorHex))
                        }.getOrDefault(Color(0xFFFF2BD6))
                    }

                Column(
                    modifier = Modifier.width(108.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Header
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF171C24))
                            .border(1.dp, stripColor, RoundedCornerShape(8.dp))
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = track.name,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }

                    // Clip slots aligned with scenes
                    scenes.forEach { scene ->
                        val clip = track.clips.firstOrNull { it.slot == scene.index }
                        val state = clip?.state ?: "empty"
                        val bg = when (state) {
                            "playing" -> Color(0xFF00F5B8)
                            "triggered" -> Color(0xFFFFC107)
                            "stopped" -> Color(0xFF28282E)
                            else -> Color(0xFF17171A)
                        }
                        val fg = if (state == "playing" || state == "triggered") Color.Black else Color.White

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(bg)
                                .border(
                                    width = 1.dp,
                                    color = if (state == "stopped") stripColor.copy(alpha = 0.55f) else Color(0xFF202536),
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .clickable(enabled = state != "empty") {
                                    onFireClip(track.index, scene.index)
                                }
                                .padding(6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (state != "empty" && clip != null) {
                                Text(
                                    text = if (state == "playing") "▶ ${clip.name}" else clip.name,
                                    color = fg,
                                    fontSize = 11.sp,
                                    fontWeight = if (state == "playing") FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 2,
                                )
                            } else {
                                Text("·", color = Color(0xFF44444C), fontSize = 16.sp)
                            }
                        }
                    }

                    // Stop all clips on this track
                    Button(
                        onClick = { onStopTrack(track.index) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262C3D)),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        modifier = Modifier.fillMaxWidth().height(34.dp),
                    ) {
                        Text("■ Stop", color = Color(0xFFCCCCCC), fontSize = 11.sp)
                    }
                }
            }
            } // end scrollable track columns

            // Scene launcher column (pinned right)
            Column(
                modifier = Modifier.width(98.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF171C24))
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Escenas", color = Color(0xFFFF2BD6), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                scenes.forEach { scene ->
                    Button(
                        onClick = { onFireScene(scene.index) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF281736)),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                    ) {
                        Text("▶ ${scene.name}", color = Color(0xFFE580FF), fontSize = 11.sp, maxLines = 1)
                    }
                }

                Spacer(modifier = Modifier.height(34.dp))
            }
        }
    }
}
