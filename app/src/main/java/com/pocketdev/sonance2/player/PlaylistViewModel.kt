package com.pocketdev.sonance2.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocketdev.sonance2.data.LocalAudioRepository
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.Playlist
import com.pocketdev.sonance2.data.PlaylistRepository
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class PlaylistViewModel(application: Application) : AndroidViewModel(application) {

    val playlists: StateFlow<List<Playlist>> = PlaylistRepository.playlists
    val recentlyPlayed: StateFlow<List<MusicTrack>> = PlaylistRepository.recentlyPlayed
    val deviceTracks: StateFlow<List<MusicTrack>> = LocalAudioRepository.tracks
    val isScanningDevice: StateFlow<Boolean> = LocalAudioRepository.isScanning
    val hasStoragePermission: StateFlow<Boolean> = LocalAudioRepository.hasPermission
    val deviceErrorMessage: StateFlow<String?> = LocalAudioRepository.errorMessage

    init {
        refreshDeviceLibrary()
    }

    fun refreshDeviceLibrary() {
        val context = getApplication<Application>()
        if (LocalAudioRepository.checkPermission(context)) {
            viewModelScope.launch {
                LocalAudioRepository.scanDeviceSongs(context)
            }
        }
    }

    fun toggleFavorite(track: MusicTrack): Boolean {
        return PlaylistRepository.toggleFavorite(track)
    }

    fun isFavorite(videoId: String): Boolean {
        return PlaylistRepository.isFavorite(videoId)
    }

    fun createPlaylist(name: String, initialTrack: MusicTrack? = null): Playlist? {
        return PlaylistRepository.createPlaylist(name, initialTrack)
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        PlaylistRepository.renamePlaylist(playlistId, newName)
    }

    fun deletePlaylist(playlistId: String): Pair<Playlist, Int>? {
        return PlaylistRepository.deletePlaylist(playlistId)
    }

    fun restorePlaylist(playlist: Playlist, index: Int) {
        PlaylistRepository.restorePlaylist(playlist, index)
    }

    fun addTrackToPlaylist(playlistId: String, track: MusicTrack): Boolean {
        return PlaylistRepository.addTrackToPlaylist(playlistId, track)
    }

    fun removeTrackFromPlaylist(playlistId: String, videoId: String): Pair<MusicTrack, Int>? {
        return PlaylistRepository.removeTrackFromPlaylist(playlistId, videoId)
    }

    fun insertTrackInPlaylist(playlistId: String, track: MusicTrack, index: Int) {
        PlaylistRepository.insertTrackInPlaylist(playlistId, track, index)
    }
}
