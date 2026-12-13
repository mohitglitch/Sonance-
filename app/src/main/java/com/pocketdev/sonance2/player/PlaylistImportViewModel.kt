package com.pocketdev.sonance2.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocketdev.sonance2.data.ImportPlatform
import com.pocketdev.sonance2.data.ImportedPlaylistPreview
import com.pocketdev.sonance2.data.MatchStatus
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.ParsedPlaylistInput
import com.pocketdev.sonance2.data.PlaylistFetchOutcome
import com.pocketdev.sonance2.data.PlaylistImportRepository
import com.pocketdev.sonance2.data.PlaylistRepository
import com.pocketdev.sonance2.data.SpotifyAuthManager
import com.pocketdev.sonance2.data.SpotifyAuthState
import com.pocketdev.sonance2.util.HapticManager
import com.pocketdev.sonance2.util.SonanceNotificationManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class ImportMatchFilter(val label: String) {
    ALL("All"),
    MATCHED("Matched"),
    REVIEW("Ambiguous"),
    UNMATCHED("Unmatched"),
    ISSUES("Unavail/Dup")
}

data class PlaylistImportUiState(
    val urlInput: String = "",
    val parsedInput: ParsedPlaylistInput = PlaylistImportRepository.parsePlaylistInput(""),
    val detectedPlatform: ImportPlatform = ImportPlatform.UNKNOWN,
    val isFetching: Boolean = false,
    val progressLabel: String = "",
    val progressFraction: Float = 0f,
    val needsSpotifyAuth: Boolean = false,
    val publicPlaylistPreviewTitle: String? = null,
    val errorMessage: String? = null,
    val preview: ImportedPlaylistPreview? = null,
    val matchFilter: ImportMatchFilter = ImportMatchFilter.ALL,
    val importedPlaylistId: String? = null,
    val importedTrackCount: Int = 0,
    val replacementResults: List<MusicTrack> = emptyList(),
    val isSearchingReplacement: Boolean = false
)

class PlaylistImportViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(PlaylistImportUiState())
    val state: StateFlow<PlaylistImportUiState> = _state.asStateFlow()

    val spotifyAuthState: StateFlow<SpotifyAuthState> = SpotifyAuthManager.authState

    fun onUrlChanged(url: String) {
        val parsed = PlaylistImportRepository.parsePlaylistInput(url)
        _state.update {
            it.copy(
                urlInput = url,
                parsedInput = parsed,
                detectedPlatform = parsed.platform,
                errorMessage = null,
                needsSpotifyAuth = false
            )
        }
    }

    fun setMatchFilter(filter: ImportMatchFilter) {
        _state.update { it.copy(matchFilter = filter) }
    }

    fun selectAllMatchedTracks() {
        _state.update { cur ->
            val preview = cur.preview ?: return@update cur
            val updated = preview.matches.map { m ->
                if (m.selectedMatch != null) m.copy(isIncluded = true) else m
            }
            cur.copy(preview = preview.copy(matches = updated))
        }
    }

    fun clearAllSelectedTracks() {
        _state.update { cur ->
            val preview = cur.preview ?: return@update cur
            val updated = preview.matches.map { it.copy(isIncluded = false) }
            cur.copy(preview = preview.copy(matches = updated))
        }
    }

    fun fetchPlaylist() {
        val cur = _state.value
        if (cur.isFetching) return
        val url = cur.urlInput.trim()
        val parsed = PlaylistImportRepository.parsePlaylistInput(url)
        if (!parsed.isValid) {
            _state.update {
                it.copy(
                    parsedInput = parsed,
                    detectedPlatform = parsed.platform,
                    errorMessage = parsed.validationError ?: "Paste a Spotify playlist URL/ID, or a YouTube / YouTube Music playlist URL."
                )
            }
            HapticManager.error()
            return
        }

        _state.update {
            it.copy(
                isFetching = true,
                parsedInput = parsed,
                detectedPlatform = parsed.platform,
                progressLabel = "Connecting to ${parsed.platform.label}...",
                progressFraction = 0.05f,
                errorMessage = null,
                needsSpotifyAuth = false,
                preview = null,
                matchFilter = ImportMatchFilter.ALL,
                importedPlaylistId = null,
                importedTrackCount = 0
            )
        }

        viewModelScope.launch {
            when (
                val outcome = PlaylistImportRepository.fetchAndMatchPlaylist(url) { label, frac ->
                    _state.update { it.copy(progressLabel = label, progressFraction = frac) }
                }
            ) {
                is PlaylistFetchOutcome.Success -> {
                    _state.update {
                        it.copy(
                            isFetching = false,
                            progressLabel = "",
                            progressFraction = 1f,
                            preview = outcome.preview,
                            errorMessage = null,
                            needsSpotifyAuth = false
                        )
                    }
                    HapticManager.success()
                }
                is PlaylistFetchOutcome.NeedsSpotifyAuthorization -> {
                    _state.update {
                        it.copy(
                            isFetching = false,
                            progressLabel = "",
                            needsSpotifyAuth = true,
                            publicPlaylistPreviewTitle = outcome.publicPlaylistTitle,
                            errorMessage = outcome.message
                        )
                    }
                    HapticManager.error()
                }
                is PlaylistFetchOutcome.Failure -> {
                    _state.update {
                        it.copy(
                            isFetching = false,
                            progressLabel = "",
                            errorMessage = outcome.message
                        )
                    }
                    HapticManager.error()
                }
            }
        }
    }

    fun toggleTrackIncluded(sourceIndex: Int) {
        _state.update { cur ->
            val preview = cur.preview ?: return@update cur
            val updated = preview.matches.map { match ->
                if (match.source.index == sourceIndex && match.selectedMatch != null) {
                    match.copy(isIncluded = !match.isIncluded)
                } else {
                    match
                }
            }
            cur.copy(preview = preview.copy(matches = updated))
        }
    }

    fun selectMatchCandidate(sourceIndex: Int, replacement: MusicTrack) {
        _state.update { cur ->
            val preview = cur.preview ?: return@update cur
            val updated = preview.matches.map { match ->
                if (match.source.index == sourceIndex) {
                    match.copy(
                        status = MatchStatus.MATCHED,
                        confidence = 1.0f,
                        selectedMatch = replacement,
                        isIncluded = true
                    )
                } else {
                    match
                }
            }
            cur.copy(preview = preview.copy(matches = updated))
        }
    }

    fun searchReplacement(query: String) {
        val clean = query.trim()
        if (clean.isBlank()) return
        _state.update { it.copy(isSearchingReplacement = true, replacementResults = emptyList()) }
        viewModelScope.launch {
            val hits = PlaylistImportRepository.searchReplacementCandidates(clean)
            _state.update { it.copy(isSearchingReplacement = false, replacementResults = hits) }
        }
    }

    fun clearReplacementSearch() {
        _state.update { it.copy(replacementResults = emptyList(), isSearchingReplacement = false) }
    }

    fun importToLibrary(customName: String? = null): String? {
        val preview = _state.value.preview ?: return null
        val chosenTracks = preview.matches
            .filter { it.isIncluded && it.selectedMatch != null }
            .mapNotNull { it.selectedMatch }
            .distinctBy { it.videoId }

        if (chosenTracks.isEmpty()) {
            _state.update {
                it.copy(errorMessage = "No matched tracks are selected to import. Match or replace tracks first.")
            }
            HapticManager.error()
            return null
        }

        val finalName = customName?.trim()?.ifBlank { preview.playlistName } ?: preview.playlistName
        val created = PlaylistRepository.createPlaylist(finalName) ?: run {
            _state.update { it.copy(errorMessage = "Failed to create playlist in local library.") }
            HapticManager.error()
            return null
        }

        chosenTracks.forEach { track ->
            PlaylistRepository.addTrackToPlaylist(created.id, track)
        }
        _state.update {
            it.copy(
                importedPlaylistId = created.id,
                importedTrackCount = chosenTracks.size,
                errorMessage = null
            )
        }
        HapticManager.success()

        SonanceNotificationManager.notifyImportCompleted(
            context = getApplication(),
            importId = UUID.randomUUID().toString(),
            playlistName = created.name,
            matchedCount = chosenTracks.size,
            savedPlaylistId = created.id
        )
        return created.id
    }

    fun disconnectSpotify() = SpotifyAuthManager.disconnect()

    fun resetImport() {
        _state.update { PlaylistImportUiState() }
    }
}
