package com.pocketdev.sonance2.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.R
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.Playlist
import com.pocketdev.sonance2.ui.components.FrostedButton
import com.pocketdev.sonance2.ui.components.FrostedCard
import com.pocketdev.sonance2.ui.components.TrackArtwork
import com.pocketdev.sonance2.ui.components.TrackRow
import com.pocketdev.sonance2.ui.components.frostedGlassSurface
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics

@Composable
fun HomeScreen(
    playlists: List<Playlist>,
    recentlyPlayed: List<MusicTrack>,
    deviceTracks: List<MusicTrack>,
    hasStoragePermission: Boolean,
    currentTrackId: String?,
    favoriteIds: Set<String>,
    onNavigateToSearch: () -> Unit,
    onNavigateToAiMix: () -> Unit,
    onOpenSoundCapsule: () -> Unit,
    onOpenImportPlaylist: () -> Unit,
    onOpenOfflineLibrary: () -> Unit,
    onOpenRingtoneEditor: () -> Unit,
    onOpenLocalVideoPicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onGenreClick: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenDeviceLibrary: () -> Unit,
    onRequestStoragePermission: () -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onPlayTrackQueue: (List<MusicTrack>, Int, String, Boolean) -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onPlayNext: (MusicTrack) -> Unit,
    onAddToQueue: (MusicTrack) -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current

    val quickTopics = remember {
        listOf("Lo-Fi", "Ambient", "Jazz", "Acoustic", "Electronic", "Classical")
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 48.dp,
            bottom = 180.dp
        ),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // Header + Settings button + Frosted search bar
        item {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .frostedGlassSurface(
                                    shape = RoundedCornerShape(12.dp),
                                    elevation = 3.dp
                                )
                                .padding(3.dp)
                                .clip(RoundedCornerShape(9.dp))
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.logo),
                                contentDescription = "Sonance",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }

                        Text(
                            text = "Sonance",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary
                        )
                    }

                    IconButton(
                        onClick = {
                            haptics.light()
                            onOpenSettings()
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .frostedGlassSurface(
                                shape = RoundedCornerShape(12.dp),
                                elevation = 2.dp
                            )
                    ) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Frosted search trigger
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .frostedGlassSurface(
                            shape = RoundedCornerShape(16.dp),
                            elevation = 3.dp
                        )
                        .clickable {
                            haptics.light()
                            onNavigateToSearch()
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = "Search",
                        tint = colors.accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Search local music & YouTube",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(items = quickTopics, key = { it }) { topic ->
                        Box(
                            modifier = Modifier
                                .frostedGlassSurface(
                                    shape = RoundedCornerShape(14.dp),
                                    tintColor = colors.accentSoft,
                                    tintStrength = 0.03f,
                                    elevation = 2.dp
                                )
                                .clickable {
                                    haptics.light()
                                    onGenreClick(topic)
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = topic,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            }
        }

        // AI Playlist Maker Feature Card
        item {
            FrostedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptics.light()
                        onNavigateToAiMix()
                    },
                cornerRadius = 18.dp,
                tintColor = colors.accent,
                tintStrength = 0.08f,
                elevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.accent.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI Mix Studio",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Generate mood & activity playlists from verified catalogs",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    FrostedButton(
                        onClick = onNavigateToAiMix,
                        primary = true,
                        cornerRadius = 12.dp
                    ) {
                        Text("Create", style = MaterialTheme.typography.labelLarge, color = colors.onAccent)
                    }
                }
            }
        }

        // Quick Tools: Sound Capsule, Import Playlist, Offline Music, Ringtone & Local Video
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HomeQuickTile(
                        title = "Sound Capsule",
                        subtitle = "Stats & trends",
                        icon = Icons.Default.GraphicEq,
                        onClick = {
                            haptics.light()
                            onOpenSoundCapsule()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    HomeQuickTile(
                        title = "Import",
                        subtitle = "Spotify / YT",
                        icon = Icons.Default.Link,
                        onClick = {
                            haptics.light()
                            onOpenImportPlaylist()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    HomeQuickTile(
                        title = "Offline",
                        subtitle = "Saved audio",
                        icon = Icons.Default.Download,
                        onClick = {
                            haptics.light()
                            onOpenOfflineLibrary()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HomeQuickTile(
                        title = "Ringtone Editor",
                        subtitle = "Trim local audio",
                        icon = Icons.Default.ContentCut,
                        onClick = {
                            haptics.light()
                            onOpenRingtoneEditor()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    HomeQuickTile(
                        title = "Play Local Video",
                        subtitle = "Video mode",
                        icon = Icons.Default.Videocam,
                        onClick = {
                            haptics.light()
                            onOpenLocalVideoPicker()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // From Your Library (Local Device Audio)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "From Your Library",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                    if (hasStoragePermission && deviceTracks.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                haptics.light()
                                onOpenDeviceLibrary()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text("See all (${deviceTracks.size})", color = colors.accent)
                        }
                    }
                }

                if (!hasStoragePermission) {
                    FrostedCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp,
                        tintColor = colors.accent
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.PhoneAndroid,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Local device songs",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "Grant audio access to browse songs on this device",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            FrostedButton(
                                onClick = onRequestStoragePermission,
                                primary = true,
                                cornerRadius = 12.dp
                            ) {
                                Text(
                                    text = "Allow",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.onAccent
                                )
                            }
                        }
                    }
                } else if (deviceTracks.isEmpty()) {
                    FrostedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptics.light()
                                onOpenDeviceLibrary()
                            },
                        cornerRadius = 16.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.FolderOpen, null, tint = colors.accent)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "No audio files found on device • Tap to rescan",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(
                            items = deviceTracks.take(10),
                            key = { _, track -> track.videoId }
                        ) { index, track ->
                            DeviceTrackChip(
                                track = track,
                                isPlaying = track.videoId == currentTrackId,
                                onClick = {
                                    haptics.light()
                                    onPlayTrackQueue(deviceTracks, index, "Device Library", false)
                                }
                            )
                        }
                    }
                }
            }
        }

        // Playlists
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Playlists",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                    TextButton(
                        onClick = {
                            haptics.light()
                            onCreatePlaylistClick()
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("New", color = colors.accent, style = MaterialTheme.typography.labelLarge)
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(items = playlists, key = { it.id }) { playlist ->
                        HomePlaylistCard(
                            playlist = playlist,
                            onClick = {
                                haptics.light()
                                onOpenPlaylist(playlist.id)
                            }
                        )
                    }
                }
            }
        }

        // Recently Played
        if (recentlyPlayed.isNotEmpty()) {
            item {
                Text(
                    text = "Recently Played",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary
                )
            }

            itemsIndexed(
                items = recentlyPlayed,
                key = { _, track -> "recent_${track.videoId}" }
            ) { index, track ->
                TrackRow(
                    track = track,
                    isPlayingCurrent = track.videoId == currentTrackId,
                    isFavorite = track.videoId in favoriteIds,
                    onClick = { onPlayTrackQueue(recentlyPlayed, index, "Recently Played", false) },
                    onToggleFavorite = { onToggleFavorite(track) },
                    onAddToPlaylist = { onAddToPlaylist(track) },
                    onPlayNext = { onPlayNext(track) },
                    onAddToQueue = { onAddToQueue(track) }
                )
            }
        }
    }
}

@Composable
private fun DeviceTrackChip(
    track: MusicTrack,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    val colors = SonanceTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .width(136.dp)
            .frostedGlassSurface(
                shape = shape,
                tintColor = if (isPlaying) colors.accent else colors.accentSoft,
                tintStrength = if (isPlaying) 0.10f else 0.03f,
                selected = isPlaying,
                elevation = 3.dp
            )
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        TrackArtwork(
            imageUrl = track.thumbnailUrl,
            contentDescription = track.title,
            fallbackIcon = Icons.Default.PhoneAndroid,
            iconTint = colors.textSecondary,
            iconSize = 28.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceMuted)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleMedium,
            color = if (isPlaying) colors.accent else colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artist,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HomePlaylistCard(
    playlist: Playlist,
    onClick: () -> Unit
) {
    val colors = SonanceTheme.colors
    val shape = RoundedCornerShape(16.dp)
    val coverUrl = playlist.tracks.firstOrNull()?.thumbnailUrl

    Column(
        modifier = Modifier
            .width(136.dp)
            .frostedGlassSurface(
                shape = shape,
                tintColor = if (playlist.isSystemFavorites) colors.danger else colors.accent,
                tintStrength = 0.05f,
                elevation = 3.dp
            )
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceMuted),
            contentAlignment = Alignment.Center
        ) {
            if (playlist.isSystemFavorites) {
                Icon(
                    Icons.Default.Favorite,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(30.dp)
                )
            } else {
                TrackArtwork(
                    imageUrl = coverUrl,
                    contentDescription = playlist.name,
                    fallbackIcon = Icons.Default.LibraryMusic,
                    iconTint = colors.accent,
                    iconSize = 28.dp,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "${playlist.tracks.size} ${if (playlist.tracks.size == 1) "track" else "tracks"}",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary
        )
    }
}

@Composable
private fun HomeQuickTile(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = SonanceTheme.colors
    FrostedCard(
        modifier = modifier.clickable(onClick = onClick),
        cornerRadius = 16.dp,
        tintColor = colors.accentSoft,
        tintStrength = 0.04f,
        elevation = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
