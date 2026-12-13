package com.pocketdev.sonance2.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocketdev.sonance2.data.AiCurationPlan
import com.pocketdev.sonance2.data.AiEngineMode
import com.pocketdev.sonance2.data.AiGenerationOutcome
import com.pocketdev.sonance2.data.AiPlaylistRepository
import com.pocketdev.sonance2.data.AiPlaylistRequest
import com.pocketdev.sonance2.data.CloudAiUiState
import com.pocketdev.sonance2.data.CredentialPresenceState
import com.pocketdev.sonance2.data.GeneratedPlaylistResult
import com.pocketdev.sonance2.data.LocalAiModelManager
import com.pocketdev.sonance2.data.LocalAiUiState
import com.pocketdev.sonance2.data.OpenRouterClient
import com.pocketdev.sonance2.data.Playlist
import com.pocketdev.sonance2.data.PlaylistRepository
import com.pocketdev.sonance2.data.SecureCredentialStore
import com.pocketdev.sonance2.data.SettingsRepository
import com.pocketdev.sonance2.util.HapticManager
import com.pocketdev.sonance2.util.SonanceNotificationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class AiPlaylistUiState(
    val selectedEngine: AiEngineMode = SettingsRepository.settings.value.aiEngineMode,
    val selectedMoods: List<String> = emptyList(),
    val customMood: String = "",
    val selectedActivity: String = "",
    val selectedGenres: List<String> = emptyList(),
    val favoriteArtistsInput: String = "",
    val selectedLanguage: String = "Any",
    val selectedDecade: String = "Any",
    val energyLevel: Float = 0.55f,
    val bpmRange: String = "Any",
    val durationMinutes: Int = SettingsRepository.settings.value.defaultPlaylistDurationMin,
    val explicitAllowed: Boolean = SettingsRepository.settings.value.allowExplicitContent,
    val avoidRecentlyPlayed: Boolean = SettingsRepository.settings.value.avoidRecentlyPlayed,
    val naturalPrompt: String = "",
    val refinementPrompt: String = "",
    val isGenerating: Boolean = false,
    val progressMessage: String = "",
    val regeneratingTrackId: String? = null,
    val errorMessage: String? = null,
    val canOfferAlternativeEngines: Boolean = false,
    val offlinePlanPreview: AiCurationPlan? = null,
    val generatedPlaylist: GeneratedPlaylistResult? = null,
    val savedPlaylistId: String? = null
)

class AiPlaylistViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(AiPlaylistUiState())
    val state: StateFlow<AiPlaylistUiState> = _state.asStateFlow()

    val localAiState: StateFlow<LocalAiUiState> = LocalAiModelManager.state
    val cloudAiState: StateFlow<CloudAiUiState> = OpenRouterClient.state
    val credentialState: StateFlow<CredentialPresenceState> = SecureCredentialStore.state

    private var activeGenJob: Job? = null

    init {
        LocalAiModelManager.refreshDeviceAndModelState()
        OpenRouterClient.refreshConfigurationStatus()

        viewModelScope.launch {
            SettingsRepository.settings.collect { s ->
                _state.update { current ->
                    current.copy(
                        selectedEngine = s.aiEngineMode,
                        durationMinutes = if (current.generatedPlaylist == null && !current.isGenerating) s.defaultPlaylistDurationMin else current.durationMinutes,
                        explicitAllowed = if (current.generatedPlaylist == null && !current.isGenerating) s.allowExplicitContent else current.explicitAllowed,
                        avoidRecentlyPlayed = if (current.generatedPlaylist == null && !current.isGenerating) s.avoidRecentlyPlayed else current.avoidRecentlyPlayed
                    )
                }
            }
        }
    }

    fun selectEngine(mode: AiEngineMode) {
        // Selecting Local AI NEVER triggers an automatic download.
        SettingsRepository.setAiEngineMode(mode)
        _state.update {
            it.copy(
                selectedEngine = mode,
                errorMessage = null,
                canOfferAlternativeEngines = false
            )
        }
        when (mode) {
            AiEngineMode.LOCAL_QWEN3 -> LocalAiModelManager.refreshDeviceAndModelState()
            AiEngineMode.CLOUD_OPENROUTER -> OpenRouterClient.refreshConfigurationStatus()
            AiEngineMode.CATALOG_FALLBACK -> Unit
        }
    }

    // Local Qwen3 manual lifecycle controls
    fun selectLocalVariant(variantId: String) = LocalAiModelManager.selectVariant(variantId)
    fun downloadLocalModel() = LocalAiModelManager.startManualDownload()
    fun cancelLocalModelDownload() = LocalAiModelManager.cancelDownload()
    fun deleteLocalModel() = LocalAiModelManager.deleteInstalledModel()
    fun unloadLocalModel() = LocalAiModelManager.unloadModel()
    fun refreshLocalModelState() = LocalAiModelManager.refreshDeviceAndModelState()

    // OpenRouter free-only cloud controls
    fun saveOpenRouterApiKey(apiKey: String) {
        SecureCredentialStore.setOpenRouterApiKey(apiKey)
        OpenRouterClient.refreshConfigurationStatus()
    }

    fun clearOpenRouterApiKey() {
        SecureCredentialStore.clearOpenRouterApiKey()
        OpenRouterClient.refreshConfigurationStatus()
    }

    fun selectOpenRouterModel(modelId: String) {
        SettingsRepository.setOpenRouterModel(modelId)
        OpenRouterClient.refreshConfigurationStatus()
    }

    fun refreshOpenRouterFreeModels() {
        viewModelScope.launch {
            OpenRouterClient.refreshFreeModels()
        }
    }

    fun toggleMood(mood: String) = _state.update { cur ->
        val next = if (mood in cur.selectedMoods) cur.selectedMoods - mood else cur.selectedMoods + mood
        cur.copy(selectedMoods = next, errorMessage = null)
    }

    fun setCustomMood(value: String) = _state.update { it.copy(customMood = value) }
    fun selectActivity(activity: String) = _state.update { cur ->
        cur.copy(selectedActivity = if (cur.selectedActivity == activity) "" else activity)
    }

    fun toggleGenre(genre: String) = _state.update { cur ->
        val next = if (genre in cur.selectedGenres) cur.selectedGenres - genre else cur.selectedGenres + genre
        cur.copy(selectedGenres = next)
    }

    fun setFavoriteArtistsInput(value: String) = _state.update { it.copy(favoriteArtistsInput = value) }
    fun setLanguage(lang: String) = _state.update { it.copy(selectedLanguage = lang) }
    fun setDecade(decade: String) = _state.update { it.copy(selectedDecade = decade) }
    fun setEnergyLevel(energy: Float) = _state.update { it.copy(energyLevel = energy.coerceIn(0f, 1f)) }
    fun setBpmRange(bpm: String) = _state.update { it.copy(bpmRange = bpm) }
    fun setDurationMinutes(mins: Int) = _state.update { it.copy(durationMinutes = mins.coerceIn(10, 120)) }
    fun setExplicitAllowed(allow: Boolean) = _state.update { it.copy(explicitAllowed = allow) }
    fun setAvoidRecentlyPlayed(avoid: Boolean) = _state.update { it.copy(avoidRecentlyPlayed = avoid) }
    fun setNaturalPrompt(prompt: String) = _state.update { it.copy(naturalPrompt = prompt, errorMessage = null) }
    fun setRefinementPrompt(prompt: String) = _state.update { it.copy(refinementPrompt = prompt) }
    fun applyNaturalExample(prompt: String) = _state.update { it.copy(naturalPrompt = prompt, errorMessage = null) }

    fun cancelGeneration() {
        LocalAiModelManager.cancelActiveInference()
        OpenRouterClient.cancelActiveRequest()
        activeGenJob?.cancel()
        activeGenJob = null
        _state.update {
            it.copy(
                isGenerating = false,
                progressMessage = "",
                errorMessage = "Generation cancelled."
            )
        }
    }

    fun generatePlaylist(engineOverride: AiEngineMode? = null) {
        if (_state.value.isGenerating) return
        val cur = _state.value
        val engine = engineOverride ?: cur.selectedEngine
        if (engineOverride != null) {
            SettingsRepository.setAiEngineMode(engineOverride)
        }
        val request = buildRequest(cur)
        val excluded = if (cur.avoidRecentlyPlayed) PlaylistRepository.recentlyPlayed.value else emptyList()
        val generationId = UUID.randomUUID().toString()

        _state.update {
            it.copy(
                selectedEngine = engine,
                isGenerating = true,
                progressMessage = when (engine) {
                    AiEngineMode.LOCAL_QWEN3 -> "Preparing Local Qwen3 engine..."
                    AiEngineMode.CLOUD_OPENROUTER -> "Connecting to OpenRouter (free models only)..."
                    AiEngineMode.CATALOG_FALLBACK -> "Searching music catalog..."
                },
                errorMessage = null,
                canOfferAlternativeEngines = false,
                offlinePlanPreview = null,
                savedPlaylistId = null
            )
        }

        activeGenJob = viewModelScope.launch {
            try {
                val outcome = AiPlaylistRepository.generatePlaylist(
                    engineMode = engine,
                    request = request,
                    excludedTracks = excluded,
                    onProgress = { msg -> _state.update { it.copy(progressMessage = msg) } }
                )
                handleOutcome(outcome, generationId)
            } catch (_: CancellationException) {
                _state.update { it.copy(isGenerating = false, progressMessage = "") }
            }
        }
    }

    fun regenerateCurrentPlaylist() = generatePlaylist(_state.value.selectedEngine)

    fun refineCurrentPlaylist() {
        val cur = _state.value
        val currentPlaylist = cur.generatedPlaylist ?: return
        val refinement = cur.refinementPrompt.trim()
        if (refinement.isBlank() || cur.isGenerating) return

        val engine = cur.selectedEngine
        val request = buildRequest(cur)
        val excluded = if (cur.avoidRecentlyPlayed) PlaylistRepository.recentlyPlayed.value else emptyList()
        val generationId = UUID.randomUUID().toString()

        _state.update {
            it.copy(
                isGenerating = true,
                progressMessage = "Refining playlist (${engine.shortLabel})...",
                errorMessage = null,
                canOfferAlternativeEngines = false,
                savedPlaylistId = null
            )
        }

        activeGenJob = viewModelScope.launch {
            try {
                val outcome = AiPlaylistRepository.refinePlaylist(
                    engineMode = engine,
                    request = request,
                    currentPlaylist = currentPlaylist,
                    refinementPrompt = refinement,
                    excludedTracks = excluded,
                    onProgress = { msg -> _state.update { it.copy(progressMessage = msg) } }
                )
                handleOutcome(outcome, generationId)
            } catch (_: CancellationException) {
                _state.update { it.copy(isGenerating = false, progressMessage = "") }
            }
        }
    }

    fun regenerateTrack(index: Int) {
        val cur = _state.value
        val playlist = cur.generatedPlaylist ?: return
        val target = playlist.tracks.getOrNull(index) ?: return
        if (cur.regeneratingTrackId != null || cur.isGenerating) return

        _state.update { it.copy(regeneratingTrackId = target.track.videoId, errorMessage = null) }

        val request = buildRequest(cur)
        val excluded = if (cur.avoidRecentlyPlayed) PlaylistRepository.recentlyPlayed.value else emptyList()

        viewModelScope.launch {
            val result = AiPlaylistRepository.regenerateSingleTrack(
                engineMode = cur.selectedEngine,
                request = request,
                replacingTrack = target,
                existingTracks = playlist.tracks,
                excludedTracks = excluded
            )
            result.onSuccess { replacement ->
                _state.update { stateNow ->
                    val currentPl = stateNow.generatedPlaylist ?: return@update stateNow
                    val mutable = currentPl.tracks.toMutableList()
                    if (index in mutable.indices) {
                        mutable[index] = replacement
                    }
                    stateNow.copy(
                        regeneratingTrackId = null,
                        generatedPlaylist = currentPl.copy(tracks = mutable),
                        savedPlaylistId = null
                    )
                }
                HapticManager.success()
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        regeneratingTrackId = null,
                        errorMessage = "Could not replace track: ${err.localizedMessage ?: "Request failed"}"
                    )
                }
                HapticManager.error()
            }
        }
    }

    fun removeTrack(index: Int) {
        _state.update { cur ->
            val pl = cur.generatedPlaylist ?: return@update cur
            if (index !in pl.tracks.indices) return@update cur
            val updated = pl.tracks.filterIndexed { i, _ -> i != index }
            cur.copy(generatedPlaylist = pl.copy(tracks = updated), savedPlaylistId = null)
        }
    }

    fun moveTrack(index: Int, delta: Int) {
        _state.update { cur ->
            val pl = cur.generatedPlaylist ?: return@update cur
            val targetIdx = index + delta
            if (index !in pl.tracks.indices || targetIdx !in pl.tracks.indices) return@update cur
            val mutable = pl.tracks.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(targetIdx, item)
            cur.copy(generatedPlaylist = pl.copy(tracks = mutable), savedPlaylistId = null)
        }
    }

    fun updatePlaylistTitle(newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isBlank()) return
        _state.update { cur ->
            val pl = cur.generatedPlaylist ?: return@update cur
            cur.copy(generatedPlaylist = pl.copy(title = clean))
        }
    }

    fun savePlaylistToLibrary(): Playlist? {
        val pl = _state.value.generatedPlaylist ?: return null
        if (pl.tracks.isEmpty()) return null
        val created = PlaylistRepository.createPlaylist(pl.title) ?: return null
        pl.tracks.forEach { item ->
            PlaylistRepository.addTrackToPlaylist(created.id, item.track)
        }
        _state.update { it.copy(savedPlaylistId = created.id) }
        HapticManager.success()
        return created
    }

    fun buildShareText(): String {
        val pl = _state.value.generatedPlaylist ?: return ""
        return buildString {
            appendLine("${pl.title} (${pl.tracks.size} tracks)")
            appendLine("Generated via ${pl.source.displayLabel}${if (pl.modelInfo.isNotBlank()) " • ${pl.modelInfo}" else ""}")
            if (pl.description.isNotBlank()) appendLine(pl.description)
            appendLine()
            pl.tracks.forEachIndexed { idx, item ->
                appendLine("${idx + 1}. ${item.track.title} — ${item.track.artist}")
                if (item.track.streamPageUrl.isNotBlank()) {
                    appendLine("   ${item.track.streamPageUrl}")
                }
            }
        }.trim()
    }

    fun dismissError() = _state.update {
        it.copy(errorMessage = null, canOfferAlternativeEngines = false, offlinePlanPreview = null)
    }

    private fun handleOutcome(outcome: AiGenerationOutcome, generationId: String) {
        val appContext = getApplication<Application>()
        when (outcome) {
            is AiGenerationOutcome.Success -> {
                if (outcome.playlist.tracks.isEmpty()) {
                    _state.update {
                        it.copy(
                            isGenerating = false,
                            progressMessage = "",
                            errorMessage = "No verified playable tracks were found for this request.",
                            canOfferAlternativeEngines = true
                        )
                    }
                    HapticManager.error()
                    return
                }
                _state.update {
                    it.copy(
                        isGenerating = false,
                        progressMessage = "",
                        errorMessage = null,
                        canOfferAlternativeEngines = false,
                        offlinePlanPreview = null,
                        generatedPlaylist = outcome.playlist,
                        refinementPrompt = "",
                        savedPlaylistId = null
                    )
                }
                HapticManager.success()
                SonanceNotificationManager.notifyAiPlaylistReady(
                    context = appContext,
                    generationId = generationId,
                    playlistTitle = outcome.playlist.title,
                    trackCount = outcome.playlist.tracks.size
                )
            }
            is AiGenerationOutcome.EngineFailure -> {
                _state.update {
                    it.copy(
                        isGenerating = false,
                        progressMessage = "",
                        errorMessage = outcome.message,
                        canOfferAlternativeEngines = outcome.canOfferAlternatives
                    )
                }
                HapticManager.error()
                SonanceNotificationManager.notifyAiPlaylistFailed(
                    context = appContext,
                    generationId = generationId,
                    reason = outcome.message
                )
            }
            is AiGenerationOutcome.CatalogFailure -> {
                _state.update {
                    it.copy(
                        isGenerating = false,
                        progressMessage = "",
                        errorMessage = outcome.message,
                        canOfferAlternativeEngines = true,
                        offlinePlanPreview = outcome.planOnly
                    )
                }
                HapticManager.error()
                SonanceNotificationManager.notifyAiPlaylistFailed(
                    context = appContext,
                    generationId = generationId,
                    reason = outcome.message
                )
            }
        }
    }

    private fun buildRequest(cur: AiPlaylistUiState): AiPlaylistRequest {
        val artists = cur.favoriteArtistsInput
            .split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
        return AiPlaylistRequest(
            moods = cur.selectedMoods,
            customMood = cur.customMood.trim(),
            activity = cur.selectedActivity,
            genres = cur.selectedGenres,
            favoriteArtists = artists,
            language = cur.selectedLanguage,
            decade = cur.selectedDecade,
            energyLevel = cur.energyLevel,
            bpmRange = cur.bpmRange,
            targetDurationMinutes = cur.durationMinutes,
            explicitAllowed = cur.explicitAllowed,
            avoidRecentlyPlayed = cur.avoidRecentlyPlayed,
            naturalPrompt = cur.naturalPrompt.trim()
        )
    }
}
