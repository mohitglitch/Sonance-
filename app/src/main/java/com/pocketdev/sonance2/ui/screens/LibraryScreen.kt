package com.pocketdev.sonance2.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.Playlist
import com.pocketdev.sonance2.ui.components.FrostedButton
import com.pocketdev.sonance2.ui.components.FrostedCard
import com.pocketdev.sonance2.ui.components.PlaylistNameDialog
import com.pocketdev.sonance2.ui.components.SonanceLayoutTokens
import com.pocketdev.sonance2.ui.components.TrackArtwork
import com.pocketdev.sonance2.ui.components.TrackRow
import com.pocketdev.sonance2.ui.components.frostedGlassSurface
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics

const val DEVICE_LIBRARY_ID = "__device_library__"

@Composable
fun LibraryScreen(
    playlists: List<Playlist>,
    deviceTracks: List<MusicTrack>,
    isScanningDevice: Boolean,
    hasStoragePermission: Boolean,
    deviceErrorMessage: String?,
    selectedPlaylistId: String?,
    currentTrackId: String?,
    favoriteIds: Set<String>,
    onSelectPlaylist: (String?) -> Unit,
    onRequestStoragePermission: () -> Unit,
    onRefreshDeviceLibrary: () -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (Playlist) -> Unit,
    onPlayTracks: (List<MusicTrack>, Int, String, Boolean) -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onPlayNext: (MusicTrack) -> Unit,
    onAddToQueue: (MusicTrack) -> Unit,
    onRemoveTrackFromPlaylist: (Playlist, MusicTrack) -> Unit,
    onNavigateToSearch: () -> Unit,
    onOpenImportPlaylist: () -> Unit,
    onOpenOfflineLibrary: () -> Unit,
    onOpenSoundCapsule: () -> Unit,
    onDownloadPermittedPlaylist: (Playlist) -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val selectedPlaylist = playlists.firstOrNull { it.id == selectedPlaylistId }
    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<Playlist?>(null) }

    when {
        selectedPlaylistId == DEVICE_LIBRARY_ID -> {
            BackHandler { onSelectPlaylist(null) }
            DeviceLibraryDetailContent(
                tracks = deviceTracks,
                isScanning = isScanningDevice,
                hasPermission = hasStoragePermission,
                errorMessage = deviceErrorMessage,
                currentTrackId = currentTrackId,
                favoriteIds = favoriteIds,
                onBack = { onSelectPlaylist(null) },
                onRequestPermission = onRequestStoragePermission,
                onRefresh = onRefreshDeviceLibrary,
                onPlayAll = { onPlayTracks(deviceTracks, 0, "Songs on Device", false) },
                onShufflePlay = { onPlayTracks(deviceTracks, -1, "Songs on Device", true) },
                onTrackClick = { filtered, idx -> onPlayTracks(filtered, idx, "Songs on Device", false) },
                onToggleFavorite = onToggleFavorite,
                onAddToPlaylist = onAddToPlaylist,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue
            )
        }

        selectedPlaylist != null -> {
            BackHandler { onSelectPlaylist(null) }
            PlaylistDetailContent(
                playlist = selectedPlaylist,
                currentTrackId = currentTrackId,
                favoriteIds = favoriteIds,
                onBack = { onSelectPlaylist(null) },
                onPlayAll = { onPlayTracks(selectedPlaylist.tracks, 0, selectedPlaylist.name, false) },
                onShufflePlay = { onPlayTracks(selectedPlaylist.tracks, -1, selectedPlaylist.name, true) },
                onTrackClick = { idx -> onPlayTracks(selectedPlaylist.tracks, idx, selectedPlaylist.name, false) },
                onRename = { renameTarget = selectedPlaylist },
                onDownloadPermitted = { onDownloadPermittedPlaylist(selectedPlaylist) },
                onDelete = {
                    onDeletePlaylist(selectedPlaylist)
                    onSelectPlaylist(null)
                },
                onToggleFavorite = onToggleFavorite,
                onAddToPlaylist = onAddToPlaylist,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onRemoveTrack = { track -> onRemoveTrackFromPlaylist(selectedPlaylist, track) },
                onNavigateToSearch = onNavigateToSearch
            )
        }

        else -> {
            val favorites = playlists.firstOrNull { it.isSystemFavorites }
            val customPlaylists = playlists.filterNot { it.isSystemFavorites }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Transparent),
                contentPadding = SonanceLayoutTokens.mainTabContentPadding(
                    horizontal = 20.dp,
                    extraTop = 12.dp,
                    extraBottom = 182.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Library",
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary
                            )
                            Text(
                                text = "${deviceTracks.size} device songs • ${playlists.size} playlists",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(colors.surfaceElevated)
                                    .border(1.dp, colors.borderSubtle, CircleShape)
                                    .clickable {
                                        haptics.light()
                                        onOpenSettings()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Settings,
                                    contentDescription = "Settings",
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent)
                                    .clickable {
                                        haptics.light()
                                        showCreateDialog = true
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = "Create playlist",
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Device Songs Banner Card
                item(key = DEVICE_LIBRARY_ID) {
                    DeviceLibraryBannerCard(
                        trackCount = deviceTracks.size,
                        hasPermission = hasStoragePermission,
                        isScanning = isScanningDevice,
                        onOpen = {
                            haptics.light()
                            onSelectPlaylist(DEVICE_LIBRARY_ID)
                        },
                        onRequestPermission = {
                            haptics.light()
                            onRequestStoragePermission()
                        },
                        onPlay = {
                            if (deviceTracks.isNotEmpty()) {
                                haptics.medium()
                                onPlayTracks(deviceTracks, 0, "Songs on Device", false)
                            }
                        }
                    )
                }

                if (favorites != null) {
                    item(key = favorites.id) {
                        FavoritesBannerCard(
                            playlist = favorites,
                            onOpen = {
                                haptics.light()
                                onSelectPlaylist(favorites.id)
                            },
                            onPlay = {
                                if (favorites.tracks.isNotEmpty()) {
                                    haptics.medium()
                                    onPlayTracks(favorites.tracks, 0, favorites.name, false)
                                }
                            }
                        )
                    }
                }

                // Quick tools: Import Playlist, Offline Music, Sound Capsule
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LibraryQuickChip(
                            label = "Import",
                            icon = Icons.Default.Link,
                            onClick = {
                                haptics.light()
                                onOpenImportPlaylist()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        LibraryQuickChip(
                            label = "Offline",
                            icon = Icons.Default.Download,
                            onClick = {
                                haptics.light()
                                onOpenOfflineLibrary()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        LibraryQuickChip(
                            label = "Capsule",
                            icon = Icons.Default.GraphicEq,
                            onClick = {
                                haptics.light()
                                onOpenSoundCapsule()
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                item {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Playlists",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary
                    )
                }

                if (customPlaylists.isEmpty()) {
                    item {
                        FrostedCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 20.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Default.LibraryMusic,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "No custom playlists yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Create playlists manually or import from Spotify",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FrostedButton(
                                        onClick = { showCreateDialog = true },
                                        primary = true,
                                        cornerRadius = 999.dp
                                    ) {
                                        Icon(Icons.Default.Add, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Create", color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                                    }
                                    FrostedButton(
                                        onClick = onOpenImportPlaylist,
                                        primary = false,
                                        cornerRadius = 999.dp
                                    ) {
                                        Icon(Icons.Default.Link, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Import", color = colors.textPrimary, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = customPlaylists,
                        key = { _, pl -> pl.id }
                    ) { _, playlist ->
                        PlaylistListCard(
                            playlist = playlist,
                            onOpen = {
                                haptics.light()
                                onSelectPlaylist(playlist.id)
                            },
                            onPlay = {
                                if (playlist.tracks.isNotEmpty()) {
                                    haptics.medium()
                                    onPlayTracks(playlist.tracks, 0, playlist.name, false)
                                }
                            },
                            onRename = { renameTarget = playlist },
                            onDelete = {
                                haptics.medium()
                                onDeletePlaylist(playlist)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        PlaylistNameDialog(
            title = "Create playlist",
            confirmLabel = "Create",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                showCreateDialog = false
                onCreatePlaylist(name)
            }
        )
    }

    renameTarget?.let { target ->
        PlaylistNameDialog(
            title = "Rename playlist",
            confirmLabel = "Save",
            initialName = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                onRenamePlaylist(target.id, newName)
                renameTarget = null
            }
        )
    }
}

@Composable
private fun DeviceLibraryBannerCard(
    trackCount: Int,
    hasPermission: Boolean,
    isScanning: Boolean,
    onOpen: () -> Unit,
    onRequestPermission: () -> Unit,
    onPlay: () -> Unit
) {
    val colors = SonanceTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .frostedGlassSurface(
                shape = shape,
                tintColor = colors.accent,
                tintStrength = 0.06f,
                elevation = 4.dp
            )
            .clickable(onClick = if (hasPermission) onOpen else onRequestPermission)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.PhoneAndroid,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(26.dp)
            )
        }

        Spacer(Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Songs on Device",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = when {
                    !hasPermission -> "Tap to grant audio permission"
                    isScanning -> "Scanning device audio..."
                    else -> "$trackCount local ${if (trackCount == 1) "song" else "songs"}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }

        if (hasPermission && trackCount > 0) {
            FilledIconButton(
                onClick = onPlay,
                modifier = Modifier.size(42.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent
                )
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Play device songs")
            }
        }
    }
}

@Composable
private fun FavoritesBannerCard(
    playlist: Playlist,
    onOpen: () -> Unit,
    onPlay: () -> Unit
) {
    val colors = SonanceTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .frostedGlassSurface(
                shape = shape,
                tintColor = colors.danger,
                tintStrength = 0.05f,
                elevation = 4.dp
            )
            .clickable(onClick = onOpen)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.danger.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Favorite,
                contentDescription = null,
                tint = colors.danger,
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${playlist.tracks.size} ${if (playlist.tracks.size == 1) "liked track" else "liked tracks"}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }

        if (playlist.tracks.isNotEmpty()) {
            FilledIconButton(
                onClick = onPlay,
                modifier = Modifier.size(42.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent
                )
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Play liked songs")
            }
        }
    }
}

@Composable
private fun PlaylistListCard(
    playlist: Playlist,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    var menuExpanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    val coverUrl = playlist.tracks.firstOrNull()?.thumbnailUrl

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .frostedGlassSurface(
                shape = shape,
                elevation = 3.dp
            )
            .clickable(onClick = onOpen)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrackArtwork(
            imageUrl = coverUrl,
            contentDescription = playlist.name,
            fallbackIcon = Icons.Default.LibraryMusic,
            iconTint = colors.accent,
            iconSize = 24.dp,
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceMuted)
        )

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${playlist.tracks.size} ${if (playlist.tracks.size == 1) "track" else "tracks"}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }

        if (playlist.tracks.isNotEmpty()) {
            IconButton(onClick = onPlay, modifier = Modifier.size(38.dp)) {
                Icon(
                    Icons.Default.PlayArrow,
                    contentDescription = "Play playlist",
                    tint = colors.accent
                )
            }
        }

        Box {
            IconButton(onClick = {
                haptics.light()
                menuExpanded = true
            }, modifier = Modifier.size(38.dp)) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = "Playlist options",
                    tint = colors.textSecondary
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                modifier = Modifier.background(colors.surfaceElevated)
            ) {
                DropdownMenuItem(
                    text = { Text("Rename", color = colors.textPrimary) },
                    leadingIcon = { Icon(Icons.Default.Edit, null, tint = colors.accent) },
                    onClick = {
                        menuExpanded = false
                        onRename()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Delete playlist", color = colors.danger) },
                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = colors.danger) },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    }
                )
            }
        }
    }
}

@Composable
private fun DeviceLibraryDetailContent(
    tracks: List<MusicTrack>,
    isScanning: Boolean,
    hasPermission: Boolean,
    errorMessage: String?,
    currentTrackId: String?,
    favoriteIds: Set<String>,
    onBack: () -> Unit,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
    onPlayAll: () -> Unit,
    onShufflePlay: () -> Unit,
    onTrackClick: (List<MusicTrack>, Int) -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onPlayNext: (MusicTrack) -> Unit,
    onAddToQueue: (MusicTrack) -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    var filterQuery by remember { mutableStateOf("") }
    val filteredTracks = remember(tracks, filterQuery) {
        val q = filterQuery.trim()
        if (q.isEmpty()) tracks
        else tracks.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.artist.contains(q, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                haptics.light()
                onBack()
            }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
            }
            Text(
                text = "Songs on Device",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f)
            )
            if (hasPermission) {
                IconButton(onClick = {
                    haptics.light()
                    onRefresh()
                }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Rescan library", tint = colors.accent)
                }
            }
        }

        if (!hasPermission) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Default.PhoneAndroid,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Access your device songs",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Grant audio permission so Sonance can load music files stored on your phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(18.dp))
                        FrostedButton(
                            onClick = onRequestPermission,
                            primary = true,
                            cornerRadius = 14.dp
                        ) {
                            Text("Grant Audio Permission", color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 176.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FrostedCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp
                    ) {
                        TextField(
                            value = filterQuery,
                            onValueChange = { filterQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Filter local songs...", color = colors.textTertiary) },
                            leadingIcon = { Icon(Icons.Default.Search, null, tint = colors.accent) },
                            trailingIcon = {
                                if (filterQuery.isNotEmpty()) {
                                    IconButton(onClick = { filterQuery = "" }) {
                                        Icon(Icons.Default.Close, "Clear", tint = colors.textSecondary)
                                    }
                                }
                            },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary,
                                cursorColor = colors.accent,
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            )
                        )
                    }
                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FrostedButton(
                            onClick = onPlayAll,
                            enabled = tracks.isNotEmpty(),
                            primary = true,
                            modifier = Modifier.weight(1f),
                            cornerRadius = 14.dp
                        ) {
                            Icon(Icons.Default.PlayArrow, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play All", color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                        }

                        FrostedButton(
                            onClick = onShufflePlay,
                            enabled = tracks.isNotEmpty(),
                            primary = false,
                            modifier = Modifier.weight(1f),
                            cornerRadius = 14.dp
                        ) {
                            Icon(Icons.Default.Shuffle, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Shuffle", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }

                if (!errorMessage.isNullOrBlank()) {
                    item {
                        FrostedCard(modifier = Modifier.fillMaxWidth(), tintColor = colors.danger, tintStrength = 0.12f) {
                            Text(
                                text = errorMessage,
                                color = colors.danger,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }

                if (isScanning) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = colors.accent)
                        }
                    }
                } else if (filteredTracks.isEmpty()) {
                    item {
                        FrostedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Default.MusicNote, null, tint = colors.textSecondary, modifier = Modifier.size(34.dp))
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = if (tracks.isEmpty()) "No audio files found on device" else "No matching songs",
                                    color = colors.textPrimary,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = filteredTracks,
                        key = { _, track -> track.videoId }
                    ) { index, track ->
                        TrackRow(
                            track = track,
                            isPlayingCurrent = track.videoId == currentTrackId,
                            isFavorite = track.videoId in favoriteIds,
                            onClick = { onTrackClick(filteredTracks, index) },
                            onToggleFavorite = { onToggleFavorite(track) },
                            onAddToPlaylist = { onAddToPlaylist(track) },
                            onPlayNext = { onPlayNext(track) },
                            onAddToQueue = { onAddToQueue(track) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistDetailContent(
    playlist: Playlist,
    currentTrackId: String?,
    favoriteIds: Set<String>,
    onBack: () -> Unit,
    onPlayAll: () -> Unit,
    onShufflePlay: () -> Unit,
    onTrackClick: (Int) -> Unit,
    onRename: () -> Unit,
    onDownloadPermitted: () -> Unit,
    onDelete: () -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onPlayNext: (MusicTrack) -> Unit,
    onAddToQueue: (MusicTrack) -> Unit,
    onRemoveTrack: (MusicTrack) -> Unit,
    onNavigateToSearch: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    var menuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                haptics.light()
                onBack()
            }) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.textPrimary
                )
            }
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!playlist.isSystemFavorites) {
                Box {
                    IconButton(onClick = {
                        haptics.light()
                        menuExpanded = true
                    }) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = "Options",
                            tint = colors.textPrimary
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier.background(colors.surfaceElevated)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Rename", color = colors.textPrimary) },
                            leadingIcon = { Icon(Icons.Default.Edit, null, tint = colors.accent) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                        if (playlist.tracks.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text("Download Permitted Audio", color = colors.textPrimary) },
                                leadingIcon = { Icon(Icons.Default.Download, null, tint = colors.accent) },
                                onClick = {
                                    menuExpanded = false
                                    onDownloadPermitted()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Delete playlist", color = colors.danger) },
                            leadingIcon = { Icon(Icons.Default.Delete, null, tint = colors.danger) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 176.dp
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                val coverUrl = playlist.tracks.firstOrNull()?.thumbnailUrl
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(140.dp)
                            .frostedGlassSurface(
                                shape = RoundedCornerShape(22.dp),
                                elevated = true,
                                elevation = 6.dp
                            )
                            .padding(5.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surfaceMuted),
                        contentAlignment = Alignment.Center
                    ) {
                        if (playlist.isSystemFavorites) {
                            Icon(
                                Icons.Default.Favorite,
                                contentDescription = null,
                                tint = colors.danger,
                                modifier = Modifier.size(56.dp)
                            )
                        } else {
                            TrackArtwork(
                                imageUrl = coverUrl,
                                contentDescription = playlist.name,
                                fallbackIcon = Icons.Default.LibraryMusic,
                                iconTint = colors.accent,
                                iconSize = 52.dp,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Text(
                        text = "${playlist.tracks.size} ${if (playlist.tracks.size == 1) "track" else "tracks"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )

                    Spacer(Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FrostedButton(
                            onClick = onPlayAll,
                            enabled = playlist.tracks.isNotEmpty(),
                            primary = true,
                            modifier = Modifier.weight(1f),
                            cornerRadius = 14.dp
                        ) {
                            Icon(Icons.Default.PlayArrow, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play All", color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                        }

                        FrostedButton(
                            onClick = onShufflePlay,
                            enabled = playlist.tracks.isNotEmpty(),
                            primary = false,
                            modifier = Modifier.weight(1f),
                            cornerRadius = 14.dp
                        ) {
                            Icon(Icons.Default.Shuffle, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Shuffle", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            if (playlist.tracks.isEmpty()) {
                item {
                    FrostedCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "This playlist is empty",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Search YouTube or add songs from your device library",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(14.dp))
                            FrostedButton(
                                onClick = onNavigateToSearch,
                                primary = true,
                                cornerRadius = 14.dp
                            ) {
                                Text("Find Songs", color = colors.onAccent)
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = playlist.tracks,
                    key = { _, track -> track.videoId }
                ) { index, track ->
                    TrackRow(
                        track = track,
                        isPlayingCurrent = track.videoId == currentTrackId,
                        isFavorite = track.videoId in favoriteIds,
                        onClick = { onTrackClick(index) },
                        onToggleFavorite = { onToggleFavorite(track) },
                        onAddToPlaylist = { onAddToPlaylist(track) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onRemoveFromPlaylist = { onRemoveTrack(track) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryQuickChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = SonanceTheme.colors
    Row(
        modifier = modifier
            .frostedGlassSurface(
                shape = RoundedCornerShape(14.dp),
                tintColor = colors.accentSoft,
                tintStrength = 0.04f,
                elevation = 2.dp
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = colors.accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
