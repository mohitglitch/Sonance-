package com.pocketdev.sonance2.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.data.ActivityBucket
import com.pocketdev.sonance2.data.CapsuleTimeFilter
import com.pocketdev.sonance2.data.ListeningSource
import com.pocketdev.sonance2.data.SpotifyAuthState
import com.pocketdev.sonance2.player.SoundCapsuleUiState
import com.pocketdev.sonance2.ui.components.FrostedButton
import com.pocketdev.sonance2.ui.components.FrostedCard
import com.pocketdev.sonance2.ui.components.TrackArtwork
import com.pocketdev.sonance2.ui.components.frostedGlassSurface
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SoundCapsuleScreen(
    state: SoundCapsuleUiState,
    spotifyAuthState: SpotifyAuthState,
    onSelectFilter: (CapsuleTimeFilter) -> Unit,
    onToggleIncludeSpotify: (Boolean) -> Unit,
    onSyncSpotifyHistory: () -> Unit,
    onBack: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val snap = state.snapshot

    BackHandler(onBack = onBack)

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
                Text(
                    text = "Sound Capsule",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary
                )
                Text(
                    text = "Your real listening statistics & trends",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Time Filters
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CapsuleTimeFilter.entries.forEach { filter ->
                        val selected = state.selectedFilter == filter
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .frostedGlassSurface(
                                    shape = RoundedCornerShape(12.dp),
                                    tintColor = if (selected) colors.accent else colors.accentSoft,
                                    tintStrength = if (selected) 0.16f else 0.03f,
                                    selected = selected,
                                    elevation = if (selected) 3.dp else 0.dp
                                )
                                .clickable {
                                    haptics.selection()
                                    onSelectFilter(filter)
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) colors.accent else colors.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Summary KPI Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CapsuleStatCard(
                        label = "Listening Time",
                        value = formatListeningDuration(snap.totalListenedMs),
                        sub = "${snap.totalPlays} verified plays",
                        modifier = Modifier.weight(1f)
                    )
                    CapsuleStatCard(
                        label = "Active Streak",
                        value = "${snap.currentStreakDays}d",
                        sub = "Best: ${snap.longestStreakDays} days",
                        icon = Icons.Default.LocalFireDepartment,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Data Source Breakdown + Authorized Spotify Sync
            item {
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Data Sources",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "Tracked in Sonance: ${snap.localPlays} • Synced from Spotify: ${snap.spotifySyncedPlays}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                            }
                            if (spotifyAuthState.isConnected) {
                                FrostedButton(
                                    onClick = onSyncSpotifyHistory,
                                    enabled = !state.isSyncingSpotify,
                                    primary = false,
                                    cornerRadius = 12.dp
                                ) {
                                    Icon(Icons.Default.Sync, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = if (state.isSyncingSpotify) "Syncing" else "Sync",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.textPrimary
                                    )
                                }
                            }
                        }
                        if (snap.spotifySyncedPlays > 0) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Include synced Spotify history",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                                Switch(
                                    checked = state.includeSpotifySynced,
                                    onCheckedChange = {
                                        haptics.selection()
                                        onToggleIncludeSpotify(it)
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = colors.onAccent,
                                        checkedTrackColor = colors.accent
                                    )
                                )
                            }
                        }
                        state.syncMessage?.let { msg ->
                            Text(msg, style = MaterialTheme.typography.bodySmall, color = colors.accent)
                        }
                    }
                }
            }

            // Empty state when no real plays exist yet
            if (snap.totalPlays == 0) {
                item {
                    FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, elevated = true) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.GraphicEq, null, tint = colors.accent, modifier = Modifier.size(36.dp))
                            Text(
                                text = "No plays recorded for ${state.selectedFilter.label.lowercase()}",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Sonance counts a play only after meaningful listening (20s or 40% of a track). Play songs to build real stats here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                // Smart Insights
                if (snap.insights.isNotEmpty()) {
                    item {
                        FrostedCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 18.dp,
                            tintColor = colors.accent,
                            tintStrength = 0.08f
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.AutoAwesome, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Listening Insights", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                                }
                                snap.insights.forEach { line ->
                                    Text(
                                        text = "• $line",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                // Activity Chart
                item {
                    FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, elevated = true) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Listening Activity (${state.selectedFilter.label})",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                            ActivityBarChart(buckets = snap.activityBuckets)
                        }
                    }
                }

                // Genre Distribution
                if (snap.genreDistribution.isNotEmpty()) {
                    item {
                        FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text("Genre Distribution", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                                snap.genreDistribution.forEach { g ->
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(g.genre, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                                            Text(
                                                text = "${(g.fraction * 100).toInt()}% (${g.playCount})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.accent
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { g.fraction.coerceIn(0f, 1f) },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(6.dp)
                                                .clip(RoundedCornerShape(3.dp)),
                                            color = colors.accent,
                                            trackColor = colors.surfaceMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Top 10 Artists
                if (snap.topArtists.isNotEmpty()) {
                    item {
                        Text(
                            text = "Top Artists",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                    }
                    itemsIndexed(snap.topArtists, key = { idx, a -> "art_${idx}_${a.artist}" }) { idx, artist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .frostedGlassSurface(shape = RoundedCornerShape(16.dp), elevation = 2.dp)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(colors.accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "#${idx + 1}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.accent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(artist.artist, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = "${artist.playCount} plays • ${artist.uniqueSongs} songs • ${formatListeningDuration(artist.totalMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                            }
                            Icon(Icons.Default.Person, null, tint = colors.textTertiary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Top 10 Songs
                if (snap.topSongs.isNotEmpty()) {
                    item {
                        Text(
                            text = "Top Songs",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                    }
                    itemsIndexed(snap.topSongs, key = { idx, s -> "song_${idx}_${s.title}_${s.artist}" }) { idx, song ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .frostedGlassSurface(shape = RoundedCornerShape(16.dp), elevation = 2.dp)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.accent,
                                modifier = Modifier.width(26.dp),
                                textAlign = TextAlign.Center
                            )
                            TrackArtwork(
                                imageUrl = song.thumbnailUrl,
                                contentDescription = song.title,
                                fallbackIcon = Icons.Default.MusicNote,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surfaceMuted)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(song.title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(song.artist, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                text = "${song.playCount}x",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.accent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Favourite Albums
                if (snap.favoriteAlbums.isNotEmpty()) {
                    item {
                        Text("Favourite Albums", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    }
                    itemsIndexed(snap.favoriteAlbums, key = { idx, al -> "alb_${idx}_${al.album}" }) { _, album ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .frostedGlassSurface(shape = RoundedCornerShape(16.dp), elevation = 2.dp)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackArtwork(
                                imageUrl = album.thumbnailUrl,
                                contentDescription = album.album,
                                fallbackIcon = Icons.Default.Album,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surfaceMuted)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(album.album, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${album.artist} • ${album.playCount} plays", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            }
                        }
                    }
                }

                // Listening Timeline
                if (snap.recentHistory.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.History, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Listening Timeline", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        }
                    }
                    itemsIndexed(snap.recentHistory.take(15), key = { _, ev -> ev.id }) { _, ev ->
                        val timeText = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(ev.timestampMs))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .frostedGlassSurface(shape = RoundedCornerShape(14.dp), elevation = 1.dp)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ev.title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${ev.artist} • $timeText", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                text = if (ev.source == ListeningSource.SPOTIFY_SYNCED) "Spotify" else "Local",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (ev.source == ListeningSource.SPOTIFY_SYNCED) colors.success else colors.accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.surfaceMuted)
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Milestones
            item {
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.EmojiEvents, null, tint = colors.accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Personal Milestones", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        }
                        snap.milestones.forEach { m ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Verified,
                                    contentDescription = null,
                                    tint = if (m.achieved) colors.success else colors.textTertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = m.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (m.achieved) colors.textPrimary else colors.textSecondary
                                    )
                                    Text(m.subtitle, style = MaterialTheme.typography.bodySmall, color = colors.textTertiary)
                                }
                                Text(
                                    text = if (m.achieved) "Unlocked" else "Locked",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (m.achieved) colors.success else colors.textTertiary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CapsuleStatCard(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    val colors = SonanceTheme.colors
    FrostedCard(modifier = modifier, cornerRadius = 18.dp, elevated = true) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(icon, null, tint = colors.accent, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(label, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            }
            Text(value, style = MaterialTheme.typography.headlineMedium, color = colors.textPrimary, fontWeight = FontWeight.Bold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = colors.accent)
        }
    }
}

@Composable
private fun ActivityBarChart(buckets: List<ActivityBucket>) {
    val colors = SonanceTheme.colors
    val maxMinutes = (buckets.maxOfOrNull { it.minutes } ?: 1).coerceAtLeast(1)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
        ) {
            if (buckets.isEmpty()) return@Canvas
            val barSlot = size.width / buckets.size
            val barWidth = (barSlot * 0.56f).coerceAtLeast(10f)
            buckets.forEachIndexed { idx, bucket ->
                val ratio = (bucket.minutes.toFloat() / maxMinutes.toFloat()).coerceIn(0f, 1f)
                val barHeight = (size.height - 8f) * ratio.coerceAtLeast(if (bucket.playCount > 0) 0.10f else 0.04f)
                val x = idx * barSlot + (barSlot - barWidth) / 2f
                val y = size.height - barHeight
                drawRoundRect(
                    color = if (bucket.playCount > 0) colors.accent else colors.surfaceMuted,
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(10f, 10f)
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            buckets.forEach { bucket ->
                Text(
                    text = bucket.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
            }
        }
    }
}

private fun formatListeningDuration(ms: Long): String {
    val totalMin = (ms / 60_000L).toInt()
    val hours = totalMin / 60
    val mins = totalMin % 60
    return if (hours > 0) "${hours}h ${mins}m" else "${mins}m"
}
