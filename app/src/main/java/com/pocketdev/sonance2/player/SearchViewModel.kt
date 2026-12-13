package com.pocketdev.sonance2.player

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pocketdev.sonance2.data.InnerTubeClient
import com.pocketdev.sonance2.data.LocalAudioRepository
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.OfflineDownloadRepository
import com.pocketdev.sonance2.data.PlaylistRepository
import com.pocketdev.sonance2.data.UnifiedSearchEngine
import com.pocketdev.sonance2.data.YouTubeSearchResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SearchSourceFilter(val label: String) {
    ALL("All"),
    LOCAL("Local"),
    YOUTUBE("YouTube")
}

data class SearchState(
    val query: String = "",
    val sourceFilter: SearchSourceFilter = SearchSourceFilter.ALL,
    val localResults: List<MusicTrack> = emptyList(),
    val youtubeResults: List<MusicTrack> = emptyList(),
    val isSearchingYoutube: Boolean = false,
    val hasSearched: Boolean = false,
    val youtubeErrorMessage: String? = null,
    val recentSearches: List<String> = emptyList()
) {
    val visibleLocalResults: List<MusicTrack>
        get() = if (sourceFilter == SearchSourceFilter.YOUTUBE) emptyList() else localResults

    val visibleYoutubeResults: List<MusicTrack>
        get() = if (sourceFilter == SearchSourceFilter.LOCAL) emptyList() else youtubeResults

    val totalVisibleCount: Int
        get() = visibleLocalResults.size + visibleYoutubeResults.size
}

class SearchViewModel : ViewModel() {

    private val _state = MutableStateFlow(
        SearchState(recentSearches = PlaylistRepository.recentSearches.value)
    )
    val state: StateFlow<SearchState> = _state.asStateFlow()

    private var youtubeSearchJob: Job? = null
    private var activeSearchToken = 0L
    private var lastYoutubeFetchedQuery: String = ""
    private var rawYoutubeCache: List<MusicTrack> = emptyList()

    init {
        viewModelScope.launch {
            PlaylistRepository.recentSearches.collect { recents ->
                _state.update { it.copy(recentSearches = recents) }
            }
        }
        // Keep local search results fresh if device library or offline downloads update
        viewModelScope.launch {
            LocalAudioRepository.tracks.collect {
                val q = _state.value.query.trim()
                if (q.isNotEmpty()) refreshLocalAndDedupe(q)
            }
        }
        viewModelScope.launch {
            OfflineDownloadRepository.downloads.collect {
                val q = _state.value.query.trim()
                if (q.isNotEmpty()) refreshLocalAndDedupe(q)
            }
        }
    }

    fun setSourceFilter(filter: SearchSourceFilter) {
        // Changing filters NEVER clears the search query
        _state.update { it.copy(sourceFilter = filter) }
        val q = _state.value.query.trim()
        if (q.length >= 2 && filter != SearchSourceFilter.LOCAL && lastYoutubeFetchedQuery != q && !_state.value.isSearchingYoutube) {
            youtubeSearchJob?.cancel()
            youtubeSearchJob = viewModelScope.launch {
                performYouTubeSearch(q, saveHistory = false)
            }
        }
    }

    fun onQueryChanged(query: String) {
        _state.update { it.copy(query = query, youtubeErrorMessage = null) }
        youtubeSearchJob?.cancel()
        val trimmed = query.trim()

        if (trimmed.isEmpty()) {
            activeSearchToken++
            lastYoutubeFetchedQuery = ""
            rawYoutubeCache = emptyList()
            _state.update {
                it.copy(
                    localResults = emptyList(),
                    youtubeResults = emptyList(),
                    isSearchingYoutube = false,
                    hasSearched = false,
                    youtubeErrorMessage = null
                )
            }
            return
        }

        // 1. Immediate offline-capable local search (zero network delay)
        refreshLocalAndDedupe(trimmed)
        _state.update { it.copy(hasSearched = true) }

        // 2. Debounced asynchronous YouTube catalog search
        if (trimmed.length >= 2 && _state.value.sourceFilter != SearchSourceFilter.LOCAL) {
            youtubeSearchJob = viewModelScope.launch {
                delay(400)
                performYouTubeSearch(trimmed, saveHistory = false)
            }
        } else {
            _state.update { it.copy(isSearchingYoutube = false) }
        }
    }

    fun search(overrideQuery: String? = null) {
        val query = (overrideQuery ?: _state.value.query).trim()
        if (query.isBlank()) return
        if (overrideQuery != null) {
            _state.update { it.copy(query = query) }
        }
        PlaylistRepository.addRecentSearch(query)
        refreshLocalAndDedupe(query)
        _state.update { it.copy(hasSearched = true, youtubeErrorMessage = null) }

        youtubeSearchJob?.cancel()
        if (_state.value.sourceFilter != SearchSourceFilter.LOCAL) {
            youtubeSearchJob = viewModelScope.launch {
                performYouTubeSearch(query, saveHistory = false)
            }
        }
    }

    fun clearQuery() = onQueryChanged("")

    fun dismissError() = _state.update { it.copy(youtubeErrorMessage = null) }

    fun removeRecentSearch(query: String) = PlaylistRepository.removeRecentSearch(query)

    fun clearRecentSearches() = PlaylistRepository.clearRecentSearches()

    private fun refreshLocalAndDedupe(query: String) {
        val localPool = UnifiedSearchEngine.collectAvailableLocalTracks(
            deviceTracks = LocalAudioRepository.tracks.value,
            downloads = OfflineDownloadRepository.downloads.value
        )
        val localMatches = UnifiedSearchEngine.searchLocalTracks(query, localPool)
        val dedupedYoutube = if (lastYoutubeFetchedQuery == query) {
            UnifiedSearchEngine.deduplicateYouTubeResults(rawYoutubeCache, localPool)
        } else {
            _state.value.youtubeResults
        }
        _state.update {
            it.copy(
                localResults = localMatches,
                youtubeResults = dedupedYoutube
            )
        }
    }

    private suspend fun performYouTubeSearch(query: String, saveHistory: Boolean) {
        val token = ++activeSearchToken
        _state.update { it.copy(isSearchingYoutube = true, hasSearched = true, youtubeErrorMessage = null) }
        if (saveHistory) {
            PlaylistRepository.addRecentSearch(query)
        }

        when (val result = InnerTubeClient.searchWithResult(query)) {
            is YouTubeSearchResult.Success -> {
                if (token == activeSearchToken) {
                    lastYoutubeFetchedQuery = query
                    rawYoutubeCache = result.tracks
                    val localPool = UnifiedSearchEngine.collectAvailableLocalTracks(
                        deviceTracks = LocalAudioRepository.tracks.value,
                        downloads = OfflineDownloadRepository.downloads.value
                    )
                    val deduped = UnifiedSearchEngine.deduplicateYouTubeResults(result.tracks, localPool)
                    _state.update {
                        it.copy(
                            youtubeResults = deduped,
                            isSearchingYoutube = false,
                            youtubeErrorMessage = null
                        )
                    }
                }
            }
            is YouTubeSearchResult.Failure -> {
                Log.w("SearchViewModel", "YouTube search error for '$query': ${result.errorMessage}")
                if (token == activeSearchToken) {
                    lastYoutubeFetchedQuery = ""
                    rawYoutubeCache = emptyList()
                    _state.update {
                        it.copy(
                            youtubeResults = emptyList(),
                            isSearchingYoutube = false,
                            youtubeErrorMessage = result.errorMessage
                        )
                    }
                }
            }
        }
    }
}
