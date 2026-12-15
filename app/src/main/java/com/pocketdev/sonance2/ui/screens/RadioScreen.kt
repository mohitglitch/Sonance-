package com.pocketdev.sonance2.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.data.HomeDiscoveryRepository
import com.pocketdev.sonance2.data.MoodCardSpec
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.RadioCategory
import com.pocketdev.sonance2.data.RadioStation
import com.pocketdev.sonance2.player.HomeDiscoveryState
import com.pocketdev.sonance2.ui.components.FrostedButton
import com.pocketdev.sonance2.ui.components.FrostedCard
import com.pocketdev.sonance2.ui.components.SonanceLayoutTokens
import com.pocketdev.sonance2.ui.components.TrackArtwork
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics

@Composable
fun RadioScreen(
    discoveryState: HomeDiscoveryState,
    currentTrack: MusicTrack?,
    recentlyPlayed: List<MusicTrack>,
    onStartPersonalizedRadio: () -> Unit,
    onStartStation: (RadioStation) -> Unit,
    onStartMoodRadio: (MoodCardSpec) -> Unit,
    onStartArtistRadio: (String, String) -> Unit,
    onStartSongRadio: (MusicTrack) -> Unit,
    onDismissError: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current

    val songRadioSeeds = buildList<MusicTrack> {
        currentTrack?.let { add(it) }
        recentlyPlayed.forEach { t -> if (none { existing -> existing.videoId == t.videoId }) add(t) }
    }.take(8)

    val artistSeeds = discoveryState.favouriteArtists

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = SonanceLayoutTokens.mainTabContentPadding(extraTop = 12.dp, extraBottom = 182.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Header
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Default.Radio,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = "Radio",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                }
                Text(
                    text = "Endless stations built from your library & live catalog",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
        }

        // Error banner if radio tuning failed
        if (!discoveryState.radioError.isNullOrBlank()) {
            item {
                FrostedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    cornerRadius = 16.dp,
                    tintColor = colors.danger,
                    tintStrength = 0.14f,
                    selected = true
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = discoveryState.radioError,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissError, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = colors.textSecondary)
                        }
                    }
                }
            }
        }

        // Personalized Radio Hero Card
        item {
            val isTuning = discoveryState.activeRadioLoadingId == "personalized_sonance_radio"
            val heroDarkEnd = lerp(colors.accent, Color(0xFF0F172A), 0.55f)
            val heroMid = lerp(colors.accent, Color(0xFF1E293B), 0.28f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                colors.accent,
                                heroMid,
                                heroDarkEnd
                            )
                        )
                    )
                    .clickable(enabled = !isTuning) {
                        haptics.medium()
                        onStartPersonalizedRadio()
                    }
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "PERSONALIZED RADIO",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Text(
                            text = "Your Sonance Mix",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Text(
                            text = if (artistSeeds.isNotEmpty()) {
                                "Featuring ${artistSeeds.take(3).joinToString(", ") { it.name }} & similar"
                            } else {
                                "Tuned dynamically from your preferred genres & moods"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.86f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color.Black.copy(alpha = 0.34f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (isTuning) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp
                                    )
                                    Text("Tuning...", style = MaterialTheme.typography.labelLarge, color = Color.White)
                                } else {
                                    Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                    Text("Start Radio", style = MaterialTheme.typography.labelLarge, color = Color.White)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.GraphicEq,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }
        }

        // Recently Played Stations
        if (discoveryState.recentStations.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioSectionHeading(
                        title = "Recently Played Stations",
                        subtitle = "Jump right back in"
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(discoveryState.recentStations, key = { "recent_${it.id}" }) { station ->
                            RadioStationSquareCard(
                                station = station,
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

        // Song Radio (seeded from current / recently played songs)
        if (songRadioSeeds.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioSectionHeading(
                        title = "Song Radio",
                        subtitle = "Stations seeded from tracks you played"
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(songRadioSeeds, key = { "song_radio_${it.videoId}" }) { track ->
                            val isLoading = discoveryState.activeRadioLoadingId == "song_${track.videoId}"
                            Column(
                                modifier = Modifier
                                    .width(142.dp)
                                    .clickable(enabled = !isLoading) {
                                        haptics.light()
                                        onStartSongRadio(track)
                                    }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(142.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(colors.surfaceMuted)
                                ) {
                                    TrackArtwork(
                                        imageUrl = track.thumbnailUrl,
                                        contentDescription = track.title,
                                        fallbackIcon = Icons.Default.MusicNote,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(8.dp)
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.65f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isLoading) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                color = Color.White,
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                Icons.Default.Radio,
                                                contentDescription = "Start Song Radio",
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "${track.title} Radio",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.textPrimary,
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
        }

        // Artist Radio & Similar Artists
        if (artistSeeds.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioSectionHeading(
                        title = "Artist Radio & Similar Artists",
                        subtitle = "Built from your top artists"
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(artistSeeds, key = { "artist_${it.name}" }) { artist ->
                            val expectedId = "artist_${artist.name.lowercase().replace(Regex("[^a-z0-9]"), "_")}"
                            val isLoading = discoveryState.activeRadioLoadingId == expectedId
                            Column(
                                modifier = Modifier
                                    .width(104.dp)
                                    .clickable(enabled = !isLoading) {
                                        haptics.light()
                                        onStartArtistRadio(artist.name, artist.artworkUrl)
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(96.dp)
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
                                                modifier = Modifier.size(22.dp),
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
                                Text(
                                    text = "Artist Radio",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textTertiary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Mood Radio
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RadioSectionHeading(
                    title = "Mood Radio",
                    subtitle = "Pick a feeling and let Sonance queue the rest"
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

        // Genre Radio
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RadioSectionHeading(
                    title = "Genre Radio",
                    subtitle = "Live stations across genres"
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(HomeDiscoveryRepository.GENRE_STATIONS, key = { it.id }) { station ->
                        RadioStationSquareCard(
                            station = station,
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
}

@Composable
private fun RadioSectionHeading(title: String, subtitle: String? = null) {
    val colors = SonanceTheme.colors
    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
fun MoodDiscoveryCard(
    mood: MoodCardSpec,
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = SonanceTheme.colors
    val baseColor = Color(mood.colorArgb)
    val icon: ImageVector = when (mood.id) {
        "mood_energy" -> Icons.Default.Bolt
        "mood_relax" -> Icons.Default.SelfImprovement
        "mood_romance" -> Icons.Default.Favorite
        "mood_focus" -> Icons.Default.CenterFocusStrong
        "mood_discover" -> Icons.Default.GraphicEq
        "mood_night" -> Icons.Default.NightsStay
        "mood_workout" -> Icons.Default.FitnessCenter
        else -> Icons.Default.MusicNote
    }

    Column(
        modifier = modifier
            .width(136.dp)
            .clickable(enabled = !isLoading, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(136.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(baseColor, baseColor.copy(alpha = 0.72f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(30.dp),
                    color = Color.White,
                    strokeWidth = 2.5.dp
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = mood.title,
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(52.dp)
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = mood.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
            maxLines = 1
        )
        Text(
            text = mood.subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RadioStationSquareCard(
    station: RadioStation,
    isLoading: Boolean,
    onClick: () -> Unit
) {
    val colors = SonanceTheme.colors
    val base = Color(station.accentArgb)

    Column(
        modifier = Modifier
            .width(142.dp)
            .clickable(enabled = !isLoading, onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(142.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(base.copy(alpha = 0.92f), base.copy(alpha = 0.55f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            if (station.artworkUrl.isNotBlank()) {
                TrackArtwork(
                    imageUrl = station.artworkUrl,
                    contentDescription = station.title,
                    fallbackIcon = Icons.Default.Radio,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))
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
                        modifier = Modifier.size(26.dp),
                        color = Color.White,
                        strokeWidth = 2.5.dp
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = "Play station",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = station.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = station.subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
