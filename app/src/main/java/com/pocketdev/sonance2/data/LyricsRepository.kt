package com.pocketdev.sonance2.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class LyricWord(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val endTimeMs: Long? = null,
    val words: List<LyricWord> = emptyList()
) {
    val hasWordSync: Boolean get() = words.isNotEmpty()
}

enum class LyricSyncType(val label: String) {
    WORD_SYNCED("Word-synced"),
    LINE_SYNCED("Line-synced"),
    PLAIN("Plain text"),
    INSTRUMENTAL("Instrumental")
}

enum class LyricsStorageOrigin(val label: String) {
    REMOTE("Online"),
    LOCAL_SIDECAR_LRC("Offline Sidecar (.lrc/.ttml)"),
    APP_CACHE("App Lyrics Cache"),
    EMBEDDED("Embedded Metadata")
}

enum class LyricsProviderStatus(val label: String) {
    FOUND("Found"),
    NOT_FOUND("Not found"),
    LOADING("Loading"),
    UNAVAILABLE("Unavailable"),
    AUTH_REQUIRED("Authentication required"),
    RATE_LIMITED("Rate limited"),
    NOT_CHECKED("Not checked")
}

data class LyricsProviderCheck(
    val providerId: String,
    val displayName: String,
    val status: LyricsProviderStatus,
    val syncType: LyricSyncType? = null,
    val detail: String = ""
)

data class LyricsData(
    val syncedLines: List<LyricLine> = emptyList(),
    val plainLyrics: String? = null,
    val source: String = "LRCLIB",
    val providerId: String = "lrclib",
    val attributionUrl: String? = null,
    val isInstrumental: Boolean = false,
    val storageOrigin: LyricsStorageOrigin = LyricsStorageOrigin.REMOTE,
    val providerChecks: List<LyricsProviderCheck> = emptyList()
) {
    val hasWordSync: Boolean get() = syncedLines.any { it.hasWordSync }
    val isSynced: Boolean get() = syncedLines.isNotEmpty()
    val syncType: LyricSyncType
        get() = when {
            isInstrumental -> LyricSyncType.INSTRUMENTAL
            hasWordSync -> LyricSyncType.WORD_SYNCED
            syncedLines.isNotEmpty() -> LyricSyncType.LINE_SYNCED
            else -> LyricSyncType.PLAIN
        }
    val hasAnyLyrics: Boolean get() = syncedLines.isNotEmpty() || !plainLyrics.isNullOrBlank() || isInstrumental
}

data class LyricsResolveOutcome(
    val data: LyricsData? = null,
    val providerChecks: List<LyricsProviderCheck> = emptyList(),
    val networkFailureOnly: Boolean = false,
    val statusMessage: String? = null
)

data class LyricsQuery(
    val track: MusicTrack,
    val cleanTitle: String,
    val cleanArtist: String,
    val album: String,
    val durationSec: Int?,
    val isrc: String? = null
)

private sealed class ProviderFetchOutcome {
    data class Found(val data: LyricsData) : ProviderFetchOutcome()
    data class NotFound(val detail: String = "") : ProviderFetchOutcome()
    data class RateLimited(val detail: String = "Rate limited by provider") : ProviderFetchOutcome()
    data class Unavailable(val detail: String = "Network or provider unavailable") : ProviderFetchOutcome()
}

private interface LyricsProvider {
    val id: String
    val displayName: String
    suspend fun fetch(query: LyricsQuery): ProviderFetchOutcome
}

/**
 * Unified Multi-Provider Lyrics Engine supporting:
 * - Local Sidecar `.lrc` / `.elrc` / `.ttml` (100% offline, preserves genuine word sync!)
 * - LRCLIB (open line-synced LRC & instrumental database with duration/album scoring)
 * - NetEase Cloud Music (open word-synced YRC + line-synced LRC)
 * - YouTube Captions (official timedtext/XML captions for YouTube tracks via InnerTubeClient)
 * - Lyrics.ovh (plain-text fallback)
 * - Honest status reporting for auth-gated / unsupported providers (Spotify, Apple Music, Musixmatch, Genius, etc.)
 *
 * Strictly NEVER fabricates word timestamps from line timestamps, and strictly rejects live/cover/remix
 * mismatches unless the source track explicitly requests them.
 */
object LyricsRepository {

    private const val LYRICS_CACHE_TTL_MS = 7L * 24 * 60 * 60 * 1000L
    private const val USER_AGENT = "Sonance/2.0 (https://github.com/pocketdev/sonance2)"

    private val TITLE_NOISE_REGEX = Regex(
        """\s*[\(\[](official\s*(music\s*)?video|official\s*audio|lyric\s*video|lyrics|audio|hd|4k|hq|visualizer|explicit|remastered.*?)[\)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val FEAT_REGEX = Regex("""\s*[\(\[](feat\.?|ft\.?)\s+[^\)\]]+[\)\]]""", RegexOption.IGNORE_CASE)
    private val LRC_TAG_REGEX = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val ENHANCED_WORD_TAG_REGEX = Regex("""<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>""")
    private val YRC_LINE_REGEX = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val YRC_WORD_REGEX = Regex("""\((\d+),(\d+),\d+\)([^(\r\n]*)""")
    private val TTML_P_REGEX = Regex(
        """<p\b([^>]*)>(.*?)</p>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val TTML_SPAN_REGEX = Regex(
        """<span\b([^>]*)>(.*?)</span>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val XML_TEXT_REGEX = Regex(
        """<text\b([^>]*)>(.*?)</text>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val ATTR_REGEX = Regex("""(\w+)\s*=\s*"([^"]*)"""")
    private val VERSION_VARIANT_WORDS = listOf(
        "remix", "live", "cover", "karaoke", "instrumental", "slowed", "reverb", "sped up", "nightcore", "8d"
    )

    private val providers: List<LyricsProvider> = listOf(
        LocalSidecarLyricsProvider(),
        LrclibLyricsProvider(),
        NetEaseLyricsProvider(),
        YouTubeCaptionsLyricsProvider(),
        LyricsOvhProvider()
    )

    // Providers that require proprietary auth/licensing are explicitly disclosed — never faked
    private val authGatedCatalog: List<LyricsProviderCheck> = listOf(
        LyricsProviderCheck("spotify_lyrics", "Spotify Lyrics", LyricsProviderStatus.AUTH_REQUIRED, detail = "Requires Spotify session authentication"),
        LyricsProviderCheck("apple_music", "Apple Music", LyricsProviderStatus.AUTH_REQUIRED, detail = "Requires Apple Music subscription token"),
        LyricsProviderCheck("musixmatch", "Musixmatch", LyricsProviderStatus.AUTH_REQUIRED, detail = "Requires authorized Musixmatch API token"),
        LyricsProviderCheck("genius", "Genius", LyricsProviderStatus.AUTH_REQUIRED, detail = "Requires Genius API access & licensing")
    )

    private val inFlightKeys = ConcurrentHashMap<String, Boolean>()
    private val rateLimitedUntilMs = ConcurrentHashMap<String, Long>()

    // Dedicated fast client with tight per-provider timeouts so slow providers NEVER stall lyrics
    private val fastHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(3500, TimeUnit.MILLISECONDS)
        .callTimeout(4500, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .build()

    private const val RATE_LIMIT_COOLDOWN_MS = 5L * 60L * 1000L

    suspend fun getLyrics(
        track: MusicTrack,
        durationMs: Long = 0L,
        forceRefresh: Boolean = false
    ): LyricsData? = resolveLyrics(track, durationMs, forceRefresh).data

    suspend fun resolveLyrics(
        track: MusicTrack,
        durationMs: Long = 0L,
        forceRefresh: Boolean = false,
        providerOverride: LyricsProviderPref? = null
    ): LyricsResolveOutcome {
        var finalOutcome = LyricsResolveOutcome()
        resolveLyricsProgressive(
            track = track,
            durationMs = durationMs,
            forceRefresh = forceRefresh,
            providerOverride = providerOverride
        ) { outcome, _ ->
            finalOutcome = outcome
        }
        return finalOutcome
    }

    /**
     * Fast, bounded-concurrency progressive lyrics resolver:
     * 1. Returns immediately (<10ms) from local sidecar or valid app cache.
     * 2. Runs fast primary providers (LRCLIB + NetEase) concurrently and emits the FIRST verified
     *    result immediately via [onUpdate] without waiting for slower providers.
     * 3. Upgrades smoothly in the background ONLY if a strictly higher sync tier arrives (e.g.,
     *    WORD_SYNCED upgrading LINE_SYNCED).
     * 4. Queries slower fallback providers (YouTube Captions, Lyrics.ovh) concurrently ONLY if
     *    fast providers returned no verified lyrics.
     * 5. Skips temporarily rate-limited providers and never calls auth-gated endpoints.
     */
    suspend fun resolveLyricsProgressive(
        track: MusicTrack,
        durationMs: Long = 0L,
        forceRefresh: Boolean = false,
        providerOverride: LyricsProviderPref? = null,
        onUpdate: suspend (outcome: LyricsResolveOutcome, isFinal: Boolean) -> Unit
    ) = withContext(Dispatchers.IO) {
        val pref = providerOverride ?: SettingsRepository.settings.value.lyricsProviderPref
        val cacheKey = "lyrics_v4_${pref.name}_${track.videoId}"

        // 1. Always check local sidecar FIRST for local/offline files (instant & 100% offline)
        if (track.isLocal) {
            val localQuery = buildQuery(track, durationMs)
            val localOutcome = LocalSidecarLyricsProvider().fetch(localQuery)
            if (localOutcome is ProviderFetchOutcome.Found) {
                val checks = listOf(
                    LyricsProviderCheck("local_lrc", "Local Sidecar", LyricsProviderStatus.FOUND, localOutcome.data.syncType, "Loaded from device storage")
                ) + providers.drop(1).map {
                    LyricsProviderCheck(it.id, it.displayName, LyricsProviderStatus.NOT_CHECKED)
                } + authGatedCatalog
                val enriched = localOutcome.data.copy(providerChecks = checks)
                onUpdate(LyricsResolveOutcome(data = enriched, providerChecks = checks), true)
                return@withContext
            }
        }

        // 2. Instant return from valid app cache unless forceRefresh
        if (!forceRefresh) {
            val cached = runCatching {
                val res = CacheManager.getCachedOrFetch(cacheKey, LYRICS_CACHE_TTL_MS) { null }
                if (res.isFromCache && !res.isStale && !res.data.isNullOrBlank()) {
                    deserializeLyrics(res.data)?.copy(storageOrigin = LyricsStorageOrigin.APP_CACHE)
                } else null
            }.getOrNull()
            if (cached != null) {
                val checks = listOf(
                    LyricsProviderCheck(cached.providerId, cached.source, LyricsProviderStatus.FOUND, cached.syncType, "Served instantly from cache")
                ) + providers.filter { it.id != cached.providerId }.map {
                    LyricsProviderCheck(it.id, it.displayName, LyricsProviderStatus.NOT_CHECKED)
                } + authGatedCatalog
                onUpdate(
                    LyricsResolveOutcome(
                        data = cached.copy(providerChecks = checks),
                        providerChecks = checks
                    ),
                    true
                )
                return@withContext
            }
        } else {
            runCatching { CacheManager.putCache(cacheKey, "") }
        }

        val query = buildQuery(track, durationMs)
        val selectedProviders = when (pref) {
            LyricsProviderPref.AUTO -> providers.filter { it.id != "local_lrc" }
            LyricsProviderPref.LRCLIB -> providers.filter { it.id == "lrclib" }
            LyricsProviderPref.NETEASE -> providers.filter { it.id == "netease" }
            LyricsProviderPref.YOUTUBE_CAPTIONS -> providers.filter { it.id == "youtube_captions" }
            LyricsProviderPref.LYRICS_OVH -> providers.filter { it.id == "lyrics_ovh" }
            LyricsProviderPref.LOCAL_ONLY -> emptyList()
        }

        if (selectedProviders.isEmpty()) {
            val checks = listOf(
                LyricsProviderCheck("local_lrc", "Local Sidecar", LyricsProviderStatus.NOT_FOUND, detail = "No local .lrc/.ttml sidecar found")
            ) + authGatedCatalog
            onUpdate(
                LyricsResolveOutcome(
                    data = null,
                    providerChecks = checks,
                    statusMessage = "No local .lrc/.ttml lyrics file found for \"${query.cleanTitle}\"."
                ),
                true
            )
            return@withContext
        }

        val statusMap = LinkedHashMap<String, LyricsProviderCheck>()
        if (track.isLocal) {
            statusMap["local_lrc"] = LyricsProviderCheck("local_lrc", "Local Sidecar", LyricsProviderStatus.NOT_FOUND, detail = "No sidecar file")
        } else {
            statusMap["local_lrc"] = LyricsProviderCheck("local_lrc", "Local Sidecar", LyricsProviderStatus.NOT_CHECKED, detail = "Local files only")
        }
        providers.filter { it.id != "local_lrc" }.forEach { p ->
            statusMap[p.id] = LyricsProviderCheck(
                p.id,
                p.displayName,
                if (p in selectedProviders) LyricsProviderStatus.LOADING else LyricsProviderStatus.NOT_CHECKED
            )
        }

        fun snapshotChecks(): List<LyricsProviderCheck> = statusMap.values.toList() + authGatedCatalog

        var bestResult: LyricsData? = null
        var anyNetworkFailure = false
        var anyNotFound = false

        suspend fun runConcurrentWave(wave: List<LyricsProvider>, timeoutMs: Long) {
            if (wave.isEmpty()) return
            coroutineScope {
                val resultsChannel = Channel<Pair<LyricsProvider, ProviderFetchOutcome>>(wave.size)
                wave.forEach { provider ->
                    launch {
                        val now = System.currentTimeMillis()
                        val cooldownUntil = rateLimitedUntilMs[provider.id] ?: 0L
                        val outcome = if (now < cooldownUntil) {
                            ProviderFetchOutcome.RateLimited("Cooling down after rate limit")
                        } else {
                            withTimeoutOrNull(timeoutMs) {
                                try {
                                    provider.fetch(query)
                                } catch (e: Exception) {
                                    classifyNetworkException(e)
                                }
                            } ?: ProviderFetchOutcome.Unavailable("Timed out (${timeoutMs / 1000}s)")
                        }
                        resultsChannel.send(provider to outcome)
                    }
                }

                repeat(wave.size) {
                    val (provider, outcome) = resultsChannel.receive()
                    when (outcome) {
                        is ProviderFetchOutcome.Found -> {
                            val data = outcome.data
                            statusMap[provider.id] = LyricsProviderCheck(
                                providerId = provider.id,
                                displayName = provider.displayName,
                                status = LyricsProviderStatus.FOUND,
                                syncType = data.syncType,
                                detail = "${data.syncType.label} · ${data.storageOrigin.label}"
                            )
                            if (isBetterLyrics(data, bestResult)) {
                                bestResult = data
                                val snap = snapshotChecks()
                                val enriched = data.copy(providerChecks = snap)
                                runCatching { CacheManager.putCache(cacheKey, serializeLyrics(enriched)) }
                                // Emit FIRST verified result (or higher-sync upgrade) IMMEDIATELY!
                                onUpdate(LyricsResolveOutcome(data = enriched, providerChecks = snap), false)
                            }
                        }
                        is ProviderFetchOutcome.NotFound -> {
                            anyNotFound = true
                            statusMap[provider.id] = LyricsProviderCheck(
                                provider.id,
                                provider.displayName,
                                LyricsProviderStatus.NOT_FOUND,
                                detail = outcome.detail
                            )
                        }
                        is ProviderFetchOutcome.RateLimited -> {
                            anyNetworkFailure = true
                            rateLimitedUntilMs[provider.id] = System.currentTimeMillis() + RATE_LIMIT_COOLDOWN_MS
                            statusMap[provider.id] = LyricsProviderCheck(
                                provider.id,
                                provider.displayName,
                                LyricsProviderStatus.RATE_LIMITED,
                                detail = outcome.detail
                            )
                        }
                        is ProviderFetchOutcome.Unavailable -> {
                            anyNetworkFailure = true
                            statusMap[provider.id] = LyricsProviderCheck(
                                provider.id,
                                provider.displayName,
                                LyricsProviderStatus.UNAVAILABLE,
                                detail = outcome.detail
                            )
                        }
                    }
                }
                resultsChannel.close()
            }
        }

        // Fast Wave 1: LRCLIB + NetEase concurrently (tight 4.5s budget)
        val fastWave = selectedProviders.filter { it.id == "lrclib" || it.id == "netease" }
        val fallbackWave = selectedProviders.filter { it.id != "lrclib" && it.id != "netease" }

        runConcurrentWave(fastWave, timeoutMs = 4_500L)

        // Fallback Wave 2: ONLY query slower fallbacks if fast wave did NOT find synced lyrics
        if (bestResult == null || (!bestResult!!.isSynced && !bestResult!!.isInstrumental)) {
            runConcurrentWave(fallbackWave, timeoutMs = 5_000L)
        } else {
            fallbackWave.forEach { p ->
                statusMap[p.id] = LyricsProviderCheck(p.id, p.displayName, LyricsProviderStatus.NOT_CHECKED, detail = "Fast provider already matched")
            }
        }

        val finalChecks = snapshotChecks()
        val finalData = bestResult?.copy(providerChecks = finalChecks)
        if (finalData != null) {
            runCatching { CacheManager.putCache(cacheKey, serializeLyrics(finalData)) }
            onUpdate(LyricsResolveOutcome(data = finalData, providerChecks = finalChecks), true)
        } else {
            val networkOnly = anyNetworkFailure && !anyNotFound
            val msg = if (networkOnly) {
                "Lyrics providers temporarily unreachable (offline or rate-limited). Tap Retry when online."
            } else {
                "No verified lyrics found for \"${query.cleanTitle}\"."
            }
            onUpdate(
                LyricsResolveOutcome(
                    data = null,
                    providerChecks = finalChecks,
                    networkFailureOnly = networkOnly,
                    statusMessage = msg
                ),
                true
            )
        }
    }

    /**
     * Fetches and saves a verified `.lrc` (or Enhanced LRC preserving word timestamps) sidecar file
     * right next to a downloaded local audio file so Flow Lyrics works 100% offline.
     * Never throws or blocks audio downloads.
     */
    suspend fun fetchAndSaveSidecarLyricsForDownload(
        track: MusicTrack,
        audioFile: File,
        durationMs: Long = 0L
    ): File? = withContext(Dispatchers.IO) {
        if (!audioFile.exists()) return@withContext null
        val lrcFile = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc")
        if (lrcFile.exists() && lrcFile.length() > 16L) return@withContext lrcFile

        val outcome = runCatching {
            resolveLyrics(track.copy(localUri = null), durationMs = durationMs, forceRefresh = false)
        }.getOrNull() ?: return@withContext null

        val data = outcome.data ?: return@withContext null
        if (data.isInstrumental) return@withContext null

        val content = exportToLrcText(data) ?: return@withContext null
        runCatching {
            lrcFile.writeText(content)
            lrcFile
        }.getOrNull()
    }

    fun exportToLrcText(data: LyricsData): String? {
        if (data.syncedLines.isNotEmpty()) {
            return buildString {
                appendLine("[by:Sonance • Source: ${data.source}]")
                data.syncedLines.forEach { line ->
                    val tag = formatLrcTimestamp(line.timeMs)
                    if (line.hasWordSync) {
                        val wordText = line.words.joinToString("") { w ->
                            "<${formatLrcTimestampInner(w.startMs)}>${w.text}"
                        }
                        appendLine("$tag$wordText")
                    } else {
                        appendLine("$tag${line.text}")
                    }
                }
            }.trim()
        }
        return data.plainLyrics?.takeIf { it.isNotBlank() }
    }

    private fun isBetterLyrics(candidate: LyricsData, current: LyricsData?): Boolean {
        if (current == null) return true
        fun rank(d: LyricsData): Int = when (d.syncType) {
            LyricSyncType.WORD_SYNCED -> 4
            LyricSyncType.LINE_SYNCED -> 3
            LyricSyncType.INSTRUMENTAL -> 2
            LyricSyncType.PLAIN -> 1
        }
        return rank(candidate) > rank(current)
    }

    private fun buildQuery(track: MusicTrack, durationMs: Long): LyricsQuery {
        val durationSec = durationMs
            .takeIf { it > 0L }
            ?.let { (it / 1000L).toInt() }
            ?: parseDurationSec(track.duration)
        return LyricsQuery(
            track = track,
            cleanTitle = cleanTitle(track.title),
            cleanArtist = cleanArtist(track.artist),
            album = track.album.trim(),
            durationSec = durationSec
        )
    }

    // -------------------------------------------------------------------------
    // Providers
    // -------------------------------------------------------------------------

    private class LocalSidecarLyricsProvider : LyricsProvider {
        override val id = "local_lrc"
        override val displayName = "Local Sidecar"

        override suspend fun fetch(query: LyricsQuery): ProviderFetchOutcome {
            val localUri = query.track.localUri ?: return ProviderFetchOutcome.NotFound("Not a local file")
            val parsed = runCatching { Uri.parse(localUri) }.getOrNull()
                ?: return ProviderFetchOutcome.NotFound()
            if (parsed.scheme != "file" || parsed.path.isNullOrBlank()) {
                return ProviderFetchOutcome.NotFound("No sidecar path for content URI")
            }
            val audioFile = File(parsed.path!!)
            val dir = audioFile.parentFile ?: return ProviderFetchOutcome.NotFound()
            val base = audioFile.nameWithoutExtension

            // Check .ttml, .elrc, .lrc in order
            val ttmlFile = File(dir, "$base.ttml")
            if (ttmlFile.exists() && ttmlFile.canRead()) {
                val raw = runCatching { ttmlFile.readText() }.getOrNull()?.trim().orEmpty()
                val lines = parseTtml(raw)
                if (lines.isNotEmpty()) {
                    return ProviderFetchOutcome.Found(
                        LyricsData(
                            syncedLines = lines,
                            source = "Local TTML",
                            providerId = id,
                            storageOrigin = LyricsStorageOrigin.LOCAL_SIDECAR_LRC
                        )
                    )
                }
            }

            val lrcFile = listOf(File(dir, "$base.elrc"), File(dir, "$base.lrc"))
                .firstOrNull { it.exists() && it.canRead() }
                ?: return ProviderFetchOutcome.NotFound("No local .lrc sidecar found")

            val raw = runCatching { lrcFile.readText() }.getOrNull()?.trim().orEmpty()
            if (raw.isBlank()) return ProviderFetchOutcome.NotFound("Sidecar file empty")

            val enhanced = parseEnhancedLrc(raw)
            if (enhanced.isNotEmpty()) {
                return ProviderFetchOutcome.Found(
                    LyricsData(
                        syncedLines = enhanced,
                        source = "Local LRC",
                        providerId = id,
                        storageOrigin = LyricsStorageOrigin.LOCAL_SIDECAR_LRC
                    )
                )
            }
            return ProviderFetchOutcome.Found(
                LyricsData(
                    plainLyrics = raw,
                    source = "Local Text",
                    providerId = id,
                    storageOrigin = LyricsStorageOrigin.LOCAL_SIDECAR_LRC
                )
            )
        }
    }

    private class LrclibLyricsProvider : LyricsProvider {
        override val id = "lrclib"
        override val displayName = "LRCLIB"

        override suspend fun fetch(query: LyricsQuery): ProviderFetchOutcome {
            if (query.cleanTitle.isBlank()) return ProviderFetchOutcome.NotFound()

            var sawNetworkError = false
            var sawRateLimit = false

            when (val direct = fetchGetEndpoint(query)) {
                is ProviderFetchOutcome.Found -> return direct
                is ProviderFetchOutcome.RateLimited -> sawRateLimit = true
                is ProviderFetchOutcome.Unavailable -> sawNetworkError = true
                is ProviderFetchOutcome.NotFound -> Unit
            }

            when (val search1 = fetchSearchEndpoint("${query.cleanArtist} ${query.cleanTitle}", query)) {
                is ProviderFetchOutcome.Found -> return search1
                is ProviderFetchOutcome.RateLimited -> sawRateLimit = true
                is ProviderFetchOutcome.Unavailable -> sawNetworkError = true
                is ProviderFetchOutcome.NotFound -> Unit
            }

            if (query.cleanTitle.isNotBlank() && query.cleanArtist.isNotBlank()) {
                when (val search2 = fetchSearchEndpoint(query.cleanTitle, query)) {
                    is ProviderFetchOutcome.Found -> return search2
                    is ProviderFetchOutcome.RateLimited -> sawRateLimit = true
                    is ProviderFetchOutcome.Unavailable -> sawNetworkError = true
                    is ProviderFetchOutcome.NotFound -> Unit
                }
            }

            return when {
                sawRateLimit -> ProviderFetchOutcome.RateLimited("LRCLIB rate limited")
                sawNetworkError -> ProviderFetchOutcome.Unavailable("Could not reach lrclib.net")
                else -> ProviderFetchOutcome.NotFound("No matching track on LRCLIB")
            }
        }

        private fun fetchGetEndpoint(query: LyricsQuery): ProviderFetchOutcome {
            return try {
                val urlBuilder = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
                    .addQueryParameter("artist_name", query.cleanArtist)
                    .addQueryParameter("track_name", query.cleanTitle)
                if (query.album.isNotBlank()) urlBuilder.addQueryParameter("album_name", query.album)
                if (query.durationSec != null && query.durationSec > 10) {
                    urlBuilder.addQueryParameter("duration", query.durationSec.toString())
                }

                val request = Request.Builder()
                    .url(urlBuilder.build())
                    .addHeader("User-Agent", USER_AGENT)
                    .get()
                    .build()

                fastHttpClient.newCall(request).execute().use { response ->
                    when {
                        response.code == 429 -> ProviderFetchOutcome.RateLimited()
                        response.code == 404 -> ProviderFetchOutcome.NotFound()
                        !response.isSuccessful -> ProviderFetchOutcome.Unavailable("HTTP ${response.code}")
                        else -> {
                            val body = response.body?.string() ?: return ProviderFetchOutcome.NotFound()
                            val parsed = parseLrclibItem(JSONObject(body))
                            if (parsed != null) ProviderFetchOutcome.Found(parsed) else ProviderFetchOutcome.NotFound()
                        }
                    }
                }
            } catch (e: Exception) {
                classifyNetworkException(e)
            }
        }

        private fun fetchSearchEndpoint(searchQuery: String, query: LyricsQuery): ProviderFetchOutcome {
            if (searchQuery.isBlank()) return ProviderFetchOutcome.NotFound()
            return try {
                val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
                    .addQueryParameter("q", searchQuery.trim())
                    .build()
                val request = Request.Builder()
                    .url(url)
                    .addHeader("User-Agent", USER_AGENT)
                    .get()
                    .build()

                fastHttpClient.newCall(request).execute().use { response ->
                    when {
                        response.code == 429 -> return ProviderFetchOutcome.RateLimited()
                        !response.isSuccessful -> return ProviderFetchOutcome.Unavailable("HTTP ${response.code}")
                    }
                    val body = response.body?.string() ?: return ProviderFetchOutcome.NotFound()
                    val arr = JSONArray(body)
                    var bestScore = -1
                    var bestData: LyricsData? = null
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val candTitle = item.optString("trackName", "")
                        val candArtist = item.optString("artistName", "")
                        val candAlbum = item.optString("albumName", "")
                        val candDur = item.optDouble("duration", 0.0).toInt().takeIf { it > 0 }
                        if (!isPlausibleLyricsMatch(
                                query.cleanTitle,
                                query.cleanArtist,
                                candTitle,
                                candArtist,
                                query.durationSec,
                                candDur
                            )
                        ) continue

                        val parsed = parseLrclibItem(item) ?: continue
                        var score = when (parsed.syncType) {
                            LyricSyncType.WORD_SYNCED -> 100
                            LyricSyncType.LINE_SYNCED -> 75
                            LyricSyncType.INSTRUMENTAL -> 50
                            LyricSyncType.PLAIN -> 30
                        }
                        if (query.durationSec != null && candDur != null) {
                            val delta = kotlin.math.abs(query.durationSec - candDur)
                            if (delta <= 5) score += 25 else if (delta <= 12) score += 12
                        }
                        if (query.album.isNotBlank() && candAlbum.equals(query.album, ignoreCase = true)) {
                            score += 15
                        }
                        if (score > bestScore) {
                            bestScore = score
                            bestData = parsed
                        }
                    }
                    if (bestData != null) ProviderFetchOutcome.Found(bestData) else ProviderFetchOutcome.NotFound()
                }
            } catch (e: Exception) {
                classifyNetworkException(e)
            }
        }

        private fun parseLrclibItem(obj: JSONObject): LyricsData? {
            val isInstrumental = obj.optBoolean("instrumental", false)
            val syncedRaw = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
            val plainRaw = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }

            val syncedLines = syncedRaw?.let(::parseEnhancedLrc).orEmpty()
            if (isInstrumental && syncedLines.isEmpty() && plainRaw.isNullOrBlank()) {
                return LyricsData(
                    source = displayName,
                    providerId = id,
                    attributionUrl = "https://lrclib.net",
                    isInstrumental = true
                )
            }
            if (syncedLines.isEmpty() && plainRaw.isNullOrBlank()) return null

            return LyricsData(
                syncedLines = syncedLines,
                plainLyrics = plainRaw?.trim(),
                source = displayName,
                providerId = id,
                attributionUrl = "https://lrclib.net",
                isInstrumental = false
            )
        }
    }

    /**
     * Public NetEase Cloud Music search + lyric/YRC provider.
     * Supports genuine word-synchronized YRC when available, falling back cleanly to LRC.
     */
    private class NetEaseLyricsProvider : LyricsProvider {
        override val id = "netease"
        override val displayName = "NetEase"

        override suspend fun fetch(query: LyricsQuery): ProviderFetchOutcome {
            if (query.cleanTitle.isBlank()) return ProviderFetchOutcome.NotFound()
            return try {
                val searchUrl = "https://music.163.com/api/search/get/web".toHttpUrl().newBuilder()
                    .addQueryParameter("s", "${query.cleanTitle} ${query.cleanArtist}".trim())
                    .addQueryParameter("type", "1")
                    .addQueryParameter("limit", "6")
                    .build()
                val searchReq = Request.Builder()
                    .url(searchUrl)
                    .addHeader("User-Agent", USER_AGENT)
                    .addHeader("Referer", "https://music.163.com/")
                    .get()
                    .build()

                val songId: Long? = fastHttpClient.newCall(searchReq).execute().use { resp ->
                    if (resp.code == 429) return ProviderFetchOutcome.RateLimited("NetEase rate limited")
                    if (!resp.isSuccessful) return ProviderFetchOutcome.Unavailable("HTTP ${resp.code}")
                    val body = resp.body?.string() ?: return ProviderFetchOutcome.NotFound()
                    val songs = JSONObject(body).optJSONObject("result")?.optJSONArray("songs")
                        ?: return ProviderFetchOutcome.NotFound()
                    var picked: Long? = null
                    for (i in 0 until songs.length()) {
                        val s = songs.optJSONObject(i) ?: continue
                        val name = s.optString("name", "")
                        val artistsArr = s.optJSONArray("artists")
                        val artistName = artistsArr?.optJSONObject(0)?.optString("name", "").orEmpty()
                        val durSec = (s.optLong("duration", 0L) / 1000L).toInt().takeIf { it > 0 }
                        if (isPlausibleLyricsMatch(
                                query.cleanTitle,
                                query.cleanArtist,
                                name,
                                artistName,
                                query.durationSec,
                                durSec
                            )
                        ) {
                            picked = s.optLong("id", -1L).takeIf { it > 0L }
                            break
                        }
                    }
                    picked
                }

                if (songId == null) return ProviderFetchOutcome.NotFound("No verified track match on NetEase")

                val lyricUrl = "https://music.163.com/api/song/lyric".toHttpUrl().newBuilder()
                    .addQueryParameter("id", songId.toString())
                    .addQueryParameter("lv", "1")
                    .addQueryParameter("yv", "1")
                    .addQueryParameter("tv", "-1")
                    .build()
                val lyricReq = Request.Builder()
                    .url(lyricUrl)
                    .addHeader("User-Agent", USER_AGENT)
                    .addHeader("Referer", "https://music.163.com/")
                    .get()
                    .build()

                fastHttpClient.newCall(lyricReq).execute().use { resp ->
                    if (resp.code == 429) return ProviderFetchOutcome.RateLimited()
                    if (!resp.isSuccessful) return ProviderFetchOutcome.Unavailable("HTTP ${resp.code}")
                    val obj = JSONObject(resp.body?.string().orEmpty())

                    // 1. Prefer genuine word-synchronized YRC if present
                    val yrcRaw = obj.optJSONObject("yrc")?.optString("lyric", "").orEmpty()
                    val yrcLines = parseNetEaseYrc(yrcRaw)
                    if (yrcLines.isNotEmpty()) {
                        return ProviderFetchOutcome.Found(
                            LyricsData(
                                syncedLines = yrcLines,
                                source = displayName,
                                providerId = id,
                                attributionUrl = "https://music.163.com"
                            )
                        )
                    }

                    // 2. Fallback to standard NetEase LRC
                    val lrcRaw = obj.optJSONObject("lrc")?.optString("lyric", "").orEmpty()
                    val lrcLines = parseEnhancedLrc(lrcRaw)
                    if (lrcLines.isNotEmpty()) {
                        return ProviderFetchOutcome.Found(
                            LyricsData(
                                syncedLines = lrcLines,
                                source = displayName,
                                providerId = id,
                                attributionUrl = "https://music.163.com"
                            )
                        )
                    }
                    ProviderFetchOutcome.NotFound("No lyrics returned by NetEase")
                }
            } catch (e: Exception) {
                classifyNetworkException(e)
            }
        }
    }

    /**
     * Fetches official YouTube Captions / TimedText when available for YouTube tracks.
     */
    private class YouTubeCaptionsLyricsProvider : LyricsProvider {
        override val id = "youtube_captions"
        override val displayName = "YouTube Captions"

        override suspend fun fetch(query: LyricsQuery): ProviderFetchOutcome {
            if (query.track.isLocal || query.track.videoId.startsWith("archive_")) {
                return ProviderFetchOutcome.NotFound("Not a YouTube track")
            }
            return try {
                val options = InnerTubeClient.getVideoOptions(query.track)
                val sub = options.subtitles.firstOrNull { it.languageCode.startsWith("en", ignoreCase = true) }
                    ?: options.subtitles.firstOrNull()
                    ?: return ProviderFetchOutcome.NotFound("No captions track on YouTube")

                val req = Request.Builder()
                    .url(sub.url)
                    .addHeader("User-Agent", USER_AGENT)
                    .get()
                    .build()

                fastHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return ProviderFetchOutcome.Unavailable("HTTP ${resp.code}")
                    val raw = resp.body?.string().orEmpty()
                    val lines = when {
                        raw.contains("<p ", ignoreCase = true) -> parseTtml(raw)
                        raw.contains("<text ", ignoreCase = true) -> parseYouTubeTimedTextXml(raw)
                        else -> parseEnhancedLrc(raw)
                    }
                    if (lines.isEmpty()) {
                        ProviderFetchOutcome.NotFound("Caption track empty")
                    } else {
                        ProviderFetchOutcome.Found(
                            LyricsData(
                                syncedLines = lines,
                                source = "YouTube Captions (${sub.displayName})",
                                providerId = id,
                                attributionUrl = "https://www.youtube.com/watch?v=${query.track.videoId}"
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                classifyNetworkException(e)
            }
        }
    }

    private class LyricsOvhProvider : LyricsProvider {
        override val id = "lyrics_ovh"
        override val displayName = "Lyrics.ovh"

        override suspend fun fetch(query: LyricsQuery): ProviderFetchOutcome {
            if (query.cleanArtist.isBlank() || query.cleanTitle.isBlank()) return ProviderFetchOutcome.NotFound()
            if (query.cleanArtist.equals("Unknown Artist", ignoreCase = true)) return ProviderFetchOutcome.NotFound()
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

                fastHttpClient.newCall(request).execute().use { response ->
                    when {
                        response.code == 429 -> return ProviderFetchOutcome.RateLimited()
                        response.code == 404 -> return ProviderFetchOutcome.NotFound()
                        !response.isSuccessful -> return ProviderFetchOutcome.Unavailable("HTTP ${response.code}")
                    }
                    val body = response.body?.string()?.trim() ?: return ProviderFetchOutcome.NotFound()
                    if (!body.startsWith("{")) return ProviderFetchOutcome.NotFound()
                    val lyrics = JSONObject(body).optString("lyrics", "").trim()
                    if (lyrics.length < 15 || lyrics.contains("<html", ignoreCase = true)) {
                        return ProviderFetchOutcome.NotFound()
                    }
                    ProviderFetchOutcome.Found(
                        LyricsData(
                            plainLyrics = lyrics,
                            source = displayName,
                            providerId = id,
                            attributionUrl = "https://lyrics.ovh"
                        )
                    )
                }
            } catch (e: Exception) {
                classifyNetworkException(e)
            }
        }
    }

    private fun classifyNetworkException(e: Exception): ProviderFetchOutcome {
        return when (e) {
            is UnknownHostException, is SocketTimeoutException ->
                ProviderFetchOutcome.Unavailable("Offline or timed out")
            else ->
                ProviderFetchOutcome.Unavailable(e.localizedMessage ?: e.javaClass.simpleName)
        }
    }

    // -------------------------------------------------------------------------
    // Parsers (Standard LRC, Enhanced LRC, TTML, NetEase YRC, YouTube TimedText)
    // -------------------------------------------------------------------------

    fun parseLrc(lrc: String): List<LyricLine> = parseEnhancedLrc(lrc)

    /**
     * Parses both standard LRC (`[mm:ss.xx]Line`) and Enhanced LRC (`[mm:ss.xx]<mm:ss.xx>Word <mm:ss.xx>Word`).
     * Genuine word timestamps are preserved ONLY when `<mm:ss.xx>` tags actually exist.
     */
    fun parseEnhancedLrc(lrc: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        lrc.lineSequence().forEach { rawLine ->
            val lineMatches = LRC_TAG_REGEX.findAll(rawLine).toList()
            if (lineMatches.isEmpty()) return@forEach

            val body = rawLine.replace(LRC_TAG_REGEX, "").trim()
            if (body.isEmpty()) return@forEach

            val wordMatches = ENHANCED_WORD_TAG_REGEX.findAll(body).toList()
            val plainLineText = body.replace(ENHANCED_WORD_TAG_REGEX, "").replace(Regex("""\s+"""), " ").trim()
            if (plainLineText.isEmpty()) return@forEach

            val parsedWords = if (wordMatches.isNotEmpty()) {
                buildList {
                    for (idx in wordMatches.indices) {
                        val m = wordMatches[idx]
                        val startMs = parseTimeComponents(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                        val textStart = m.range.last + 1
                        val textEnd = if (idx + 1 < wordMatches.size) wordMatches[idx + 1].range.first else body.length
                        val token = body.substring(textStart, textEnd)
                        if (token.isNotBlank()) {
                            val endMs = if (idx + 1 < wordMatches.size) {
                                val nextM = wordMatches[idx + 1]
                                parseTimeComponents(nextM.groupValues[1], nextM.groupValues[2], nextM.groupValues[3])
                            } else {
                                startMs + 600L
                            }
                            add(LyricWord(startMs = startMs, endMs = endMs.coerceAtLeast(startMs + 50L), text = token))
                        }
                    }
                }
            } else {
                emptyList()
            }

            for (match in lineMatches) {
                val timeMs = parseTimeComponents(match.groupValues[1], match.groupValues[2], match.groupValues[3])
                lines.add(
                    LyricLine(
                        timeMs = timeMs,
                        text = plainLineText,
                        endTimeMs = parsedWords.lastOrNull()?.endMs,
                        words = parsedWords
                    )
                )
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    /**
     * Parses TTML timed text (`<p begin="..." end="...">` and word `<span begin="..." end="...">`).
     */
    fun parseTtml(ttml: String): List<LyricLine> {
        if (ttml.isBlank()) return emptyList()
        val lines = mutableListOf<LyricLine>()
        for (pMatch in TTML_P_REGEX.findAll(ttml)) {
            val attrs = parseXmlAttributes(pMatch.groupValues[1])
            val beginMs = parseClockOrSecondsMs(attrs["begin"]) ?: continue
            val endMs = parseClockOrSecondsMs(attrs["end"])
            val inner = pMatch.groupValues[2]

            val spanMatches = TTML_SPAN_REGEX.findAll(inner).toList()
            val words = mutableListOf<LyricWord>()
            if (spanMatches.isNotEmpty()) {
                for (sm in spanMatches) {
                    val sAttrs = parseXmlAttributes(sm.groupValues[1])
                    val wStart = parseClockOrSecondsMs(sAttrs["begin"])
                    val wEnd = parseClockOrSecondsMs(sAttrs["end"])
                    val wText = decodeHtmlEntities(sm.groupValues[2].replace(Regex("<[^>]+>"), ""))
                    if (wStart != null && wText.isNotBlank()) {
                        words.add(
                            LyricWord(
                                startMs = wStart,
                                endMs = (wEnd ?: (wStart + 450L)).coerceAtLeast(wStart + 40L),
                                text = if (wText.endsWith(" ")) wText else "$wText "
                            )
                        )
                    }
                }
            }

            val fullText = decodeHtmlEntities(inner.replace(Regex("<[^>]+>"), " "))
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (fullText.isNotEmpty()) {
                lines.add(
                    LyricLine(
                        timeMs = beginMs,
                        text = fullText,
                        endTimeMs = endMs,
                        words = words
                    )
                )
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    /**
     * Parses NetEase YRC word-synchronized format: `[lineStart,lineDur](wordStart,wordDur,0)word`.
     */
    fun parseNetEaseYrc(yrc: String): List<LyricLine> {
        if (yrc.isBlank()) return emptyList()
        val lines = mutableListOf<LyricLine>()
        yrc.lineSequence().forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isBlank() || trimmed.startsWith("{")) return@forEach
            val lineMatch = YRC_LINE_REGEX.matchEntire(trimmed) ?: return@forEach
            val lineStart = lineMatch.groupValues[1].toLongOrNull() ?: return@forEach
            val lineDur = lineMatch.groupValues[2].toLongOrNull() ?: 0L
            val content = lineMatch.groupValues[3]

            val words = YRC_WORD_REGEX.findAll(content).mapNotNull { wm ->
                val wStart = wm.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val wDur = wm.groupValues[2].toLongOrNull() ?: 250L
                val wText = wm.groupValues[3]
                if (wText.isEmpty()) return@mapNotNull null
                LyricWord(startMs = wStart, endMs = (wStart + wDur).coerceAtLeast(wStart + 40L), text = wText)
            }.toList()

            val fullText = words.joinToString("") { it.text }.trim()
            if (fullText.isNotBlank()) {
                lines.add(
                    LyricLine(
                        timeMs = lineStart,
                        text = fullText,
                        endTimeMs = if (lineDur > 0L) lineStart + lineDur else words.lastOrNull()?.endMs,
                        words = words
                    )
                )
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    private fun parseYouTubeTimedTextXml(xml: String): List<LyricLine> {
        val lines = mutableListOf<LyricLine>()
        for (m in XML_TEXT_REGEX.findAll(xml)) {
            val attrs = parseXmlAttributes(m.groupValues[1])
            val startSec = attrs["start"]?.toDoubleOrNull() ?: continue
            val durSec = attrs["dur"]?.toDoubleOrNull() ?: 2.0
            val text = decodeHtmlEntities(m.groupValues[2].replace(Regex("<[^>]+>"), " "))
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (text.isNotBlank()) {
                val startMs = (startSec * 1000.0).toLong()
                lines.add(LyricLine(timeMs = startMs, text = text, endTimeMs = startMs + (durSec * 1000.0).toLong()))
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    private fun parseXmlAttributes(rawAttrs: String): Map<String, String> {
        val map = HashMap<String, String>()
        for (m in ATTR_REGEX.findAll(rawAttrs)) {
            map[m.groupValues[1].lowercase()] = m.groupValues[2]
        }
        return map
    }

    private fun parseClockOrSecondsMs(raw: String?): Long? {
        val s = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        if (s.endsWith("s", ignoreCase = true) && !s.contains(":")) {
            val secs = s.dropLast(1).toDoubleOrNull() ?: return null
            return (secs * 1000.0).toLong()
        }
        val parts = s.split(":")
        return when (parts.size) {
            2 -> {
                val m = parts[0].toLongOrNull() ?: return null
                val sec = parts[1].toDoubleOrNull() ?: return null
                m * 60_000L + (sec * 1000.0).toLong()
            }
            3 -> {
                val h = parts[0].toLongOrNull() ?: return null
                val m = parts[1].toLongOrNull() ?: return null
                val sec = parts[2].toDoubleOrNull() ?: return null
                (h * 3600L + m * 60L) * 1000L + (sec * 1000.0).toLong()
            }
            else -> s.toDoubleOrNull()?.let { (it * 1000.0).toLong() }
        }
    }

    private fun parseTimeComponents(minStr: String, secStr: String, fracStr: String): Long {
        val min = minStr.toLongOrNull() ?: 0L
        val sec = secStr.toLongOrNull() ?: 0L
        val fracMs = when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> fracStr.take(3).toLongOrNull() ?: 0L
        }
        return (min * 60L + sec) * 1000L + fracMs
    }

    private fun formatLrcTimestamp(timeMs: Long): String = "[${formatLrcTimestampInner(timeMs)}]"

    private fun formatLrcTimestampInner(timeMs: Long): String {
        val clamped = timeMs.coerceAtLeast(0L)
        val min = clamped / 60_000L
        val sec = (clamped % 60_000L) / 1000L
        val cs = (clamped % 1000L) / 10L
        return "%02d:%02d.%02d".format(min, sec, cs)
    }

    private fun decodeHtmlEntities(text: String): String = text
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("\n", " ")

    /**
     * Strict track verification: validates title, artist, optional duration tolerance, and rejects
     * mismatched live/cover/remix/karaoke recordings when the requested track is a studio recording.
     */
    internal fun isPlausibleLyricsMatch(
        requestedTitle: String,
        requestedArtist: String,
        candidateTitle: String,
        candidateArtist: String,
        requestedDurationSec: Int? = null,
        candidateDurationSec: Int? = null
    ): Boolean {
        val reqLower = requestedTitle.lowercase()
        val candLower = candidateTitle.lowercase()

        // Reject mismatched live / cover / remix / karaoke recordings
        for (variant in VERSION_VARIANT_WORDS) {
            val candHas = variant in candLower
            val reqHas = variant in reqLower
            if (candHas && !reqHas) return false
        }

        // Reject wildly mismatched durations (> 45s difference)
        if (requestedDurationSec != null && candidateDurationSec != null && requestedDurationSec > 20) {
            if (kotlin.math.abs(requestedDurationSec - candidateDurationSec) > 45) return false
        }

        val reqT = reqLower.replace(Regex("[^a-z0-9]"), "")
        val candT = candLower.replace(Regex("[^a-z0-9]"), "")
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
            put("providerId", data.providerId)
            put("attributionUrl", data.attributionUrl ?: "")
            put("isInstrumental", data.isInstrumental)
            put("plainLyrics", data.plainLyrics ?: "")
            put("syncedLines", JSONArray().apply {
                data.syncedLines.forEach { line ->
                    put(JSONObject().apply {
                        put("timeMs", line.timeMs)
                        put("text", line.text)
                        line.endTimeMs?.let { put("endTimeMs", it) }
                        if (line.words.isNotEmpty()) {
                            put("words", JSONArray().apply {
                                line.words.forEach { w ->
                                    put(JSONObject().apply {
                                        put("s", w.startMs)
                                        put("e", w.endMs)
                                        put("t", w.text)
                                    })
                                }
                            })
                        }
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
                            val wordsArr = lineObj.optJSONArray("words")
                            val words = buildList {
                                if (wordsArr != null) {
                                    for (j in 0 until wordsArr.length()) {
                                        val wObj = wordsArr.optJSONObject(j) ?: continue
                                        val wt = wObj.optString("t", "")
                                        if (wt.isNotEmpty()) {
                                            add(LyricWord(wObj.optLong("s", 0L), wObj.optLong("e", 0L), wt))
                                        }
                                    }
                                }
                            }
                            add(
                                LyricLine(
                                    timeMs = lineObj.optLong("timeMs", 0L),
                                    text = text,
                                    endTimeMs = if (lineObj.has("endTimeMs")) lineObj.optLong("endTimeMs") else null,
                                    words = words
                                )
                            )
                        }
                    }
                }
            }
            if (!isInstrumental && synced.isEmpty() && plain.isNullOrBlank()) null
            else LyricsData(
                syncedLines = synced,
                plainLyrics = plain,
                source = obj.optString("source", "LRCLIB"),
                providerId = obj.optString("providerId", "lrclib"),
                attributionUrl = obj.optString("attributionUrl", "").takeIf { it.isNotBlank() },
                isInstrumental = isInstrumental
            )
        } catch (_: Exception) {
            null
        }
    }
}
