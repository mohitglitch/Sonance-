package com.pocketdev.sonance2.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocketdev.sonance2.data.CapsuleTimeFilter
import com.pocketdev.sonance2.data.SoundCapsuleRepository
import com.pocketdev.sonance2.data.SoundCapsuleSnapshot
import com.pocketdev.sonance2.data.SpotifyAuthManager
import com.pocketdev.sonance2.data.SpotifyAuthState
import com.pocketdev.sonance2.util.HapticManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SoundCapsuleUiState(
    val selectedFilter: CapsuleTimeFilter = CapsuleTimeFilter.THIS_WEEK,
    val includeSpotifySynced: Boolean = true,
    val isSyncingSpotify: Boolean = false,
    val syncMessage: String? = null,
    val snapshot: SoundCapsuleSnapshot = SoundCapsuleRepository.buildSnapshot(CapsuleTimeFilter.THIS_WEEK)
)

class SoundCapsuleViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(SoundCapsuleUiState())
    val state: StateFlow<SoundCapsuleUiState> = _state.asStateFlow()

    val spotifyAuthState: StateFlow<SpotifyAuthState> = SpotifyAuthManager.authState

    init {
        viewModelScope.launch {
            SoundCapsuleRepository.events.collect {
                recompute()
            }
        }
    }

    fun selectFilter(filter: CapsuleTimeFilter) {
        _state.update { it.copy(selectedFilter = filter) }
        recompute()
    }

    fun setIncludeSpotifySynced(include: Boolean) {
        _state.update { it.copy(includeSpotifySynced = include) }
        recompute()
    }

    fun syncSpotifyHistory() {
        if (_state.value.isSyncingSpotify) return
        _state.update { it.copy(isSyncingSpotify = true, syncMessage = null) }
        viewModelScope.launch {
            val res = SpotifyAuthManager.syncRecentlyPlayedToSoundCapsule()
            res.onSuccess { count ->
                _state.update {
                    it.copy(
                        isSyncingSpotify = false,
                        syncMessage = if (count > 0) {
                            "Synced $count new Spotify plays"
                        } else {
                            "Spotify listening history is already up to date"
                        }
                    )
                }
                HapticManager.success()
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isSyncingSpotify = false,
                        syncMessage = err.localizedMessage ?: "Spotify sync failed"
                    )
                }
                HapticManager.error()
            }
        }
    }

    private fun recompute() {
        val cur = _state.value
        _state.update {
            it.copy(
                snapshot = SoundCapsuleRepository.buildSnapshot(
                    filter = cur.selectedFilter,
                    includeSpotifySynced = cur.includeSpotifySynced
                )
            )
        }
    }
}
