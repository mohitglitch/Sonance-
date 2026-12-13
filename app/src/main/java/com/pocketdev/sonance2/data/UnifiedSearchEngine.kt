package com.pocketdev.sonance2.data

import java.io.File

/**
 * Pure, deterministic unified search helper combining local device audio + completed app-managed
 * offline downloads with YouTube catalog results, with strict source fidelity and deduplication.
 */
object UnifiedSearchEngine {

    /**
     * Collects all available local & downloaded audio tracks, verifying on-disk file existence for
     * `file://` items and removing duplicates so the same recording never appears twice locally.
     */
    fun collectAvailableLocalTracks(
        deviceTracks: List<MusicTrack>,
        downloads: List<OfflineDownloadItem>,
        verifyFileExists: (String) -> Boolean = { path -> File(path).exists() && File(path).length() > 0L }
    ): List<MusicTrack> {
        val seenUris = HashSet<String>()
        val seenKeys = HashSet<String>()
        val result = mutableListOf<MusicTrack>()

        // 1. Completed app-managed offline downloads first (verified on disk)
        for (item in downloads) {
            if (item.status != DownloadStatus.COMPLETED) continue
            if (!verifyFileExists(item.localFilePath)) continue
            val track = item.toMusicTrack()
            val uriKey = track.localUri.orEmpty().lowercase()
            val metaKey = normalizedTrackKey(track.title, track.artist)
            if (uriKey.isNotBlank() && seenUris.add(uriKey) && seenKeys.add(metaKey)) {
                result.add(track)
            }
        }

        // 2. Device MediaStore local songs
        for (track in deviceTracks) {
            if (!track.isLocal) continue
            val uri = track.localUri.orEmpty()
            if (uri.startsWith("file://")) {
                val path = uri.removePrefix("file://")
                if (!verifyFileExists(path)) continue
            }
            val uriKey = uri.lowercase()
            val metaKey = normalizedTrackKey(track.title, track.artist)
            if (uriKey.isNotBlank() && seenUris.add(uriKey) && seenKeys.add(metaKey)) {
                result.add(track)
            }
        }

        return result
    }

    /**
     * Searches local & downloaded tracks immediately (100% offline-capable) and ranks matches
     * by relevance (exact title > prefix > substring > multi-token match across title/artist/album).
     */
    fun searchLocalTracks(
        query: String,
        localPool: List<MusicTrack>
    ): List<MusicTrack> {
        val clean = query.trim().lowercase()
        if (clean.isBlank()) return emptyList()
        val tokens = clean.split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()

        return localPool.mapNotNull { track ->
            val titleL = track.title.lowercase()
            val artistL = track.artist.lowercase()
            val albumL = track.album.lowercase()
            val haystack = "$titleL $artistL $albumL"

            val allTokensMatch = tokens.all { it in haystack }
            if (!allTokensMatch) return@mapNotNull null

            val score = when {
                titleL == clean -> 100
                titleL.startsWith(clean) -> 85
                clean in titleL -> 70
                artistL == clean -> 65
                artistL.startsWith(clean) -> 55
                clean in artistL -> 45
                else -> 30
            }
            track to score
        }
            .sortedWith(compareByDescending<Pair<MusicTrack, Int>> { it.second }.thenBy { it.first.title.lowercase() })
            .map { it.first }
    }

    /**
     * Deduplicates YouTube results against local tracks and against themselves:
     * - If a YouTube track is already present locally (matching normalized title + primary artist,
     *   or matching videoId), the local version is preferred and the YouTube duplicate is filtered out.
     * - Never modifies a YouTube track to appear local or vice versa.
     */
    fun deduplicateYouTubeResults(
        youtubeTracks: List<MusicTrack>,
        localPool: List<MusicTrack>
    ): List<MusicTrack> {
        val localKeys = localPool.map { normalizedTrackKey(it.title, it.artist) }.toHashSet()
        val localVideoIds = localPool.map { it.videoId.removePrefix("offline_") }.toHashSet()
        val seenYtIds = HashSet<String>()
        val seenYtKeys = HashSet<String>()

        return youtubeTracks.filter { yt ->
            if (yt.isLocal) return@filter false
            if (yt.videoId in localVideoIds) return@filter false
            val key = normalizedTrackKey(yt.title, yt.artist)
            if (key in localKeys) return@filter false
            seenYtIds.add(yt.videoId) && seenYtKeys.add(key)
        }
    }

    fun normalizedTrackKey(title: String, artist: String): String {
        val normTitle = normalizeText(title)
        val primaryArtist = artist
            .replace(Regex("""\s*-\s*topic$""", RegexOption.IGNORE_CASE), "")
            .split(",", "&", "feat.", "ft.", ignoreCase = true)
            .firstOrNull()
            .orEmpty()
        val normArtist = normalizeText(primaryArtist)
        return "$normTitle::$normArtist"
    }

    private fun normalizeText(s: String): String =
        s.lowercase()
            .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), "")
            .replace(Regex("[^a-z0-9]"), "")
}
