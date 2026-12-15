package com.pocketdev.sonance2.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class DiscoveryShelf(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val tracks: List<MusicTrack>
)

data class ArtistSpotlight(
    val name: String,
    val artworkUrl: String,
    val playCount: Int = 0
)

enum class RadioCategory(val label: String) {
    PERSONALIZED("Personalized Radio"),
    SONG("Song Radio"),
    ARTIST("Artist Radio"),
    SIMILAR_ARTISTS("Similar Artists"),
    GENRE("Genre Radio"),
    MOOD("Mood Radio")
}

data class RadioStation(
    val id: String,
    val title: String,
    val subtitle: String,
    val category: RadioCategory,
    val seedQuery: String,
    val seedTrack: MusicTrack? = null,
    val artworkUrl: String = "",
    val accentArgb: Long = 0xFF5C89D6L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("subtitle", subtitle)
        put("category", category.name)
        put("seedQuery", seedQuery)
        put("artworkUrl", artworkUrl)
        put("accentArgb", accentArgb)
        seedTrack?.let { put("seedTrack", it.toJson()) }
    }

    companion object {
        fun fromJson(obj: JSONObject): RadioStation? {
            val id = obj.optString("id", "").trim()
            val title = obj.optString("title", "").trim()
            if (id.isBlank() || title.isBlank()) return null
            val cat = RadioCategory.entries.firstOrNull { it.name == obj.optString("category") }
                ?: RadioCategory.GENRE
            return RadioStation(
                id = id,
                title = title,
                subtitle = obj.optString("subtitle", ""),
                category = cat,
                seedQuery = obj.optString("seedQuery", title),
                seedTrack = obj.optJSONObject("seedTrack")?.let { MusicTrack.fromJson(it) },
                artworkUrl = obj.optString("artworkUrl", ""),
                accentArgb = obj.optLong("accentArgb", 0xFF5C89D6L)
            )
        }
    }
}

data class MoodCardSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val query: String,
    val colorArgb: Long
)

/**
 * Powers the redesigned Home discovery shelves and Radio engine strictly from real local listening
 * data ([PlaylistRepository], [SoundCapsuleRepository], [LocalAudioRepository]) and live YouTube
 * Music catalog queries via [InnerTubeClient]. Never populates hardcoded fake songs.
 */
object HomeDiscoveryRepository {

    private const val PREFS_NAME = "sonance_radio_stations"
    private const val KEY_RECENT_STATIONS = "recent_stations_json"
    private const val MAX_RECENT_STATIONS = 12

    private var prefs: SharedPreferences? = null
    private val lock = Any()

    private val _recentStations = MutableStateFlow<List<RadioStation>>(emptyList())
    val recentStations: StateFlow<List<RadioStation>> = _recentStations.asStateFlow()

    val MOOD_CARDS: List<MoodCardSpec> = listOf(
        MoodCardSpec("mood_energy", "Energy", "Upbeat songs & anthems", "upbeat pop dance hits", 0xFF1DB954L),
        MoodCardSpec("mood_relax", "Relax", "Mellow songs by real artists", "mellow acoustic indie songs", 0xFF2AA7E1L),
        MoodCardSpec("mood_focus", "Focus", "Modern classical & melodic", "modern classical instrumental artists", 0xFF6B63D8L),
        MoodCardSpec("mood_discover", "Discover", "Fresh indie, alt & global gems", "fresh indie alt pop discoveries", 0xFF00B4D8L),
        MoodCardSpec("mood_romance", "Romance", "Warm & soulful love songs", "bollywood romantic love songs", 0xFFE0527AL),
        MoodCardSpec("mood_night", "Late Night", "Dreamy after-hours tracks", "late night dreamy indie r&b songs", 0xFF3E5C9AL),
        MoodCardSpec("mood_workout", "Workout", "High-tempo gym anthems", "workout hip hop rock anthems", 0xFFE57839L)
    )

    val GENRE_STATIONS: List<RadioStation> = listOf(
        RadioStation("genre_acoustic", "Acoustic Unplugged", "Stripped-back & Warm", RadioCategory.GENRE, "acoustic singer songwriter songs", accentArgb = 0xFF52A872L),
        RadioStation("genre_indie", "Indie Discoveries", "Dream Pop & Alt Indie", RadioCategory.GENRE, "indie rock dream pop songs", accentArgb = 0xFF5D7BE0L),
        RadioStation("genre_electronic", "Electronic Pulse", "Synthwave & Melodic House", RadioCategory.GENRE, "melodic house electronic songs", accentArgb = 0xFF8C5CE6L),
        RadioStation("genre_jazz", "Modern & Classic Jazz", "Vocal & Smooth Jazz", RadioCategory.GENRE, "vocal jazz classics", accentArgb = 0xFF4A6FA5L),
        RadioStation("genre_ambient", "Ambient Soundscapes", "Atmospheric & Cinematic", RadioCategory.GENRE, "ambient electronic atmospheric music", accentArgb = 0xFF2D6A8FL),
        RadioStation("genre_hindi", "Hindi Hits Radio", "Bollywood & Indian Pop", RadioCategory.GENRE, "hindi hits bollywood songs", accentArgb = 0xFFE06C54L),
        RadioStation("genre_bollywood_romance", "Bollywood Romance", "Arijit, Pritam & Classics", RadioCategory.GENRE, "bollywood romance songs", accentArgb = 0xFFD94C7AL),
        RadioStation("genre_chill", "Chill Radio", "Laid-back songs by real artists", RadioCategory.GENRE, "chill r&b indie songs", accentArgb = 0xFF3DA6A6L),
        RadioStation("genre_hiphop", "Hip-Hop & Rap", "Global & Desi Rap", RadioCategory.GENRE, "hip hop rap songs", accentArgb = 0xFFD9943BL)
    )

    private val CATALOG_SHELF_SPECS: List<Triple<String, String, String?>> = listOf(
        Triple("trending", "Popular Songs", "Recognizable hits across YouTube Music"),
        Triple("hindi_hits", "Hindi Hits", "Chart-topping Bollywood & Desi hits"),
        Triple("bollywood_romance", "Bollywood Romance", "Timeless & modern romantic melodies"),
        Triple("indie_discoveries", "Indie Discoveries", "Identifiable indie artists & songs"),
        Triple("chill_relax", "Chill", "Laid-back tracks by real artists"),
        Triple("new_releases", "New Releases", "Latest singles & drops")
    )

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs == null) {
                prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
            _recentStations.value = loadRecentStationsLocked()
        }
    }

    fun recordRecentStation(station: RadioStation) {
        synchronized(lock) {
            val updated = (listOf(station) + _recentStations.value.filterNot { it.id == station.id })
                .take(MAX_RECENT_STATIONS)
            _recentStations.value = updated
            saveRecentStationsLocked(updated)
        }
    }

    /**
     * Derives the user's real favourite artists from local listening history, Sound Capsule stats,
     * and local device library.
     */
    fun deriveFavouriteArtists(
        recentlyPlayed: List<MusicTrack>,
        deviceTracks: List<MusicTrack>
    ): List<ArtistSpotlight> {
        val counts = LinkedHashMap<String, Pair<Int, String>>()

        fun addArtist(rawArtist: String, thumb: String, weight: Int) {
            val clean = rawArtist
                .replace(" - Topic", "", ignoreCase = true)
                .split(",", "&", "feat.", "ft.", ignoreCase = true)
                .firstOrNull()
                ?.trim()
                .orEmpty()
            if (clean.length < 2 || clean.equals("Unknown Artist", true) || clean.equals("Local Video", true)) return
            val existing = counts[clean]
            val bestThumb = existing?.second?.takeIf { it.isNotBlank() } ?: thumb
            counts[clean] = ((existing?.first ?: 0) + weight) to bestThumb
        }

        // 1. Real Sound Capsule events
        val events = SoundCapsuleRepository.events.value
        events.forEach { ev -> addArtist(ev.artist, ev.thumbnailUrl, 3) }

        // 2. Recently played tracks
        recentlyPlayed.forEach { t -> addArtist(t.artist, t.thumbnailUrl, 2) }

        // 3. Local library tracks
        deviceTracks.take(40).forEach { t -> addArtist(t.artist, t.thumbnailUrl, 1) }

        return counts.entries
            .sortedByDescending { it.value.first }
            .take(12)
            .map { (name, pair) ->
                ArtistSpotlight(name = name, artworkUrl = pair.second, playCount = pair.first)
            }
    }

    /**
     * Builds dynamic Home discovery shelves using real user history + multi-seed song-first
     * YouTube Music queries ranked & filtered via [MusicRecommendationEngine].
     * Never populates hardcoded fake songs or generic ambient loops.
     */
    suspend fun loadDiscoveryShelves(
        recentlyPlayed: List<MusicTrack>,
        favArtists: List<ArtistSpotlight>,
        preferredGenres: List<String>,
        preferredMoods: List<String>
    ): List<DiscoveryShelf> = withContext(Dispatchers.IO) {
        val favIds = PlaylistRepository.playlists.value
            .firstOrNull { it.isSystemFavorites }?.tracks?.map { it.videoId }?.toSet().orEmpty()
        val recentIds = recentlyPlayed.map { it.videoId }.toSet()
        val topArtists = favArtists.map { MusicRecommendationEngine.normalizeArtist(it.name) }.toSet()
        val avoidRecent = SettingsRepository.settings.value.avoidRecentlyPlayed

        coroutineScope {
            val jobs = mutableListOf<kotlinx.coroutines.Deferred<DiscoveryShelf?>>()

            // 1. Recommended for You / Quick Picks
            val recQueries = when {
                favArtists.size >= 2 -> listOf(
                    "${favArtists[0].name} songs",
                    "${favArtists[1].name} songs"
                )
                favArtists.size == 1 -> listOf("${favArtists[0].name} best songs", "Arijit Singh Prateek Kuhad songs")
                else -> MusicRecommendationEngine.getShelfQueries("trending").take(2)
            }
            val recSubtitle = if (favArtists.isNotEmpty()) {
                "Based on ${favArtists.first().name} & your listening"
            } else {
                "Quick picks from real artists"
            }
            jobs += async {
                val raw = recQueries.flatMap { q -> InnerTubeClient.search(q).take(10) }
                val ranked = MusicRecommendationEngine.rankAndDiversify(
                    candidates = raw,
                    intent = RecommendationIntent(
                        seedLabel = "Recommended for You",
                        category = RadioCategory.PERSONALIZED,
                        avoidRecentlyPlayed = avoidRecent,
                        maxQueueSize = 12
                    ),
                    favoriteIds = favIds,
                    recentIds = recentIds,
                    topArtists = topArtists
                )
                if (ranked.isEmpty()) null
                else DiscoveryShelf("recommended", "Recommended for You", recSubtitle, ranked)
            }

            // 2. Similar to Recently Played (cross-referenced similar-song search + related tracks)
            val recentSeedTrack = recentlyPlayed.firstOrNull()
            if (recentSeedTrack != null) {
                jobs += async {
                    val profile = MusicRecommendationEngine.extractTrackProfile(recentSeedTrack)
                    val cleanArtist = profile.primaryArtist
                    val cleanTitle = profile.canonicalTitle.ifBlank { recentSeedTrack.title }
                    val relatedJob = async { InnerTubeClient.getRelatedTracks(recentSeedTrack, maxResults = 18) }
                    val similarJob = async {
                        val q = if (cleanArtist.isNotBlank() && cleanArtist != "unknown artist") {
                            "songs like $cleanTitle $cleanArtist"
                        } else {
                            "songs like $cleanTitle"
                        }
                        InnerTubeClient.search(q).take(12)
                    }
                    val tagged = buildList {
                        similarJob.await().forEach { add(TaggedCandidate(it, CandidateSource.SIMILAR_ARTIST_SEARCH)) }
                        relatedJob.await().forEach { add(TaggedCandidate(it, CandidateSource.YOUTUBE_RELATED_SIDEBAR)) }
                    }
                    val ranked = MusicRecommendationEngine.rankAndDiversifyTagged(
                        candidates = tagged,
                        intent = RecommendationIntent(
                            seedLabel = recentSeedTrack.title,
                            category = RadioCategory.SONG,
                            seedArtist = recentSeedTrack.artist,
                            seedTrack = recentSeedTrack,
                            anchorArtists = profile.allArtists,
                            avoidRecentlyPlayed = avoidRecent,
                            maxQueueSize = 12,
                            excludedVideoIds = setOf(recentSeedTrack.videoId)
                        ),
                        favoriteIds = favIds,
                        recentIds = recentIds,
                        topArtists = topArtists
                    )
                    if (ranked.isEmpty()) null
                    else DiscoveryShelf(
                        id = "similar_recent",
                        title = "Similar to ${recentSeedTrack.title}",
                        subtitle = "Because you listened to ${recentSeedTrack.artist}",
                        tracks = ranked
                    )
                }
            }

            // 3. Made for You (blended from user's top artists or curated indie/Hindi seeds)
            val madeQueries = if (favArtists.size >= 2) {
                listOf("${favArtists[0].name} top songs", "${favArtists[1].name} top songs")
            } else {
                MusicRecommendationEngine.getShelfQueries("chill_relax").take(2)
            }
            jobs += async {
                val raw = madeQueries.flatMap { q -> InnerTubeClient.search(q).take(8) }
                val ranked = MusicRecommendationEngine.rankAndDiversify(
                    candidates = raw,
                    intent = RecommendationIntent(
                        seedLabel = "Made for You",
                        category = RadioCategory.PERSONALIZED,
                        avoidRecentlyPlayed = avoidRecent,
                        maxQueueSize = 12
                    ),
                    favoriteIds = favIds,
                    recentIds = recentIds,
                    topArtists = topArtists
                )
                if (ranked.isEmpty()) null
                else DiscoveryShelf("daily_mix", "Made for You", "Refreshed from your listening history", ranked)
            }

            // 4. Song-first catalog shelves (Popular, Hindi Hits, Bollywood Romance, Indie, Chill, New Releases)
            CATALOG_SHELF_SPECS.forEach { (id, title, subtitle) ->
                jobs += async {
                    val queries = MusicRecommendationEngine.getShelfQueries(id).take(3)
                    val raw = queries.flatMap { q -> InnerTubeClient.search(q).take(8) }
                    val ranked = MusicRecommendationEngine.rankAndDiversify(
                        candidates = raw,
                        intent = RecommendationIntent(
                            seedLabel = title,
                            category = RadioCategory.GENRE,
                            avoidRecentlyPlayed = false,
                            maxQueueSize = 12
                        ),
                        favoriteIds = favIds,
                        recentIds = recentIds,
                        topArtists = topArtists
                    )
                    if (ranked.isEmpty()) null
                    else DiscoveryShelf(id = id, title = title, subtitle = subtitle, tracks = ranked)
                }
            }

            jobs.awaitAll().filterNotNull()
        }
    }

    /**
     * Resolves a high-quality, relevance-verified, song-first radio queue for any [RadioStation]
     * using source-tagged multi-query retrieval, NewPipe related tracks, consensus related-artist
     * ranking, and [MusicRecommendationEngine.rankAndDiversifyTagged].
     */
    suspend fun resolveRadioTracks(
        station: RadioStation,
        recentlyPlayed: List<MusicTrack>,
        favArtists: List<ArtistSpotlight>
    ): List<MusicTrack> = withContext(Dispatchers.IO) {
        val favIds = PlaylistRepository.playlists.value
            .firstOrNull { it.isSystemFavorites }?.tracks?.map { it.videoId }?.toSet().orEmpty()
        val recentIds = recentlyPlayed.map { it.videoId }.toSet()
        val topArtists = favArtists.map { MusicRecommendationEngine.normalizeArtist(it.name) }.toSet()
        val avoidRecent = SettingsRepository.settings.value.avoidRecentlyPlayed

        val seedProfile = station.seedTrack?.let(MusicRecommendationEngine::extractTrackProfile)
        val anchorArtists = LinkedHashSet<String>().apply {
            seedProfile?.allArtists?.forEach { add(it) }
            if (station.category == RadioCategory.ARTIST || station.category == RadioCategory.SIMILAR_ARTISTS) {
                val cleanArtist = MusicRecommendationEngine.normalizeArtist(station.title.removeSuffix(" Radio").trim())
                if (cleanArtist.isNotBlank()) add(cleanArtist)
            }
        }

        val taggedCandidates: List<TaggedCandidate> = when (station.category) {
            RadioCategory.SONG -> {
                val seed = station.seedTrack
                if (seed != null) {
                    coroutineScope {
                        val profile = seedProfile ?: MusicRecommendationEngine.extractTrackProfile(seed)
                        val cleanTitle = profile.canonicalTitle.ifBlank { seed.title }
                        val cleanArtist = profile.primaryArtist.takeIf { it.isNotBlank() && it != "unknown artist" }
                        val collaborators = profile.allArtists.filter { it != cleanArtist }.take(2)

                        val relatedJob = async {
                            runCatching { InnerTubeClient.getRelatedTracks(seed, maxResults = 24) }
                                .getOrDefault(emptyList())
                                .map { TaggedCandidate(it, CandidateSource.YOUTUBE_RELATED_SIDEBAR) }
                        }
                        val similarSongJob = async {
                            val q = if (cleanArtist != null) "songs like $cleanTitle $cleanArtist" else "songs like $cleanTitle"
                            runCatching { InnerTubeClient.search(q).take(14) }
                                .getOrDefault(emptyList())
                                .map { TaggedCandidate(it, CandidateSource.SIMILAR_ARTIST_SEARCH) }
                        }
                        val similarArtistJob = cleanArtist?.let { artist ->
                            async {
                                runCatching { InnerTubeClient.search("artists similar to $artist songs").take(14) }
                                    .getOrDefault(emptyList())
                                    .map { TaggedCandidate(it, CandidateSource.SIMILAR_ARTIST_SEARCH) }
                            }
                        }
                        val artistCatalogJob = cleanArtist?.let { artist ->
                            async {
                                runCatching { InnerTubeClient.search("$artist popular songs").take(10) }
                                    .getOrDefault(emptyList())
                                    .map { TaggedCandidate(it, CandidateSource.SEED_ARTIST_CATALOG) }
                            }
                        }
                        val collabJobs = collaborators.map { collab ->
                            async {
                                runCatching { InnerTubeClient.search("$collab songs").take(8) }
                                    .getOrDefault(emptyList())
                                    .map { TaggedCandidate(it, CandidateSource.COLLABORATOR_SEARCH) }
                            }
                        }

                        buildList {
                            add(TaggedCandidate(seed, CandidateSource.SEED_TRACK))
                            addAll(similarSongJob.await())
                            similarArtistJob?.await()?.let(::addAll)
                            artistCatalogJob?.await()?.let(::addAll)
                            collabJobs.awaitAll().forEach(::addAll)
                            addAll(relatedJob.await())
                        }
                    }
                } else {
                    InnerTubeClient.search(station.seedQuery)
                        .map { TaggedCandidate(it, CandidateSource.SIMILAR_ARTIST_SEARCH) }
                }
            }

            RadioCategory.PERSONALIZED -> {
                coroutineScope {
                    val queries = buildList {
                        favArtists.take(3).forEach { add("${it.name} songs") }
                        if (isEmpty()) {
                            addAll(MusicRecommendationEngine.getShelfQueries("hindi_hits").take(2))
                            addAll(MusicRecommendationEngine.getShelfQueries("indie_discoveries").take(2))
                        }
                    }
                    val relatedDeferred = recentlyPlayed.firstOrNull()?.let { recent ->
                        async {
                            InnerTubeClient.getRelatedTracks(recent, maxResults = 14)
                                .map { TaggedCandidate(it, CandidateSource.YOUTUBE_RELATED_SIDEBAR) }
                        }
                    }
                    val searchDeferreds = queries.map { q ->
                        async {
                            InnerTubeClient.search(q).take(10)
                                .map { TaggedCandidate(it, CandidateSource.MOOD_GENRE_QUERY) }
                        }
                    }
                    buildList {
                        searchDeferreds.awaitAll().forEach(::addAll)
                        relatedDeferred?.await()?.let(::addAll)
                    }
                }
            }

            RadioCategory.ARTIST, RadioCategory.SIMILAR_ARTISTS -> {
                coroutineScope {
                    val artistName = station.title.removeSuffix(" Radio").trim()
                    val q1 = async {
                        InnerTubeClient.search("$artistName songs").take(12)
                            .map { TaggedCandidate(it, CandidateSource.SEED_ARTIST_CATALOG) }
                    }
                    val q2 = async {
                        InnerTubeClient.search("artists similar to $artistName songs").take(14)
                            .map { TaggedCandidate(it, CandidateSource.SIMILAR_ARTIST_SEARCH) }
                    }
                    val q3 = async {
                        InnerTubeClient.search("songs like $artistName").take(10)
                            .map { TaggedCandidate(it, CandidateSource.SIMILAR_ARTIST_SEARCH) }
                    }
                    val direct = q1.await()
                    val relatedFromTop = direct.firstOrNull()?.track?.let { first ->
                        InnerTubeClient.getRelatedTracks(first, maxResults = 18)
                            .map { TaggedCandidate(it, CandidateSource.YOUTUBE_RELATED_SIDEBAR) }
                    }.orEmpty()
                    buildList {
                        addAll(direct)
                        addAll(q2.await())
                        addAll(q3.await())
                        addAll(relatedFromTop)
                    }
                }
            }

            RadioCategory.GENRE, RadioCategory.MOOD -> {
                coroutineScope {
                    val queries = MusicRecommendationEngine.getSongFirstQueriesForStation(
                        stationId = station.id,
                        fallbackQuery = station.seedQuery,
                        userFavArtists = favArtists
                    )
                    queries.map { q ->
                        async {
                            InnerTubeClient.search(q).take(10)
                                .map { TaggedCandidate(it, CandidateSource.MOOD_GENRE_QUERY) }
                        }
                    }.awaitAll().flatten()
                }
            }
        }

        val intent = RecommendationIntent(
            seedLabel = station.title,
            category = station.category,
            seedArtist = if (station.category == RadioCategory.ARTIST || station.category == RadioCategory.SIMILAR_ARTISTS) {
                station.title.removeSuffix(" Radio").trim()
            } else {
                station.seedTrack?.artist
            },
            seedTrack = station.seedTrack,
            anchorArtists = anchorArtists,
            allowAmbientOrInstrumental = station.id == "mood_focus" || station.id == "genre_ambient",
            allowRemixesOrLive = false,
            avoidRecentlyPlayed = avoidRecent,
            maxQueueSize = 22
        )

        val ranked = MusicRecommendationEngine.rankAndDiversifyTagged(
            candidates = taggedCandidates,
            intent = intent,
            favoriteIds = favIds,
            recentIds = recentIds,
            topArtists = topArtists
        )

        if (ranked.isNotEmpty()) {
            val updatedStation = if (station.artworkUrl.isBlank()) {
                station.copy(artworkUrl = ranked.first().thumbnailUrl)
            } else station
            recordRecentStation(updatedStation)
        }
        ranked
    }

    /**
     * Fetches the next continuous replenishment batch for an active endless Radio station.
     * Pins the original seed track/artist & musical universe across refreshes so endless
     * replenishment discovers fresh related tracks without drifting into random unrelated genres.
     */
    suspend fun fetchNextRadioBatch(
        station: RadioStation,
        currentQueue: List<MusicTrack>,
        batchIndex: Int,
        excludedVideoIds: Set<String>,
        excludedCanonicalKeys: Set<String>,
        excludedCanonicalTitles: Set<String>,
        usedPivotIds: MutableSet<String>,
        recentlyPlayed: List<MusicTrack>,
        favArtists: List<ArtistSpotlight>
    ): List<MusicTrack> = withContext(Dispatchers.IO) {
        val favIds = PlaylistRepository.playlists.value
            .firstOrNull { it.isSystemFavorites }?.tracks?.map { it.videoId }?.toSet().orEmpty()
        val recentIds = recentlyPlayed.map { it.videoId }.toSet()
        val topArtists = favArtists.map { MusicRecommendationEngine.normalizeArtist(it.name) }.toSet()

        val seedProfile = station.seedTrack?.let(MusicRecommendationEngine::extractTrackProfile)
            ?: station.title.removeSuffix(" Radio").takeIf {
                station.category == RadioCategory.ARTIST || station.category == RadioCategory.SIMILAR_ARTISTS
            }?.let { artist ->
                MusicRecommendationEngine.extractTrackProfile(MusicTrack("", station.title, artist, ""))
            }

        // Only choose pivots from tracks consistent with the station's musical universe to prevent drift
        val universeAlignedQueue = currentQueue.filter { t ->
            !t.isLocal && (seedProfile == null ||
                !seedProfile.hasRichMetadata ||
                MusicRecommendationEngine.extractTrackProfile(t).universe == seedProfile.universe)
        }
        val pivots = universeAlignedQueue.asReversed()
            .filter { it.videoId !in usedPivotIds }
            .take(2)
            .ifEmpty { universeAlignedQueue.takeLast(2) }
            .ifEmpty { currentQueue.takeLast(2).filterNot { it.isLocal } }
        pivots.forEach { usedPivotIds.add(it.videoId) }

        // Anchor artists stay rooted in the original seed + verified early station artists
        val stationAnchorArtists = LinkedHashSet<String>().apply {
            seedProfile?.allArtists?.forEach { add(it) }
            universeAlignedQueue.take(8)
                .map { MusicRecommendationEngine.normalizeArtist(it.artist) }
                .filter { it.isNotBlank() && it != "unknown artist" }
                .forEach { add(it) }
        }

        val taggedCandidates = coroutineScope {
            val jobs = mutableListOf<kotlinx.coroutines.Deferred<List<TaggedCandidate>>>()

            // Source 1: NewPipe related tracks graph expansion from universe-aligned station pivots
            pivots.forEach { pivot ->
                jobs += async {
                    runCatching { InnerTubeClient.getRelatedTracks(pivot, maxResults = 18) }
                        .getOrDefault(emptyList())
                        .map { TaggedCandidate(it, CandidateSource.YOUTUBE_RELATED_SIDEBAR) }
                }
            }

            // Source 2: Seed-anchored rotated catalog queries for continuous diversity without drift
            when (station.category) {
                RadioCategory.SONG -> {
                    val originalSeedArtist = seedProfile?.primaryArtist?.takeIf { it.isNotBlank() && it != "unknown artist" }
                    val originalSeedTitle = seedProfile?.canonicalTitle?.takeIf { it.isNotBlank() }
                    val verifiedStationArtists = stationAnchorArtists
                        .filter { it != originalSeedArtist }
                        .toList()
                    val rotatedRelatedArtist = verifiedStationArtists.getOrNull(batchIndex % verifiedStationArtists.size.coerceAtLeast(1))

                    if (originalSeedArtist != null) {
                        val seedQuery = when (batchIndex % 3) {
                            0 -> "artists similar to $originalSeedArtist songs"
                            1 -> "songs like ${originalSeedTitle ?: ""} $originalSeedArtist".trim()
                            else -> "$originalSeedArtist best songs"
                        }
                        jobs += async {
                            runCatching { InnerTubeClient.search(seedQuery).take(12) }
                                .getOrDefault(emptyList())
                                .map { TaggedCandidate(it, CandidateSource.SIMILAR_ARTIST_SEARCH) }
                        }
                    }
                    if (!rotatedRelatedArtist.isNullOrBlank()) {
                        jobs += async {
                            runCatching { InnerTubeClient.search("$rotatedRelatedArtist songs").take(12) }
                                .getOrDefault(emptyList())
                                .map { TaggedCandidate(it, CandidateSource.SIMILAR_ARTIST_SEARCH) }
                        }
                    }
                }
                RadioCategory.ARTIST, RadioCategory.SIMILAR_ARTISTS -> {
                    val originalArtist = station.title.removeSuffix(" Radio").trim()
                    val verifiedRelated = stationAnchorArtists
                        .filter { it != MusicRecommendationEngine.normalizeArtist(originalArtist) }
                        .toList()
                    val rotatedArtist = verifiedRelated.getOrNull(batchIndex % verifiedRelated.size.coerceAtLeast(1))
                        ?: originalArtist
                    jobs += async {
                        runCatching { InnerTubeClient.search("artists similar to $originalArtist songs").take(12) }
                            .getOrDefault(emptyList())
                            .map { TaggedCandidate(it, CandidateSource.SIMILAR_ARTIST_SEARCH) }
                    }
                    jobs += async {
                        runCatching { InnerTubeClient.search("$rotatedArtist songs").take(12) }
                            .getOrDefault(emptyList())
                            .map { TaggedCandidate(it, CandidateSource.SIMILAR_ARTIST_SEARCH) }
                    }
                }
                RadioCategory.GENRE, RadioCategory.MOOD -> {
                    val rotatedQueries = MusicRecommendationEngine.getSongFirstQueriesForStation(
                        stationId = station.id,
                        fallbackQuery = station.seedQuery,
                        userFavArtists = favArtists,
                        batchIndex = batchIndex
                    )
                    rotatedQueries.take(3).forEach { q ->
                        jobs += async {
                            runCatching { InnerTubeClient.search(q).take(10) }
                                .getOrDefault(emptyList())
                                .map { TaggedCandidate(it, CandidateSource.MOOD_GENRE_QUERY) }
                        }
                    }
                }
                RadioCategory.PERSONALIZED -> {
                    val pivotArtist = favArtists.getOrNull(batchIndex % favArtists.size.coerceAtLeast(1))?.name
                    if (!pivotArtist.isNullOrBlank()) {
                        jobs += async {
                            runCatching { InnerTubeClient.search("$pivotArtist similar songs").take(12) }
                                .getOrDefault(emptyList())
                                .map { TaggedCandidate(it, CandidateSource.MOOD_GENRE_QUERY) }
                        }
                    } else {
                        val fallbackQueries = MusicRecommendationEngine.getSongFirstQueriesForStation(
                            stationId = "mood_discover",
                            fallbackQuery = "indie pop songs",
                            userFavArtists = favArtists,
                            batchIndex = batchIndex
                        )
                        fallbackQueries.take(2).forEach { q ->
                            jobs += async {
                                runCatching { InnerTubeClient.search(q).take(10) }
                                    .getOrDefault(emptyList())
                                    .map { TaggedCandidate(it, CandidateSource.MOOD_GENRE_QUERY) }
                            }
                        }
                    }
                }
            }

            jobs.awaitAll().flatten()
        }

        val intent = RecommendationIntent(
            seedLabel = "${station.title} (Batch #${batchIndex + 1})",
            category = station.category,
            // Pin original seed artist instead of overwriting with arbitrary tail pivot!
            seedArtist = if (station.category == RadioCategory.ARTIST || station.category == RadioCategory.SIMILAR_ARTISTS) {
                station.title.removeSuffix(" Radio").trim()
            } else {
                station.seedTrack?.artist ?: pivots.firstOrNull()?.artist
            },
            seedTrack = station.seedTrack,
            anchorArtists = stationAnchorArtists,
            allowAmbientOrInstrumental = station.id == "mood_focus" || station.id == "genre_ambient",
            allowRemixesOrLive = false,
            avoidRecentlyPlayed = true,
            maxQueueSize = 14,
            excludedVideoIds = excludedVideoIds,
            excludedCanonicalKeys = excludedCanonicalKeys,
            excludedCanonicalTitles = excludedCanonicalTitles
        )

        MusicRecommendationEngine.rankAndDiversifyTagged(
            candidates = taggedCandidates,
            intent = intent,
            favoriteIds = favIds,
            recentIds = recentIds,
            topArtists = topArtists
        )
    }

    internal fun dedupeRadioQueue(tracks: List<MusicTrack>): List<MusicTrack> {
        val seenIds = HashSet<String>()
        val seenKeys = HashSet<String>()
        return tracks.filter { t ->
            val key = UnifiedSearchEngine.normalizedTrackKey(t.title, t.artist)
            seenIds.add(t.videoId) && seenKeys.add(key)
        }
    }

    private fun loadRecentStationsLocked(): List<RadioStation> {
        val raw = prefs?.getString(KEY_RECENT_STATIONS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { RadioStation.fromJson(it)?.let(::add) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveRecentStationsLocked(stations: List<RadioStation>) {
        val arr = JSONArray()
        stations.forEach { arr.put(it.toJson()) }
        prefs?.edit()?.putString(KEY_RECENT_STATIONS, arr.toString())?.apply()
    }
}
