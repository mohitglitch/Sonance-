package com.pocketdev.sonance2.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotInterested
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics

/**
 * Visually distinct, consistent source badge (`[LOCAL]` vs `[YOUTUBE]`) displayed across
 * Search results, Track rows, Queue entries, Now Playing, and Offline Library.
 */
@Composable
fun TrackSourceBadge(
    isLocal: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = SonanceTheme.colors
    val fg = if (isLocal) colors.success else colors.accent
    val bg = if (isLocal) colors.success.copy(alpha = 0.14f) else colors.accent.copy(alpha = 0.14f)
    Text(
        text = if (isLocal) "[LOCAL]" else "[YOUTUBE]",
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp
        ),
        color = fg,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 5.dp, vertical = 2.dp)
    )
}

@Composable
fun TrackRow(
    track: MusicTrack,
    isPlayingCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    onOpenRingtoneEditor: (() -> Unit)? = null,
    onOneTapDownload: (() -> Unit)? = null,
    onNotInterested: (() -> Unit)? = null,
    showSourceBadge: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    var menuExpanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .frostedGlassSurface(
                shape = shape,
                tintColor = if (isPlayingCurrent) colors.accent else colors.accentSoft,
                tintStrength = if (isPlayingCurrent) 0.10f else 0.03f,
                selected = isPlayingCurrent,
                elevation = if (isPlayingCurrent) 5.dp else 2.dp
            )
            .clickable {
                haptics.light()
                onClick()
            }
            .padding(start = 10.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceMuted),
            contentAlignment = Alignment.Center
        ) {
            TrackArtwork(
                imageUrl = track.thumbnailUrl,
                contentDescription = track.title,
                fallbackIcon = if (track.isLocal) Icons.Default.PhoneAndroid else Icons.Default.MusicNote,
                iconSize = 22.dp,
                modifier = Modifier.fillMaxSize()
            )

            if (isPlayingCurrent) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.backgroundTop.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.GraphicEq,
                        contentDescription = "Now playing",
                        tint = colors.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (showSourceBadge) {
                    TrackSourceBadge(isLocal = track.isLocal)
                }
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (isPlayingCurrent) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (isPlayingCurrent) colors.accent else colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.duration.isNotBlank()) {
                    Text(
                        text = " • ${track.duration}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textTertiary,
                        maxLines = 1
                    )
                }
            }
        }

        if (onToggleFavorite != null) {
            IconButton(
                onClick = {
                    haptics.selection()
                    onToggleFavorite()
                },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = if (isFavorite) "Unlike" else "Like",
                    tint = if (isFavorite) colors.danger else colors.textTertiary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        val hasMenu = onAddToPlaylist != null || onPlayNext != null ||
            onAddToQueue != null || onRemoveFromPlaylist != null ||
            onOneTapDownload != null || onNotInterested != null ||
            (onOpenRingtoneEditor != null && track.isLocal && !track.isVideoFile)
        if (hasMenu) {
            Box {
                IconButton(
                    onClick = {
                        haptics.light()
                        menuExpanded = true
                    },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "Track options",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(colors.surfaceElevated)
                ) {
                    if (onPlayNext != null) {
                        DropdownMenuItem(
                            text = { Text("Play next", color = colors.textPrimary) },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null, tint = colors.accent)
                            },
                            onClick = {
                                haptics.light()
                                menuExpanded = false
                                onPlayNext()
                            }
                        )
                    }
                    if (onAddToQueue != null) {
                        DropdownMenuItem(
                            text = { Text("Add to queue", color = colors.textPrimary) },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = colors.accentSoft)
                            },
                            onClick = {
                                haptics.light()
                                menuExpanded = false
                                onAddToQueue()
                            }
                        )
                    }
                    if (onAddToPlaylist != null) {
                        DropdownMenuItem(
                            text = { Text("Add to playlist", color = colors.textPrimary) },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null, tint = colors.accent)
                            },
                            onClick = {
                                haptics.light()
                                menuExpanded = false
                                onAddToPlaylist()
                            }
                        )
                    }
                    if (onOneTapDownload != null && !track.isLocal) {
                        DropdownMenuItem(
                            text = { Text("Download offline", color = colors.textPrimary) },
                            leadingIcon = {
                                Icon(Icons.Default.Download, null, tint = colors.accent)
                            },
                            onClick = {
                                haptics.medium()
                                menuExpanded = false
                                onOneTapDownload()
                            }
                        )
                    }
                    if (onOpenRingtoneEditor != null && track.isLocal && !track.isVideoFile) {
                        DropdownMenuItem(
                            text = { Text("Open Ringtone Editor", color = colors.textPrimary) },
                            leadingIcon = {
                                Icon(Icons.Default.ContentCut, null, tint = colors.accent)
                            },
                            onClick = {
                                haptics.light()
                                menuExpanded = false
                                onOpenRingtoneEditor()
                            }
                        )
                    }
                    if (onNotInterested != null && !track.isLocal) {
                        DropdownMenuItem(
                            text = { Text("Not interested", color = colors.textSecondary) },
                            leadingIcon = {
                                Icon(Icons.Default.NotInterested, null, tint = colors.textSecondary)
                            },
                            onClick = {
                                haptics.light()
                                menuExpanded = false
                                onNotInterested()
                            }
                        )
                    }
                    if (onRemoveFromPlaylist != null) {
                        DropdownMenuItem(
                            text = { Text("Remove from playlist", color = colors.danger) },
                            leadingIcon = {
                                Icon(Icons.Default.RemoveCircleOutline, null, tint = colors.danger)
                            },
                            onClick = {
                                haptics.medium()
                                menuExpanded = false
                                onRemoveFromPlaylist()
                            }
                        )
                    }
                }
            }
        }
    }
}
