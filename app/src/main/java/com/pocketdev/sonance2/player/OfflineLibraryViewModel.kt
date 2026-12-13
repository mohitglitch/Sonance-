package com.pocketdev.sonance2.player

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocketdev.sonance2.data.CacheManager
import com.pocketdev.sonance2.data.DownloadableCatalogTrack
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.OfflineDownloadItem
import com.pocketdev.sonance2.data.OfflineDownloadRepository
import com.pocketdev.sonance2.data.Playlist
import com.pocketdev.sonance2.data.StorageUsageSummary
import com.pocketdev.sonance2.data.TrackDownloadUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OpenCatalogUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val results: List<DownloadableCatalogTrack> = emptyList(),
    val errorMessage: String? = null
)

class OfflineLibraryViewModel(application: Application) : AndroidViewModel(application) {

    val downloads: StateFlow<List<OfflineDownloadItem>> = OfflineDownloadRepository.downloads
    val storageSummary: StateFlow<StorageUsageSummary> = OfflineDownloadRepository.storageSummary

    private val _catalogState = MutableStateFlow(OpenCatalogUiState())
    val catalogState: StateFlow<OpenCatalogUiState> = _catalogState.asStateFlow()

    fun refreshStorage() = OfflineDownloadRepository.refreshStorageSummary()

    fun searchOpenCatalog(query: String) {
        val clean = query.trim()
        _catalogState.update { it.copy(query = query, isSearching = true, errorMessage = null) }
        viewModelScope.launch {
            val res = OfflineDownloadRepository.searchOpenLicenseMusic(clean)
            res.onSuccess { list ->
                _catalogState.update {
                    it.copy(isSearching = false, results = list, errorMessage = null)
                }
            }.onFailure { err ->
                _catalogState.update {
                    it.copy(
                        isSearching = false,
                        errorMessage = err.localizedMessage ?: "Could not search open-license catalog"
                    )
                }
            }
        }
    }

    fun downloadCatalogTrack(
        track: DownloadableCatalogTrack,
        formatOption: com.pocketdev.sonance2.data.DownloadFormatOption? = null,
        playlistName: String = ""
    ) {
        val chosenUrl = formatOption?.downloadUrl ?: track.downloadUrl
        val chosenSize = formatOption?.sizeBytes?.takeIf { it > 0L } ?: track.expectedSizeBytes
        OfflineDownloadRepository.startDownload(
            id = if (formatOption != null) "${track.id}_${formatOption.extension}" else track.id,
            title = track.title,
            artist = track.artist,
            album = track.album,
            genre = track.genre,
            playlistName = playlistName,
            sourceUrl = chosenUrl,
            artworkUrl = track.artworkUrl,
            durationText = track.durationText,
            licenseInfo = track.license,
            expectedSizeBytes = chosenSize
        )
    }

    fun downloadDirectAudioUrl(url: String, title: String, artist: String) {
        OfflineDownloadRepository.startDownload(
            title = title,
            artist = artist,
            sourceUrl = url,
            licenseInfo = "User-Provided Direct Audio URL"
        )
    }

    fun importLocalDocumentUri(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            OfflineDownloadRepository.importLocalUriToOfflineStorage(ctx, uri)
        }
    }

    /**
     * Evaluates a playlist for offline downloads: downloads permitted tracks and honestly reports
     * how many protected YouTube/Spotify tracks were skipped due to licensing/DRM restrictions.
     */
    fun downloadPermittedPlaylistTracks(playlist: Playlist): Pair<Int, Int> {
        var started = 0
        var restricted = 0
        playlist.tracks.forEach { track ->
            if (!OfflineDownloadRepository.isProtectedStreamingTrack(track)) {
                val url = track.streamPageUrl.trim()
                if (url.startsWith("http://") || url.startsWith("https://")) {
                    OfflineDownloadRepository.startDownload(
                        id = track.videoId,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        genre = track.genre,
                        playlistName = playlist.name,
                        sourceUrl = url,
                        artworkUrl = track.thumbnailUrl,
                        durationText = track.duration
                    )
                    started++
                } else {
                    restricted++
                }
            } else {
                restricted++
            }
        }
        return started to restricted
    }

    fun canDownloadTrackDirectly(track: MusicTrack): Boolean =
        !OfflineDownloadRepository.isProtectedStreamingTrack(track)

    fun resolveTrackDownloadState(track: MusicTrack): TrackDownloadUiState =
        OfflineDownloadRepository.resolveTrackDownloadState(track, downloads.value)

    fun requestTrackDownload(track: MusicTrack): Result<OfflineDownloadItem> =
        OfflineDownloadRepository.requestTrackDownload(track)

    fun pauseDownload(id: String) = OfflineDownloadRepository.pauseDownload(id)
    fun resumeDownload(id: String) = OfflineDownloadRepository.resumeDownload(id)
    fun cancelDownload(id: String) = OfflineDownloadRepository.cancelDownload(id)
    fun removeDownload(id: String) = OfflineDownloadRepository.removeDownload(id)

    fun clearStreamCache() {
        CacheManager.clearCache()
        runCatching { getApplication<Application>().cacheDir.deleteRecursively() }
        OfflineDownloadRepository.refreshStorageSummary()
    }
}
