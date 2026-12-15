package com.pocketdev.sonance2.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.player.PlayerState
import com.pocketdev.sonance2.player.RepeatMode
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    playerState: PlayerState,
    onPlayIndex: (Int) -> Unit,
    onRemoveIndex: (Int) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated.copy(alpha = 0.98f),
        contentColor = colors.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Up Next",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary
                    )
                    Text(
                        text = if (playerState.isRadioMode) {
                            val stationName = playerState.radioStationTitle ?: playerState.queueTitle ?: "Radio"
                            if (playerState.isReplenishingRadio) {
                                "$stationName • Endless Radio • Finding more tracks..."
                            } else {
                                "$stationName • Endless Radio • Auto-refilling"
                            }
                        } else {
                            playerState.queueTitle ?: "${playerState.queue.size} tracks in queue"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (playerState.isRadioMode) colors.accent else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        haptics.selection()
                        onToggleShuffle()
                    }) {
                        Icon(
                            Icons.Default.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (playerState.shuffleEnabled) colors.accent else colors.textTertiary
                        )
                    }
                    IconButton(onClick = {
                        haptics.selection()
                        onCycleRepeat()
                    }) {
                        Icon(
                            imageVector = if (playerState.repeatMode == RepeatMode.ONE) {
                                Icons.Default.RepeatOne
                            } else {
                                Icons.Default.Repeat
                            },
                            contentDescription = "Repeat",
                            tint = if (playerState.repeatMode != RepeatMode.OFF) colors.accent else colors.textTertiary
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (playerState.queue.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Queue is empty", color = colors.textTertiary)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(
                        items = playerState.queue,
                        key = { index, track -> "${track.videoId}_$index" }
                    ) { index, track ->
                        val isCurrent = index == playerState.currentIndex
                        val shape = RoundedCornerShape(14.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .frostedGlassSurface(
                                    shape = shape,
                                    tintColor = if (isCurrent) colors.accent else colors.accentSoft,
                                    tintStrength = if (isCurrent) 0.10f else 0.03f,
                                    selected = isCurrent,
                                    elevation = if (isCurrent) 5.dp else 2.dp
                                )
                                .clickable {
                                    haptics.light()
                                    onPlayIndex(index)
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackArtwork(
                                imageUrl = track.thumbnailUrl,
                                contentDescription = track.title,
                                fallbackIcon = if (track.isLocal) Icons.Default.PhoneAndroid else Icons.Default.MusicNote,
                                iconTint = colors.textTertiary,
                                iconSize = 18.dp,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surfaceMuted)
                            )

                            Spacer(Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    TrackSourceBadge(isLocal = track.isLocal)
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium
                                        ),
                                        color = if (isCurrent) colors.accent else colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                                Text(
                                    text = track.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (isCurrent) {
                                Icon(
                                    Icons.Default.GraphicEq,
                                    contentDescription = "Playing",
                                    tint = colors.accent,
                                    modifier = Modifier
                                        .padding(horizontal = 8.dp)
                                        .size(20.dp)
                                )
                            } else {
                                IconButton(
                                    onClick = {
                                        haptics.light()
                                        onRemoveIndex(index)
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Remove from queue",
                                        tint = colors.textTertiary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
