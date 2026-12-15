package com.pocketdev.sonance2.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketdev.sonance2.data.ArtistSpotlight
import com.pocketdev.sonance2.data.DiscoveryShelf
import com.pocketdev.sonance2.data.HomeDiscoveryRepository
import com.pocketdev.sonance2.data.LocalAudioRepository
import com.pocketdev.sonance2.data.MoodCardSpec
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.PlaylistRepository
import com.pocketdev.sonance2.data.RadioCategory
import com.pocketdev.sonance2.data.RadioStation
import com.pocketdev.sonance2.data.SettingsRepository
import com.pocketdev.sonance2.data.SoundCapsuleRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeDiscoveryState(
    val isLoading: Boolean = false,
    val shelves: List<DiscoveryShelf> = emptyList(),
    val favouriteArtists: List<ArtistSpotlight> = emptyList(),
    val recentStations: List<RadioStation> = emptyList(),
    val activeRadioLoadingId: String? = null,
    val radioError: String? = null,
    val hasLoadedOnce: Boolean = false
)

class HomeDiscoveryViewModel : ViewModel() {

    private val _state = MutableStateFlow(HomeDiscoveryState())
    val state: StateFlow<HomeDiscoveryState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var radioJob: Job? = null

    init {
        viewModelScope.launch {
            HomeDiscoveryRepository.recentStations.collect { stations ->
                _state.update { it.copy(recentStations = stations) }
            }
        }
        viewModelScope.launch {
            PlaylistRepository.recentlyPlayed.collect { recent ->
                val artists = HomeDiscoveryRepository.deriveFavouriteArtists(
                    recentlyPlayed = recent,
                    deviceTracks = LocalAudioRepository.tracks.value
                )
                _state.update { it.copy(favouriteArtists = artists) }
            }
        }
        viewModelScope.launch {
            SoundCapsuleRepository.events.collect {
                val artists = HomeDiscoveryRepository.deriveFavouriteArtists(
                    recentlyPlayed = PlaylistRepository.recentlyPlayed.value,
                    deviceTracks = LocalAudioRepository.tracks.value
                )
                _state.update { it.copy(favouriteArtists = artists) }
            }
        }
        refreshHome(force = false)
    }

    fun refreshHome(force: Boolean = true) {
        if (!force && _state.value.hasLoadedOnce && _state.value.shelves.isNotEmpty()) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val recent = PlaylistRepository.recentlyPlayed.value
            val artists = HomeDiscoveryRepository.deriveFavouriteArtists(
                recentlyPlayed = recent,
                deviceTracks = LocalAudioRepository.tracks.value
            )
            _state.update {
                it.copy(
                    isLoading = true,
                    favouriteArtists = artists
                )
            }
            val settings = SettingsRepository.settings.value
            val shelves = HomeDiscoveryRepository.loadDiscoveryShelves(
                recentlyPlayed = recent,
                favArtists = artists,
                preferredGenres = settings.preferredGenres,
                preferredMoods = settings.preferredMoods
            )
            _state.update {
                it.copy(
                    isLoading = false,
                    shelves = shelves,
                    hasLoadedOnce = true
                )
            }
        }
    }

    fun startRadioStation(
        station: RadioStation,
        onStarted: (RadioStation, List<MusicTrack>) -> Unit
    ) {
        radioJob?.cancel()
        radioJob = viewModelScope.launch {
            _state.update { it.copy(activeRadioLoadingId = station.id, radioError = null) }
            val tracks = HomeDiscoveryRepository.resolveRadioTracks(
                station = station,
                recentlyPlayed = PlaylistRepository.recentlyPlayed.value,
                favArtists = _state.value.favouriteArtists
            )
            if (tracks.isEmpty()) {
                _state.update {
                    it.copy(
                        activeRadioLoadingId = null,
                        radioError = "Could not load tracks for ${station.title}. Check your internet connection."
                    )
                }
            } else {
                _state.update { it.copy(activeRadioLoadingId = null, radioError = null) }
                onStarted(station, tracks)
            }
        }
    }

    fun startMoodRadio(mood: MoodCardSpec, onStarted: (RadioStation, List<MusicTrack>) -> Unit) {
        val station = RadioStation(
            id = mood.id,
            title = "${mood.title} Radio",
            subtitle = mood.subtitle,
            category = RadioCategory.MOOD,
            seedQuery = mood.query,
            accentArgb = mood.colorArgb
        )
        startRadioStation(station, onStarted)
    }

    fun startArtistRadio(artistName: String, artworkUrl: String = "", onStarted: (RadioStation, List<MusicTrack>) -> Unit) {
        val clean = artistName.trim()
        if (clean.isBlank()) return
        val station = RadioStation(
            id = "artist_${clean.lowercase().replace(Regex("[^a-z0-9]"), "_")}",
            title = "$clean Radio",
            subtitle = "Songs by $clean & similar artists",
            category = RadioCategory.ARTIST,
            seedQuery = "$clean similar artists hits mix",
            artworkUrl = artworkUrl,
            accentArgb = 0xFF5C89D6L
        )
        startRadioStation(station, onStarted)
    }

    fun startSongRadio(track: MusicTrack, onStarted: (RadioStation, List<MusicTrack>) -> Unit) {
        val station = RadioStation(
            id = "song_${track.videoId}",
            title = "${track.title} Radio",
            subtitle = "Based on ${track.artist}",
            category = RadioCategory.SONG,
            seedQuery = "${track.artist} ${track.title} similar songs",
            seedTrack = track,
            artworkUrl = track.thumbnailUrl,
            accentArgb = 0xFF7B61FFL
        )
        startRadioStation(station, onStarted)
    }

    fun startPersonalizedRadio(onStarted: (RadioStation, List<MusicTrack>) -> Unit) {
        val station = RadioStation(
            id = "personalized_sonance_radio",
            title = "Your Sonance Radio",
            subtitle = "Personalized from your listening history",
            category = RadioCategory.PERSONALIZED,
            seedQuery = "personalized music mix",
            artworkUrl = PlaylistRepository.recentlyPlayed.value.firstOrNull()?.thumbnailUrl.orEmpty(),
            accentArgb = 0xFF5C89D6L
        )
        startRadioStation(station, onStarted)
    }

    fun dismissRadioError() {
        _state.update { it.copy(radioError = null) }
    }
}
