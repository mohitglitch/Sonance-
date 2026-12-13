package com.pocketdev.sonance2.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import java.util.UUID

/**
 * Local persistent repository for user playlists, Liked Songs, and recent searches.
 */
object PlaylistRepository {

    private const val PREFS_NAME = "sonance_library"
    private const val KEY_PLAYLISTS = "playlists_json"
    private const val KEY_RECENT_SEARCHES = "recent_searches_json"
    private const val KEY_RECENTLY_PLAYED = "recently_played_json"
    private const val MAX_RECENT_SEARCHES = 8
    private const val MAX_RECENTLY_PLAYED = 15

    private var prefs: SharedPreferences? = null
    private val lock = Any()

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    private val _recentSearches = MutableStateFlow<List<String>>(emptyList())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    private val _recentlyPlayed = MutableStateFlow<List<MusicTrack>>(emptyList())
    val recentlyPlayed: StateFlow<List<MusicTrack>> = _recentlyPlayed.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs == null) {
                prefs = context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
            loadAllLocked()
        }
    }

    private fun loadAllLocked() {
        val sp = prefs ?: return
        val rawPlaylists = sp.getString(KEY_PLAYLISTS, null)
        val parsed = if (!rawPlaylists.isNullOrBlank()) {
            try {
                val arr = JSONArray(rawPlaylists)
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { Playlist.fromJson(it)?.let(::add) }
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }

        // Ensure the system Favorites playlist always exists first
        val ensured = if (parsed.any { it.id == Playlist.FAVORITES_ID }) {
            val fav = parsed.first { it.id == Playlist.FAVORITES_ID }
                .copy(isSystemFavorites = true)
            listOf(fav) + parsed.filterNot { it.id == Playlist.FAVORITES_ID }
        } else {
            listOf(
                Playlist(
                    id = Playlist.FAVORITES_ID,
                    name = "Liked Songs",
                    tracks = emptyList(),
                    isSystemFavorites = true
                )
            ) + parsed
        }
        _playlists.value = ensured
        if (rawPlaylists.isNullOrBlank()) {
            savePlaylistsLocked(ensured)
        }

        val rawSearches = sp.getString(KEY_RECENT_SEARCHES, null)
        _recentSearches.value = if (!rawSearches.isNullOrBlank()) {
            try {
                val arr = JSONArray(rawSearches)
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }

        val rawPlayed = sp.getString(KEY_RECENTLY_PLAYED, null)
        _recentlyPlayed.value = if (!rawPlayed.isNullOrBlank()) {
            MusicTrack.listFromJson(rawPlayed)
        } else {
            emptyList()
        }
    }

    private fun savePlaylistsLocked(list: List<Playlist>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs?.edit()?.putString(KEY_PLAYLISTS, arr.toString())?.apply()
    }

    fun isFavorite(videoId: String): Boolean {
        return _playlists.value
            .firstOrNull { it.id == Playlist.FAVORITES_ID }
            ?.tracks
            ?.any { it.videoId == videoId } == true
    }

    fun toggleFavorite(track: MusicTrack): Boolean {
        return synchronized(lock) {
            val currentlyFav = isFavorite(track.videoId)
            val updated = _playlists.value.map { playlist ->
                if (playlist.id != Playlist.FAVORITES_ID) {
                    playlist
                } else if (currentlyFav) {
                    playlist.copy(tracks = playlist.tracks.filterNot { it.videoId == track.videoId })
                } else {
                    playlist.copy(tracks = listOf(track) + playlist.tracks)
                }
            }
            _playlists.value = updated
            savePlaylistsLocked(updated)
            !currentlyFav
        }
    }

    fun createPlaylist(name: String, initialTrack: MusicTrack? = null): Playlist? {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return null
        return synchronized(lock) {
            val newPlaylist = Playlist(
                id = UUID.randomUUID().toString(),
                name = cleanName,
                tracks = listOfNotNull(initialTrack),
                createdAt = System.currentTimeMillis(),
                isSystemFavorites = false
            )
            val updated = _playlists.value + newPlaylist
            _playlists.value = updated
            savePlaylistsLocked(updated)
            newPlaylist
        }
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isBlank() || playlistId == Playlist.FAVORITES_ID) return
        synchronized(lock) {
            val updated = _playlists.value.map {
                if (it.id == playlistId) it.copy(name = clean) else it
            }
            _playlists.value = updated
            savePlaylistsLocked(updated)
        }
    }

    fun deletePlaylist(playlistId: String): Pair<Playlist, Int>? {
        if (playlistId == Playlist.FAVORITES_ID) return null
        return synchronized(lock) {
            val current = _playlists.value
            val index = current.indexOfFirst { it.id == playlistId }
            if (index < 0) return null
            val target = current[index]
            val updated = current.filterNot { it.id == playlistId }
            _playlists.value = updated
            savePlaylistsLocked(updated)
            target to index
        }
    }

    fun restorePlaylist(playlist: Playlist, index: Int) {
        synchronized(lock) {
            if (_playlists.value.any { it.id == playlist.id }) return
            val mutable = _playlists.value.toMutableList()
            val safeIndex = index.coerceIn(1, mutable.size)
            mutable.add(safeIndex, playlist)
            _playlists.value = mutable
            savePlaylistsLocked(mutable)
        }
    }

    /**
     * Adds [track] to [playlistId] if not already present. Returns true if added.
     */
    fun addTrackToPlaylist(playlistId: String, track: MusicTrack): Boolean {
        return synchronized(lock) {
            var added = false
            val updated = _playlists.value.map { playlist ->
                if (playlist.id != playlistId) {
                    playlist
                } else if (playlist.tracks.any { it.videoId == track.videoId }) {
                    playlist
                } else {
                    added = true
                    playlist.copy(tracks = playlist.tracks + track)
                }
            }
            if (added) {
                _playlists.value = updated
                savePlaylistsLocked(updated)
            }
            added
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, videoId: String): Pair<MusicTrack, Int>? {
        return synchronized(lock) {
            var removed: Pair<MusicTrack, Int>? = null
            val updated = _playlists.value.map { playlist ->
                if (playlist.id != playlistId) {
                    playlist
                } else {
                    val idx = playlist.tracks.indexOfFirst { it.videoId == videoId }
                    if (idx >= 0) {
                        removed = playlist.tracks[idx] to idx
                        playlist.copy(tracks = playlist.tracks.filterIndexed { i, _ -> i != idx })
                    } else {
                        playlist
                    }
                }
            }
            if (removed != null) {
                _playlists.value = updated
                savePlaylistsLocked(updated)
            }
            removed
        }
    }

    fun insertTrackInPlaylist(playlistId: String, track: MusicTrack, index: Int) {
        synchronized(lock) {
            val updated = _playlists.value.map { playlist ->
                if (playlist.id != playlistId || playlist.tracks.any { it.videoId == track.videoId }) {
                    playlist
                } else {
                    val mutable = playlist.tracks.toMutableList()
                    mutable.add(index.coerceIn(0, mutable.size), track)
                    playlist.copy(tracks = mutable)
                }
            }
            _playlists.value = updated
            savePlaylistsLocked(updated)
        }
    }

    fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        synchronized(lock) {
            val updated = (listOf(clean) + _recentSearches.value.filterNot {
                it.equals(clean, ignoreCase = true)
            }).take(MAX_RECENT_SEARCHES)
            _recentSearches.value = updated
            val arr = JSONArray().apply { updated.forEach { put(it) } }
            prefs?.edit()?.putString(KEY_RECENT_SEARCHES, arr.toString())?.apply()
        }
    }

    fun removeRecentSearch(query: String) {
        synchronized(lock) {
            val updated = _recentSearches.value.filterNot { it == query }
            _recentSearches.value = updated
            val arr = JSONArray().apply { updated.forEach { put(it) } }
            prefs?.edit()?.putString(KEY_RECENT_SEARCHES, arr.toString())?.apply()
        }
    }

    fun clearRecentSearches() {
        synchronized(lock) {
            _recentSearches.value = emptyList()
            prefs?.edit()?.remove(KEY_RECENT_SEARCHES)?.apply()
        }
    }

    fun recordRecentlyPlayed(track: MusicTrack) {
        synchronized(lock) {
            val updated = (listOf(track) + _recentlyPlayed.value.filterNot {
                it.videoId == track.videoId
            }).take(MAX_RECENTLY_PLAYED)
            _recentlyPlayed.value = updated
            prefs?.edit()?.putString(KEY_RECENTLY_PLAYED, MusicTrack.listToJson(updated))?.apply()
        }
    }
}
