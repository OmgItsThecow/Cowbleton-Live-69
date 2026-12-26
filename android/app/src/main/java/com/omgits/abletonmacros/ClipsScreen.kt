package com.omgits.abletonmacros

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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

private val ClipCardShape = RoundedCornerShape(10.dp)
private val ClipEmptyBoxShape = RoundedCornerShape(14.dp)
private val ClipMiniToggleShape = RoundedCornerShape(6.dp)
private val SceneBorderColor = AbletonColors.Violet.copy(alpha = 0.45f)
private val StopAllBgColor = AbletonColors.Red.copy(alpha = 0.22f)
private val StopAllBorderColor = AbletonColors.Red.copy(alpha = 0.65f)

@Composable
fun ClipsScreen(
    tracksHolder: ImmutableListHolder<AbletonTrack>,
    scenesHolder: ImmutableListHolder<AbletonScene>,
    strings: AppStrings = SpanishStrings,
    onFireClip: (Int, Int) -> Unit,
    onStopTrack: (Int) -> Unit,
    onStopAllClips: () -> Unit = {},
    onFireScene: (Int) -> Unit,
    onToggleMute: (Int, Boolean) -> Unit = { _, _ -> },
    onToggleSolo: (Int, Boolean) -> Unit = { _, _ -> },
    onRefresh: () -> Unit = {},
) {
    val tracks = tracksHolder.items
    val scenes = scenesHolder.items
    val vScroll = rememberScrollState()
    val haptics = LocalHapticFeedback.current

    if (tracks.isEmpty() || scenes.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ClipEmptyBoxShape)
                .background(AbletonColors.Surface)
                .border(1.dp, AbletonColors.Border, ClipEmptyBoxShape)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = if (tracks.isEmpty()) strings.noTracksDetected else strings.noScenesInSession,
                    color = AbletonColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = strings.syncHint,
                    color = AbletonColors.TextSecondary,
                    fontSize = 12.sp,
                )
                OutlinedButton(onClick = onRefresh) {
                    Text(strings.syncNow, color = AbletonColors.AccentSoft, fontSize = 12.sp)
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
            // Horizontally lazy track columns (scales cleanly to large Live sets)
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(tracks, key = { it.index }) { track ->
                    ClipTrackColumn(
                        track = track,
                        scenesHolder = scenesHolder,
                        strings = strings,
                        onFireClip = onFireClip,
                        onStopTrack = onStopTrack,
                        onToggleMute = onToggleMute,
                        onToggleSolo = onToggleSolo,
                    )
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
                        .height(64.dp)
                        .clip(ClipCardShape)
                        .background(AbletonColors.Surface)
                        .border(1.dp, AbletonColors.Border, ClipCardShape)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        strings.scenesTitle,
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
                        shape = ClipCardShape,
                        colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.AccentDim),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .border(1.dp, SceneBorderColor, ClipCardShape),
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

                // Global Stop All Clips
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onStopAllClips()
                    },
                    shape = ClipCardShape,
                    colors = ButtonDefaults.buttonColors(containerColor = StopAllBgColor),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .border(1.dp, StopAllBorderColor, ClipCardShape),
                ) {
                    Text(
                        text = strings.stopAllClips,
                        color = AbletonColors.Red,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun ClipTrackColumn(
    track: AbletonTrack,
    scenesHolder: ImmutableListHolder<AbletonScene>,
    strings: AppStrings,
    onFireClip: (Int, Int) -> Unit,
    onStopTrack: (Int) -> Unit,
    onToggleMute: (Int, Boolean) -> Unit,
    onToggleSolo: (Int, Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val stripColor = remember(track.colorHex) {
        runCatching {
            Color(android.graphics.Color.parseColor(track.colorHex))
        }.getOrDefault(AbletonColors.Amber)
    }
    val clipsBySlot = remember(track.clips) {
        track.clips.associateBy { it.slot }
    }

    Column(
        modifier = Modifier.width(108.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Track header with top accent bar + quick M/S toggles
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(ClipCardShape)
                .background(AbletonColors.Surface)
                .border(1.dp, AbletonColors.Border, ClipCardShape),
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
                color = if (track.mute) AbletonColors.TextMuted else AbletonColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 5.dp, bottom = 4.dp, start = 6.dp, end = 6.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
                        .clip(ClipMiniToggleShape)
                        .background(if (track.mute) AbletonColors.Amber else AbletonColors.SurfaceHeader)
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleMute(track.index, !track.mute)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "M",
                        color = if (track.mute) Color.White else AbletonColors.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(22.dp)
                        .clip(ClipMiniToggleShape)
                        .background(if (track.solo) AbletonColors.Violet else AbletonColors.SurfaceHeader)
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleSolo(track.index, !track.solo)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "S",
                        color = if (track.solo) Color.White else AbletonColors.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // Clip slots aligned with scenes
        scenesHolder.items.forEach { scene ->
            val clip = clipsBySlot[scene.index]
            val state = clip?.state ?: "empty"
            val clipColorHex = clip?.colorHex.orEmpty()
            val clipAccent = remember(clipColorHex, stripColor) {
                if (clipColorHex.isNotBlank()) {
                    runCatching {
                        Color(android.graphics.Color.parseColor(clipColorHex))
                    }.getOrDefault(stripColor)
                } else {
                    stripColor
                }
            }
            val bg = when (state) {
                "playing" -> AbletonColors.Green
                "triggered" -> AbletonColors.Violet
                "stopped" -> clipAccent.copy(alpha = 0.22f)
                else -> AbletonColors.SurfaceRecessed
            }
            val borderColor = when (state) {
                "playing" -> clipAccent.copy(alpha = 0.9f)
                "triggered" -> AbletonColors.AccentSoft
                "stopped" -> clipAccent.copy(alpha = 0.72f)
                else -> AbletonColors.Border
            }
            val fg = when (state) {
                "playing" -> Color.Black
                "triggered" -> Color.White
                else -> AbletonColors.TextPrimary
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(ClipCardShape)
                    .background(bg)
                    .border(
                        width = if (state == "playing") 1.5.dp else 1.dp,
                        color = borderColor,
                        shape = ClipCardShape,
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
            shape = ClipCardShape,
            colors = ButtonDefaults.buttonColors(containerColor = AbletonColors.SurfaceHeader),
            contentPadding = PaddingValues(vertical = 4.dp),
            modifier = Modifier.fillMaxWidth().height(34.dp),
        ) {
            Text(strings.stopClip, color = AbletonColors.TextSecondary, fontSize = 11.sp)
        }
    }
}
