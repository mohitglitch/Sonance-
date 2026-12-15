package com.pocketdev.sonance2.data

import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.exceptions.UnsupportedContentInCountryException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.util.concurrent.TimeUnit
import org.schabi.newpipe.extractor.stream.StreamInfo as NewPipeStreamInfo

/**
 * YouTube search and stream extractor backed by NewPipeExtractor.
 */
object InnerTubeClient {

    private const val TAG = "SonanceYouTube"
    private const val SEARCH_CACHE_TTL_MS = 5 * 60 * 1000L
    private const val STREAM_CACHE_TTL_MS = 20 * 60 * 1000L
    private const val STREAM_CACHE_PREFIX = "np27_stream_"

    private val defaultLocalization = Localization("US", "en")

    private const val FALLBACK_BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private enum class StreamProbeOutcome { REACHABLE, REJECTED_HTTP, UNCERTAIN }

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    // Dedicated fast probe client (2.5s cap) to prefer a verified stream without stalling or discarding fallbacks
    private val probeHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(2500, TimeUnit.MILLISECONDS)
        .callTimeout(3000, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    @Volatile
    private var initialized = false

    fun ensureInitialized() {
        if (initialized) return
        synchronized(this) {
            if (!initialized) {
                val downloader = OkHttpDownloader.init(httpClient)
                NewPipe.init(downloader, defaultLocalization)
                initialized = true
                Log.i(TAG, "NewPipeExtractor initialized with OkHttpDownloader")
            }
        }
    }

    fun getStreamUserAgent(): String {
        return try {
            YoutubeParsingHelper.getVisionOsUserAgent(defaultLocalization)
        } catch (_: Exception) {
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        }
    }

    /**
     * Search YouTube Music songs (falling back to general YouTube search when the
     * music filter yields no items or throws) using NewPipeExtractor's SearchExtractor.
     */
    suspend fun searchWithResult(query: String): YouTubeSearchResult = withContext(Dispatchers.IO) {
        val normalized = query.trim()
        if (normalized.isBlank()) {
            return@withContext YouTubeSearchResult.Success(emptyList())
        }

        ensureInitialized()

        val cacheKey = "np_search_${normalized.lowercase().hashCode()}"
        val cachedTracks = try {
            val cachedResult = CacheManager.getCachedOrFetch(cacheKey, SEARCH_CACHE_TTL_MS) { null }
            if (cachedResult.isFromCache && !cachedResult.isStale && !cachedResult.data.isNullOrBlank()) {
                MusicTrack.listFromJson(cachedResult.data)
            } else {
                emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }

        if (cachedTracks.isNotEmpty()) {
            return@withContext YouTubeSearchResult.Success(cachedTracks)
        }

        try {
            val youtube = ServiceList.YouTube

            // 1. Try YouTube Music Songs filter first, falling back cleanly on empty OR filter error
            var tracks = try {
                val musicExtractor = youtube.getSearchExtractor(
                    normalized,
                    listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
                    ""
                )
                musicExtractor.fetchPage()
                mapStreamItems(musicExtractor.initialPage.items)
            } catch (musicEx: Exception) {
                Log.w(TAG, "MUSIC_SONGS search failed for '$normalized' (${musicEx.message}), trying general YouTube search")
                emptyList()
            }

            // 2. Fallback to unfiltered YouTube search if music_songs filter returned empty or errored
            if (tracks.isEmpty()) {
                Log.d(TAG, "Running general YouTube search for '$normalized'")
                val generalExtractor = youtube.getSearchExtractor(normalized)
                generalExtractor.fetchPage()
                tracks = mapStreamItems(generalExtractor.initialPage.items)
            }

            if (tracks.isNotEmpty()) {
                try {
                    CacheManager.putCache(cacheKey, MusicTrack.listToJson(tracks))
                } catch (_: Exception) {
                }
            }

            YouTubeSearchResult.Success(tracks)
        } catch (e: Exception) {
            val msg = buildReadableError("Search failed", e)
            Log.e(TAG, "YouTube search failed for '$normalized': $msg", e)
            YouTubeSearchResult.Failure(msg)
        }
    }

    suspend fun search(query: String): List<MusicTrack> {
        return when (val result = searchWithResult(query)) {
            is YouTubeSearchResult.Success -> result.tracks
            is YouTubeSearchResult.Failure -> emptyList()
        }
    }

    private val NON_MUSIC_SIDEBAR_KEYWORDS = listOf(
        "podcast", "interview", "vlog", "gameplay", "walkthrough", "trailer",
        "full movie", "news ", "breaking news", "comedy sketch", "standup",
        "stand-up", "unboxing", "review", "tutorial", "reaction", "shorts",
        "episode ", "ep.", "live stream", "livestream", "prank", "highlights"
    )

    private fun isLikelyMusicSidebarTrack(track: MusicTrack): Boolean {
        val titleLower = track.title.lowercase().trim()
        val artistLower = track.artist.lowercase().trim()
        if (titleLower.isBlank() || artistLower.isBlank()) return false
        val combined = "$titleLower $artistLower"
        if (NON_MUSIC_SIDEBAR_KEYWORDS.any { it in combined }) return false
        val durSec = MusicRecommendationEngine.parseDurationSeconds(track.duration)
        if (durSec != null && (durSec < 65 || durSec > 660)) return false
        return true
    }

    /**
     * Fetches genuine YouTube related music tracks for Song Radio and "Similar to Recently Played"
     * using NewPipeExtractor's `StreamInfo.relatedItems` (cached for 30 minutes), pre-filtering
     * obvious non-music sidebar items (podcasts, vlogs, shorts, >11m compilations) before slicing.
     */
    suspend fun getRelatedTracks(track: MusicTrack, maxResults: Int = 18): List<MusicTrack> =
        withContext(Dispatchers.IO) {
            ensureInitialized()
            val cacheKey = "np_related_v2_${track.videoId}"
            val cached = runCatching {
                val res = CacheManager.getCachedOrFetch(cacheKey, 30 * 60 * 1000L) { null }
                if (res.isFromCache && !res.isStale && !res.data.isNullOrBlank()) {
                    MusicTrack.listFromJson(res.data)
                } else emptyList()
            }.getOrDefault(emptyList())
            if (cached.isNotEmpty()) return@withContext cached.take(maxResults)

            val fromRelated = if (!track.isLocal && !track.videoId.startsWith("archive_") && track.videoId.length == 11) {
                runCatching {
                    val pageUrl = track.streamPageUrl.ifBlank { "https://www.youtube.com/watch?v=${track.videoId}" }
                    val info = NewPipeStreamInfo.getInfo(ServiceList.YouTube, pageUrl)
                    mapStreamItems(info.relatedItems)
                        .filter { it.videoId != track.videoId && isLikelyMusicSidebarTrack(it) }
                        .take(maxResults)
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }

            val finalTracks = if (fromRelated.size >= 4) {
                fromRelated
            } else {
                val cleanArtist = track.artist
                    .replace(" - Topic", "", ignoreCase = true)
                    .replace(Regex("""\s*vevo$""", RegexOption.IGNORE_CASE), "")
                    .trim()
                val query = if (cleanArtist.isNotBlank() && !cleanArtist.equals("Unknown Artist", true)) {
                    "$cleanArtist songs"
                } else {
                    "${track.title} songs"
                }
                (fromRelated + search(query).filter(::isLikelyMusicSidebarTrack))
                    .distinctBy { it.videoId }
                    .filter { it.videoId != track.videoId }
                    .take(maxResults)
            }

            if (finalTracks.isNotEmpty()) {
                runCatching { CacheManager.putCache(cacheKey, MusicTrack.listToJson(finalTracks)) }
            }
            finalTracks
        }

    private fun mapStreamItems(items: List<*>): List<MusicTrack> {
        val seenIds = HashSet<String>()
        val result = mutableListOf<MusicTrack>()

        for (raw in items) {
            val item = raw as? StreamInfoItem ?: continue
            val itemUrl = item.url?.takeIf { it.isNotBlank() } ?: continue
            val videoId = extractVideoId(itemUrl)
            if (videoId.isBlank() || !seenIds.add(videoId)) continue

            val title = item.name?.trim()?.takeIf { it.isNotBlank() } ?: continue
            val artist = item.uploaderName?.trim()?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
            val bestThumb = item.thumbnails
                .maxByOrNull { it.width }
                ?.url
                ?.takeIf { it.isNotBlank() }
                ?: item.thumbnails.lastOrNull()?.url?.takeIf { it.isNotBlank() }
                ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

            result.add(
                MusicTrack(
                    videoId = videoId,
                    title = title,
                    artist = artist,
                    thumbnailUrl = bestThumb,
                    duration = formatDurationSeconds(item.duration),
                    streamPageUrl = itemUrl
                )
            )
        }
        return result
    }

    /**
     * Resolve ordered playable stream candidates for [track], respecting [qualityPref].
     */
    suspend fun getStreamCandidates(
        track: MusicTrack,
        qualityPref: StreamingQualityPref = StreamingQualityPref.HIGH,
        forceRefresh: Boolean = false,
        context: android.content.Context? = null
    ): StreamFetchResult =
        withContext(Dispatchers.IO) {
            if (track.isLocal && !track.localUri.isNullOrBlank()) {
                val localUriStr = track.localUri
                val accessible = try {
                    val parsed = android.net.Uri.parse(localUriStr)
                    when (parsed.scheme?.lowercase()) {
                        "file", null -> {
                            val f = java.io.File(parsed.path ?: localUriStr)
                            f.exists() && f.isFile && f.length() > 0L
                        }
                        "content" -> {
                            if (context != null) {
                                context.contentResolver.openAssetFileDescriptor(parsed, "r")?.use { true } ?: false
                            } else true
                        }
                        else -> true
                    }
                } catch (_: Exception) {
                    false
                }
                if (!accessible) {
                    return@withContext StreamFetchResult.Failure(
                        errorMessage = "Local audio file is missing or cannot be read on this device.",
                        reason = StreamFailureReason.UNAVAILABLE,
                        isRetryable = false,
                        supportsAlternatives = false
                    )
                }
                val info = if (context != null) {
                    AudioQualityResolver.probeLocalFile(context, localUriStr)
                } else {
                    StreamInfo(
                        audioUrl = localUriStr,
                        mimeType = "audio/*",
                        bitrate = 0
                    )
                }
                return@withContext StreamFetchResult.Success(listOf(info))
            }

            if (track.videoId.startsWith("archive_") || isDirectNonYouTubeAudioUrl(track.streamPageUrl)) {
                val directUrl = track.streamPageUrl.trim()
                if (directUrl.startsWith("http://") || directUrl.startsWith("https://")) {
                    val mime = guessMimeFromDirectUrl(directUrl)
                    return@withContext StreamFetchResult.Success(
                        listOf(
                            StreamInfo(
                                audioUrl = directUrl,
                                mimeType = mime,
                                bitrate = 0,
                                userAgent = "Sonance2/1.0",
                                isHls = false,
                                isLossless = AudioQualityResolver.detectLossless(mime, null)
                            )
                        )
                    )
                }
            }

            ensureInitialized()

            val cacheKey = "$STREAM_CACHE_PREFIX${track.videoId}"
            if (!forceRefresh) {
                val cachedList = try {
                    val cachedResult = CacheManager.getCachedOrFetch(cacheKey, STREAM_CACHE_TTL_MS) { null }
                    if (cachedResult.isFromCache && !cachedResult.isStale && !cachedResult.data.isNullOrBlank()) {
                        deserializeStreamList(cachedResult.data)
                    } else {
                        emptyList()
                    }
                } catch (_: Exception) {
                    emptyList()
                }
                if (cachedList.isNotEmpty()) {
                    return@withContext StreamFetchResult.Success(orderByQualityPref(cachedList, qualityPref))
                }
            }

            extractStreamCandidates(track).also { result ->
                if (result is StreamFetchResult.Success && result.candidates.isNotEmpty()) {
                    try {
                        CacheManager.putCache(cacheKey, serializeStreamList(result.candidates))
                    } catch (_: Exception) {
                    }
                    return@withContext StreamFetchResult.Success(
                        orderByQualityPref(result.candidates, qualityPref)
                    )
                }
            }
        }

    suspend fun getStreamUrl(track: MusicTrack): StreamInfo? {
        return when (val res = getStreamCandidates(track)) {
            is StreamFetchResult.Success -> res.candidates.firstOrNull()
            is StreamFetchResult.Failure -> null
        }
    }

    /**
     * Resolves permitted video streams (progressive muxed resolutions + adaptive HLS) and
     * available subtitle/caption tracks for Video Mode.
     * Never bypasses DRM, age verification, or protected streams.
     */
    suspend fun getVideoOptions(track: MusicTrack): VideoOptionsResult = withContext(Dispatchers.IO) {
        if (track.isVideoFile && !track.localUri.isNullOrBlank()) {
            return@withContext VideoOptionsResult(
                available = true,
                streams = listOf(
                    VideoStreamOption(
                        url = track.localUri,
                        resolutionLabel = "Original",
                        height = 1080,
                        mimeType = "video/*",
                        isHls = false
                    )
                )
            )
        }
        if (track.isLocal) {
            return@withContext VideoOptionsResult(
                available = false,
                unavailableReason = "Local audio files do not contain a video track."
            )
        }
        if (track.videoId.startsWith("archive_") || isDirectNonYouTubeAudioUrl(track.streamPageUrl)) {
            return@withContext VideoOptionsResult(
                available = false,
                unavailableReason = "This track is an audio-only source without video."
            )
        }

        ensureInitialized()
        val pageUrl = track.streamPageUrl.ifBlank { "https://www.youtube.com/watch?v=${track.videoId}" }
        val streamUa = getStreamUserAgent()

        try {
            val info = NewPipeStreamInfo.getInfo(ServiceList.YouTube, pageUrl)
            val options = mutableListOf<VideoStreamOption>()

            val hlsUrl = info.hlsUrl?.takeIf { it.isNotBlank() }
            if (hlsUrl != null) {
                options.add(
                    VideoStreamOption(
                        url = hlsUrl,
                        resolutionLabel = "Auto (HLS)",
                        height = Int.MAX_VALUE,
                        mimeType = "application/x-mpegURL",
                        isHls = true,
                        userAgent = streamUa
                    )
                )
            }

            val progressive = info.videoStreams
                .filter {
                    it.isUrl &&
                        !it.content.isNullOrBlank() &&
                        it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
                }
                .sortedByDescending { it.height }
                .distinctBy { it.height }

            for (v in progressive) {
                val label = v.resolution?.takeIf { it.isNotBlank() }
                    ?: if (v.height > 0) "${v.height}p" else "Standard"
                options.add(
                    VideoStreamOption(
                        url = v.content,
                        resolutionLabel = label,
                        height = v.height.takeIf { it > 0 } ?: 360,
                        mimeType = v.format?.mimeType ?: "video/mp4",
                        isHls = false,
                        userAgent = streamUa
                    )
                )
            }

            val subtitles = info.subtitles
                .filter { it.isUrl && !it.content.isNullOrBlank() }
                .mapNotNull { sub ->
                    val mime = when (sub.format) {
                        MediaFormat.VTT -> "text/vtt"
                        MediaFormat.TTML -> "application/ttml+xml"
                        MediaFormat.SRT -> "application/x-subrip"
                        else -> sub.format?.mimeType ?: "text/vtt"
                    }
                    val lang = sub.languageTag?.takeIf { it.isNotBlank() } ?: "en"
                    val name = sub.displayLanguageName?.takeIf { it.isNotBlank() } ?: lang.uppercase()
                    SubtitleTrackOption(
                        url = sub.content,
                        languageCode = lang,
                        displayName = if (sub.isAutoGenerated) "$name (Auto)" else name,
                        mimeType = mime
                    )
                }
                .distinctBy { "${it.languageCode}_${it.displayName}" }
                .take(12)

            if (options.isEmpty()) {
                VideoOptionsResult(
                    available = false,
                    unavailableReason = "No accessible video stream is available for this track."
                )
            } else {
                VideoOptionsResult(
                    available = true,
                    streams = options,
                    subtitles = subtitles
                )
            }
        } catch (e: Exception) {
            val classified = classifyStreamException(track, pageUrl, e)
            VideoOptionsResult(
                available = false,
                unavailableReason = classified.errorMessage
            )
        }
    }

    internal fun orderByQualityPref(
        candidates: List<StreamInfo>,
        pref: StreamingQualityPref
    ): List<StreamInfo> {
        fun sortByPref(list: List<StreamInfo>): List<StreamInfo> = when (pref) {
            StreamingQualityPref.LOW -> list.sortedWith(
                compareBy<StreamInfo> {
                    val br = it.bitrate.takeIf { b -> b > 0 } ?: 9999
                    if (br <= 96) 0 else 1
                }.thenBy { if (it.bitrate > 0) it.bitrate else 9999 }
            )
            StreamingQualityPref.NORMAL -> list.sortedBy {
                val br = if (it.bitrate > 0) it.bitrate else 256
                kotlin.math.abs(br - 128)
            }
            StreamingQualityPref.HIGH,
            StreamingQualityPref.LOSSLESS,
            StreamingQualityPref.AUTOMATIC -> list.sortedByDescending { it.bitrate }
        }

        val verifiedAudio = sortByPref(candidates.filter { !it.isHls && !it.mimeType.startsWith("video/") && it.verifiedReachable })
        val unverifiedAudio = sortByPref(candidates.filter { !it.isHls && !it.mimeType.startsWith("video/") && !it.verifiedReachable })
        val hls = candidates.filter { it.isHls }
        val videoFallback = candidates.filter { !it.isHls && it.mimeType.startsWith("video/") }

        // Strictly prioritize proven-reachable progressive audio first, then adaptive HLS,
        // then unverified progressive fallbacks, then muxed video last.
        return verifiedAudio + hls + unverifiedAudio + videoFallback
    }

    fun invalidateStreamCache(videoId: String) {
        try {
            CacheManager.putCache("$STREAM_CACHE_PREFIX$videoId", "")
        } catch (_: Exception) {
        }
    }

    private fun extractStreamCandidates(track: MusicTrack): StreamFetchResult {
        val pageUrl = track.streamPageUrl.ifBlank {
            "https://www.youtube.com/watch?v=${track.videoId}"
        }
        val streamUa = getStreamUserAgent()

        return try {
            val info = NewPipeStreamInfo.getInfo(ServiceList.YouTube, pageUrl)
            val candidates = mutableListOf<StreamInfo>()

            // 1. Progressive HTTP audio-only streams (prefer M4A / OPUS / WebM, highest bitrate first)
            val progressiveAudio = info.audioStreams
                .filter {
                    it.isUrl &&
                        !it.content.isNullOrBlank() &&
                        it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
                }
                .sortedWith(
                    compareByDescending<org.schabi.newpipe.extractor.stream.AudioStream> {
                        when (it.format) {
                            MediaFormat.M4A, MediaFormat.MP3 -> 2
                            MediaFormat.WEBMA, MediaFormat.WEBMA_OPUS -> 1
                            else -> 0
                        }
                    }.thenByDescending { it.averageBitrate }
                )

            // Fast single-stream reachability check to boost a verified stream without ever
            // discarding valid progressive fallbacks (ExoPlayer's own HTTP client will try them).
            val verifiedAudio = mutableListOf<StreamInfo>()
            val unverifiedAudio = mutableListOf<StreamInfo>()
            var probed = false
            for (stream in progressiveAudio) {
                val itag = stream.itagItem
                val mime = stream.format?.mimeType ?: "audio/mp4"
                val codec = stream.codec?.takeIf { it.isNotBlank() } ?: itag?.codec?.takeIf { it.isNotBlank() }
                val sampleRate = itag?.sampleRate?.takeIf { it > 0 }
                val channels = itag?.audioChannels?.takeIf { it > 0 }
                val contentLen = itag?.contentLength?.takeIf { it > 0L }
                val baseInfo = StreamInfo(
                    audioUrl = stream.content,
                    mimeType = mime,
                    bitrate = stream.averageBitrate.takeIf { it > 0 } ?: 0,
                    userAgent = streamUa,
                    isHls = false,
                    codec = codec,
                    sampleRateHz = sampleRate,
                    channelCount = channels,
                    isLossless = AudioQualityResolver.detectLossless(mime, codec),
                    contentLengthBytes = contentLen,
                    verifiedReachable = false
                )

                if (!probed) {
                    probed = true
                    when (probeStreamReachability(stream.content, streamUa)) {
                        StreamProbeOutcome.REACHABLE -> {
                            verifiedAudio.add(baseInfo.copy(verifiedReachable = true))
                        }
                        StreamProbeOutcome.REJECTED_HTTP -> {
                            if (streamUa != FALLBACK_BROWSER_UA &&
                                probeStreamReachability(stream.content, FALLBACK_BROWSER_UA) == StreamProbeOutcome.REACHABLE
                            ) {
                                verifiedAudio.add(baseInfo.copy(userAgent = FALLBACK_BROWSER_UA, verifiedReachable = true))
                            } else {
                                // Keep as unverified fallback rather than discarding — ExoPlayer may still play it
                                unverifiedAudio.add(baseInfo)
                            }
                        }
                        StreamProbeOutcome.UNCERTAIN -> {
                            unverifiedAudio.add(baseInfo)
                        }
                    }
                } else {
                    unverifiedAudio.add(baseInfo)
                }
            }
            candidates.addAll(verifiedAudio)

            // 2. HLS manifest fallback (supported via media3-exoplayer-hls)
            val hlsUrl = info.hlsUrl?.takeIf { it.isNotBlank() }
            if (hlsUrl != null) {
                candidates.add(
                    StreamInfo(
                        audioUrl = hlsUrl,
                        mimeType = "application/x-mpegURL",
                        bitrate = 0,
                        userAgent = streamUa,
                        isHls = true
                    )
                )
            }

            // Add remaining unverified audio streams as fallbacks after verified/HLS
            candidates.addAll(unverifiedAudio)

            // 3. Progressive muxed video streams as last-resort audio fallback
            val progressiveVideo = info.videoStreams
                .filter {
                    it.isUrl &&
                        !it.content.isNullOrBlank() &&
                        it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP
                }
                .sortedBy { it.height }
            for (video in progressiveVideo) {
                candidates.add(
                    StreamInfo(
                        audioUrl = video.content,
                        mimeType = video.format?.mimeType ?: "video/mp4",
                        bitrate = 0,
                        userAgent = streamUa,
                        isHls = false
                    )
                )
            }

            if (candidates.isEmpty()) {
                val msg = "This track cannot currently be streamed."
                Log.e(TAG, "No playable audio streams found for '${track.title}' ($pageUrl)")
                StreamFetchResult.Failure(
                    errorMessage = msg,
                    reason = StreamFailureReason.UNAVAILABLE,
                    isRetryable = false,
                    supportsAlternatives = true,
                    technicalDetail = "Empty stream candidate list for $pageUrl"
                )
            } else {
                Log.i(TAG, "Extracted ${candidates.size} stream candidates for '${track.title}' (top isHls=${candidates.first().isHls}, mime=${candidates.first().mimeType})")
                StreamFetchResult.Success(candidates)
            }
        } catch (e: Exception) {
            val failure = classifyStreamException(track, pageUrl, e)
            Log.e(
                TAG,
                "Stream extraction failed for '${track.title}' (videoId=${track.videoId}, reason=${failure.reason}): ${failure.technicalDetail}",
                e
            )
            failure
        }
    }

    /**
     * Searches the existing YouTube catalog for genuinely playable alternative versions
     * (e.g. Official Audio, Topic track, Lyric video) when a video is restricted or unavailable.
     */
    suspend fun findPlayableAlternatives(
        track: MusicTrack,
        excludedVideoIds: Set<String> = emptySet(),
        maxAlternatives: Int = 4
    ): List<MusicTrack> = withContext(Dispatchers.IO) {
        ensureInitialized()
        val cleanTitle = cleanTrackTitleForSearch(track.title)
        val cleanArtist = cleanArtistForSearch(track.artist)
        val baseQuery = "$cleanArtist $cleanTitle".trim().ifBlank { track.title.trim() }
        if (baseQuery.isBlank()) return@withContext emptyList()

        val blockedIds = excludedVideoIds + track.videoId
        val rawCandidates = linkedMapOf<String, MusicTrack>()

        val queries = listOf("$baseQuery audio", baseQuery).distinct()
        for (q in queries) {
            val hits = search(q)
            for (hit in hits) {
                if (hit.videoId !in blockedIds && hit.videoId !in rawCandidates) {
                    rawCandidates[hit.videoId] = hit
                }
            }
            if (rawCandidates.size >= 10) break
        }

        if (rawCandidates.isEmpty()) return@withContext emptyList()

        val ranked = rawCandidates.values
            .sortedByDescending { scoreAlternativeCandidate(cleanTitle, cleanArtist, it) }
            .take(7)

        val playable = mutableListOf<MusicTrack>()
        for (candidate in ranked) {
            when (val res = extractStreamCandidates(candidate)) {
                is StreamFetchResult.Success -> {
                    if (res.candidates.isNotEmpty()) {
                        try {
                            CacheManager.putCache(
                                "$STREAM_CACHE_PREFIX${candidate.videoId}",
                                serializeStreamList(res.candidates)
                            )
                        } catch (_: Exception) {
                        }
                        playable.add(candidate)
                        if (playable.size >= maxAlternatives) break
                    }
                }
                is StreamFetchResult.Failure -> {
                    Log.d(TAG, "Alternative candidate ${candidate.videoId} (${candidate.title}) not playable: ${res.reason}")
                }
            }
        }
        playable
    }

    internal fun classifyStreamException(
        track: MusicTrack,
        pageUrl: String,
        e: Exception
    ): StreamFetchResult.Failure {
        val rawMsg = e.message.orEmpty()
        val lower = rawMsg.lowercase()
        val technical = "${e.javaClass.simpleName}: $rawMsg [videoId=${track.videoId}, url=$pageUrl]"

        return when {
            e is AgeRestrictedContentException ||
                ("login_required" in lower && (
                    "confirm your age" in lower ||
                        "age-restricted" in lower ||
                        "age restricted" in lower ||
                        "inappropriate for some users" in lower
                    )) -> {
                StreamFetchResult.Failure(
                    errorMessage = "This video requires age verification.",
                    reason = StreamFailureReason.AGE_RESTRICTED,
                    isRetryable = false,
                    supportsAlternatives = true,
                    technicalDetail = technical
                )
            }
            e is SignInConfirmNotBotException ||
                e is ReCaptchaException ||
                ("login_required" in lower && (
                    "not a bot" in lower ||
                        "temporarily blocked" in lower ||
                        "unusual traffic" in lower
                    )) -> {
                StreamFetchResult.Failure(
                    errorMessage = "YouTube temporarily requested verification for playback. Retry shortly or choose another version.",
                    reason = StreamFailureReason.BOT_CHECK,
                    isRetryable = true,
                    supportsAlternatives = true,
                    technicalDetail = technical
                )
            }
            e is GeographicRestrictionException ||
                e is UnsupportedContentInCountryException ||
                ("not available in" in lower && ("country" in lower || "region" in lower)) -> {
                StreamFetchResult.Failure(
                    errorMessage = "This track is unavailable in your region.",
                    reason = StreamFailureReason.REGION_RESTRICTED,
                    isRetryable = false,
                    supportsAlternatives = true,
                    technicalDetail = technical
                )
            }
            e is YoutubeMusicPremiumContentException ||
                e is PaidContentException ||
                "music premium" in lower ||
                "members-only" in lower -> {
                StreamFetchResult.Failure(
                    errorMessage = "This track requires YouTube Music Premium and cannot be streamed.",
                    reason = StreamFailureReason.PREMIUM_REQUIRED,
                    isRetryable = false,
                    supportsAlternatives = true,
                    technicalDetail = technical
                )
            }
            e is PrivateContentException || "video is private" in lower -> {
                StreamFetchResult.Failure(
                    errorMessage = "This video is private and cannot be streamed.",
                    reason = StreamFailureReason.UNAVAILABLE,
                    isRetryable = false,
                    supportsAlternatives = true,
                    technicalDetail = technical
                )
            }
            "login_required" in lower || "sign in" in lower -> {
                StreamFetchResult.Failure(
                    errorMessage = "This track requires signing in on YouTube and cannot be streamed.",
                    reason = StreamFailureReason.SIGN_IN_REQUIRED,
                    isRetryable = false,
                    supportsAlternatives = true,
                    technicalDetail = technical
                )
            }
            e is ContentNotAvailableException ||
                "unavailable" in lower ||
                "not exist" in lower ||
                "removed" in lower -> {
                StreamFetchResult.Failure(
                    errorMessage = "This track cannot currently be streamed.",
                    reason = StreamFailureReason.UNAVAILABLE,
                    isRetryable = false,
                    supportsAlternatives = true,
                    technicalDetail = technical
                )
            }
            e is IOException -> {
                StreamFetchResult.Failure(
                    errorMessage = "Network error while loading stream. Check your connection and retry.",
                    reason = StreamFailureReason.NETWORK,
                    isRetryable = true,
                    supportsAlternatives = false,
                    technicalDetail = technical
                )
            }
            else -> {
                StreamFetchResult.Failure(
                    errorMessage = "This track cannot currently be streamed.",
                    reason = StreamFailureReason.UNKNOWN,
                    isRetryable = true,
                    supportsAlternatives = true,
                    technicalDetail = technical
                )
            }
        }
    }

    private fun isDirectNonYouTubeAudioUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        if ("youtube.com" in lower || "youtu.be" in lower) return false
        val path = lower.substringBefore('?')
        return "archive.org/download/" in lower ||
            path.endsWith(".mp3") ||
            path.endsWith(".flac") ||
            path.endsWith(".m4a") ||
            path.endsWith(".ogg") ||
            path.endsWith(".opus") ||
            path.endsWith(".wav")
    }

    private fun guessMimeFromDirectUrl(url: String): String {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".flac") -> "audio/flac"
            path.endsWith(".m4a") -> "audio/mp4"
            path.endsWith(".ogg") -> "audio/ogg"
            path.endsWith(".opus") -> "audio/opus"
            path.endsWith(".wav") -> "audio/wav"
            else -> "audio/mpeg"
        }
    }

    private fun cleanTrackTitleForSearch(title: String): String {
        return title
            .replace(Regex("""\s*[\(\[](official\s*(music\s*)?video|official\s*audio|lyric\s*video|lyrics|explicit|4k|hd|hq|remastered.*?)[\)\]]""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun cleanArtistForSearch(artist: String): String {
        return artist
            .replace(Regex("""\s*-\s*topic$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""vevo$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun scoreAlternativeCandidate(cleanTitle: String, cleanArtist: String, candidate: MusicTrack): Int {
        var score = 0
        val candTitle = candidate.title.lowercase()
        val candArtist = candidate.artist.lowercase()
        val targetTitle = cleanTitle.lowercase()
        val targetArtist = cleanArtist.lowercase()

        if (targetTitle.isNotBlank() && candTitle.contains(targetTitle)) score += 40
        if (targetArtist.isNotBlank() && (candArtist.contains(targetArtist) || candTitle.contains(targetArtist))) score += 30
        if ("topic" in candArtist || "official audio" in candTitle || "audio" in candTitle) score += 20
        if ("lyric" in candTitle) score += 10
        if ("cover" in candTitle || "karaoke" in candTitle || "reaction" in candTitle || "nightcore" in candTitle || "slowed" in candTitle) score -= 35
        return score
    }

    private fun probeStreamReachability(url: String, userAgent: String): StreamProbeOutcome {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Range", "bytes=0-1")
                .get()
                .build()
            probeHttpClient.newCall(req).execute().use { resp ->
                when {
                    resp.isSuccessful || resp.code == 206 -> StreamProbeOutcome.REACHABLE
                    resp.code == 403 || resp.code == 404 || resp.code == 410 -> StreamProbeOutcome.REJECTED_HTTP
                    else -> StreamProbeOutcome.UNCERTAIN
                }
            }
        } catch (_: Exception) {
            StreamProbeOutcome.UNCERTAIN
        }
    }

    private fun serializeStreamList(list: List<StreamInfo>): String {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        return arr.toString()
    }

    private fun deserializeStreamList(raw: String): List<StreamInfo> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { obj ->
                        StreamInfo.fromJson(obj.toString())?.let(::add)
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun extractVideoId(url: String): String {
        return try {
            val uri = Uri.parse(url)
            uri.getQueryParameter("v")
                ?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.takeIf { it.isNotBlank() }
                ?: url.hashCode().toString()
        } catch (_: Exception) {
            url.hashCode().toString()
        }
    }

    private fun formatDurationSeconds(seconds: Long): String {
        if (seconds <= 0L) return ""
        val hours = seconds / 3600L
        val mins = (seconds % 3600L) / 60L
        val secs = seconds % 60L
        return if (hours > 0L) {
            "$hours:${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
        } else {
            "$mins:${secs.toString().padStart(2, '0')}"
        }
    }

    private fun buildReadableError(prefix: String, e: Exception): String {
        val detail = e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
        return "$prefix: $detail"
    }
}
