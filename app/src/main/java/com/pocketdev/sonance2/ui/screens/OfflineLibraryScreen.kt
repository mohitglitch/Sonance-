package com.pocketdev.sonance2.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.data.DownloadFormatOption
import com.pocketdev.sonance2.data.DownloadStatus
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.OfflineDownloadItem
import com.pocketdev.sonance2.data.RingtoneAudioEngine
import com.pocketdev.sonance2.data.StorageUsageSummary
import com.pocketdev.sonance2.player.OpenCatalogUiState
import com.pocketdev.sonance2.ui.components.FrostedButton
import com.pocketdev.sonance2.ui.components.FrostedCard
import com.pocketdev.sonance2.ui.components.TrackArtwork
import com.pocketdev.sonance2.ui.components.TrackSourceBadge
import com.pocketdev.sonance2.ui.components.frostedGlassSurface
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics
import kotlinx.coroutines.launch

private enum class OfflineSectionTab(val label: String) {
    TRACKS("Tracks"),
    PLAYLISTS("Playlists"),
    ALBUMS("Albums"),
    RECENT("Recent")
}

@Composable
fun OfflineLibraryScreen(
    downloads: List<OfflineDownloadItem>,
    storageSummary: StorageUsageSummary,
    catalogState: OpenCatalogUiState,
    currentTrackId: String?,
    onSearchOpenCatalog: (String) -> Unit,
    onDownloadCatalogTrack: (com.pocketdev.sonance2.data.DownloadableCatalogTrack, DownloadFormatOption?) -> Unit,
    onDownloadDirectUrl: (String, String, String) -> Unit,
    onImportLocalUri: (android.net.Uri) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRemoveDownload: (String) -> Unit,
    onClearStreamCache: () -> Unit,
    onPlayTracks: (List<MusicTrack>, Int, String) -> Unit,
    onOpenRingtoneEditor: (MusicTrack) -> Unit,
    onBack: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableStateOf(OfflineSectionTab.TRACKS) }
    var catalogQuery by remember { mutableStateOf("ambient electronic") }
    var showDirectUrlDialog by remember { mutableStateOf(false) }
    var formatPickerTarget by remember { mutableStateOf<com.pocketdev.sonance2.data.DownloadableCatalogTrack?>(null) }

    val openAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportLocalUri(uri)
            Toast.makeText(context, "Importing audio file into Offline Library...", Toast.LENGTH_SHORT).show()
        }
    }

    BackHandler(onBack = onBack)

    val completedItems = remember(downloads) { downloads.filter { it.status == DownloadStatus.COMPLETED } }
    val activeOrPending = remember(downloads) {
        downloads.filter { it.status != DownloadStatus.COMPLETED }
    }
    val playlistsMap = remember(completedItems) {
        completedItems.filter { it.playlistName.isNotBlank() }.groupBy { it.playlistName }
    }
    val albumsMap = remember(completedItems) {
        completedItems.filter { it.album.isNotBlank() }.groupBy { it.album }
    }
    val recentlyDownloaded = remember(completedItems) {
        completedItems.sortedByDescending { it.completedAtMs }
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
            Column(modifier = Modifier.weight(1f)) {
                Text("Offline Music", style = MaterialTheme.typography.headlineMedium, color = colors.textPrimary)
                Text(
                    text = "${completedItems.size} app-managed tracks • ${formatBytes(storageSummary.availableDeviceBytes)} free",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Storage Transparency Card (3 explicit categories)
            item {
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, elevated = true) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Storage, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Storage & Licensing Boundaries", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        }

                        StorageCategoryRow(
                            title = "App-Managed Local Audio Files",
                            subtitle = "${storageSummary.appManagedTrackCount} saved tracks (${formatBytes(storageSummary.appManagedBytes)})",
                            value = formatBytes(storageSummary.appManagedBytes)
                        )
                        StorageCategoryRow(
                            title = "Provider-Managed Offline",
                            subtitle = "Spotify/YouTube DRM streams are never extracted; use official provider apps for DRM offline.",
                            value = "0 B"
                        )
                        StorageCategoryRow(
                            title = "Cached Streaming Content",
                            subtitle = "Temporary playback & metadata cache (${formatBytes(storageSummary.streamCacheBytes)})",
                            value = formatBytes(storageSummary.streamCacheBytes)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Available device storage: ${formatBytes(storageSummary.availableDeviceBytes)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accent
                            )
                            TextButton(onClick = {
                                haptics.medium()
                                onClearStreamCache()
                                Toast.makeText(context, "Stream cache cleared", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(Icons.Default.CleaningServices, null, tint = colors.accent, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Clear Cache", color = colors.accent)
                            }
                        }
                    }
                }
            }

            // Download / Import Licensed Audio Actions
            item {
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Add Offline Audio (Licensed & Open Catalog)", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = catalogQuery,
                                onValueChange = { catalogQuery = it },
                                label = { Text("Search Archive.org CC Music") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary,
                                    focusedBorderColor = colors.accent,
                                    unfocusedBorderColor = colors.borderMedium
                                )
                            )
                            FrostedButton(
                                onClick = { onSearchOpenCatalog(catalogQuery) },
                                enabled = !catalogState.isSearching,
                                primary = true
                            ) {
                                Icon(Icons.Default.Search, contentDescription = "Search", tint = colors.onAccent, modifier = Modifier.size(18.dp))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FrostedButton(
                                onClick = { showDirectUrlDialog = true },
                                primary = false,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Link, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Direct URL", color = colors.textPrimary)
                            }
                            FrostedButton(
                                onClick = { openAudioPicker.launch(arrayOf("audio/*")) },
                                primary = false,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.FolderOpen, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Import File", color = colors.textPrimary)
                            }
                        }

                        if (catalogState.isSearching) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.accent)
                        }
                        catalogState.errorMessage?.let { err ->
                            Text(err, style = MaterialTheme.typography.bodySmall, color = colors.danger)
                        }
                    }
                }
            }

            // Open-License Catalog Search Results
            if (catalogState.results.isNotEmpty()) {
                item {
                    Text("Open-License Catalog Results (Tap to play or download)", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                }
                items(catalogState.results, key = { it.id }) { catTrack ->
                    val existing = downloads.firstOrNull { it.id == catTrack.id }
                    val streamableTracks = remember(catalogState.results) {
                        catalogState.results.map { it.toStreamableMusicTrack() }
                    }
                    val idx = catalogState.results.indexOf(catTrack)
                    val isPlayingThis = catTrack.id == currentTrackId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .frostedGlassSurface(
                                shape = RoundedCornerShape(16.dp),
                                tintColor = if (isPlayingThis) colors.accent else colors.accentSoft,
                                tintStrength = if (isPlayingThis) 0.10f else 0.03f,
                                selected = isPlayingThis,
                                elevation = 2.dp
                            )
                            .clickable {
                                haptics.light()
                                onPlayTracks(streamableTracks, idx.coerceAtLeast(0), "Open-License Catalog")
                            }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TrackArtwork(
                            imageUrl = catTrack.artworkUrl,
                            contentDescription = catTrack.title,
                            fallbackIcon = Icons.Default.MusicNote,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceMuted)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                catTrack.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isPlayingThis) colors.accent else colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOfNotNull(
                                    catTrack.artist,
                                    catTrack.durationText.takeIf { it.isNotBlank() },
                                    catTrack.expectedSizeBytes.takeIf { it > 0L }?.let(::formatBytes)
                                ).joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = {
                            haptics.medium()
                            if (catTrack.formatOptions.size > 1) {
                                formatPickerTarget = catTrack
                            } else {
                                onDownloadCatalogTrack(catTrack, catTrack.formatOptions.firstOrNull())
                            }
                        }) {
                            Icon(
                                imageVector = if (existing?.status == DownloadStatus.COMPLETED) {
                                    Icons.Default.DownloadDone
                                } else {
                                    Icons.Default.Download
                                },
                                contentDescription = "Download",
                                tint = if (existing?.status == DownloadStatus.COMPLETED) colors.success else colors.accent
                            )
                        }
                    }
                }
            }

            // Active / Paused / Failed Downloads Queue
            if (activeOrPending.isNotEmpty()) {
                item {
                    Text("Download Manager", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                }
                items(activeOrPending, key = { "act_${it.id}" }) { item ->
                    ActiveDownloadCard(
                        item = item,
                        onPause = { onPauseDownload(item.id) },
                        onResume = { onResumeDownload(item.id) },
                        onCancel = { onCancelDownload(item.id) },
                        onRemove = { onRemoveDownload(item.id) }
                    )
                }
            }

            // Section Tabs: Tracks / Playlists / Albums / Recently Downloaded
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OfflineSectionTab.entries.forEach { tab ->
                        val selected = selectedTab == tab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .frostedGlassSurface(
                                    shape = RoundedCornerShape(12.dp),
                                    tintColor = if (selected) colors.accent else colors.accentSoft,
                                    tintStrength = if (selected) 0.16f else 0.03f,
                                    selected = selected,
                                    elevation = 0.dp
                                )
                                .clickable {
                                    haptics.selection()
                                    selectedTab = tab
                                }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) colors.accent else colors.textSecondary,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            when (selectedTab) {
                OfflineSectionTab.TRACKS -> {
                    if (completedItems.isEmpty()) {
                        item { EmptyOfflinePlaceholder() }
                    } else {
                        val tracks = completedItems.map { it.toMusicTrack() }
                        items(completedItems, key = { "done_${it.id}" }) { item ->
                            val idx = completedItems.indexOf(item)
                            val musicTrack = item.toMusicTrack()
                            CompletedDownloadRow(
                                item = item,
                                isPlaying = "offline_${item.id}" == currentTrackId,
                                onPlay = { onPlayTracks(tracks, idx, "Offline Music") },
                                onOpenRingtoneEditor = { onOpenRingtoneEditor(musicTrack) },
                                onSetAsRingtone = {
                                    if (!RingtoneAudioEngine.canWriteSystemSettings(context)) {
                                        Toast.makeText(context, "Grant Modify System Settings permission to set ringtone", Toast.LENGTH_LONG).show()
                                        context.startActivity(RingtoneAudioEngine.buildWriteSettingsPermissionIntent(context))
                                    } else {
                                        Toast.makeText(context, "Preparing ringtone...", Toast.LENGTH_SHORT).show()
                                        scope.launch {
                                            RingtoneAudioEngine.setLocalTrackAsRingtone(context, musicTrack)
                                                .onSuccess { exp ->
                                                    haptics.success()
                                                    Toast.makeText(context, "Set \"${exp.displayName}\" as default ringtone", Toast.LENGTH_LONG).show()
                                                }
                                                .onFailure { err ->
                                                    haptics.error()
                                                    Toast.makeText(context, err.localizedMessage ?: "Could not set ringtone", Toast.LENGTH_LONG).show()
                                                }
                                        }
                                    }
                                },
                                onRemove = { onRemoveDownload(item.id) }
                            )
                        }
                    }
                }
                OfflineSectionTab.PLAYLISTS -> {
                    if (playlistsMap.isEmpty()) {
                        item { EmptyOfflinePlaceholder("No offline playlists yet. Downloaded batch playlists appear here.") }
                    } else {
                        items(playlistsMap.entries.toList(), key = { "pl_${it.key}" }) { (name, items) ->
                            val tracks = items.map { it.toMusicTrack() }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .frostedGlassSurface(shape = RoundedCornerShape(16.dp), elevation = 2.dp)
                                    .clickable { onPlayTracks(tracks, 0, name) }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.LibraryMusic, null, tint = colors.accent, modifier = Modifier.size(28.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                                    Text("${items.size} offline tracks • ${formatBytes(items.sumOf { it.bytesDownloaded })}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                }
                                Icon(Icons.Default.PlayArrow, null, tint = colors.accent)
                            }
                        }
                    }
                }
                OfflineSectionTab.ALBUMS -> {
                    if (albumsMap.isEmpty()) {
                        item { EmptyOfflinePlaceholder("No offline albums tagged yet.") }
                    } else {
                        items(albumsMap.entries.toList(), key = { "alb_${it.key}" }) { (album, items) ->
                            val tracks = items.map { it.toMusicTrack() }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .frostedGlassSurface(shape = RoundedCornerShape(16.dp), elevation = 2.dp)
                                    .clickable { onPlayTracks(tracks, 0, album) }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Album, null, tint = colors.accent, modifier = Modifier.size(28.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(album, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                                    Text("${items.size} tracks", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                }
                                Icon(Icons.Default.PlayArrow, null, tint = colors.accent)
                            }
                        }
                    }
                }
                OfflineSectionTab.RECENT -> {
                    if (recentlyDownloaded.isEmpty()) {
                        item { EmptyOfflinePlaceholder() }
                    } else {
                        val tracks = recentlyDownloaded.map { it.toMusicTrack() }
                        items(recentlyDownloaded, key = { "rec_${it.id}" }) { item ->
                            val idx = recentlyDownloaded.indexOf(item)
                            val musicTrack = item.toMusicTrack()
                            CompletedDownloadRow(
                                item = item,
                                isPlaying = "offline_${item.id}" == currentTrackId,
                                onPlay = { onPlayTracks(tracks, idx, "Recently Downloaded") },
                                onOpenRingtoneEditor = { onOpenRingtoneEditor(musicTrack) },
                                onSetAsRingtone = {
                                    if (!RingtoneAudioEngine.canWriteSystemSettings(context)) {
                                        Toast.makeText(context, "Grant Modify System Settings permission to set ringtone", Toast.LENGTH_LONG).show()
                                        context.startActivity(RingtoneAudioEngine.buildWriteSettingsPermissionIntent(context))
                                    } else {
                                        Toast.makeText(context, "Preparing ringtone...", Toast.LENGTH_SHORT).show()
                                        scope.launch {
                                            RingtoneAudioEngine.setLocalTrackAsRingtone(context, musicTrack)
                                                .onSuccess { exp ->
                                                    haptics.success()
                                                    Toast.makeText(context, "Set \"${exp.displayName}\" as default ringtone", Toast.LENGTH_LONG).show()
                                                }
                                                .onFailure { err ->
                                                    haptics.error()
                                                    Toast.makeText(context, err.localizedMessage ?: "Could not set ringtone", Toast.LENGTH_LONG).show()
                                                }
                                        }
                                    }
                                },
                                onRemove = { onRemoveDownload(item.id) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDirectUrlDialog) {
        DirectDownloadUrlDialog(
            onConfirm = { url, title, artist ->
                showDirectUrlDialog = false
                onDownloadDirectUrl(url, title, artist)
            },
            onDismiss = { showDirectUrlDialog = false }
        )
    }

    formatPickerTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { formatPickerTarget = null },
            containerColor = colors.surfaceElevated,
            title = { Text("Choose Audio Format", color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(target.title, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                    target.formatOptions.forEach { opt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceMuted)
                                .clickable {
                                    formatPickerTarget = null
                                    onDownloadCatalogTrack(target, opt)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(opt.formatLabel, color = colors.textPrimary, fontWeight = FontWeight.Medium)
                            Text(
                                text = if (opt.sizeBytes > 0L) formatBytes(opt.sizeBytes) else opt.extension.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accent
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { formatPickerTarget = null }) { Text("Cancel", color = colors.textSecondary) }
            }
        )
    }
}

@Composable
private fun StorageCategoryRow(title: String, subtitle: String, value: String) {
    val colors = SonanceTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
        Text(value, style = MaterialTheme.typography.labelLarge, color = colors.accent, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ActiveDownloadCard(
    item: OfflineDownloadItem,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = SonanceTheme.colors
    FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = buildString {
                            append(item.status.name.lowercase().replaceFirstChar { it.uppercase() })
                            append(" • ${formatBytes(item.bytesDownloaded)}")
                            if (item.totalBytes > 0L) append(" / ${formatBytes(item.totalBytes)}")
                            if (item.status == DownloadStatus.DOWNLOADING && item.speedBytesPerSec > 0L) {
                                append(" • ${formatBytes(item.speedBytesPerSec)}/s")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.status == DownloadStatus.FAILED) colors.danger else colors.textSecondary
                    )
                }
                if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED) {
                    IconButton(onClick = onPause, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Pause, contentDescription = "Pause", tint = colors.accent)
                    }
                    IconButton(onClick = onCancel, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Cancel, contentDescription = "Cancel", tint = colors.danger)
                    }
                } else {
                    IconButton(onClick = onResume, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Resume", tint = colors.accent)
                    }
                    IconButton(onClick = onRemove, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove", tint = colors.danger)
                    }
                }
            }
            if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.PAUSED) {
                LinearProgressIndicator(
                    progress = { item.progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = colors.accent,
                    trackColor = colors.surfaceMuted
                )
            }
            item.errorMessage?.let { err ->
                Text(err, style = MaterialTheme.typography.labelSmall, color = colors.danger)
            }
        }
    }
}

@Composable
private fun CompletedDownloadRow(
    item: OfflineDownloadItem,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onOpenRingtoneEditor: () -> Unit,
    onSetAsRingtone: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = SonanceTheme.colors
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .frostedGlassSurface(
                shape = RoundedCornerShape(16.dp),
                tintColor = if (isPlaying) colors.accent else colors.accentSoft,
                tintStrength = if (isPlaying) 0.12f else 0.03f,
                selected = isPlaying,
                elevation = 2.dp
            )
            .clickable(onClick = onPlay)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrackArtwork(
            imageUrl = item.artworkUrl,
            contentDescription = item.title,
            fallbackIcon = Icons.Default.MusicNote,
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceMuted)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TrackSourceBadge(isLocal = true)
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isPlaying) colors.accent else colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            Text(
                text = listOfNotNull(
                    item.artist,
                    item.formatLabel.takeIf { it.isNotBlank() },
                    item.bitrateKbps.takeIf { it > 0 }?.let { "${it}kbps" },
                    formatBytes(item.bytesDownloaded)
                ).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.MoreVert, contentDescription = "Options", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                modifier = Modifier.background(colors.surfaceElevated)
            ) {
                DropdownMenuItem(
                    text = { Text("Open Ringtone Editor", color = colors.textPrimary) },
                    leadingIcon = { Icon(Icons.Default.ContentCut, null, tint = colors.accent) },
                    onClick = {
                        menuExpanded = false
                        onOpenRingtoneEditor()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Set as Ringtone", color = colors.textPrimary) },
                    leadingIcon = { Icon(Icons.Default.NotificationsActive, null, tint = colors.accent) },
                    onClick = {
                        menuExpanded = false
                        onSetAsRingtone()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Delete Offline File", color = colors.danger) },
                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = colors.danger) },
                    onClick = {
                        menuExpanded = false
                        onRemove()
                    }
                )
            }
        }
    }
}

@Composable
private fun EmptyOfflinePlaceholder(
    message: String = "Search Archive.org open-license music, import a local audio file, or add a licensed audio URL above."
) {
    val colors = SonanceTheme.colors
    FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.DownloadDone, null, tint = colors.accent, modifier = Modifier.size(32.dp))
            Text("No offline tracks yet", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            Text(message, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        }
    }
}

@Composable
private fun DirectDownloadUrlDialog(
    onConfirm: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = SonanceTheme.colors
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = { Text("Download Licensed Audio URL", color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("Direct .mp3 / .m4a / .flac URL") }, singleLine = true)
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Track title") }, singleLine = true)
                OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artist") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(url.trim(), title.trim().ifBlank { "Offline Audio" }, artist.trim().ifBlank { "Unknown Artist" }) },
                enabled = url.startsWith("http://") || url.startsWith("https://")
            ) {
                Text("Download", color = colors.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textSecondary) }
        }
    )
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format("%.2f GB", bytes / gb)
        bytes >= mb -> String.format("%.1f MB", bytes / mb)
        bytes >= kb -> String.format("%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}
