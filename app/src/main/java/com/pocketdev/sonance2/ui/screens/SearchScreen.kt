package com.pocketdev.sonance2.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.player.SearchSourceFilter
import com.pocketdev.sonance2.player.SearchState
import com.pocketdev.sonance2.ui.components.FrostedButton
import com.pocketdev.sonance2.ui.components.FrostedCard
import com.pocketdev.sonance2.ui.components.SkeletonTrackList
import com.pocketdev.sonance2.ui.components.TrackRow
import com.pocketdev.sonance2.ui.components.TrackSourceBadge
import com.pocketdev.sonance2.ui.components.frostedGlassSurface
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics

@Composable
fun SearchScreen(
    searchState: SearchState,
    currentTrackId: String?,
    favoriteIds: Set<String>,
    onQueryChanged: (String) -> Unit,
    onSearch: () -> Unit,
    onSelectFilter: (SearchSourceFilter) -> Unit,
    onClearQuery: () -> Unit,
    onDismissError: () -> Unit,
    onRecentSearchClick: (String) -> Unit,
    onRemoveRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onTrackClick: (List<MusicTrack>, Int) -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onPlayNext: (MusicTrack) -> Unit,
    onAddToQueue: (MusicTrack) -> Unit,
    onOpenRingtoneEditor: (MusicTrack) -> Unit,
    onBack: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val focusManager = LocalFocusManager.current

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
                text = "Search",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
        }

        // Unified search input (Local Music + YouTube)
        FrostedCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            cornerRadius = 16.dp,
            elevation = 3.dp
        ) {
            TextField(
                value = searchState.query,
                onValueChange = onQueryChanged,
                modifier = Modifier.fillMaxWidth(),
                placeholder = {
                    Text("Search local music & YouTube...", color = colors.textTertiary)
                },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null, tint = colors.accent)
                },
                trailingIcon = {
                    if (searchState.query.isNotEmpty()) {
                        IconButton(onClick = {
                            haptics.light()
                            onClearQuery()
                        }) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Clear search",
                                tint = colors.textSecondary
                            )
                        }
                    }
                },
                colors = TextFieldDefaults.colors(
                    focusedTextColor = colors.textPrimary,
                    unfocusedTextColor = colors.textPrimary,
                    cursorColor = colors.accent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    haptics.light()
                    onSearch()
                    focusManager.clearFocus()
                })
            )
        }

        // Source filter bar: All (default), Local, YouTube — never clears search query
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SearchSourceFilter.entries.forEach { filter ->
                val selected = searchState.sourceFilter == filter
                val countSuffix = if (searchState.hasSearched) {
                    when (filter) {
                        SearchSourceFilter.ALL -> " (${searchState.localResults.size + searchState.youtubeResults.size})"
                        SearchSourceFilter.LOCAL -> " (${searchState.localResults.size})"
                        SearchSourceFilter.YOUTUBE -> " (${searchState.youtubeResults.size})"
                    }
                } else {
                    ""
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .frostedGlassSurface(
                            shape = RoundedCornerShape(12.dp),
                            tintColor = if (selected) colors.accent else colors.accentSoft,
                            tintStrength = if (selected) 0.16f else 0.03f,
                            selected = selected,
                            elevation = if (selected) 3.dp else 1.dp
                        )
                        .clickable {
                            haptics.light()
                            onSelectFilter(filter)
                        }
                        .padding(vertical = 8.dp, horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${filter.label}$countSuffix",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) colors.accent else colors.textSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        when {
            !searchState.hasSearched && searchState.query.isBlank() -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = 180.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (searchState.recentSearches.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recent searches",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.textSecondary
                                )
                                TextButton(onClick = {
                                    haptics.light()
                                    onClearRecentSearches()
                                }) {
                                    Text("Clear", color = colors.accent, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }

                        itemsIndexed(
                            items = searchState.recentSearches,
                            key = { _, q -> "recent_$q" }
                        ) { _, query ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .frostedGlassSurface(
                                        shape = RoundedCornerShape(14.dp),
                                        elevation = 2.dp
                                    )
                                    .clickable {
                                        haptics.light()
                                        focusManager.clearFocus()
                                        onRecentSearchClick(query)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.History,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = query,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        haptics.light()
                                        onRemoveRecentSearch(query)
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Remove",
                                        tint = colors.textTertiary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 56.dp, start = 16.dp, end = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "Search local music & YouTube together",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = colors.textPrimary
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "Local files & offline downloads appear instantly, even offline.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // First load skeleton ONLY when no local results exist and YouTube is loading
            searchState.isSearchingYoutube &&
                searchState.visibleLocalResults.isEmpty() &&
                searchState.visibleYoutubeResults.isEmpty() -> {
                SkeletonTrackList(
                    count = 7,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp)
                )
            }

            // Empty results across active filter(s) and no pending YouTube search or error
            searchState.totalVisibleCount == 0 &&
                !searchState.isSearchingYoutube &&
                (searchState.sourceFilter == SearchSourceFilter.LOCAL || searchState.youtubeErrorMessage.isNullOrBlank()) -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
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
                            Text(
                                text = when (searchState.sourceFilter) {
                                    SearchSourceFilter.LOCAL -> "No local tracks match \"${searchState.query}\""
                                    SearchSourceFilter.YOUTUBE -> "No YouTube results for \"${searchState.query}\""
                                    SearchSourceFilter.ALL -> "No results found for \"${searchState.query}\""
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = when (searchState.sourceFilter) {
                                    SearchSourceFilter.LOCAL ->
                                        "Try switching to All or YouTube, or download open-license audio to your device."
                                    SearchSourceFilter.YOUTUBE ->
                                        "Try another keyword or switch to All to include local files."
                                    SearchSourceFilter.ALL ->
                                        "Try a different song title, artist, or album name."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (searchState.sourceFilter != SearchSourceFilter.ALL) {
                                    FrostedButton(
                                        onClick = { onSelectFilter(SearchSourceFilter.ALL) },
                                        cornerRadius = 14.dp
                                    ) {
                                        Text("Show All", color = colors.textPrimary)
                                    }
                                }
                                if (searchState.sourceFilter != SearchSourceFilter.LOCAL) {
                                    FrostedButton(
                                        onClick = onSearch,
                                        primary = true,
                                        cornerRadius = 14.dp
                                    ) {
                                        Icon(Icons.Default.Refresh, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Retry", color = colors.onAccent)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Unified grouped results list: Local Music first (immediate/offline), YouTube second
            else -> {
                val visibleLocal = searchState.visibleLocalResults
                val visibleYoutube = searchState.visibleYoutubeResults

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = 180.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // GROUP 1: LOCAL MUSIC
                    if (searchState.sourceFilter != SearchSourceFilter.YOUTUBE && visibleLocal.isNotEmpty()) {
                        item(key = "header_local") {
                            SearchGroupHeader(
                                title = "Local Music",
                                countLabel = "${visibleLocal.size} on device",
                                isLocal = true
                            )
                        }
                        itemsIndexed(
                            items = visibleLocal,
                            key = { idx, track -> "local_${track.videoId}_${track.localUri}_$idx" }
                        ) { index, track ->
                            TrackRow(
                                track = track,
                                isPlayingCurrent = track.videoId == currentTrackId,
                                isFavorite = track.videoId in favoriteIds,
                                onClick = { onTrackClick(visibleLocal, index) },
                                onToggleFavorite = { onToggleFavorite(track) },
                                onAddToPlaylist = { onAddToPlaylist(track) },
                                onPlayNext = { onPlayNext(track) },
                                onAddToQueue = { onAddToQueue(track) },
                                onOpenRingtoneEditor = { onOpenRingtoneEditor(track) },
                                showSourceBadge = true
                            )
                        }
                    }

                    // GROUP 2: YOUTUBE MUSIC
                    if (searchState.sourceFilter != SearchSourceFilter.LOCAL) {
                        val showYoutubeSection = searchState.isSearchingYoutube ||
                            visibleYoutube.isNotEmpty() ||
                            !searchState.youtubeErrorMessage.isNullOrBlank()

                        if (showYoutubeSection) {
                            item(key = "header_youtube") {
                                if (visibleLocal.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                }
                                SearchGroupHeader(
                                    title = "YouTube Music",
                                    countLabel = when {
                                        searchState.isSearchingYoutube -> "Searching..."
                                        !searchState.youtubeErrorMessage.isNullOrBlank() -> "Unavailable"
                                        else -> "${visibleYoutube.size} tracks"
                                    },
                                    isLocal = false
                                )
                            }
                        }

                        if (searchState.isSearchingYoutube) {
                            item(key = "youtube_loading") {
                                FrostedCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 14.dp
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp)
                                    ) {
                                        Text(
                                            text = "Searching YouTube catalog...",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textSecondary
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        LinearProgressIndicator(
                                            modifier = Modifier.fillMaxWidth(),
                                            color = colors.accent,
                                            trackColor = colors.surfaceMuted
                                        )
                                    }
                                }
                            }
                        }

                        if (!searchState.youtubeErrorMessage.isNullOrBlank()) {
                            item(key = "youtube_error") {
                                FrostedCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    cornerRadius = 16.dp,
                                    tintColor = colors.danger,
                                    tintStrength = 0.10f,
                                    selected = true
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.CloudOff,
                                            contentDescription = null,
                                            tint = colors.danger,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "YouTube Search Unavailable",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = colors.textPrimary
                                            )
                                            Text(
                                                text = searchState.youtubeErrorMessage +
                                                    if (visibleLocal.isNotEmpty()) " Local matches above remain playable offline." else "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.textSecondary
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                haptics.light()
                                                onSearch()
                                            },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(Icons.Default.Refresh, contentDescription = "Retry", tint = colors.accent)
                                        }
                                        IconButton(
                                            onClick = onDismissError,
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = colors.textSecondary)
                                        }
                                    }
                                }
                            }
                        }

                        if (visibleYoutube.isNotEmpty()) {
                            itemsIndexed(
                                items = visibleYoutube,
                                key = { idx, track -> "yt_${track.videoId}_$idx" }
                            ) { index, track ->
                                TrackRow(
                                    track = track,
                                    isPlayingCurrent = track.videoId == currentTrackId,
                                    isFavorite = track.videoId in favoriteIds,
                                    onClick = { onTrackClick(visibleYoutube, index) },
                                    onToggleFavorite = { onToggleFavorite(track) },
                                    onAddToPlaylist = { onAddToPlaylist(track) },
                                    onPlayNext = { onPlayNext(track) },
                                    onAddToQueue = { onAddToQueue(track) },
                                    showSourceBadge = true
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
private fun SearchGroupHeader(
    title: String,
    countLabel: String,
    isLocal: Boolean
) {
    val colors = SonanceTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = if (isLocal) Icons.Default.PhoneAndroid else Icons.Default.PlayCircleOutline,
            contentDescription = null,
            tint = if (isLocal) colors.success else colors.accent,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary
        )
        TrackSourceBadge(isLocal = isLocal)
        Spacer(Modifier.weight(1f))
        Text(
            text = countLabel,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textTertiary
        )
    }
}
