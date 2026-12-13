package com.pocketdev.sonance2.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.data.AiEngineMode
import com.pocketdev.sonance2.data.AiGeneratedTrack
import com.pocketdev.sonance2.data.AppSettings
import com.pocketdev.sonance2.data.CloudAiStatus
import com.pocketdev.sonance2.data.CloudAiUiState
import com.pocketdev.sonance2.data.CredentialPresenceState
import com.pocketdev.sonance2.data.LocalAiModelManager
import com.pocketdev.sonance2.data.LocalAiStatus
import com.pocketdev.sonance2.data.LocalAiUiState
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.OpenRouterClient
import com.pocketdev.sonance2.data.PlaylistGenerationSource
import com.pocketdev.sonance2.player.AiPlaylistUiState
import com.pocketdev.sonance2.ui.components.FrostedButton
import com.pocketdev.sonance2.ui.components.FrostedCard
import com.pocketdev.sonance2.ui.components.PlaylistNameDialog
import com.pocketdev.sonance2.ui.components.SkeletonTrackList
import com.pocketdev.sonance2.ui.components.TrackArtwork
import com.pocketdev.sonance2.ui.components.frostedGlassSurface
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics
import kotlin.math.roundToInt

private val AI_MOODS = listOf(
    "Happy", "Sad", "Melancholic", "Energetic", "Relaxed",
    "Romantic", "Nostalgic", "Focus", "Late Night"
)

private val AI_ACTIVITIES = listOf(
    "Gym", "Studying", "Working", "Driving",
    "Walking", "Sleeping", "Gaming", "Travelling"
)

private val AI_GENRES = listOf(
    "Lo-Fi", "Pop", "Hip-Hop", "Rock", "Electronic",
    "Jazz", "R&B", "Indie", "Ambient", "Classical", "Synthwave", "Acoustic"
)

private val AI_LANGUAGES = listOf("Any", "English", "Hindi", "Spanish", "Japanese", "Korean", "French", "Instrumental")
private val AI_DECADES = listOf("Any", "2020s", "2010s", "2000s", "1990s", "1980s", "1970s", "Classic")
private val AI_BPM_RANGES = listOf("Any", "60-85 BPM", "85-115 BPM", "115-135 BPM", "135+ BPM")
private val AI_DURATIONS = listOf(15, 30, 45, 60, 90)

private val NATURAL_PROMPT_EXAMPLES = listOf(
    "Rainy Night Indie (45m)" to "Create a 45-minute dreamy indie playlist for a rainy night with nostalgic vocals.",
    "Gym Phonk" to "Make a high-energy phonk playlist for the gym.",
    "Tame Impala Currents" to "Give me music similar to Tame Impala's Currents with dreamy synths.",
    "EN + HI Late Night" to "Melancholic late-night drive with English and Hindi indie songs."
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiPlaylistScreen(
    state: AiPlaylistUiState,
    settings: AppSettings,
    localAiState: LocalAiUiState,
    cloudAiState: CloudAiUiState,
    credentialState: CredentialPresenceState,
    currentTrackId: String?,
    onSelectEngine: (AiEngineMode) -> Unit,
    onSelectLocalVariant: (String) -> Unit,
    onDownloadLocalModel: () -> Unit,
    onCancelLocalDownload: () -> Unit,
    onDeleteLocalModel: () -> Unit,
    onUnloadLocalModel: () -> Unit,
    onSaveOpenRouterKey: (String) -> Unit,
    onClearOpenRouterKey: () -> Unit,
    onSelectOpenRouterModel: (String) -> Unit,
    onRefreshOpenRouterModels: () -> Unit,
    onToggleMood: (String) -> Unit,
    onCustomMoodChanged: (String) -> Unit,
    onSelectActivity: (String) -> Unit,
    onToggleGenre: (String) -> Unit,
    onFavoriteArtistsChanged: (String) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onSelectDecade: (String) -> Unit,
    onEnergyChanged: (Float) -> Unit,
    onSelectBpmRange: (String) -> Unit,
    onSelectDuration: (Int) -> Unit,
    onExplicitChanged: (Boolean) -> Unit,
    onAvoidRecentChanged: (Boolean) -> Unit,
    onNaturalPromptChanged: (String) -> Unit,
    onRefinementPromptChanged: (String) -> Unit,
    onApplyNaturalExample: (String) -> Unit,
    onGenerate: (AiEngineMode?) -> Unit,
    onCancelGeneration: () -> Unit,
    onRegeneratePlaylist: () -> Unit,
    onRefine: () -> Unit,
    onRegenerateTrack: (Int) -> Unit,
    onRemoveTrack: (Int) -> Unit,
    onMoveTrack: (Int, Int) -> Unit,
    onRenameGenerated: (String) -> Unit,
    onSavePlaylist: () -> Unit,
    onBuildShareText: () -> String,
    onPlayTracks: (List<MusicTrack>, Int, String, Boolean) -> Unit,
    onOpenSavedPlaylist: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onDismissError: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current

    var showOptionalFilters by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showLocalModelSheet by remember { mutableStateOf(false) }
    var showOpenRouterDialog by remember { mutableStateOf(false) }

    val canGenerate = !state.isGenerating && (
        state.naturalPrompt.isNotBlank() ||
            state.selectedMoods.isNotEmpty() ||
            state.selectedGenres.isNotEmpty() ||
            state.selectedActivity.isNotBlank() ||
            state.favoriteArtistsInput.isNotBlank()
        )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = PaddingValues(
            start = 18.dp,
            end = 18.dp,
            top = 48.dp,
            bottom = 180.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "AI Playlist Maker",
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.textPrimary
                        )
                    }
                    Text(
                        text = "Hybrid Local Qwen3, OpenRouter Free Cloud, or Catalog Fallback",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }

                IconButton(
                    onClick = {
                        haptics.light()
                        onOpenSettings()
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .frostedGlassSurface(shape = RoundedCornerShape(12.dp), elevation = 2.dp)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = "Settings", tint = colors.textPrimary)
                }
            }
        }

        // Hybrid AI Engine Selection Card
        item {
            FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, elevated = true) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "AI Engine",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.textPrimary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EngineModeTile(
                            title = "Local Qwen3",
                            subtitle = localAiState.status.label,
                            icon = Icons.Default.Memory,
                            selected = state.selectedEngine == AiEngineMode.LOCAL_QWEN3,
                            statusGood = localAiState.status == LocalAiStatus.AI_READY,
                            onClick = {
                                haptics.selection()
                                onSelectEngine(AiEngineMode.LOCAL_QWEN3)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        EngineModeTile(
                            title = "OpenRouter",
                            subtitle = cloudAiState.status.label,
                            icon = Icons.Default.Cloud,
                            selected = state.selectedEngine == AiEngineMode.CLOUD_OPENROUTER,
                            statusGood = cloudAiState.status == CloudAiStatus.CONNECTED,
                            onClick = {
                                haptics.selection()
                                onSelectEngine(AiEngineMode.CLOUD_OPENROUTER)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        EngineModeTile(
                            title = "Catalog",
                            subtitle = "No AI",
                            icon = Icons.Default.LibraryMusic,
                            selected = state.selectedEngine == AiEngineMode.CATALOG_FALLBACK,
                            statusGood = true,
                            onClick = {
                                haptics.selection()
                                onSelectEngine(AiEngineMode.CATALOG_FALLBACK)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Active Engine Status & Action Bar
                    when (state.selectedEngine) {
                        AiEngineMode.LOCAL_QWEN3 -> {
                            LocalAiStatusInlineCard(
                                localState = localAiState,
                                onOpenInstaller = { showLocalModelSheet = true },
                                onCancelDownload = onCancelLocalDownload,
                                onUnload = onUnloadLocalModel,
                                onSwitchCloud = { onSelectEngine(AiEngineMode.CLOUD_OPENROUTER) },
                                onSwitchCatalog = { onSelectEngine(AiEngineMode.CATALOG_FALLBACK) }
                            )
                        }
                        AiEngineMode.CLOUD_OPENROUTER -> {
                            CloudAiStatusInlineCard(
                                cloudState = cloudAiState,
                                credentialState = credentialState,
                                selectedModel = settings.openRouterModel,
                                onConfigure = { showOpenRouterDialog = true },
                                onRefreshModels = onRefreshOpenRouterModels
                            )
                        }
                        AiEngineMode.CATALOG_FALLBACK -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.surfaceMuted)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Catalog recommendation mode active",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.accent,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Uses deterministic prompt parsing with iTunes & YouTube Music search. No local model download or cloud AI key needed.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Natural Language Prompt Card
        item {
            FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, elevated = true) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = state.naturalPrompt,
                        onValueChange = onNaturalPromptChanged,
                        label = { Text("Describe your playlist") },
                        placeholder = {
                            Text("e.g. Create a 45-minute dreamy indie playlist for a rainy night with nostalgic vocals.")
                        },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderMedium,
                            focusedLabelColor = colors.accent,
                            unfocusedLabelColor = colors.textSecondary,
                            cursorColor = colors.accent
                        )
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(NATURAL_PROMPT_EXAMPLES, key = { it.first }) { (label, prompt) ->
                            Box(
                                modifier = Modifier
                                    .frostedGlassSurface(
                                        shape = RoundedCornerShape(12.dp),
                                        tintColor = colors.accent,
                                        tintStrength = 0.04f,
                                        elevation = 0.dp
                                    )
                                    .clickable {
                                        haptics.selection()
                                        onApplyNaturalExample(prompt)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FrostedButton(
                            onClick = { onGenerate(null) },
                            enabled = canGenerate,
                            primary = true,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (state.isGenerating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = colors.onAccent,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = state.progressMessage.ifBlank { "Generating..." },
                                    color = colors.onAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Icon(Icons.Default.AutoAwesome, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Generate (${state.selectedEngine.shortLabel})",
                                    color = colors.onAccent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (state.isGenerating) {
                            IconButton(
                                onClick = {
                                    haptics.light()
                                    onCancelGeneration()
                                },
                                modifier = Modifier
                                    .size(46.dp)
                                    .frostedGlassSurface(shape = RoundedCornerShape(14.dp), tintColor = colors.danger)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Cancel", tint = colors.danger)
                            }
                        }
                    }

                    // Optional Fine-Tuning Toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                haptics.selection()
                                showOptionalFilters = !showOptionalFilters
                            }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Optional filters (duration, mood, genre, language, explicit)",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                        Icon(
                            imageVector = if (showOptionalFilters) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = colors.textSecondary
                        )
                    }

                    AnimatedVisibility(visible = showOptionalFilters) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(top = 6.dp)
                        ) {
                            // Duration
                            Text("Target Duration", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                AI_DURATIONS.forEach { mins ->
                                    val selected = state.durationMinutes == mins
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .frostedGlassSurface(
                                                shape = RoundedCornerShape(10.dp),
                                                tintColor = if (selected) colors.accent else colors.accentSoft,
                                                selected = selected,
                                                elevation = 0.dp
                                            )
                                            .clickable {
                                                haptics.selection()
                                                onSelectDuration(mins)
                                            }
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${mins}m",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) colors.accent else colors.textSecondary
                                        )
                                    }
                                }
                            }

                            // Moods
                            Text("Moods", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AI_MOODS.forEach { mood ->
                                    AiFilterChip(
                                        label = mood,
                                        selected = mood in state.selectedMoods,
                                        onClick = { onToggleMood(mood) }
                                    )
                                }
                            }

                            // Activity
                            Text("Activity", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AI_ACTIVITIES.forEach { act ->
                                    AiFilterChip(
                                        label = act,
                                        selected = state.selectedActivity == act,
                                        onClick = { onSelectActivity(act) }
                                    )
                                }
                            }

                            // Genres
                            Text("Genres", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                AI_GENRES.forEach { genre ->
                                    AiFilterChip(
                                        label = genre,
                                        selected = genre in state.selectedGenres,
                                        onClick = { onToggleGenre(genre) }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = state.favoriteArtistsInput,
                                onValueChange = onFavoriteArtistsChanged,
                                label = { Text("Reference / Favorite Artists (comma separated)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Language & Decade & BPM
                            Text("Language", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(AI_LANGUAGES) { lang ->
                                    AiFilterChip(lang, state.selectedLanguage == lang) { onSelectLanguage(lang) }
                                }
                            }

                            Text("Decade", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(AI_DECADES) { dec ->
                                    AiFilterChip(dec, state.selectedDecade == dec) { onSelectDecade(dec) }
                                }
                            }

                            Text("Tempo", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(AI_BPM_RANGES) { bpm ->
                                    AiFilterChip(bpm, state.bpmRange == bpm) { onSelectBpmRange(bpm) }
                                }
                            }

                            // Energy
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Energy", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                                Text("${(state.energyLevel * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                            }
                            Slider(
                                value = state.energyLevel,
                                onValueChange = onEnergyChanged,
                                colors = SliderDefaults.colors(thumbColor = colors.accent, activeTrackColor = colors.accent)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Allow Explicit Lyrics", style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                                Switch(checked = state.explicitAllowed, onCheckedChange = onExplicitChanged)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Avoid Recently Played", style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                                Switch(checked = state.avoidRecentlyPlayed, onCheckedChange = onAvoidRecentChanged)
                            }
                        }
                    }
                }
            }
        }

        // Loading Skeleton
        if (state.isGenerating) {
            item {
                SkeletonTrackList(count = 5)
            }
        }

        // Error + Honest Alternative Engine Suggestions
        if (!state.errorMessage.isNullOrBlank()) {
            item {
                FrostedCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    tintColor = colors.danger,
                    tintStrength = 0.08f,
                    selected = true
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Default.ErrorOutline, null, tint = colors.danger)
                            Text(
                                text = state.errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onDismissError, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                            }
                        }

                        state.offlinePlanPreview?.let { plan ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surfaceMuted)
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("Offline AI Plan Created", style = MaterialTheme.typography.labelLarge, color = colors.accent)
                                if (plan.interpretedMoods.isNotEmpty()) {
                                    Text("Moods: ${plan.interpretedMoods.joinToString()}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                }
                                if (plan.interpretedGenres.isNotEmpty()) {
                                    Text("Genres: ${plan.interpretedGenres.joinToString()}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                }
                                if (plan.sonicCharacter.isNotBlank()) {
                                    Text(plan.sonicCharacter, style = MaterialTheme.typography.bodySmall, color = colors.textTertiary)
                                }
                            }
                        }

                        if (state.canOfferAlternativeEngines) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (state.selectedEngine != AiEngineMode.CATALOG_FALLBACK) {
                                    FrostedButton(
                                        onClick = { onGenerate(AiEngineMode.CATALOG_FALLBACK) },
                                        primary = false,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Use Catalog Fallback", color = colors.textPrimary, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                if (state.selectedEngine != AiEngineMode.CLOUD_OPENROUTER) {
                                    FrostedButton(
                                        onClick = {
                                            onSelectEngine(AiEngineMode.CLOUD_OPENROUTER)
                                            if (!credentialState.hasOpenRouterApiKey && !cloudAiState.usingProxy) {
                                                showOpenRouterDialog = true
                                            }
                                        },
                                        primary = false,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Switch to OpenRouter", color = colors.accent, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                if (state.selectedEngine != AiEngineMode.LOCAL_QWEN3 && localAiState.isModelInstalled) {
                                    FrostedButton(
                                        onClick = { onGenerate(AiEngineMode.LOCAL_QWEN3) },
                                        primary = false,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Try Local Qwen3", color = colors.accent, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Offline / Connectivity Clarity Card (when no result yet)
        if (state.generatedPlaylist == null && !state.isGenerating) {
            item {
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("How Hybrid AI & Offline Mode Work", style = MaterialTheme.typography.titleSmall, color = colors.textPrimary)
                        Text(
                            text = "• Local Qwen3: Prompt interpretation & planning run 100% on-device after optional manual download.\n" +
                                "• Cloud OpenRouter: Uses verified free models only (no automatic paid fallback); requires internet.\n" +
                                "• Music Catalog & Playback: Searching YouTube/iTunes requires internet unless cached; local/offline tracks play anywhere.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }

        // Generated Playlist Result
        state.generatedPlaylist?.let { playlist ->
            item {
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, elevated = true) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.accent.copy(alpha = 0.14f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.Verified, null, tint = colors.accent, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = buildString {
                                        append(playlist.source.displayLabel)
                                        if (playlist.modelInfo.isNotBlank()) append(" • ${playlist.modelInfo}")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { showRenameDialog = true }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Default.Edit, contentDescription = "Rename", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                            }
                        }

                        Text(playlist.title, style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary)
                        if (playlist.description.isNotBlank()) {
                            Text(playlist.description, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                        if (playlist.vibeSummary.isNotBlank()) {
                            Text(playlist.vibeSummary, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
                        }
                        playlist.catalogNotice?.let { notice ->
                            Text(notice, style = MaterialTheme.typography.bodySmall, color = colors.danger)
                        }

                        // Action Buttons
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FrostedButton(
                                onClick = {
                                    onPlayTracks(playlist.tracks.map { it.track }, 0, playlist.title, false)
                                },
                                primary = true,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PlayArrow, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Play", color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                            }
                            FrostedButton(
                                onClick = {
                                    onPlayTracks(playlist.tracks.map { it.track }, 0, playlist.title, true)
                                },
                                primary = false,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Shuffle, null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Shuffle", color = colors.textPrimary)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            if (state.savedPlaylistId != null) {
                                FrostedButton(
                                    onClick = { onOpenSavedPlaylist(state.savedPlaylistId) },
                                    primary = false,
                                    tintColor = colors.success,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.BookmarkAdded, null, tint = colors.success, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Open Saved", color = colors.success)
                                }
                            } else {
                                FrostedButton(
                                    onClick = {
                                        onSavePlaylist()
                                        Toast.makeText(context, "Saved \"${playlist.title}\" to Library", Toast.LENGTH_SHORT).show()
                                    },
                                    primary = false,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.BookmarkAdd, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Save", color = colors.textPrimary)
                                }
                            }

                            IconButton(onClick = onRegeneratePlaylist) {
                                Icon(Icons.Default.Refresh, contentDescription = "Regenerate", tint = colors.textSecondary)
                            }
                            IconButton(onClick = {
                                val text = onBuildShareText()
                                if (text.isNotBlank()) {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, text)
                                    }
                                    context.startActivity(Intent.createChooser(send, "Share Playlist"))
                                }
                            }) {
                                Icon(Icons.Default.Share, contentDescription = "Share", tint = colors.textSecondary)
                            }
                        }

                        // Natural-language Refinement Bar (preserves matching tracks)
                        HorizontalDivider(color = colors.borderSubtle)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = state.refinementPrompt,
                                onValueChange = onRefinementPromptChanged,
                                label = { Text("Refine (e.g. 'Make it more dreamy' or 'Replace last 3 tracks')") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            FrostedButton(
                                onClick = onRefine,
                                enabled = state.refinementPrompt.isNotBlank() && !state.isGenerating,
                                primary = true
                            ) {
                                Text("Refine", color = colors.onAccent, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            itemsIndexed(
                items = playlist.tracks,
                key = { idx, item -> "${item.track.videoId}_$idx" }
            ) { index, item ->
                AiTrackCard(
                    index = index,
                    totalCount = playlist.tracks.size,
                    item = item,
                    isPlayingCurrent = item.track.videoId == currentTrackId,
                    isRegenerating = state.regeneratingTrackId == item.track.videoId,
                    onPlay = { onPlayTracks(playlist.tracks.map { it.track }, index, playlist.title, false) },
                    onSwap = { onRegenerateTrack(index) },
                    onMoveUp = { onMoveTrack(index, -1) },
                    onMoveDown = { onMoveTrack(index, 1) },
                    onRemove = { onRemoveTrack(index) }
                )
            }
        }
    }

    if (showRenameDialog && state.generatedPlaylist != null) {
        PlaylistNameDialog(
            title = "Rename Playlist",
            initialName = state.generatedPlaylist.title,
            confirmLabel = "Save",
            onConfirm = {
                onRenameGenerated(it)
                showRenameDialog = false
            },
            onDismiss = { showRenameDialog = false }
        )
    }

    if (showLocalModelSheet) {
        LocalModelInstallDialog(
            localState = localAiState,
            onSelectVariant = onSelectLocalVariant,
            onDownload = onDownloadLocalModel,
            onCancel = onCancelLocalDownload,
            onDelete = onDeleteLocalModel,
            onUnload = onUnloadLocalModel,
            onDismiss = { showLocalModelSheet = false }
        )
    }

    if (showOpenRouterDialog) {
        OpenRouterConfigDialog(
            cloudState = cloudAiState,
            credentialState = credentialState,
            selectedModel = settings.openRouterModel,
            onSaveKey = onSaveOpenRouterKey,
            onClearKey = onClearOpenRouterKey,
            onSelectModel = onSelectOpenRouterModel,
            onRefreshModels = onRefreshOpenRouterModels,
            onDismiss = { showOpenRouterDialog = false }
        )
    }
}

@Composable
private fun EngineModeTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    statusGood: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = SonanceTheme.colors
    Column(
        modifier = modifier
            .frostedGlassSurface(
                shape = RoundedCornerShape(14.dp),
                tintColor = if (selected) colors.accent else colors.accentSoft,
                tintStrength = if (selected) 0.12f else 0.02f,
                selected = selected,
                elevation = 0.dp
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) colors.accent else colors.textSecondary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = if (statusGood) colors.success else colors.textTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LocalAiStatusInlineCard(
    localState: LocalAiUiState,
    onOpenInstaller: () -> Unit,
    onCancelDownload: () -> Unit,
    onUnload: () -> Unit,
    onSwitchCloud: () -> Unit,
    onSwitchCatalog: () -> Unit
) {
    val colors = SonanceTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceMuted)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Local AI • ${localState.status.label}",
                    style = MaterialTheme.typography.labelLarge,
                    color = when (localState.status) {
                        LocalAiStatus.AI_READY -> colors.success
                        LocalAiStatus.VERIFICATION_FAILED,
                        LocalAiStatus.DEVICE_RESOURCES_INSUFFICIENT,
                        LocalAiStatus.MODEL_UNAVAILABLE -> colors.danger
                        else -> colors.accent
                    },
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = localState.statusDetail.ifBlank { localState.selectedVariant.displayName },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            TextButton(onClick = onOpenInstaller) {
                Text(
                    text = if (localState.isModelInstalled) "Manage" else "Install",
                    color = colors.accent
                )
            }
        }

        if (localState.status == LocalAiStatus.DOWNLOADING || localState.status == LocalAiStatus.VERIFYING) {
            LinearProgressIndicator(
                progress = { localState.downloadProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = colors.accent,
                trackColor = colors.surfaceBase
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Remaining: ${LocalAiModelManager.formatBytes(localState.remainingBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary
                )
                if (localState.status == LocalAiStatus.DOWNLOADING) {
                    TextButton(onClick = onCancelDownload) {
                        Text("Cancel", color = colors.danger, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        if (localState.isModelLoadedInRam) {
            TextButton(onClick = onUnload, contentPadding = PaddingValues(0.dp)) {
                Text("Unload model from RAM", color = colors.textSecondary, style = MaterialTheme.typography.labelSmall)
            }
        }

        if (!localState.isModelInstalled && localState.status != LocalAiStatus.DOWNLOADING) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onSwitchCloud, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text("Use OpenRouter Cloud", color = colors.accent, style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = onSwitchCatalog, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text("Use Catalog Fallback", color = colors.textSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun CloudAiStatusInlineCard(
    cloudState: CloudAiUiState,
    credentialState: CredentialPresenceState,
    selectedModel: String,
    onConfigure: () -> Unit,
    onRefreshModels: () -> Unit
) {
    val colors = SonanceTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceMuted)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "OpenRouter • ${cloudState.status.label}",
                    style = MaterialTheme.typography.labelLarge,
                    color = when (cloudState.status) {
                        CloudAiStatus.CONNECTED -> colors.success
                        CloudAiStatus.API_KEY_REQUIRED,
                        CloudAiStatus.RATE_LIMITED,
                        CloudAiStatus.FREE_MODEL_UNAVAILABLE,
                        CloudAiStatus.NETWORK_ERROR -> colors.danger
                        else -> colors.accent
                    },
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Model: $selectedModel (strictly free only) • ${cloudState.requestsToday}/${cloudState.dailyLimit} today",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            TextButton(onClick = onConfigure) {
                Icon(Icons.Default.Key, null, tint = colors.accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (credentialState.hasOpenRouterApiKey) "Config" else "Add Key", color = colors.accent)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = cloudState.statusDetail,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textTertiary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRefreshModels, enabled = !cloudState.isRefreshingModels) {
                Text(
                    text = if (cloudState.isRefreshingModels) "Checking..." else "Refresh Models",
                    color = colors.accent,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
fun LocalModelInstallDialog(
    localState: LocalAiUiState,
    onSelectVariant: (String) -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onUnload: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = SonanceTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = { Text("Local Qwen3 Model Manager", color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Installation is completely optional. Models are NEVER downloaded automatically and are stored privately inside Sonance.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )

                LocalAiModelManager.AVAILABLE_VARIANTS.forEach { spec ->
                    val selected = localState.selectedVariant.id == spec.id
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .frostedGlassSurface(
                                shape = RoundedCornerShape(12.dp),
                                tintColor = if (selected) colors.accent else colors.accentSoft,
                                selected = selected,
                                elevation = 0.dp
                            )
                            .clickable(enabled = localState.status != LocalAiStatus.DOWNLOADING) {
                                onSelectVariant(spec.id)
                            }
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = spec.displayName + if (spec.recommended) " (Recommended)" else "",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Size: ${LocalAiModelManager.formatBytes(spec.expectedSizeBytes)} • ${spec.quantization} • License: ${spec.license}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                        Text(
                            text = "Source: ${spec.sourceRepo}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textTertiary
                        )
                    }
                }

                Text(
                    text = "Device: ${localState.deviceCompatibilityNote}\nAvailable storage: ${LocalAiModelManager.formatBytes(localState.availableStorageBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (localState.deviceSupported) colors.textSecondary else colors.danger
                )

                localState.lastError?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = colors.danger)
                }

                if (localState.status == LocalAiStatus.DOWNLOADING || localState.status == LocalAiStatus.VERIFYING) {
                    LinearProgressIndicator(
                        progress = { localState.downloadProgress },
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.accent
                    )
                    Text(
                        text = localState.statusDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                }

                if (localState.isModelInstalled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        if (localState.isModelLoadedInRam) {
                            FrostedButton(onClick = onUnload, primary = false, modifier = Modifier.weight(1f)) {
                                Text("Unload RAM", color = colors.textPrimary)
                            }
                        }
                        FrostedButton(
                            onClick = onDelete,
                            primary = false,
                            tintColor = colors.danger,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.DeleteOutline, null, tint = colors.danger, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete Model", color = colors.danger)
                        }
                    }
                } else if (localState.status == LocalAiStatus.DOWNLOADING) {
                    FrostedButton(
                        onClick = onCancel,
                        primary = false,
                        tintColor = colors.danger,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Cancel Download", color = colors.danger)
                    }
                } else {
                    FrostedButton(
                        onClick = onDownload,
                        enabled = localState.deviceSupported,
                        primary = true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (localState.status == LocalAiStatus.VERIFICATION_FAILED) {
                                "Retry Download & Verify"
                            } else {
                                "Download & Install (${LocalAiModelManager.formatBytes(localState.selectedVariant.expectedSizeBytes)})"
                            },
                            color = colors.onAccent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = colors.accent) }
        }
    )
}

@Composable
fun OpenRouterConfigDialog(
    cloudState: CloudAiUiState,
    credentialState: CredentialPresenceState,
    selectedModel: String,
    onSaveKey: (String) -> Unit,
    onClearKey: () -> Unit,
    onSelectModel: (String) -> Unit,
    onRefreshModels: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = SonanceTheme.colors
    var keyInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = { Text("OpenRouter Free Cloud AI", color = colors.textPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Strict free-only policy: Sonance ONLY permits `openrouter/free` or dynamically verified $0/$0 `:free` models and never falls back to paid models. Keys are stored encrypted in Android Keystore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )

                if (credentialState.hasOpenRouterApiKey) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.success.copy(alpha = 0.12f))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Key stored: ${credentialState.openRouterKeyHint}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.success
                        )
                        TextButton(onClick = onClearKey, contentPadding = PaddingValues(4.dp)) {
                            Text("Remove", color = colors.danger, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                OutlinedTextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    label = { Text(if (credentialState.hasOpenRouterApiKey) "Replace OpenRouter API Key" else "OpenRouter API Key (sk-or-...)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                FrostedButton(
                    onClick = {
                        if (keyInput.isNotBlank()) {
                            onSaveKey(keyInput)
                            keyInput = ""
                            onRefreshModels()
                        }
                    },
                    enabled = keyInput.trim().length >= 12,
                    primary = true,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Check, null, tint = colors.onAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Encrypted Key", color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                }

                HorizontalDivider(color = colors.borderSubtle)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Verified Free Models", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                    TextButton(onClick = onRefreshModels, enabled = !cloudState.isRefreshingModels) {
                        Text(if (cloudState.isRefreshingModels) "Loading..." else "Refresh", color = colors.accent)
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(cloudState.availableFreeModels, key = { it.id }) { m ->
                        val isSel = selectedModel == m.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) colors.accent.copy(alpha = 0.14f) else colors.surfaceMuted)
                                .clickable { onSelectModel(m.id) }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(m.name, style = MaterialTheme.typography.labelMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(m.id, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (isSel) {
                                Icon(Icons.Default.Check, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = colors.accent) }
        }
    )
}

@Composable
private fun AiFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = SonanceTheme.colors
    Box(
        modifier = Modifier
            .frostedGlassSurface(
                shape = RoundedCornerShape(10.dp),
                tintColor = if (selected) colors.accent else colors.accentSoft,
                selected = selected,
                elevation = 0.dp
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) colors.accent else colors.textSecondary
        )
    }
}

@Composable
private fun AiTrackCard(
    index: Int,
    totalCount: Int,
    item: AiGeneratedTrack,
    isPlayingCurrent: Boolean,
    isRegenerating: Boolean,
    onPlay: () -> Unit,
    onSwap: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = SonanceTheme.colors
    FrostedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPlay),
        cornerRadius = 16.dp,
        selected = isPlayingCurrent
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TrackArtwork(
                    imageUrl = item.track.thumbnailUrl,
                    contentDescription = item.track.title,
                    fallbackIcon = Icons.Default.MusicNote,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surfaceMuted)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${index + 1}. ${item.track.title}",
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isPlayingCurrent) colors.accent else colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            item.track.artist,
                            item.genre.takeIf { it.isNotBlank() },
                            item.track.duration.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isRegenerating) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.accent)
                } else {
                    IconButton(onClick = onSwap, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = "Swap track", tint = colors.accent, modifier = Modifier.size(18.dp))
                    }
                    if (index > 0) {
                        IconButton(onClick = onMoveUp, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = "Move up", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                    if (index < totalCount - 1) {
                        IconButton(onClick = onMoveDown, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = "Move down", tint = colors.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                    IconButton(onClick = onRemove, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Remove", tint = colors.textTertiary, modifier = Modifier.size(16.dp))
                    }
                }
            }
            if (item.reason.isNotBlank()) {
                Text(
                    text = item.reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
