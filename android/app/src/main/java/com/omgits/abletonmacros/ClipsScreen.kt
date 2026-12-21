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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ClipsScreen(
    tracks: List<AbletonTrack>,
    scenes: List<AbletonScene>,
    onFireClip: (Int, Int) -> Unit,
    onStopTrack: (Int) -> Unit,
    onFireScene: (Int) -> Unit,
    onRefresh: () -> Unit = {},
) {
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()
    val haptics = LocalHapticFeedback.current

    if (tracks.isEmpty() || scenes.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(AbletonColors.Surface)
                .border(1.dp, AbletonColors.Border, RoundedCornerShape(14.dp))
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = if (tracks.isEmpty()) "Sin pistas detectadas" else "Sin escenas en la sesión",
                    color = AbletonColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Abre un proyecto en Ableton Live con AbletonOSC activo y presiona Sincronizar.",
                    color = AbletonColors.TextSecondary,
                    fontSize = 12.sp,
                )
                OutlinedButton(onClick = onRefresh) {
                    Text("Sincronizar ahora", color = AbletonColors.AccentSoft, fontSize = 12.sp)
                }
            }
        }
        return
    }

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
                tracks.forEach { track ->
                    val stripColor = remember(track.colorHex) {
                        runCatching {
                            Color(android.graphics.Color.parseColor(track.colorHex))
                        }.getOrDefault(AbletonColors.Amber)
                    }

                    Column(
                        modifier = Modifier.width(108.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Track header with top accent bar
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(AbletonColors.Surface)
                                .border(1.dp, AbletonColors.Border, RoundedCornerShape(10.dp)),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .background(stripColor)
                            )
                            Text(
                                text = track.name,
                                color = AbletonColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                            )
                        }

                        // Clip slots aligned with scenes
                        scenes.forEach { scene ->
                            val clip = track.clips.firstOrNull { it.slot == scene.index }
                            val state = clip?.state ?: "empty"
                            val bg = when (state) {
                                "playing" -> AbletonColors.Green
                                "triggered" -> AbletonColors.Yellow
                                "stopped" -> AbletonColors.SurfaceHeader
                                else -> AbletonColors.SurfaceRecessed
                            }
                            val fg = if (state == "playing" || state == "triggered") Color.Black else AbletonColors.TextPrimary

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bg)
                                    .border(
                                        width = 1.dp,
                                        color = if (state == "stopped") stripColor.copy(alpha = 0.55f) else AbletonColors.Border,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable(enabled = state != "empty") {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                } else {
                                    Text("·", color = AbletonColors.TextMuted, fontSize = 16.sp)
                                }
                            }
                        }

                        // Stop all clips on this track
                        Button(
                            onClick = { onStopTrack(track.index) },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.SurfaceHeader),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            modifier = Modifier.fillMaxWidth().height(34.dp),
                        ) {
                            Text("■ Stop", color = AbletonColors.TextSecondary, fontSize = 11.sp)
                        }
                    }
                }
            }

            // Scene launcher column (pinned right)
            Column(
                modifier = Modifier.width(96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AbletonColors.Surface)
                        .border(1.dp, AbletonColors.Border, RoundedCornerShape(10.dp))
                        .padding(vertical = 9.dp, horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Escenas",
                        color = AbletonColors.AccentSoft,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                scenes.forEach { scene ->
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onFireScene(scene.index)
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.AccentDim),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .border(1.dp, AbletonColors.Violet.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                    ) {
                        Text(
                            "▶ ${scene.name}",
                            color = AbletonColors.AccentSoft,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(34.dp))
            }
        }
    }
}
