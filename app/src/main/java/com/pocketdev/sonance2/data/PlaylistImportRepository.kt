package com.pocketdev.sonance2.data

import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import kotlin.math.abs

/**
 * Fetches playlists from Spotify (metadata only via official Spotify Web API OAuth PKCE or
 * optional configured proxy) and YouTube / YouTube Music (via NewPipeExtractor with full pagination),
 * then deterministically matches every track against the existing YouTube music catalog while:
 * - Preserving exact original playlist order
 * - Never silently skipping unavailable or duplicate tracks
 * - Preferring studio / official audio versions and avoiding unrelated remixes, covers, or live takes
 * - Never sending Spotify metadata to any AI model and never using Spotify audio streams
 */
object PlaylistImportRepository {

    private const val TAG = "PlaylistImportRepo"
    private const val MAX_PLAYLIST_ITEMS = 500
    private val SPOTIFY_PLAYLIST_ID_REGEX = Regex("^[A-Za-z0-9]{22}$")
    private val SPOTIFY_URL_ID_REGEX = Regex("^[A-Za-z0-9]{10,32}$")
    private val YOUTUBE_LIST_ID_REGEX = Regex("^[A-Za-z0-9_-]{10,64}$")

    private val VARIANT_MODIFIERS = listOf(
        "remix", "live", "cover", "karaoke", "instrumental",
        "acoustic", "slowed", "reverb", "sped up", "nightcore", "8d audio", "bootleg", "mashup"
    )

    fun parsePlaylistInput(rawInput: String): ParsedPlaylistInput {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) {
            return ParsedPlaylistInput(
                platform = ImportPlatform.UNKNOWN,
                playlistId = null,
                canonicalUrl = null,
                validationError = "Paste a Spotify playlist URL or ID, or a YouTube / YouTube Music playlist URL."
            )
        }

        val bareIdCandidate = trimmed.substringBefore('?').trim()
        if (!trimmed.contains('/') && !trimmed.contains(':') && !trimmed.contains(' ') &&
            SPOTIFY_PLAYLIST_ID_REGEX.matches(bareIdCandidate)
        ) {
            return ParsedPlaylistInput(
                platform = ImportPlatform.SPOTIFY,
                playlistId = bareIdCandidate,
                canonicalUrl = "https://open.spotify.com/playlist/$bareIdCandidate",
                isBareId = true
            )
        }

        Regex("""^spotify:playlist:([A-Za-z0-9]+)$""", RegexOption.IGNORE_CASE)
            .find(trimmed)
            ?.groupValues
            ?.getOrNull(1)
            ?.takeIf { SPOTIFY_URL_ID_REGEX.matches(it) }
            ?.let { id ->
                return ParsedPlaylistInput(
                    platform = ImportPlatform.SPOTIFY,
                    playlistId = id,
                    canonicalUrl = "https://open.spotify.com/playlist/$id"
                )
            }

        val urlCandidate = if ("://" in trimmed) trimmed else "https://$trimmed"
        val uri = runCatching { Uri.parse(urlCandidate) }.getOrNull()
        val host = uri?.host?.lowercase()?.removePrefix("www.") ?: ""
        val path = uri?.path.orEmpty()

        if (host == "open.spotify.com" || host == "play.spotify.com") {
            val match = Regex("""^/(?:intl-[a-z-]+/)?playlist/([A-Za-z0-9]+)""", RegexOption.IGNORE_CASE)
                .find(path)
            val id = match?.groupValues?.getOrNull(1)
            return if (!id.isNullOrBlank() && SPOTIFY_URL_ID_REGEX.matches(id)) {
                ParsedPlaylistInput(
                    platform = ImportPlatform.SPOTIFY,
                    playlistId = id,
                    canonicalUrl = "https://open.spotify.com/playlist/$id"
                )
            } else {
                ParsedPlaylistInput(
                    platform = ImportPlatform.UNKNOWN,
                    playlistId = null,
                    canonicalUrl = null,
                    validationError = "That Spotify link is not a valid playlist URL. Paste a Spotify playlist link or 22-character playlist ID."
                )
            }
        }

        if (host == "music.youtube.com" || host == "youtube.com" || host == "m.youtube.com" || host == "youtu.be") {
            val platform = if (host == "music.youtube.com") ImportPlatform.YOUTUBE_MUSIC else ImportPlatform.YOUTUBE
            val listId = runCatching { uri?.getQueryParameter("list")?.trim() }.getOrNull()
            return if (!listId.isNullOrBlank() && YOUTUBE_LIST_ID_REGEX.matches(listId)) {
                ParsedPlaylistInput(
                    platform = platform,
                    playlistId = listId,
                    canonicalUrl = "https://${if (platform == ImportPlatform.YOUTUBE_MUSIC) "music" else "www"}.youtube.com/playlist?list=$listId"
                )
            } else {
                ParsedPlaylistInput(
                    platform = ImportPlatform.UNKNOWN,
                    playlistId = null,
                    canonicalUrl = null,
                    validationError = "This ${platform.label} link does not contain a valid playlist ID (list=...)."
                )
            }
        }

        return ParsedPlaylistInput(
            platform = ImportPlatform.UNKNOWN,
            playlistId = null,
            canonicalUrl = null,
            validationError = "Invalid playlist link or ID. Paste a Spotify playlist URL or 22-character ID, or a YouTube / YouTube Music playlist URL."
        )
    }

    suspend fun fetchAndMatchPlaylist(
        rawUrl: String,
        onProgress: suspend (String, Float) -> Unit
    ): PlaylistFetchOutcome = withContext(Dispatchers.IO) {
        val parsed = parsePlaylistInput(rawUrl)
        if (!parsed.isValid) {
            return@withContext PlaylistFetchOutcome.Failure(
                parsed.validationError ?: "Unsupported playlist link or ID."
            )
        }

        when (parsed.platform) {
            ImportPlatform.YOUTUBE, ImportPlatform.YOUTUBE_MUSIC -> {
                fetchYouTubePlaylist(parsed.canonicalUrl ?: rawUrl.trim(), parsed.platform, onProgress)
            }
            ImportPlatform.SPOTIFY -> {
                fetchAndMatchSpotifyPlaylist(
                    playlistId = parsed.playlistId!!,
                    canonicalUrl = parsed.canonicalUrl!!,
                    onProgress = onProgress
                )
            }
            ImportPlatform.UNKNOWN -> PlaylistFetchOutcome.Failure("Unsupported platform")
        }
    }

    private suspend fun fetchYouTubePlaylist(
        rawUrl: String,
        platform: ImportPlatform,
        onProgress: suspend (String, Float) -> Unit
    ): PlaylistFetchOutcome {
        return try {
            InnerTubeClient.ensureInitialized()
            val listId = runCatching { Uri.parse(rawUrl).getQueryParameter("list") }.getOrNull()
            if (listId.isNullOrBlank()) {
                return PlaylistFetchOutcome.Failure("Could not find a playlist ID (list=...) in that YouTube URL.")
            }
            val canonicalUrl = "https://www.youtube.com/playlist?list=$listId"
            onProgress("Fetching ${platform.label} playlist metadata...", 0.12f)

            val info = PlaylistInfo.getInfo(ServiceList.YouTube, canonicalUrl)
            val allItems = mutableListOf<StreamInfoItem>()
            allItems.addAll(info.relatedItems.filterIsInstance<StreamInfoItem>())

            var nextPage = info.nextPage
            var pageNum = 1
            while (nextPage != null && allItems.size < MAX_PLAYLIST_ITEMS) {
                pageNum++
                onProgress("Loading playlist page $pageNum (${allItems.size} tracks)...", 0.25f)
                val more = PlaylistInfo.getMoreItems(ServiceList.YouTube, canonicalUrl, nextPage)
                val items = more.items.filterIsInstance<StreamInfoItem>()
                if (items.isEmpty()) break
                allItems.addAll(items)
                nextPage = more.nextPage
            }

            if (allItems.isEmpty()) {
                return PlaylistFetchOutcome.Failure(
                    "This playlist contains no accessible tracks. It may be empty, private, or deleted."
                )
            }

            val seenVideoIds = HashSet<String>()
            val matches = mutableListOf<ImportedTrackMatch>()
            allItems.forEachIndexed { idx, item ->
                onProgress(
                    "Preparing track ${idx + 1}/${allItems.size}...",
                    0.35f + 0.65f * ((idx + 1).toFloat() / allItems.size.toFloat())
                )
                val itemUrl = item.url?.takeIf { it.isNotBlank() }
                val title = item.name?.trim().orEmpty()
                val artist = item.uploaderName?.trim()?.ifBlank { "Unknown Artist" } ?: "Unknown Artist"

                if (itemUrl == null || title.isBlank()) {
                    val src = SourcePlaylistTrack(
                        index = idx,
                        title = title.ifBlank { "Unavailable Track #${idx + 1}" },
                        artist = artist,
                        isUnavailableInSource = true,
                        unavailableReason = "Track is unavailable or removed on YouTube"
                    )
                    matches.add(
                        ImportedTrackMatch(
                            source = src,
                            status = MatchStatus.UNAVAILABLE,
                            confidence = null,
                            selectedMatch = null,
                            isIncluded = false,
                            statusNote = src.unavailableReason
                        )
                    )
                    return@forEachIndexed
                }

                val videoId = extractYouTubeVideoId(itemUrl)
                val thumb = item.thumbnails.maxByOrNull { it.width }?.url
                    ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                val track = MusicTrack(
                    videoId = videoId,
                    title = title,
                    artist = artist,
                    thumbnailUrl = thumb,
                    duration = formatDurationSec(item.duration),
                    streamPageUrl = itemUrl
                )
                val src = SourcePlaylistTrack(
                    index = idx,
                    title = title,
                    artist = artist,
                    durationMs = item.duration.coerceAtLeast(0L) * 1000L,
                    artworkUrl = thumb,
                    directYouTubeTrack = track
                )

                val isDuplicate = !seenVideoIds.add(videoId)
                matches.add(
                    ImportedTrackMatch(
                        source = src,
                        status = if (isDuplicate) MatchStatus.DUPLICATE else MatchStatus.MATCHED,
                        confidence = if (isDuplicate) null else 1.0f,
                        selectedMatch = track,
                        alternatives = emptyList(),
                        isIncluded = !isDuplicate,
                        statusNote = if (isDuplicate) "Duplicate entry in source playlist" else null
                    )
                )
            }

            val cover = info.thumbnails.maxByOrNull { it.width }?.url
                ?: matches.firstOrNull()?.selectedMatch?.thumbnailUrl.orEmpty()

            PlaylistFetchOutcome.Success(
                ImportedPlaylistPreview(
                    platform = platform,
                    sourceUrl = rawUrl,
                    playlistName = info.name?.trim()?.ifBlank { "Imported YouTube Playlist" }
                        ?: "Imported YouTube Playlist",
                    ownerName = info.uploaderName?.trim().orEmpty(),
                    coverUrl = cover,
                    declaredTrackCount = info.streamCount.toInt().takeIf { it > 0 } ?: matches.size,
                    matches = matches
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "YouTube playlist import failed for $rawUrl", e)
            val msg = e.localizedMessage.orEmpty()
            val readable = when {
                "private" in msg.lowercase() || "unavailable" in msg.lowercase() || "not exist" in msg.lowercase() ->
                    "This YouTube playlist is private, deleted, or unavailable."
                else -> "Could not fetch YouTube playlist: ${msg.ifBlank { e.javaClass.simpleName }}"
            }
            PlaylistFetchOutcome.Failure(readable)
        }
    }

    private suspend fun fetchAndMatchSpotifyPlaylist(
        playlistId: String,
        canonicalUrl: String,
        onProgress: suspend (String, Float) -> Unit
    ): PlaylistFetchOutcome {
        onProgress("Checking Spotify playlist access...", 0.08f)
        val userToken = SpotifyAuthManager.getValidAccessToken()

        val fetchedData = if (!userToken.isNullOrBlank()) {
            fetchSpotifyViaUserToken(playlistId, userToken, onProgress)
        } else {
            fetchSpotifyViaOptionalBackend(canonicalUrl, onProgress)
        }

        val rawPlaylist = when (fetchedData) {
            is RawSpotifyResult.Success -> fetchedData
            is RawSpotifyResult.NeedsAuth -> {
                // Check official Spotify oEmbed for public playlist preview info (permitted public metadata endpoint)
                val oembed = fetchSpotifyPublicOembed(canonicalUrl)
                return PlaylistFetchOutcome.NeedsSpotifyAuthorization(
                    message = fetchedData.message,
                    publicPlaylistTitle = oembed?.first,
                    publicThumbnailUrl = oembed?.second
                )
            }
            is RawSpotifyResult.Error -> return PlaylistFetchOutcome.Failure(fetchedData.message)
        }

        if (rawPlaylist.tracks.isEmpty()) {
            return PlaylistFetchOutcome.Failure("Spotify playlist has no tracks.")
        }

        // Deterministic catalog matching — preserves exact source order and NEVER skips rows silently
        val matches = mutableListOf<ImportedTrackMatch>()
        val seenSourceKeys = HashSet<String>()
        val usedVideoIds = HashSet<String>()

        rawPlaylist.tracks.forEachIndexed { idx, src ->
            onProgress(
                "Matching ${idx + 1}/${rawPlaylist.tracks.size}: ${src.title}",
                0.30f + 0.70f * ((idx + 1).toFloat() / rawPlaylist.tracks.size.toFloat())
            )

            // 1. Preserve unavailable / local-only Spotify tracks explicitly
            if (src.isUnavailableInSource || src.title.isBlank()) {
                matches.add(
                    ImportedTrackMatch(
                        source = src,
                        status = MatchStatus.UNAVAILABLE,
                        confidence = null,
                        selectedMatch = null,
                        alternatives = emptyList(),
                        isIncluded = false,
                        statusNote = src.unavailableReason ?: "Track unavailable on Spotify"
                    )
                )
                return@forEachIndexed
            }

            // 2. Preserve duplicate source tracks explicitly instead of silently dropping them
            val sourceKey = "${normalizeToken(src.title)}::${normalizeToken(src.artist)}"
            if (!seenSourceKeys.add(sourceKey)) {
                matches.add(
                    ImportedTrackMatch(
                        source = src,
                        status = MatchStatus.DUPLICATE,
                        confidence = null,
                        selectedMatch = null,
                        alternatives = emptyList(),
                        isIncluded = false,
                        statusNote = "Duplicate of an earlier track in this playlist"
                    )
                )
                return@forEachIndexed
            }

            // 3. Search existing YouTube Music catalog deterministically
            val primaryArtist = src.artist.substringBefore(",").trim()
            val query = "$primaryArtist ${src.title}".trim()
            val candidates = when (val res = InnerTubeClient.searchWithResult(query)) {
                is YouTubeSearchResult.Success -> res.tracks.filter { it.videoId !in usedVideoIds }
                is YouTubeSearchResult.Failure -> emptyList()
            }

            val scored = candidates.map { candidate ->
                candidate to scoreCandidateDeterministically(src, candidate)
            }.sortedByDescending { it.second }

            val best = scored.firstOrNull()
            val bestScore = best?.second ?: 0f

            val status = when {
                best == null || bestScore < 0.48f -> MatchStatus.UNMATCHED
                bestScore >= 0.74f -> MatchStatus.MATCHED
                else -> MatchStatus.AMBIGUOUS
            }

            val chosenTrack = if (status != MatchStatus.UNMATCHED) best?.first else null
            if (chosenTrack != null) {
                usedVideoIds.add(chosenTrack.videoId)
            }

            matches.add(
                ImportedTrackMatch(
                    source = src,
                    status = status,
                    confidence = if (chosenTrack != null) bestScore else null,
                    selectedMatch = chosenTrack?.copy(
                        album = src.album.ifBlank { chosenTrack.album },
                        thumbnailUrl = chosenTrack.thumbnailUrl.ifBlank { src.artworkUrl }
                    ),
                    alternatives = scored.take(5).map { it.first },
                    isIncluded = status == MatchStatus.MATCHED,
                    statusNote = when (status) {
                        MatchStatus.AMBIGUOUS -> "Needs review — tap Replace to verify version"
                        MatchStatus.UNMATCHED -> "No reliable catalog match found"
                        else -> null
                    }
                )
            )
        }

        return PlaylistFetchOutcome.Success(
            ImportedPlaylistPreview(
                platform = ImportPlatform.SPOTIFY,
                sourceUrl = canonicalUrl,
                playlistName = rawPlaylist.name,
                ownerName = rawPlaylist.owner,
                coverUrl = rawPlaylist.coverUrl,
                declaredTrackCount = rawPlaylist.declaredTotal,
                matches = matches
            )
        )
    }

    suspend fun searchReplacementCandidates(query: String): List<MusicTrack> {
        return when (val res = InnerTubeClient.searchWithResult(query)) {
            is YouTubeSearchResult.Success -> res.tracks.take(10)
            is YouTubeSearchResult.Failure -> emptyList()
        }
    }

    /**
     * Deterministic scoring algorithm comparing title, artist, album, duration, and version type:
     * - Strongly favors original studio / official audio / Topic tracks.
     * - Penalizes unrelated remixes, covers, live recordings, karaoke, slowed/reverb unless the
     *   Spotify source title itself contains that modifier.
     */
    internal fun scoreCandidateDeterministically(
        src: SourcePlaylistTrack,
        candidate: MusicTrack
    ): Float {
        val titleScore = tokenSimilarity(src.title, candidate.title)
        val primaryArtist = src.artist.substringBefore(",").trim()
        val cleanCandArtist = candidate.artist.replace(Regex("""\s*-\s*topic$""", RegexOption.IGNORE_CASE), "").trim()
        val artistScore = maxOf(
            tokenSimilarity(primaryArtist, cleanCandArtist),
            if (normalizeToken(candidate.title).contains(normalizeToken(primaryArtist)) && normalizeToken(primaryArtist).length >= 3) 0.72f else 0f
        )

        val candDurMs = parseDurationMs(candidate.duration)
        val durScore = if (src.durationMs > 0L && candDurMs > 0L) {
            val diff = abs(src.durationMs - candDurMs)
            when {
                diff <= 4_000L -> 1.0f
                diff <= 12_000L -> 0.85f
                diff <= 25_000L -> 0.45f
                else -> 0.05f
            }
        } else {
            0.65f
        }

        var base = titleScore * 0.52f + artistScore * 0.32f + durScore * 0.16f

        val srcLower = src.title.lowercase()
        val candLower = candidate.title.lowercase()
        val candArtistLower = candidate.artist.lowercase()

        // Prefer studio / Topic / Official Audio releases
        if ("- topic" in candArtistLower || "official audio" in candLower) {
            base += 0.06f
        }

        // Penalize mismatched modifiers (remix/live/cover/karaoke/slowed/etc.) unless source requested them
        for (modifier in VARIANT_MODIFIERS) {
            val inCand = modifier in candLower
            val inSrc = modifier in srcLower
            if (inCand && !inSrc) {
                base -= 0.28f
                break
            }
        }

        // Reject completely unrelated artist + low title overlap
        if (titleScore < 0.35f) {
            base = minOf(base, 0.35f)
        }

        return base.coerceIn(0f, 1f)
    }

    private fun fetchSpotifyPublicOembed(canonicalUrl: String): Pair<String, String>? {
        return try {
            val url = "https://open.spotify.com/oembed".toHttpUrl().newBuilder()
                .addQueryParameter("url", canonicalUrl)
                .build()
            val req = Request.Builder().url(url).get().build()
            InnerTubeClient.httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                val title = json.optString("title", "").trim()
                val thumb = json.optString("thumbnail_url", "").trim()
                if (title.isBlank()) null else (title to thumb)
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun fetchSpotifyViaUserToken(
        playlistId: String,
        token: String,
        onProgress: suspend (String, Float) -> Unit
    ): RawSpotifyResult {
        return try {
            onProgress("Fetching Spotify playlist tracks...", 0.15f)
            val initialUrl = "https://api.spotify.com/v1/playlists/$playlistId" +
                "?fields=id,name,owner(display_name),images,tracks(total,items(is_local,track(id,name,duration_ms,is_playable,album(name,images),artists(name))),next)"
            val req = Request.Builder()
                .url(initialUrl)
                .header("Authorization", "Bearer $token")
                .get()
                .build()

            InnerTubeClient.httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 404) {
                    return RawSpotifyResult.Error("Spotify playlist not found or deleted.")
                }
                if (resp.code == 401 || resp.code == 403) {
                    return RawSpotifyResult.NeedsAuth("Spotify authorization expired or lacks permission for this playlist. Connect your Spotify account.")
                }
                if (!resp.isSuccessful) {
                    return RawSpotifyResult.Error("Spotify API returned HTTP ${resp.code}.")
                }

                val root = JSONObject(resp.body?.string().orEmpty())
                val name = root.optString("name", "Imported Spotify Playlist")
                val owner = root.optJSONObject("owner")?.optString("display_name", "").orEmpty()
                val cover = root.optJSONArray("images")?.optJSONObject(0)?.optString("url", "").orEmpty()

                val collected = mutableListOf<SourcePlaylistTrack>()
                var tracksPage = root.optJSONObject("tracks")
                val total = tracksPage?.optInt("total", 0) ?: 0
                var pageCount = 1

                while (tracksPage != null && collected.size < MAX_PLAYLIST_ITEMS) {
                    val items = tracksPage.optJSONArray("items")
                    if (items != null) {
                        for (i in 0 until items.length()) {
                            val wrapper = items.optJSONObject(i) ?: continue
                            val isLocalInSpotify = wrapper.optBoolean("is_local", false)
                            val trackObj = wrapper.optJSONObject("track")
                            if (trackObj == null) {
                                collected.add(
                                    SourcePlaylistTrack(
                                        index = collected.size,
                                        title = "Unavailable Spotify Track #${collected.size + 1}",
                                        artist = "Unavailable",
                                        isUnavailableInSource = true,
                                        unavailableReason = "Track was removed or is unavailable on Spotify"
                                    )
                                )
                                continue
                            }

                            val title = trackObj.optString("name", "").trim()
                            val artistsArr = trackObj.optJSONArray("artists")
                            val artist = buildList {
                                if (artistsArr != null) {
                                    for (j in 0 until artistsArr.length()) {
                                        artistsArr.optJSONObject(j)?.optString("name")?.takeIf { it.isNotBlank() }?.let(::add)
                                    }
                                }
                            }.joinToString(", ").ifBlank { "Unknown Artist" }
                            val albumObj = trackObj.optJSONObject("album")
                            val albumName = albumObj?.optString("name", "").orEmpty()
                            val artUrl = albumObj?.optJSONArray("images")?.optJSONObject(0)?.optString("url", "").orEmpty()
                            val unavailable = title.isBlank() || (trackObj.has("is_playable") && !trackObj.optBoolean("is_playable", true))

                            collected.add(
                                SourcePlaylistTrack(
                                    index = collected.size,
                                    title = title.ifBlank { "Unavailable Track #${collected.size + 1}" },
                                    artist = artist,
                                    album = albumName,
                                    durationMs = trackObj.optLong("duration_ms", 0L),
                                    artworkUrl = artUrl,
                                    isUnavailableInSource = unavailable,
                                    unavailableReason = when {
                                        isLocalInSpotify -> "Local Spotify file (metadata only)"
                                        unavailable -> "Unavailable in your Spotify region"
                                        else -> null
                                    }
                                )
                            )
                        }
                    }

                    val nextUrl = tracksPage.optString("next", "").takeIf { it.isNotBlank() && it != "null" }
                        ?: break
                    pageCount++
                    onProgress("Fetching Spotify tracks page $pageCount (${collected.size}/$total)...", 0.24f)
                    val nextReq = Request.Builder()
                        .url(nextUrl)
                        .header("Authorization", "Bearer $token")
                        .get()
                        .build()
                    InnerTubeClient.httpClient.newCall(nextReq).execute().use { nextResp ->
                        tracksPage = if (!nextResp.isSuccessful) null else JSONObject(nextResp.body?.string().orEmpty())
                    }
                }

                RawSpotifyResult.Success(
                    name = name,
                    owner = owner,
                    coverUrl = cover,
                    declaredTotal = total.takeIf { it > 0 } ?: collected.size,
                    tracks = collected
                )
            }
        } catch (e: Exception) {
            RawSpotifyResult.Error("Spotify request failed: ${e.localizedMessage ?: "Network error"}")
        }
    }

    private suspend fun fetchSpotifyViaOptionalBackend(
        rawUrl: String,
        onProgress: suspend (String, Float) -> Unit
    ): RawSpotifyResult {
        val settings = SettingsRepository.settings.value
        val resolution = BackendEnvironment.resolveEffectiveBackend(
            settings.aiBackendUrl,
            settings.aiBackendCustomConfigured
        )
        if (!resolution.isConfigured || resolution.isInvalidConfig || resolution.activeUrl.isBlank()) {
            return RawSpotifyResult.NeedsAuth(
                "Spotify's official Web API requires signing in to read playlist tracks. Connect your Spotify account once (PKCE OAuth) to import public and private playlists."
            )
        }
        return try {
            onProgress("Fetching public Spotify playlist via configured proxy...", 0.18f)
            val endpoint = "${resolution.activeUrl}/api/import/spotify".toHttpUrl().newBuilder()
                .addQueryParameter("url", rawUrl)
                .build()
            val builder = Request.Builder().url(endpoint).get()
            if (settings.aiBackendToken.isNotBlank()) {
                builder.header("Authorization", "Bearer ${settings.aiBackendToken}")
            }

            InnerTubeClient.httpClient.newCall(builder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.code == 503 || resp.code == 401 || resp.code == 403) {
                    val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                    return RawSpotifyResult.NeedsAuth(
                        msg.ifBlank { "Connect your Spotify account to access this playlist." }
                    )
                }
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull().orEmpty()
                    return RawSpotifyResult.Error(msg.ifBlank { "Spotify import failed (HTTP ${resp.code})" })
                }
                val json = JSONObject(raw)
                val arr = json.optJSONArray("tracks")
                val list = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val t = arr.optJSONObject(i) ?: continue
                            add(
                                SourcePlaylistTrack(
                                    index = i,
                                    title = t.optString("title", ""),
                                    artist = t.optString("artist", "Unknown Artist"),
                                    album = t.optString("album", ""),
                                    durationMs = t.optLong("durationMs", 0L),
                                    artworkUrl = t.optString("artworkUrl", "")
                                )
                            )
                        }
                    }
                }
                RawSpotifyResult.Success(
                    name = json.optString("name", "Imported Spotify Playlist"),
                    owner = json.optString("owner", ""),
                    coverUrl = json.optString("coverUrl", ""),
                    declaredTotal = json.optInt("totalTracks", list.size),
                    tracks = list
                )
            }
        } catch (_: Exception) {
            RawSpotifyResult.NeedsAuth(
                "Connect your Spotify account (OAuth PKCE) to import Spotify playlists directly."
            )
        }
    }

    private fun tokenSimilarity(a: String, b: String): Float {
        val normA = normalizeToken(a)
        val normB = normalizeToken(b)
        if (normA.isBlank() || normB.isBlank()) return 0f
        if (normA == normB) return 1.0f
        if (normA in normB || normB in normA) return 0.86f

        val wordsA = a.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 1 }.toSet()
        val wordsB = b.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 1 }.toSet()
        if (wordsA.isEmpty() || wordsB.isEmpty()) return 0f
        val intersection = wordsA.intersect(wordsB).size
        val union = wordsA.union(wordsB).size
        return intersection.toFloat() / union.toFloat()
    }

    private fun normalizeToken(s: String): String =
        s.lowercase()
            .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), "")
            .replace(Regex("[^a-z0-9]"), "")

    private fun extractYouTubeVideoId(url: String): String {
        return runCatching {
            val uri = Uri.parse(url)
            uri.getQueryParameter("v")?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.takeIf { it.isNotBlank() }
                ?: url.hashCode().toString()
        }.getOrDefault(url.hashCode().toString())
    }

    private fun formatDurationSec(seconds: Long): String {
        if (seconds <= 0L) return ""
        val h = seconds / 3600L
        val m = (seconds % 3600L) / 60L
        val s = seconds % 60L
        return if (h > 0L) "$h:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
        else "$m:${s.toString().padStart(2, '0')}"
    }

    private fun parseDurationMs(text: String): Long {
        if (text.isBlank()) return 0L
        val parts = text.split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
            else -> 0L
        }
    }

    private sealed class RawSpotifyResult {
        data class Success(
            val name: String,
            val owner: String,
            val coverUrl: String,
            val declaredTotal: Int,
            val tracks: List<SourcePlaylistTrack>
        ) : RawSpotifyResult()
        data class NeedsAuth(val message: String) : RawSpotifyResult()
        data class Error(val message: String) : RawSpotifyResult()
    }
}
