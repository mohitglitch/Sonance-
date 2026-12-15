package com.pocketdev.sonance2.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.R
import com.pocketdev.sonance2.data.HomeDiscoveryRepository
import com.pocketdev.sonance2.data.MoodCardSpec
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.Playlist
import com.pocketdev.sonance2.data.RadioStation
import com.pocketdev.sonance2.player.HomeDiscoveryState
import com.pocketdev.sonance2.ui.components.SonanceLayoutTokens
import com.pocketdev.sonance2.ui.components.TrackArtwork
import com.pocketdev.sonance2.ui.components.frostedGlassSurface
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics
import java.util.Calendar

@Composable
fun HomeScreen(
    discoveryState: HomeDiscoveryState,
    playlists: List<Playlist>,
    recentlyPlayed: List<MusicTrack>,
    deviceTracks: List<MusicTrack>,
    currentTrack: MusicTrack?,
    isPlaying: Boolean,
    onOpenSettings: () -> Unit,
    onRefreshDiscovery: () -> Unit,
    onOpenRadioTab: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenDeviceLibrary: () -> Unit,
    onResumeContinueListening: (MusicTrack) -> Unit,
    onPlayTrackQueue: (List<MusicTrack>, Int, String, Boolean) -> Unit,
    onStartPersonalizedRadio: () -> Unit,
    onStartMoodRadio: (MoodCardSpec) -> Unit,
    onStartArtistRadio: (String, String) -> Unit,
    onStartSongRadio: (MusicTrack) -> Unit,
    onStartStation: (RadioStation) -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current

    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val continueTrack = currentTrack ?: recentlyPlayed.firstOrNull() ?: deviceTracks.firstOrNull()
    val nonEmptyPlaylists = remember(playlists) { playlists.filter { it.tracks.isNotEmpty() } }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = SonanceLayoutTokens.mainTabContentPadding(extraTop = 12.dp, extraBottom = 182.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // 1. Compact Header with new Sonance logo, personalized greeting, refresh & Settings
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.logo),
                        contentDescription = "Sonance",
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(11.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Column {
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                        Text(
                            text = "Sonance",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary
                        )
                    }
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
                            .clickable(enabled = !discoveryState.isLoading) {
                                haptics.light()
                                onRefreshDiscovery()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (discoveryState.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = colors.accent,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Refresh discovery",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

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
                }
            }
        }

        // 2. Continue Listening Featured Hero Card (only when real playback/library track exists)
        if (continueTrack != null) {
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Featured",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(216.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(colors.surfaceElevated)
                            .clickable {
                                haptics.medium()
                                onResumeContinueListening(continueTrack)
                            }
                    ) {
                        TrackArtwork(
                            imageUrl = continueTrack.thumbnailUrl,
                            contentDescription = continueTrack.title,
                            fallbackIcon = if (continueTrack.isLocal) Icons.Default.PhoneAndroid else Icons.Default.MusicNote,
                            iconSize = 52.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Black.copy(alpha = 0.08f),
                                            Color.Black.copy(alpha = 0.45f),
                                            Color.Black.copy(alpha = 0.88f)
                                        )
                                    )
                                )
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (currentTrack?.videoId == continueTrack.videoId && isPlaying) {
                                    "Now Playing"
                                } else {
                                    "Continue Listening"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.80f)
                            )
                            Text(
                                text = continueTrack.title,
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = continueTrack.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.84f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.White.copy(alpha = 0.22f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.PlayArrow,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (currentTrack?.videoId == continueTrack.videoId && isPlaying) "Open" else "Resume",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color.White
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.Black.copy(alpha = 0.44f),
                                    modifier = Modifier.clickable {
                                        haptics.light()
                                        onStartSongRadio(continueTrack)
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Radio,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.9f),
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "Song Radio",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White.copy(alpha = 0.92f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Find Your Mood horizontal vibrant cards
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeSectionHeader(
                    title = "Find Your Mood",
                    actionLabel = "Radio",
                    onAction = onOpenRadioTab
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(HomeDiscoveryRepository.MOOD_CARDS, key = { it.id }) { mood ->
                        MoodDiscoveryCard(
                            mood = mood,
                            isLoading = discoveryState.activeRadioLoadingId == mood.id,
                            onClick = {
                                haptics.light()
                                onStartMoodRadio(mood)
                            }
                        )
                    }
                }
            }
        }

        // 4. Recently Played horizontal carousel (when real listening history exists)
        if (recentlyPlayed.isNotEmpty()) {
            item {
                HorizontalTrackCarouselSection(
                    title = "Recently Played",
                    subtitle = "Jump back into your latest tracks",
                    tracks = recentlyPlayed.take(14),
                    currentTrackId = currentTrack?.videoId,
                    onTrackClick = { idx ->
                        onPlayTrackQueue(recentlyPlayed.take(14), idx, "Recently Played", false)
                    }
                )
            }
        }

        // 5. Sonance Radio Strip (Personalized + Recent Stations + Genre Quick Start)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeSectionHeader(
                    title = "Radio for You",
                    subtitle = "Personalized & live stations",
                    actionLabel = "All Radio",
                    onAction = onOpenRadioTab
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Personalized Radio tile
                    item(key = "home_personalized_radio") {
                        val isTuning = discoveryState.activeRadioLoadingId == "personalized_sonance_radio"
                        HomeRadioTile(
                            title = "Your Sonance Mix",
                            subtitle = "Personalized Radio",
                            artworkUrl = recentlyPlayed.firstOrNull()?.thumbnailUrl.orEmpty(),
                            accent = colors.accent,
                            isLoading = isTuning,
                            onClick = {
                                haptics.medium()
                                onStartPersonalizedRadio()
                            }
                        )
                    }
                    // Recent stations
                    items(discoveryState.recentStations.take(4), key = { "home_rs_${it.id}" }) { station ->
                        HomeRadioTile(
                            title = station.title,
                            subtitle = station.category.label,
                            artworkUrl = station.artworkUrl,
                            accent = Color(station.accentArgb),
                            isLoading = discoveryState.activeRadioLoadingId == station.id,
                            onClick = {
                                haptics.light()
                                onStartStation(station)
                            }
                        )
                    }
                    // Featured genre stations if recent stations < 3
                    if (discoveryState.recentStations.size < 3) {
                        items(HomeDiscoveryRepository.GENRE_STATIONS.take(4), key = { "home_gs_${it.id}" }) { station ->
                            HomeRadioTile(
                                title = station.title,
                                subtitle = station.subtitle,
                                artworkUrl = "",
                                accent = Color(station.accentArgb),
                                isLoading = discoveryState.activeRadioLoadingId == station.id,
                                onClick = {
                                    haptics.light()
                                    onStartStation(station)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 6. Dynamic Music Discovery Shelves (real YouTube Music catalog & related tracks)
        if (discoveryState.isLoading && discoveryState.shelves.isEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HomeSectionHeader(title = "Discovering Music...", subtitle = "Loading live catalog shelves")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(5) {
                            Column(modifier = Modifier.width(146.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(146.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(colors.shimmerBase)
                                )
                                Spacer(Modifier.height(8.dp))
                                Box(
                                    modifier = Modifier
                                        .width(110.dp)
                                        .height(12.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(colors.shimmerBase)
                                )
                            }
                        }
                    }
                }
            }
        }

        items(discoveryState.shelves, key = { it.id }) { shelf ->
            HorizontalTrackCarouselSection(
                title = shelf.title,
                subtitle = shelf.subtitle,
                tracks = shelf.tracks,
                currentTrackId = currentTrack?.videoId,
                onTrackClick = { idx ->
                    onPlayTrackQueue(shelf.tracks, idx, shelf.title, false)
                }
            )
        }

        // 7. Your Favourite Artists (real local listening history -> Artist Radio)
        if (discoveryState.favouriteArtists.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HomeSectionHeader(
                        title = "Your Favourite Artists",
                        subtitle = "Tap any artist to start Artist Radio"
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(discoveryState.favouriteArtists, key = { "fav_artist_${it.name}" }) { artist ->
                            val expectedId = "artist_${artist.name.lowercase().replace(Regex("[^a-z0-9]"), "_")}"
                            val isLoading = discoveryState.activeRadioLoadingId == expectedId
                            Column(
                                modifier = Modifier
                                    .width(96.dp)
                                    .clickable(enabled = !isLoading) {
                                        haptics.light()
                                        onStartArtistRadio(artist.name, artist.artworkUrl)
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(88.dp)
                                        .clip(CircleShape)
                                        .background(colors.surfaceElevated),
                                    contentAlignment = Alignment.Center
                                ) {
                                    TrackArtwork(
                                        imageUrl = artist.artworkUrl,
                                        contentDescription = artist.name,
                                        fallbackIcon = Icons.Default.MusicNote,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (isLoading) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Color.Black.copy(alpha = 0.45f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                color = Color.White,
                                                strokeWidth = 2.dp
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = artist.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 8. Your Playlists horizontal carousel (only if user has non-empty playlists)
        if (nonEmptyPlaylists.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HomeSectionHeader(title = "Your Playlists")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(nonEmptyPlaylists, key = { it.id }) { playlist ->
                            Column(
                                modifier = Modifier
                                    .width(142.dp)
                                    .clickable {
                                        haptics.light()
                                        onOpenPlaylist(playlist.id)
                                    }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(142.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(colors.surfaceElevated)
                                ) {
                                    TrackArtwork(
                                        imageUrl = playlist.tracks.firstOrNull()?.thumbnailUrl.orEmpty(),
                                        contentDescription = playlist.name,
                                        fallbackIcon = Icons.Default.LibraryMusic,
                                        iconSize = 36.dp,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${playlist.tracks.size} tracks",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // 9. Local Device Music horizontal carousel (only when device tracks exist)
        if (deviceTracks.isNotEmpty()) {
            item {
                HorizontalTrackCarouselSection(
                    title = "On Your Device",
                    subtitle = "${deviceTracks.size} local tracks • Plays offline",
                    tracks = deviceTracks.take(12),
                    currentTrackId = currentTrack?.videoId,
                    actionLabel = "See all",
                    onAction = onOpenDeviceLibrary,
                    onTrackClick = { idx ->
                        onPlayTrackQueue(deviceTracks.take(12), idx, "Local Library", false)
                    }
                )
            }
        }
    }
}

@Composable
private fun HomeSectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = SonanceTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, color = colors.accent, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun HorizontalTrackCarouselSection(
    title: String,
    subtitle: String? = null,
    tracks: List<MusicTrack>,
    currentTrackId: String?,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onTrackClick: (Int) -> Unit
) {
    if (tracks.isEmpty()) return
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HomeSectionHeader(
            title = title,
            subtitle = subtitle,
            actionLabel = actionLabel,
            onAction = onAction
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(tracks, key = { idx, t -> "${title}_${t.videoId}_$idx" }) { index, track ->
                val isCurrent = track.videoId == currentTrackId
                Column(
                    modifier = Modifier
                        .width(148.dp)
                        .clickable {
                            haptics.light()
                            onTrackClick(index)
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .size(148.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.surfaceElevated)
                    ) {
                        TrackArtwork(
                            imageUrl = track.thumbnailUrl,
                            contentDescription = track.title,
                            fallbackIcon = if (track.isLocal) Icons.Default.PhoneAndroid else Icons.Default.MusicNote,
                            iconSize = 36.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (isCurrent) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.GraphicEq,
                                    contentDescription = "Playing",
                                    tint = colors.onAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(7.dp))
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isCurrent) colors.accent else colors.textPrimary,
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
        }
    }
}

@Composable
private fun HomeRadioTile(
    title: String,
    subtitle: String,
    artworkUrl: String,
    accent: Color,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    val colors = SonanceTheme.colors
    Column(
        modifier = Modifier
            .width(144.dp)
            .clickable(enabled = !isLoading, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(144.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(accent.copy(alpha = 0.92f), accent.copy(alpha = 0.52f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            if (artworkUrl.isNotBlank()) {
                TrackArtwork(
                    imageUrl = artworkUrl,
                    contentDescription = title,
                    fallbackIcon = Icons.Default.Radio,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.58f))
                            )
                        )
                )
            } else {
                Icon(
                    Icons.Default.Radio,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(44.dp)
                )
            }
            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = "Start radio",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
