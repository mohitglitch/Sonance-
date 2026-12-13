package com.pocketdev.sonance2.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class LyricsData(
    val syncedLines: List<LyricLine> = emptyList(),
    val plainLyrics: String? = null,
    val source: String = "LRCLIB",
    val attributionUrl: String? = null,
    val isInstrumental: Boolean = false
) {
    val isSynced: Boolean get() = syncedLines.isNotEmpty()
    val hasAnyLyrics: Boolean get() = syncedLines.isNotEmpty() || !plainLyrics.isNullOrBlank() || isInstrumental
}

data class LyricsQuery(
    val track: MusicTrack,
    val cleanTitle: String,
    val cleanArtist: String,
    val album: String,
    val durationSec: Int?
)

interface LyricsProvider {
    val id: String
    val displayName: String
    suspend fun fetch(query: LyricsQuery): LyricsData?
}

/**
 * Modular multi-provider lyrics service supporting:
 * 1. Local sidecar `.lrc` files (for local/offline audio)
 * 2. LRCLIB (primary open synced LRC & instrumental metadata provider)
 * 3. Lyrics.ovh (secondary fallback for unsynchronized lyrics)
 */
object LyricsRepository {

    private const val LYRICS_CACHE_TTL_MS = 7L * 24 * 60 * 60 * 1000L
    private const val USER_AGENT = "Sonance2/1.0 (https://github.com/pocketdev/sonance2)"

    private val TITLE_NOISE_REGEX = Regex(
        """\s*[\(\[](official\s*(music\s*)?video|official\s*audio|lyric\s*video|lyrics|audio|hd|4k|hq|visualizer|explicit|remastered.*?)[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val FEAT_REGEX = Regex("""\s*[\(\[](feat\.?|ft\.?)\s+[^\)\]]+[\)\]]""", RegexOption.IGNORE_CASE)
    private val LRC_TAG_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]""")

    private val providers: List<LyricsProvider> = listOf(
        LocalSidecarLrcProvider(),
        LrclibLyricsProvider(),
        LyricsOvhProvider()
    )

    suspend fun getLyrics(
        track: MusicTrack,
        durationMs: Long = 0L,
        forceRefresh: Boolean = false
    ): LyricsData? = withContext(Dispatchers.IO) {
        val pref = SettingsRepository.settings.value.lyricsProviderPref
        val cacheKey = "lyrics_v3_${pref.name}_${track.videoId}"
        if (forceRefresh) {
            CacheManager.putCache(cacheKey, "")
        }

        val cachedJson = try {
            if (!forceRefresh) {
                val res = CacheManager.getCachedOrFetch(cacheKey, LYRICS_CACHE_TTL_MS) {
                    fetchAcrossProviders(track, durationMs)?.let(::serializeLyrics)
                }
                res.data?.takeIf { it.isNotBlank() }
            } else {
                fetchAcrossProviders(track, durationMs)?.let { fresh ->
                    serializeLyrics(fresh).also { CacheManager.putCache(cacheKey, it) }
                }
            }
        } catch (_: Exception) {
            fetchAcrossProviders(track, durationMs)?.let(::serializeLyrics)
        }

        cachedJson?.let(::deserializeLyrics)
    }

    private suspend fun fetchAcrossProviders(track: MusicTrack, durationMs: Long): LyricsData? {
        val durationSec = durationMs
            .takeIf { it > 0L }
            ?.let { (it / 1000L).toInt() }
            ?: parseDurationSec(track.duration)

        val query = LyricsQuery(
            track = track,
            cleanTitle = cleanTitle(track.title),
            cleanArtist = cleanArtist(track.artist),
            album = track.album.trim(),
            durationSec = durationSec
        )

        val activeProviders = when (SettingsRepository.settings.value.lyricsProviderPref) {
            LyricsProviderPref.AUTO -> providers
            LyricsProviderPref.LRCLIB -> providers.filter { it.id == "local_lrc" || it.id == "lrclib" }
            LyricsProviderPref.LYRICS_OVH -> providers.filter { it.id == "local_lrc" || it.id == "lyrics_ovh" }
            LyricsProviderPref.LOCAL_ONLY -> providers.filter { it.id == "local_lrc" }
        }

        var fallbackPlain: LyricsData? = null
        for (provider in activeProviders) {
            val result = try {
                provider.fetch(query)
            } catch (_: Exception) {
                null
            } ?: continue

            if (result.isSynced || result.isInstrumental) {
                return result
            }
            if (fallbackPlain == null && result.hasAnyLyrics) {
                fallbackPlain = result
            }
        }
        return fallbackPlain
    }

    private class LocalSidecarLrcProvider : LyricsProvider {
        override val id = "local_lrc"
        override val displayName = "Local LRC"

        override suspend fun fetch(query: LyricsQuery): LyricsData? {
            val localUri = query.track.localUri ?: return null
            val parsed = runCatching { Uri.parse(localUri) }.getOrNull() ?: return null
            if (parsed.scheme != "file" || parsed.path.isNullOrBlank()) return null
            val audioFile = File(parsed.path!!)
            val lrcFile = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc")
            if (!lrcFile.exists() || !lrcFile.canRead()) return null
            val raw = runCatching { lrcFile.readText() }.getOrNull()?.trim() ?: return null
            if (raw.isBlank()) return null
            val synced = parseLrc(raw)
            return if (synced.isNotEmpty()) {
                LyricsData(syncedLines = synced, source = displayName)
            } else {
                LyricsData(plainLyrics = raw, source = displayName)
            }
        }
    }

    private class LrclibLyricsProvider : LyricsProvider {
        override val id = "lrclib"
        override val displayName = "LRCLIB"

        override suspend fun fetch(query: LyricsQuery): LyricsData? {
            if (query.cleanTitle.isBlank()) return null

            fetchGetEndpoint(
                artist = query.cleanArtist,
                title = query.cleanTitle,
                album = query.album,
                durationSec = query.durationSec
            )?.let { return it }

            fetchSearchEndpoint("${query.cleanArtist} ${query.cleanTitle}", query)?.let { return it }

            if (query.cleanTitle != "${query.cleanArtist} ${query.cleanTitle}") {
                fetchSearchEndpoint(query.cleanTitle, query)?.let { return it }
            }
            return null
        }

        private fun fetchGetEndpoint(
            artist: String,
            title: String,
            album: String,
            durationSec: Int?
        ): LyricsData? {
            return try {
                val urlBuilder = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
                    .addQueryParameter("artist_name", artist)
                    .addQueryParameter("track_name", title)
                if (album.isNotBlank()) {
                    urlBuilder.addQueryParameter("album_name", album)
                }
                if (durationSec != null && durationSec > 10) {
                    urlBuilder.addQueryParameter("duration", durationSec.toString())
                }

                val request = Request.Builder()
                    .url(urlBuilder.build())
                    .addHeader("User-Agent", USER_AGENT)
                    .get()
                    .build()

                InnerTubeClient.httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return null
                    val body = response.body?.string() ?: return null
                    parseLrclibItem(JSONObject(body))
                }
            } catch (_: Exception) {
                null
            }
        }

        private fun fetchSearchEndpoint(searchQuery: String, query: LyricsQuery): LyricsData? {
            if (searchQuery.isBlank()) return null
            return try {
                val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
                    .addQueryParameter("q", searchQuery)
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .addHeader("User-Agent", USER_AGENT)
                    .get()
                    .build()

                InnerTubeClient.httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return null
                    val body = response.body?.string() ?: return null
                    val arr = JSONArray(body)
                    var bestPlain: LyricsData? = null
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val candTitle = item.optString("trackName", "")
                        val candArtist = item.optString("artistName", "")
                        if (!isPlausibleLyricsMatch(query.cleanTitle, query.cleanArtist, candTitle, candArtist)) {
                            continue
                        }
                        val parsed = parseLrclibItem(item) ?: continue
                        if (parsed.isSynced || parsed.isInstrumental) return parsed
                        if (bestPlain == null && parsed.hasAnyLyrics) {
                            bestPlain = parsed
                        }
                    }
                    bestPlain
                }
            } catch (_: Exception) {
                null
            }
        }

        private fun parseLrclibItem(obj: JSONObject): LyricsData? {
            val isInstrumental = obj.optBoolean("instrumental", false)
            val syncedRaw = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
            val plainRaw = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }

            val syncedLines = syncedRaw?.let(::parseLrc).orEmpty()
            if (isInstrumental && syncedLines.isEmpty() && plainRaw.isNullOrBlank()) {
                return LyricsData(
                    source = displayName,
                    attributionUrl = "https://lrclib.net",
                    isInstrumental = true
                )
            }
            if (syncedLines.isEmpty() && plainRaw.isNullOrBlank()) return null

            return LyricsData(
                syncedLines = syncedLines,
                plainLyrics = plainRaw?.trim(),
                source = displayName,
                attributionUrl = "https://lrclib.net",
                isInstrumental = false
            )
        }
    }

    private class LyricsOvhProvider : LyricsProvider {
        override val id = "lyrics_ovh"
        override val displayName = "Lyrics.ovh"

        override suspend fun fetch(query: LyricsQuery): LyricsData? {
            if (query.cleanArtist.isBlank() || query.cleanTitle.isBlank()) return null
            if (query.cleanArtist.equals("Unknown Artist", ignoreCase = true)) return null
            return try {
                val url = "https://api.lyrics.ovh/v1".toHttpUrl().newBuilder()
                    .addPathSegment(query.cleanArtist)
                    .addPathSegment(query.cleanTitle)
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .addHeader("User-Agent", USER_AGENT)
                    .addHeader("Accept", "application/json")
                    .get()
                    .build()

                InnerTubeClient.httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return null
                    val body = response.body?.string()?.trim() ?: return null
                    if (!body.startsWith("{")) return null
                    val obj = JSONObject(body)
                    val lyrics = obj.optString("lyrics", "").trim()
                    if (lyrics.length < 15 || lyrics.contains("<html", ignoreCase = true)) {
                        return null
                    }
                    LyricsData(
                        plainLyrics = lyrics,
                        source = displayName,
                        attributionUrl = "https://lyrics.ovh"
                    )
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    fun parseLrc(lrc: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        lrc.lineSequence().forEach { rawLine ->
            val matches = LRC_TAG_REGEX.findAll(rawLine).toList()
            if (matches.isEmpty()) return@forEach

            val text = rawLine.replace(LRC_TAG_REGEX, "").trim()
            if (text.isEmpty()) return@forEach

            for (match in matches) {
                val min = match.groupValues[1].toLongOrNull() ?: continue
                val sec = match.groupValues[2].toLongOrNull() ?: continue
                val fracStr = match.groupValues[3]
                val fracMs = when (fracStr.length) {
                    0 -> 0L
                    1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                    else -> fracStr.take(3).toLongOrNull() ?: 0L
                }
                val timeMs = (min * 60L + sec) * 1000L + fracMs
                lines.add(LyricLine(timeMs = timeMs, text = text))
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    internal fun isPlausibleLyricsMatch(
        requestedTitle: String,
        requestedArtist: String,
        candidateTitle: String,
        candidateArtist: String
    ): Boolean {
        val reqT = requestedTitle.lowercase().replace(Regex("[^a-z0-9]"), "")
        val candT = candidateTitle.lowercase().replace(Regex("[^a-z0-9]"), "")
        if (reqT.isBlank() || candT.isBlank()) return false
        val titleOk = reqT == candT || reqT in candT || candT in reqT
        if (!titleOk) return false
        if (requestedArtist.isBlank() || requestedArtist.equals("Unknown Artist", ignoreCase = true)) {
            return true
        }
        val reqA = requestedArtist.lowercase().replace(Regex("[^a-z0-9]"), "")
        val candA = candidateArtist.lowercase().replace(Regex("[^a-z0-9]"), "")
        return reqA.isBlank() || candA.isBlank() || reqA in candA || candA in reqA
    }

    private fun cleanTitle(title: String): String {
        return title
            .replace(TITLE_NOISE_REGEX, "")
            .replace(FEAT_REGEX, "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun cleanArtist(artist: String): String {
        return artist
            .replace(" - Topic", "", ignoreCase = true)
            .split("&", ",", "feat.", "ft.", ignoreCase = true)
            .firstOrNull()
            ?.trim()
            .orEmpty()
            .ifBlank { artist.trim() }
    }

    private fun parseDurationSec(duration: String): Int? {
        if (duration.isBlank()) return null
        val parts = duration.split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> null
        }
    }

    private fun serializeLyrics(data: LyricsData): String {
        return JSONObject().apply {
            put("source", data.source)
            put("attributionUrl", data.attributionUrl ?: "")
            put("isInstrumental", data.isInstrumental)
            put("plainLyrics", data.plainLyrics ?: "")
            put("syncedLines", JSONArray().apply {
                data.syncedLines.forEach { line ->
                    put(JSONObject().apply {
                        put("timeMs", line.timeMs)
                        put("text", line.text)
                    })
                }
            })
        }.toString()
    }

    private fun deserializeLyrics(raw: String): LyricsData? {
        return try {
            val obj = JSONObject(raw)
            val isInstrumental = obj.optBoolean("isInstrumental", false)
            val plain = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() }
            val syncedArr = obj.optJSONArray("syncedLines")
            val synced = buildList {
                if (syncedArr != null) {
                    for (i in 0 until syncedArr.length()) {
                        val lineObj = syncedArr.optJSONObject(i) ?: continue
                        val text = lineObj.optString("text", "")
                        if (text.isNotBlank()) {
                            add(LyricLine(timeMs = lineObj.optLong("timeMs", 0L), text = text))
                        }
                    }
                }
            }
            if (!isInstrumental && synced.isEmpty() && plain.isNullOrBlank()) null
            else LyricsData(
                syncedLines = synced,
                plainLyrics = plain,
                source = obj.optString("source", "LRCLIB"),
                attributionUrl = obj.optString("attributionUrl", "").takeIf { it.isNotBlank() },
                isInstrumental = isInstrumental
            )
        } catch (_: Exception) {
            null
        }
    }
}
