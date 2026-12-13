package com.pocketdev.sonance2.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WarningAmber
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
import com.pocketdev.sonance2.data.ImportPlatform
import com.pocketdev.sonance2.data.ImportedTrackMatch
import com.pocketdev.sonance2.data.MatchStatus
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.ParsedPlaylistInput
import com.pocketdev.sonance2.data.SpotifyAuthManager
import com.pocketdev.sonance2.data.SpotifyAuthState
import com.pocketdev.sonance2.player.ImportMatchFilter
import com.pocketdev.sonance2.player.PlaylistImportUiState
import com.pocketdev.sonance2.ui.components.FrostedButton
import com.pocketdev.sonance2.ui.components.FrostedCard
import com.pocketdev.sonance2.ui.components.TrackArtwork
import com.pocketdev.sonance2.ui.components.frostedGlassSurface
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics

@Composable
fun ImportPlaylistScreen(
    state: PlaylistImportUiState,
    spotifyAuthState: SpotifyAuthState,
    spotifyClientId: String,
    backendSpotifyConfigured: Boolean,
    onUrlChanged: (String) -> Unit,
    onFetchPlaylist: () -> Unit,
    onSetMatchFilter: (ImportMatchFilter) -> Unit,
    onSelectAllMatched: () -> Unit,
    onClearAllSelected: () -> Unit,
    onToggleTrackIncluded: (Int) -> Unit,
    onSelectCandidate: (Int, MusicTrack) -> Unit,
    onSearchReplacement: (String) -> Unit,
    onClearReplacementSearch: () -> Unit,
    onImportToLibrary: (String?) -> String?,
    onOpenImportedPlaylist: (String) -> Unit,
    onSaveSpotifyClientId: (String) -> Unit,
    onDisconnectSpotify: () -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current

    var replaceTarget by remember { mutableStateOf<ImportedTrackMatch?>(null) }
    var showSpotifySetup by remember { mutableStateOf(false) }
    var customPlaylistName by remember(state.preview?.playlistName) {
        mutableStateOf(state.preview?.playlistName.orEmpty())
    }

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
                Text("Import Playlist", style = MaterialTheme.typography.headlineMedium, color = colors.textPrimary)
                Text(
                    text = "Transfer Spotify, YouTube & YouTube Music playlists",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            if (state.preview != null) {
                TextButton(onClick = onReset) {
                    Text("New", color = colors.accent)
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 148.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Link Paste & Platform Auto-Detection Card
            item {
                val showInlineValidation = state.urlInput.isNotBlank() && !state.parsedInput.isValid
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, elevated = true) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Playlist URL or ID", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            PlatformPill(
                                parsed = state.parsedInput,
                                hasInput = state.urlInput.isNotBlank()
                            )
                        }

                        OutlinedTextField(
                            value = state.urlInput,
                            onValueChange = onUrlChanged,
                            label = { Text("Spotify URL / ID, or YouTube / YouTube Music URL") },
                            placeholder = { Text("37i9dQZF1DXcBWIGoYBM5M or https://open.spotify.com/playlist/...") },
                            singleLine = true,
                            isError = showInlineValidation,
                            leadingIcon = { Icon(Icons.Default.Link, null, tint = colors.accent) },
                            trailingIcon = {
                                IconButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val clip: ClipData? = cm?.primaryClip
                                    val text = clip?.getItemAt(0)?.text?.toString().orEmpty()
                                    if (text.isNotBlank()) {
                                        haptics.selection()
                                        onUrlChanged(text)
                                    } else {
                                        Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                    }
                                }) {
                                    Icon(Icons.Default.ContentPaste, contentDescription = "Paste", tint = colors.accent)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary,
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = colors.borderMedium,
                                errorBorderColor = colors.danger,
                                focusedLabelColor = colors.accent,
                                unfocusedLabelColor = colors.textSecondary,
                                cursorColor = colors.accent
                            )
                        )

                        if (showInlineValidation && !state.parsedInput.validationError.isNullOrBlank()) {
                            Text(
                                text = state.parsedInput.validationError,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.danger
                            )
                        } else if (state.parsedInput.isValid && state.parsedInput.isBareId) {
                            Text(
                                text = "Detected Spotify playlist ID (${state.parsedInput.playlistId})",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.success
                            )
                        }

                        FrostedButton(
                            onClick = onFetchPlaylist,
                            enabled = !state.isFetching && state.urlInput.isNotBlank() && state.parsedInput.isValid,
                            primary = true,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (state.isFetching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = colors.onAccent,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = state.progressLabel.ifBlank { "Fetching..." },
                                    color = colors.onAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text("Fetch & Match Tracks", color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        if (state.isFetching) {
                            LinearProgressIndicator(
                                progress = { state.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = colors.accent,
                                trackColor = colors.surfaceMuted
                            )
                        }
                    }
                }
            }

            // Single Consolidated Spotify Connection Card
            item {
                val authPromptMessage = when {
                    state.needsSpotifyAuth && !state.errorMessage.isNullOrBlank() -> state.errorMessage
                    !spotifyAuthState.lastError.isNullOrBlank() -> spotifyAuthState.lastError
                    else -> null
                }
                val isAuthHighlighted = state.needsSpotifyAuth && !spotifyAuthState.isConnected

                FrostedCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    tintColor = if (isAuthHighlighted) colors.danger else colors.accent,
                    tintStrength = if (isAuthHighlighted) 0.08f else 0.03f,
                    selected = isAuthHighlighted
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Spotify Connection",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = when {
                                        spotifyAuthState.isConnected ->
                                            "Connected as ${spotifyAuthState.displayName} • Public & private playlists ready"
                                        backendSpotifyConfigured ->
                                            "Public playlists use the configured server proxy; connect Spotify to access private or collaborative playlists."
                                        else ->
                                            "Connect your Spotify account (OAuth PKCE) to import public and private Spotify playlists."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (spotifyAuthState.isConnected) colors.success else colors.textSecondary
                                )
                            }
                            if (spotifyAuthState.isConnected) {
                                Text(
                                    text = "Connected",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.success,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.success.copy(alpha = 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        if (!state.publicPlaylistPreviewTitle.isNullOrBlank() && state.needsSpotifyAuth) {
                            Text(
                                text = "Found public Spotify playlist: \"${state.publicPlaylistPreviewTitle}\"",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (!authPromptMessage.isNullOrBlank()) {
                            Text(
                                text = authPromptMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.danger
                            )
                        }

                        if (spotifyAuthState.isConnected) {
                            FrostedButton(
                                onClick = {
                                    haptics.light()
                                    onDisconnectSpotify()
                                },
                                primary = false,
                                tintColor = colors.danger,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Disconnect Spotify", color = colors.danger, fontWeight = FontWeight.SemiBold)
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FrostedButton(
                                    onClick = {
                                        SpotifyAuthManager.clearError()
                                        if (SpotifyAuthManager.isValidClientId(spotifyClientId)) {
                                            val intent = SpotifyAuthManager.buildAuthorizeIntent(spotifyClientId)
                                            if (intent != null) {
                                                context.startActivity(intent)
                                            } else {
                                                showSpotifySetup = true
                                            }
                                        } else {
                                            showSpotifySetup = true
                                        }
                                    },
                                    primary = true,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Connect Spotify", color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                                }
                                if (spotifyClientId.isNotBlank()) {
                                    TextButton(onClick = { showSpotifySetup = true }) {
                                        Text("Client ID", color = colors.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Non-auth Error Banner (never duplicates Spotify Connect controls)
            if (!state.errorMessage.isNullOrBlank() && !state.needsSpotifyAuth) {
                item {
                    FrostedCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 18.dp,
                        tintColor = colors.danger,
                        tintStrength = 0.08f,
                        selected = true
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Default.ErrorOutline, null, tint = colors.danger)
                            Text(state.errorMessage, style = MaterialTheme.typography.bodySmall, color = colors.textPrimary)
                        }
                    }
                }
            }

            // Empty / Supported Formats Guide before first fetch
            if (state.preview == null && !state.isFetching) {
                item {
                    FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Supported Formats", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                            Text(
                                text = "• Spotify playlist URL (open.spotify.com/playlist/...)\n" +
                                    "• Spotify playlist ID (22-character ID, e.g. 37i9dQZF1DXcBWIGoYBM5M)\n" +
                                    "• YouTube playlist URL (youtube.com/playlist?list=...)\n" +
                                    "• YouTube Music playlist URL (music.youtube.com/playlist?list=...)",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            }

            // Preview & Match Review
            state.preview?.let { preview ->
                val matchedCount = preview.matchedCount
                val ambiguousCount = preview.ambiguousCount
                val unmatchedCount = preview.unmatchedCount
                val unavailableCount = preview.unavailableCount
                val duplicateCount = preview.duplicateCount
                val includedCount = preview.matches.count { it.isIncluded && it.selectedMatch != null }
                val filteredMatches = when (state.matchFilter) {
                    ImportMatchFilter.ALL -> preview.matches
                    ImportMatchFilter.MATCHED -> preview.matches.filter { it.status == MatchStatus.MATCHED }
                    ImportMatchFilter.REVIEW -> preview.matches.filter { it.status == MatchStatus.AMBIGUOUS }
                    ImportMatchFilter.UNMATCHED -> preview.matches.filter { it.status == MatchStatus.UNMATCHED }
                    ImportMatchFilter.ISSUES -> preview.matches.filter {
                        it.status == MatchStatus.UNAVAILABLE || it.status == MatchStatus.DUPLICATE
                    }
                }

                item {
                    FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, elevated = true) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TrackArtwork(
                                    imageUrl = preview.coverUrl,
                                    contentDescription = preview.playlistName,
                                    fallbackIcon = Icons.Default.LibraryMusic,
                                    iconTint = colors.accent,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.surfaceMuted)
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(preview.playlistName, style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                                    Text(
                                        text = listOfNotNull(
                                            preview.platform.label,
                                            preview.ownerName.takeIf { it.isNotBlank() },
                                            "${preview.matches.size} tracks"
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "$matchedCount matched • $ambiguousCount ambiguous • $unmatchedCount unmatched • $unavailableCount unavail • $duplicateCount dup",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.accent
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = customPlaylistName,
                                onValueChange = { customPlaylistName = it },
                                label = { Text("Local playlist name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = colors.textPrimary,
                                    unfocusedTextColor = colors.textPrimary,
                                    focusedBorderColor = colors.accent,
                                    unfocusedBorderColor = colors.borderMedium
                                )
                            )

                            if (state.importedPlaylistId != null) {
                                val missingTotal = unmatchedCount + unavailableCount + ambiguousCount
                                val summaryText = if (missingTotal == 0 && state.importedTrackCount == preview.matches.size - duplicateCount) {
                                    "Transfer complete: imported ${state.importedTrackCount} of ${preview.matches.size} source tracks into \"${customPlaylistName.ifBlank { preview.playlistName }}\" ($duplicateCount duplicates excluded)."
                                } else {
                                    "Partial transfer: imported ${state.importedTrackCount} of ${preview.matches.size} tracks ($unmatchedCount unmatched, $ambiguousCount ambiguous, $unavailableCount unavailable, $duplicateCount duplicate). Original Spotify playlist was not modified."
                                }
                                Text(
                                    text = summaryText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (missingTotal == 0) colors.success else colors.accent,
                                    fontWeight = FontWeight.Medium
                                )
                                FrostedButton(
                                    onClick = { onOpenImportedPlaylist(state.importedPlaylistId) },
                                    primary = true,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Check, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open Imported Playlist in Library", color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                                }
                            } else {
                                FrostedButton(
                                    onClick = {
                                        val createdId = onImportToLibrary(customPlaylistName)
                                        if (createdId != null) {
                                            Toast.makeText(context, "Imported $includedCount tracks!", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    enabled = includedCount > 0,
                                    primary = true,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Import $includedCount Selected Tracks",
                                        color = colors.onAccent,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(onClick = onSelectAllMatched, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Text("Select matched", color = colors.accent, style = MaterialTheme.typography.labelMedium)
                                }
                                TextButton(onClick = onClearAllSelected, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                    Text("Clear selection", color = colors.textSecondary, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ImportMatchFilter.entries.forEach { filter ->
                            val selected = state.matchFilter == filter
                            val count = when (filter) {
                                ImportMatchFilter.ALL -> preview.matches.size
                                ImportMatchFilter.MATCHED -> matchedCount
                                ImportMatchFilter.REVIEW -> ambiguousCount
                                ImportMatchFilter.UNMATCHED -> unmatchedCount
                                ImportMatchFilter.ISSUES -> unavailableCount + duplicateCount
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .frostedGlassSurface(
                                        shape = RoundedCornerShape(10.dp),
                                        tintColor = if (selected) colors.accent else colors.accentSoft,
                                        tintStrength = if (selected) 0.12f else 0.02f,
                                        selected = selected,
                                        elevation = 0.dp
                                    )
                                    .clickable {
                                        haptics.selection()
                                        onSetMatchFilter(filter)
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${filter.label} ($count)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) colors.accent else colors.textSecondary,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (filteredMatches.isEmpty()) {
                    item {
                        FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                            Text(
                                text = "No tracks in the \"${state.matchFilter.label}\" filter.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = filteredMatches,
                        key = { _, m -> "imp_${m.source.index}" }
                    ) { _, match ->
                        ImportMatchRow(
                            position = match.source.index + 1,
                            match = match,
                            onToggleInclude = { onToggleTrackIncluded(match.source.index) },
                            onOpenReplace = {
                                onClearReplacementSearch()
                                replaceTarget = match
                            }
                        )
                    }
                }
            }
        }
    }

    replaceTarget?.let { target ->
        ManualReplaceTrackDialog(
            match = target,
            searchResults = state.replacementResults,
            isSearching = state.isSearchingReplacement,
            onSearch = onSearchReplacement,
            onPick = { track ->
                haptics.selection()
                onSelectCandidate(target.source.index, track)
                replaceTarget = null
            },
            onDismiss = { replaceTarget = null }
        )
    }

    if (showSpotifySetup) {
        SpotifyConnectDialog(
            initialClientId = spotifyClientId,
            onConnect = { cid ->
                onSaveSpotifyClientId(cid)
                val intent = SpotifyAuthManager.buildAuthorizeIntent(cid)
                if (intent != null) {
                    showSpotifySetup = false
                    context.startActivity(intent)
                } else {
                    Toast.makeText(context, "Enter a valid Spotify App Client ID", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showSpotifySetup = false }
        )
    }
}

@Composable
private fun PlatformPill(
    parsed: ParsedPlaylistInput,
    hasInput: Boolean
) {
    val colors = SonanceTheme.colors
    val label = when {
        !hasInput -> "Auto-detect"
        parsed.isValid && parsed.isBareId -> "Spotify ID"
        parsed.isValid -> parsed.platform.label
        else -> "Invalid link or ID"
    }
    val pillColor = when {
        !hasInput -> colors.textTertiary
        parsed.isValid -> colors.accent
        else -> colors.danger
    }
    val bgColor = when {
        !hasInput -> colors.surfaceMuted
        parsed.isValid -> colors.accent.copy(alpha = 0.14f)
        else -> colors.danger.copy(alpha = 0.14f)
    }
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = pillColor,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
private fun ImportMatchRow(
    position: Int,
    match: ImportedTrackMatch,
    onToggleInclude: () -> Unit,
    onOpenReplace: () -> Unit
) {
    val colors = SonanceTheme.colors
    val statusColor = when (match.status) {
        MatchStatus.MATCHED -> colors.success
        MatchStatus.AMBIGUOUS -> colors.accent
        MatchStatus.UNMATCHED -> colors.danger
        MatchStatus.UNAVAILABLE -> colors.danger
        MatchStatus.DUPLICATE -> colors.textTertiary
    }
    val statusIcon = when (match.status) {
        MatchStatus.MATCHED -> Icons.Default.CheckCircle
        MatchStatus.AMBIGUOUS -> Icons.AutoMirrored.Filled.HelpOutline
        MatchStatus.UNMATCHED -> Icons.Default.WarningAmber
        MatchStatus.UNAVAILABLE -> Icons.Default.Block
        MatchStatus.DUPLICATE -> Icons.Default.ContentCopy
    }

    FrostedCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        tintColor = if (match.isIncluded) colors.accentSoft else colors.danger,
        tintStrength = if (match.isIncluded) 0.04f else 0.06f
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = match.isIncluded && match.selectedMatch != null,
                    onCheckedChange = { onToggleInclude() },
                    enabled = match.selectedMatch != null,
                    colors = CheckboxDefaults.colors(checkedColor = colors.accent)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$position. ${match.source.title}",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = match.source.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(statusColor.copy(alpha = 0.14f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Icon(statusIcon, null, tint = statusColor, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (match.selectedMatch != null && match.confidence != null) {
                            "${match.status.label} ${(match.confidence * 100).toInt()}%"
                        } else {
                            match.status.label
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = match.selectedMatch?.let { "Catalog: ${it.title} — ${it.artist}" }
                        ?: match.statusNote
                        ?: "No automatic match found in catalog",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onOpenReplace, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(Icons.Default.SwapHoriz, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (match.selectedMatch == null) "Match" else "Replace",
                        color = colors.accent,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun ManualReplaceTrackDialog(
    match: ImportedTrackMatch,
    searchResults: List<MusicTrack>,
    isSearching: Boolean,
    onSearch: (String) -> Unit,
    onPick: (MusicTrack) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = SonanceTheme.colors
    var query by remember(match.source.index) {
        mutableStateOf("${match.source.artist} ${match.source.title}")
    }
    val displayed = if (searchResults.isNotEmpty()) searchResults else match.alternatives

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = {
            Text(
                text = "Replace: ${match.source.title}",
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        label = { Text("Search catalog") }
                    )
                    IconButton(onClick = { onSearch(query) }) {
                        Icon(Icons.Default.Search, contentDescription = "Search", tint = colors.accent)
                    }
                }
                if (isSearching) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.accent)
                }
                LazyColumn(
                    modifier = Modifier.heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(displayed, key = { it.videoId }) { candidate ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .frostedGlassSurface(shape = RoundedCornerShape(12.dp), elevation = 1.dp)
                                .clickable { onPick(candidate) }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackArtwork(
                                imageUrl = candidate.thumbnailUrl,
                                contentDescription = candidate.title,
                                fallbackIcon = Icons.Default.MusicNote,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.surfaceMuted)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(candidate.title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${candidate.artist} • ${candidate.duration}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = colors.textSecondary)
            }
        }
    )
}

@Composable
private fun SpotifyConnectDialog(
    initialClientId: String,
    onConnect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = SonanceTheme.colors
    var clientId by remember(initialClientId) { mutableStateOf(initialClientId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = { Text("Connect Spotify (OAuth PKCE)", color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Uses official Spotify OAuth 2.0 PKCE with redirect URI:\nsonance2://spotify-callback\n\nEnter your Spotify App Client ID (no secret required):",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                OutlinedTextField(
                    value = clientId,
                    onValueChange = { clientId = it },
                    label = { Text("Spotify Client ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConnect(clientId) },
                enabled = SpotifyAuthManager.isValidClientId(clientId)
            ) {
                Text("Authorize", color = colors.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textSecondary)
            }
        }
    )
}
