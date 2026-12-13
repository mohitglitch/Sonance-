package com.pocketdev.sonance2.data

import org.json.JSONArray
import org.json.JSONObject

data class Playlist(
    val id: String,
    val name: String,
    val tracks: List<MusicTrack> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val isSystemFavorites: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("createdAt", createdAt)
        put("isSystemFavorites", isSystemFavorites)
        put("tracks", JSONArray().apply {
            tracks.forEach { put(it.toJson()) }
        })
    }

    companion object {
        const val FAVORITES_ID = "favorites"

        fun fromJson(obj: JSONObject): Playlist? {
            val id = obj.optString("id", "")
            val name = obj.optString("name", "")
            if (id.isBlank() || name.isBlank()) return null
            val tracksArray = obj.optJSONArray("tracks")
            val tracks = buildList {
                if (tracksArray != null) {
                    for (i in 0 until tracksArray.length()) {
                        tracksArray.optJSONObject(i)?.let { trackObj ->
                            MusicTrack.fromJson(trackObj)?.let { add(it) }
                        }
                    }
                }
            }
            return Playlist(
                id = id,
                name = name,
                tracks = tracks,
                createdAt = obj.optLong("createdAt", 0L),
                isSystemFavorites = obj.optBoolean("isSystemFavorites", id == FAVORITES_ID)
            )
        }
    }
}
