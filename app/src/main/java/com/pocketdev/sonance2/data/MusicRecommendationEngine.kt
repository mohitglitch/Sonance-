package com.pocketdev.sonance2.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

enum class CandidateSource {
    SEED_TRACK,
    SEED_ARTIST_CATALOG,
    SIMILAR_ARTIST_SEARCH,
    COLLABORATOR_SEARCH,
    YOUTUBE_RELATED_SIDEBAR,
    MOOD_GENRE_QUERY
}

data class TaggedCandidate(
    val track: MusicTrack,
    val source: CandidateSource
)

enum class MusicalUniverse {
    SOUTH_ASIAN,
    EAST_ASIAN,
    LATIN,
    WESTERN_GLOBAL
}

data class TrackStyleProfile(
    val primaryArtist: String,
    val allArtists: Set<String>,
    val canonicalTitle: String,
    val titleTokens: Set<String>,
    val universe: MusicalUniverse,
    val hasRichMetadata: Boolean
)

data class RecordingFingerprint(
    val canonicalTitle: String,
    val canonicalArtist: String,
    val combinedKey: String
)

data class RecommendationIntent(
    val seedLabel: String,
    val category: RadioCategory,
    val seedArtist: String? = null,
    val seedTrack: MusicTrack? = null,
    val anchorArtists: Set<String> = emptySet(),
    val allowAmbientOrInstrumental: Boolean = false,
    val allowRemixesOrLive: Boolean = false,
    val avoidRecentlyPlayed: Boolean = true,
    val maxQueueSize: Int = 20,
    val excludedVideoIds: Set<String> = emptySet(),
    val excludedCanonicalKeys: Set<String> = emptySet(),
    val excludedCanonicalTitles: Set<String> = emptySet()
)

data class CandidateEvaluation(
    val track: MusicTrack,
    val accepted: Boolean,
    val score: Float,
    val rejectionReason: String? = null,
    val rankingReasons: List<String> = emptyList()
)

data class RecommendationDiagnostic(
    val seedContext: String,
    val totalCandidates: Int,
    val acceptedCount: Int,
    val rejectedCount: Int,
    val duplicateCount: Int,
    val uniqueArtistCount: Int,
    val rejectionBreakdown: Map<String, Int>,
    val topSamples: List<String>
)

/**
 * Song-first music recommendation, candidate filtering, feedback learning, and diversity ranking engine.
 *
 * Ensures moods like "Relax", "Chill", "Hindi Hits", "Bollywood Romance", "Indie", Song Radio, and
 * Artist Radio return actual recognizable individual songs by real artists — NOT 1-hour lofi loops,
 * rain/sleep ambience, compilations, mashups, karaoke, or generic background music.
 */
object MusicRecommendationEngine {

    private const val TAG = "SonanceRecs"
    private const val PREFS_NAME = "sonance_rec_feedback"
    private const val KEY_SKIP_COUNTS = "skip_counts_json"
    private const val KEY_ARTIST_SKIPS = "artist_skips_json"
    private const val KEY_NOT_INTERESTED = "not_interested_json"

    private const val MIN_SONG_DURATION_SEC = 65
    private const val MAX_SONG_DURATION_SEC = 660 // 11 minutes max for normal songs

    private var prefs: SharedPreferences? = null
    private val lock = Any()

    private val trackSkipCounts = HashMap<String, Int>()
    private val artistSkipCounts = HashMap<String, Int>()
    private val notInterestedTrackIds = HashSet<String>()
    private val notInterestedKeys = HashSet<String>()

    @Volatile
    var lastDiagnostic: RecommendationDiagnostic? = null
        private set

    // Non-song / compilation / ambience / loop patterns rejected unless explicitly requested
    private val COMPILATION_AND_LOOP_PATTERNS = listOf(
        "1 hour", "2 hour", "3 hour", "4 hour", "8 hour", "10 hour", "24/7",
        "full album", "nonstop", "non-stop", "jukebox", "megamix", "mashup",
        "compilation", "playlist", "top 20", "top 50", "top 100", "best of 20",
        "all songs", "back to back", "audio jukebox", "video jukebox", "podcast",
        "audiobook", "reaction", "tutorial", "piano lesson"
    )

    private val AMBIENT_AND_BACKGROUND_PATTERNS = listOf(
        "lofi", "lo-fi", "lo fi", "beats to", "study beats", "study music",
        "sleep music", "sleep sounds", "deep sleep", "rain sounds", "nature sounds",
        "ocean waves", "white noise", "brown noise", "pink noise", "meditation",
        "yoga music", "spa music", "massage music", "healing frequency", "432 hz",
        "528 hz", "binaural", "ambience", "ambient sound", "background music",
        "relaxing music", "relaxing piano", "calm piano", "soft piano", "sleep piano",
        "cafe music", "coffee shop", "jazz cafe", "fireplace", "asmr", "bgm",
        "type beat", "free beat", "instrumental beat", "chillhop", "chill beats",
        "no copyright", "royalty free", "copyright free"
    )

    private val VARIANT_NOISE_PATTERNS = listOf(
        "karaoke", "8d audio", "slowed", "sped up", "nightcore", "bass boosted",
        "chipmunk", "reverb slowed", "slowed + reverb", "slowed & reverb",
        "cover by", "acoustic cover", "piano cover", "guitar cover",
        "live at", "live performance", "live concert", "remix", "dj mix",
        "bootleg", "ringtone", "lyric video", "lyrics video", "(lyrics)", "[lyrics]",
        "with lyrics", "sub español", "traducida", "tiktok version"
    )

    private val REUPLOAD_LYRIC_CHANNELS = listOf(
        "7clouds", "unique vibes", "syrebralvibes", "latin hyped", "shadow music",
        "cassiopeia", "royal vibes", "vibe music", "chilltracks", "pixl networks",
        "polar records", "lyric video", "lyrics hub", "music lyrics"
    )

    private val GENERIC_LOOP_CHANNELS = listOf(
        "lofi girl", "chilledcow", "soothing relaxation", "yellow brick cinema",
        "relaxing music", "meditation relax", "ambient worlds", "study music",
        "sleep music", "cafe music bgm", "quiet quest", "relaxation film",
        "healing meditation", "chillhop music", "steezyasfuck", "homework radio",
        "nocopyrightsounds", "audio library"
    )

    private val SOUTH_ASIAN_MARKERS = listOf(
        "t-series", "tseries", "sony music india", "zeemusic", "zee music", "tips official",
        "yrf", "saregama", "speed records", "desimelodies", "bollywood", "hindi", "punjabi",
        "bhojpuri", "tamil", "telugu", "kannada", "malayalam", "marathi", "haryanvi", "desi",
        "arijit singh", "pritam", "atif aslam", "shreya ghoshal", "diljit dosanjh",
        "ap dhillon", "anuv jain", "prateek kuhad", "vishal mishra", "jubin nautiyal",
        "karan aujla", "badshah", "neha kakkar", "sonu nigam", "ar rahman", "a r rahman",
        "mohit chauhan", "darshan raval", "armaan malik", "sidhu moose wala", "divine",
        "krsna", "ritviz", "the local train", "nucleya", "shaan", "udit narayan",
        "alka yagnik", "lata mangeshkar", "kishore kumar", "honey singh", "guru randhawa",
        "b praak", "jaani", "mitraz", "aditya rikhari", "sachet tandon", "amit trivedi",
        "vishal shekhar", "shankar ehsaan loy", "rahat fateh ali khan", "nusrat fateh ali",
        "shubh", "talwiinder", "king", "mc stan", "seedhe maut"
    )

    private val EAST_ASIAN_MARKERS = listOf(
        "k-pop", "kpop", "j-pop", "jpop", "hybe labels", "jyp entertainment", "smtown",
        "yg entertainment", "starship", "1thek", "bts", "blackpink", "newjeans",
        "stray kids", "twice", "seventeen", "exo", "aespa", "le sserafim", "ive",
        "yoasobi", "ado", "kenshi yonezu", "fujii kaze", "radwimps", "official hige dandism",
        "lisa", "babymetal", "king gnu", "vaundy"
    )

    private val LATIN_MARKERS = listOf(
        "reggaeton", "bachata", "cumbia", "urbano latino", "musica latina", "en vivo",
        "bad bunny", "j balvin", "maluma", "karol g", "ozuna", "daddy yankee", "feid",
        "rauw alejandro", "shakira", "peso pluma", "anuel aa", "nicky jam", "sebastian yatra",
        "camilo", "bizarrap", "quevedo", "myke towers", "young miko"
    )

    private val TITLE_STOP_WORDS = setOf(
        "the", "and", "for", "you", "with", "from", "that", "this", "your", "into",
        "song", "music", "audio", "video", "official", "full", "new", "best"
    )

    /**
     * Multi-artist song-first query pools per mood/genre so we retrieve real songs by recognizable
     * artists instead of literal mood-titled background videos.
     */
    private val MOOD_SONG_SEEDS: Map<String, List<String>> = mapOf(
        "mood_relax" to listOf(
            "Prateek Kuhad Kasoor Cold Mess",
            "Anuv Jain Baarishein Husn",
            "Billie Eilish Ocean Eyes Birds of a Feather",
            "Cigarettes After Sex Apocalypse Sunsetz",
            "Arijit Singh Kabira Tum Se Hi",
            "John Mayer Slow Dancing in a Burning Room"
        ),
        "mood_energy" to listOf(
            "The Weeknd Blinding Lights Starboy",
            "Dua Lipa Levitating Don't Start Now",
            "Diljit Dosanjh Lover Born to Shine",
            "Calvin Harris Summer Feel So Close",
            "Imagine Dragons Believer Thunder",
            "AP Dhillon Excuses Brown Munde"
        ),
        "mood_romance" to listOf(
            "Arijit Singh Kesariya Tum Hi Ho",
            "Pritam Shayad Hawayein",
            "Atif Aslam Tera Hone Laga Hoon Pehli Nazar Mein",
            "Vishal Mishra Kaise Hua Pehle Bhi Main",
            "Shreya Ghoshal Agar Tum Saath Ho",
            "Ed Sheeran Perfect Photograph"
        ),
        "mood_focus" to listOf(
            "Ludovico Einaudi Nuvole Bianche Experience",
            "Bonobo Kerala Cirrus",
            "Tycho Awake Dive",
            "Ólafur Arnalds Near Light Saman",
            "Khruangbin Time You and I",
            "Nils Frahm Says"
        ),
        "mood_discover" to listOf(
            "Tame Impala Borderline Let It Happen",
            "Glass Animals Heat Waves Gooey",
            "The Local Train Choo Lo Aaoge Tum Kabhi",
            "Men I Trust Show Me How Lauren",
            "Parcels Tieduprightnow Overnight",
            "Ritviz Udd Gaye Sage",
            "Jungle Back On 74 Busy Earnin",
            "Still Woozy Goodie Bag Habit"
        ),
        "mood_night" to listOf(
            "The Weeknd After Hours Die For You",
            "Joji Slow Dancing in the Dark Glimpse of Us",
            "Frank Ocean Pink White Ivy",
            "Lana Del Rey Cinnamon Girl Video Games",
            "Arijit Singh Khairiyat Channa Mereya",
            "The Neighbourhood Sweater Weather Daddy Issues"
        ),
        "mood_workout" to listOf(
            "Eminem Till I Collapse Lose Yourself",
            "Kanye West Stronger Power",
            "DIVINE 3:59 AM Mirchi",
            "Travis Scott Sicko Mode Goosebumps",
            "Linkin Park Numb Faint",
            "Kendrick Lamar HUMBLE DNA"
        )
    )

    private val GENRE_SONG_SEEDS: Map<String, List<String>> = mapOf(
        "genre_hindi" to listOf(
            "Arijit Singh Apna Bana Le Chaleya",
            "Pritam Kesariya Tera Yaar Hoon Main",
            "Diljit Dosanjh Kinni Kinni Lover",
            "Jubin Nautiyal Raataan Lambiyan Lut Gaye",
            "AR Rahman Kun Faya Kun Agar Tum Saath Ho"
        ),
        "genre_bollywood_romance" to listOf(
            "Arijit Singh Tum Hi Ho Raabta",
            "Atif Aslam Jeene Laga Hoon Tu Jaane Na",
            "Pritam Hawayein Shayad",
            "Mohit Chauhan Tum Se Hi Pee Loon",
            "Shreya Ghoshal Sun Raha Hai Na Tu"
        ),
        "genre_indie" to listOf(
            "Tame Impala Let It Happen The Less I Know The Better",
            "The Local Train Choo Lo Aaoge Tum Kabhi",
            "Anuv Jain Alag Aasmaan Gul",
            "Arctic Monkeys 505 Do I Wanna Know",
            "Mac DeMarco Chamber of Reflection",
            "Phoebe Bridgers Motion Sickness"
        ),
        "genre_chill" to listOf(
            "Frank Ocean Nights Pink White",
            "Anuv Jain Baarishein Jo Tum Mere Ho",
            "Khalid Better Location",
            "Daniel Caesar Best Part Get You",
            "Prateek Kuhad Co2 Kho Gaye Hum Kahan",
            "Rex Orange County Sunflower Best Friend"
        ),
        "genre_electronic" to listOf(
            "Daft Punk Instant Crush Get Lucky",
            "ODESZA A Moment Apart Line of Sight",
            "Disclosure Latch Help Me Lose My Mind",
            "Flume Never Be Like You",
            "RÜFÜS DU SOL Innerbloom"
        ),
        "genre_hiphop" to listOf(
            "Kendrick Lamar Not Like Us HUMBLE",
            "DIVINE Kohinoor 3:59 AM",
            "KR\$NA Prarthana No Cap",
            "Travis Scott Goosebumps Butterfly Effect",
            "Drake God's Plan Passionfruit"
        ),
        "genre_acoustic" to listOf(
            "John Mayer Neon Gravity",
            "Ed Sheeran Tenerife Sea Thinking Out Loud",
            "Prateek Kuhad Tum Jab Paas Cold Mess",
            "Bon Iver Holocene Skinny Love",
            "Vance Joy Riptide"
        ),
        "genre_jazz" to listOf(
            "Norah Jones Don't Know Why Come Away With Me",
            "Laufey From The Start Falling Behind",
            "Frank Sinatra Fly Me To The Moon",
            "Miles Davis Blue in Green",
            "Bill Evans Waltz for Debby",
            "Chet Baker Almost Blue"
        ),
        "genre_ambient" to listOf(
            "Brian Eno An Ending Ascent Music For Airports",
            "Tycho Awake Epoch",
            "Ólafur Arnalds Saman Near Light",
            "Hammock Silencia Longest Year",
            "Sigur Rós Hoppípolla Svefn-g-englar",
            "Max Richter On The Nature of Daylight"
        )
    )

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs == null) {
                prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
            loadFeedbackLocked()
        }
    }

    fun recordEarlySkip(track: MusicTrack) {
        synchronized(lock) {
            val idKey = track.videoId
            trackSkipCounts[idKey] = (trackSkipCounts[idKey] ?: 0) + 1
            val artistKey = normalizeArtist(track.artist)
            if (artistKey.isNotBlank()) {
                artistSkipCounts[artistKey] = (artistSkipCounts[artistKey] ?: 0) + 1
            }
            saveFeedbackLocked()
        }
    }

    fun markNotInterested(track: MusicTrack) {
        synchronized(lock) {
            notInterestedTrackIds.add(track.videoId)
            notInterestedKeys.add(UnifiedSearchEngine.normalizedTrackKey(track.title, track.artist))
            val artistKey = normalizeArtist(track.artist)
            if (artistKey.isNotBlank()) {
                artistSkipCounts[artistKey] = (artistSkipCounts[artistKey] ?: 0) + 3
            }
            saveFeedbackLocked()
        }
    }

    fun isNotInterested(track: MusicTrack): Boolean = synchronized(lock) {
        track.videoId in notInterestedTrackIds ||
            UnifiedSearchEngine.normalizedTrackKey(track.title, track.artist) in notInterestedKeys
    }

    internal fun resetFeedbackForTesting() = synchronized(lock) {
        trackSkipCounts.clear()
        artistSkipCounts.clear()
        notInterestedTrackIds.clear()
        notInterestedKeys.clear()
    }

    /**
     * Builds targeted song-first search queries for a mood, genre, or discovery shelf,
     * rotating across [batchIndex] so endless radio replenishment keeps discovering new songs.
     */
    fun getSongFirstQueriesForStation(
        stationId: String,
        fallbackQuery: String,
        userFavArtists: List<ArtistSpotlight> = emptyList(),
        batchIndex: Int = 0
    ): List<String> {
        val base = MOOD_SONG_SEEDS[stationId] ?: GENRE_SONG_SEEDS[stationId]
        if (base != null && base.isNotEmpty()) {
            val windowSize = minOf(4, base.size)
            val start = (batchIndex * 2) % base.size
            val picked = mutableListOf<String>()
            for (i in 0 until windowSize) {
                picked.add(base[(start + i) % base.size])
            }
            if (batchIndex > 0 && userFavArtists.isNotEmpty()) {
                val artist = userFavArtists[batchIndex % userFavArtists.size].name
                picked.add("$artist similar artists songs")
            } else if ((stationId == "mood_relax" || stationId == "genre_chill") && userFavArtists.isNotEmpty()) {
                picked.add("${userFavArtists.first().name} acoustic mellow song")
            }
            return picked.distinct()
        }
        return listOf(fallbackQuery)
    }

    /**
     * Produces a canonical recording fingerprint so alternate YouTube uploads, lyric videos,
     * "Artist - Title" re-uploads by lyrics channels, and Official Audio/Video variants of the
     * SAME song (e.g., "Thunder" vs "Imagine Dragons - Thunder (Lyrics)") are recognized as
     * duplicates regardless of differing video IDs.
     */
    fun canonicalRecordingFingerprint(title: String, artist: String): RecordingFingerprint {
        var cleanTitle = title.trim()
        var cleanArtist = normalizeArtist(artist)

        cleanTitle = cleanTitle.substringBefore("|").trim()

        val dashMatch = Regex("""^(.+?)\s+[-–—]\s+(.+)$""").find(cleanTitle)
        if (dashMatch != null) {
            val leftRaw = dashMatch.groupValues[1].trim()
            val rightRaw = dashMatch.groupValues[2].trim()
            val leftNorm = normalizeArtist(leftRaw)
            val isReuploadArtist = REUPLOAD_LYRIC_CHANNELS.any { it in cleanArtist } ||
                cleanArtist.isBlank() ||
                cleanArtist == "unknown artist"
            if (isReuploadArtist || (leftNorm.length >= 2 && (leftNorm in cleanArtist || cleanArtist in leftNorm))) {
                cleanArtist = leftNorm
                cleanTitle = rightRaw
            }
        }

        cleanTitle = cleanTitle
            .replace(Regex("""[\(\[\{][^)\]\}]*[\)\]\}]"""), " ")
            .replace(
                Regex(
                    """\b(official\s*(music\s*)?video|official\s*audio|lyric\s*video|lyrics\s*video|lyrics|visualizer|remastered|remaster|4k|hd|hq|explicit|clean\s*version|radio\s*edit|single\s*version|audio|mv|full\s*song|full\s*video)\b""",
                    RegexOption.IGNORE_CASE
                ),
                " "
            )
            .replace(Regex("""\b(feat\.?|ft\.?|featuring)\b.*$""", RegexOption.IGNORE_CASE), " ")
            .lowercase()
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        val normArtistFinal = cleanArtist
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        return RecordingFingerprint(
            canonicalTitle = cleanTitle,
            canonicalArtist = normArtistFinal,
            combinedKey = "$cleanTitle||$normArtistFinal"
        )
    }

    fun getShelfQueries(shelfId: String): List<String> = when (shelfId) {
        "trending" -> listOf(
            "Arijit Singh Chaleya Apna Bana Le",
            "The Weeknd Die For You Starboy",
            "Sabrina Carpenter Espresso Please Please Please",
            "Diljit Dosanjh Lover Hass Hass"
        )
        "hindi_hits" -> GENRE_SONG_SEEDS["genre_hindi"]!!.take(4)
        "bollywood_romance" -> GENRE_SONG_SEEDS["genre_bollywood_romance"]!!.take(4)
        "indie_discoveries" -> GENRE_SONG_SEEDS["genre_indie"]!!.take(4)
        "chill_relax" -> GENRE_SONG_SEEDS["genre_chill"]!!.take(4)
        "new_releases" -> listOf(
            "Billie Eilish Birds of a Feather Chihiro",
            "Anuv Jain Jo Tum Mere Ho",
            "Bruno Mars Lady Gaga Die With A Smile",
            "Karan Aujla Tauba Tauba Softly"
        )
        else -> emptyList()
    }

    /**
     * Evaluates a single candidate track against song-first quality filters and recommendation scoring.
     */
    fun evaluateCandidate(
        track: MusicTrack,
        intent: RecommendationIntent,
        favoriteIds: Set<String> = emptySet(),
        recentIds: Set<String> = emptySet(),
        topArtists: Set<String> = emptySet()
    ): CandidateEvaluation {
        val titleLower = track.title.lowercase().trim()
        val artistLower = track.artist.lowercase().trim()
        val combined = "$titleLower $artistLower"
        val reasons = mutableListOf<String>()

        if (titleLower.isBlank() || artistLower.isBlank()) {
            return CandidateEvaluation(track, accepted = false, score = -100f, rejectionReason = "missing_metadata")
        }

        // 1. Respect explicit "Not interested" feedback
        if (isNotInterested(track)) {
            return CandidateEvaluation(track, accepted = false, score = -1000f, rejectionReason = "not_interested")
        }

        // 2. Reject compilations, hour-long mixes, podcasts, shorts
        for (pat in COMPILATION_AND_LOOP_PATTERNS) {
            if (pat in combined) {
                return CandidateEvaluation(track, accepted = false, score = -200f, rejectionReason = "compilation_or_mix:$pat")
            }
        }

        // 3. Reject generic ambient / lofi / background loops unless explicitly requested
        if (!intent.allowAmbientOrInstrumental) {
            for (pat in AMBIENT_AND_BACKGROUND_PATTERNS) {
                if (pat in combined) {
                    return CandidateEvaluation(track, accepted = false, score = -200f, rejectionReason = "ambient_or_lofi_loop:$pat")
                }
            }
            for (ch in GENERIC_LOOP_CHANNELS) {
                if (ch in artistLower) {
                    return CandidateEvaluation(track, accepted = false, score = -200f, rejectionReason = "generic_loop_channel:$ch")
                }
            }
        }

        // 4. Reject unrequested karaoke, lyric-video reuploads, covers, slowed/reverb, live, remixes
        if (!intent.allowRemixesOrLive) {
            val seedTitleLower = intent.seedTrack?.title?.lowercase().orEmpty()
            for (pat in VARIANT_NOISE_PATTERNS) {
                if (pat in titleLower && pat !in seedTitleLower) {
                    return CandidateEvaluation(track, accepted = false, score = -180f, rejectionReason = "variant_noise:$pat")
                }
            }
            for (ch in REUPLOAD_LYRIC_CHANNELS) {
                if (ch in artistLower) {
                    return CandidateEvaluation(track, accepted = false, score = -180f, rejectionReason = "reupload_lyric_channel:$ch")
                }
            }
        }

        // 5. Duration validation (reject < 65s snippets and > 11min mixes)
        val durSec = parseDurationSeconds(track.duration)
        if (durSec != null) {
            if (durSec < MIN_SONG_DURATION_SEC) {
                return CandidateEvaluation(track, accepted = false, score = -150f, rejectionReason = "too_short:${durSec}s")
            }
            if (durSec > MAX_SONG_DURATION_SEC) {
                return CandidateEvaluation(track, accepted = false, score = -180f, rejectionReason = "too_long_mix:${durSec}s")
            }
        }

        // 6. Scoring for verified individual songs
        var score = 50f

        if (durSec != null && durSec in 140..360) {
            score += 14f
            reasons.add("ideal_song_duration")
        }

        if (artistLower.endsWith("- topic") || "vevo" in artistLower || "official" in artistLower) {
            score += 16f
            reasons.add("verified_music_channel")
        }

        val normArtist = normalizeArtist(track.artist)
        val seedArtistNorm = intent.seedArtist?.let(::normalizeArtist)
        if (!seedArtistNorm.isNullOrBlank() && normArtist == seedArtistNorm) {
            score += 18f
            reasons.add("seed_artist_match")
        }

        if (track.videoId in favoriteIds) {
            score += 16f
            reasons.add("user_favorite")
        }
        if (normArtist in topArtists) {
            score += 10f
            reasons.add("top_artist_affinity")
        }

        // Negative & freshness signals
        if (intent.avoidRecentlyPlayed && track.videoId in recentIds && track.videoId != intent.seedTrack?.videoId) {
            score -= 18f
            reasons.add("recently_played_penalty")
        }

        val trackSkips = synchronized(lock) { trackSkipCounts[track.videoId] ?: 0 }
        if (trackSkips > 0) {
            score -= (trackSkips * 28f).coerceAtMost(90f)
            reasons.add("skipped_track_penalty($trackSkips)")
        }
        val artistSkips = synchronized(lock) { artistSkipCounts[normArtist] ?: 0 }
        if (artistSkips >= 2) {
            score -= (artistSkips * 6f).coerceAtMost(30f)
            reasons.add("skipped_artist_penalty($artistSkips)")
        }

        // Reject heavily skipped tracks if score drops below floor
        if (score < 10f) {
            return CandidateEvaluation(track, accepted = false, score = score, rejectionReason = "low_score_after_skips", rankingReasons = reasons)
        }

        return CandidateEvaluation(track, accepted = true, score = score, rankingReasons = reasons)
    }

    /**
     * Extracts normalized primary artist, featured/collaborating artists, clean title tokens,
     * and coarse musical/language universe so Song and Artist Radio can detect and reject
     * unrelated anonymous YouTube sidebar jumps.
     */
    fun extractTrackProfile(track: MusicTrack): TrackStyleProfile {
        val fp = canonicalRecordingFingerprint(track.title, track.artist)
        val primary = fp.canonicalArtist.ifBlank { normalizeArtist(track.artist) }
        val allArtists = LinkedHashSet<String>()
        if (primary.isNotBlank() && primary != "unknown artist") {
            allArtists.add(primary)
        }

        // Split collaborating artists in artist field (e.g. "Imagine Dragons & JID", "Pritam, Arijit Singh")
        val rawArtistClean = track.artist
            .replace(Regex("""\s*-\s*topic$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*vevo$""", RegexOption.IGNORE_CASE), "")
        rawArtistClean.split(Regex("""\s*(?:,|&|\bfeat\.?\b|\bft\.?\b|\bfeaturing\b|\bx\b|\band\b)\s*""", RegexOption.IGNORE_CASE))
            .map { normalizeArtist(it) }
            .filter { it.length >= 2 && it != "unknown artist" }
            .forEach { allArtists.add(it) }

        // Extract featured artists mentioned inside track title (e.g. "Enemy (feat. JID)")
        val featMatch = Regex("""(?:feat\.?|ft\.?|featuring)\s+([^)\]\-|]+)""", RegexOption.IGNORE_CASE)
            .find(track.title)
        if (featMatch != null) {
            featMatch.groupValues[1]
                .split(Regex("""\s*(?:,|&|\band\b)\s*""", RegexOption.IGNORE_CASE))
                .map { normalizeArtist(it) }
                .filter { it.length >= 2 && it != "unknown artist" }
                .forEach { allArtists.add(it) }
        }

        val tokens = fp.canonicalTitle
            .split(" ")
            .filter { it.length >= 3 && it !in TITLE_STOP_WORDS }
            .toSet()

        val universe = inferMusicalUniverse(track.title, track.artist)
        val hasRich = primary.isNotBlank() && primary != "unknown artist" && fp.canonicalTitle.length >= 2

        return TrackStyleProfile(
            primaryArtist = primary,
            allArtists = allArtists,
            canonicalTitle = fp.canonicalTitle,
            titleTokens = tokens,
            universe = universe,
            hasRichMetadata = hasRich
        )
    }

    internal fun inferMusicalUniverse(title: String, artist: String): MusicalUniverse {
        val raw = "$title $artist"
        for (ch in raw) {
            val code = ch.code
            if (code in 0x0900..0x0D7F) return MusicalUniverse.SOUTH_ASIAN
            if (code in 0x3040..0x30FF || code in 0x4E00..0x9FFF || code in 0xAC00..0xD7AF) {
                return MusicalUniverse.EAST_ASIAN
            }
        }
        val lower = raw.lowercase()
        if (SOUTH_ASIAN_MARKERS.any { markerMatches(lower, it) }) return MusicalUniverse.SOUTH_ASIAN
        if (EAST_ASIAN_MARKERS.any { markerMatches(lower, it) }) return MusicalUniverse.EAST_ASIAN
        if (LATIN_MARKERS.any { markerMatches(lower, it) }) return MusicalUniverse.LATIN
        return MusicalUniverse.WESTERN_GLOBAL
    }

    private fun markerMatches(haystack: String, marker: String): Boolean {
        if (marker.length <= 4) {
            val idx = haystack.indexOf(marker)
            if (idx < 0) return false
            val beforeOk = idx == 0 || !haystack[idx - 1].isLetterOrDigit()
            val afterIdx = idx + marker.length
            val afterOk = afterIdx >= haystack.length || !haystack[afterIdx].isLetterOrDigit()
            return beforeOk && afterOk
        }
        return marker in haystack
    }

    /**
     * Filters, deduplicates, scores, diversifies by artist (never two consecutive songs by the same
     * artist, caps per-artist repetition), and records an inspectable [RecommendationDiagnostic].
     *
     * Delegates to [rankAndDiversifyTagged] using default category provenance so untagged callers
     * remain fully compatible.
     */
    fun rankAndDiversify(
        candidates: List<MusicTrack>,
        intent: RecommendationIntent,
        favoriteIds: Set<String> = emptySet(),
        recentIds: Set<String> = emptySet(),
        topArtists: Set<String> = emptySet()
    ): List<MusicTrack> {
        val defaultSource = when (intent.category) {
            RadioCategory.GENRE, RadioCategory.MOOD, RadioCategory.PERSONALIZED -> CandidateSource.MOOD_GENRE_QUERY
            RadioCategory.SONG, RadioCategory.ARTIST, RadioCategory.SIMILAR_ARTISTS -> CandidateSource.SIMILAR_ARTIST_SEARCH
        }
        val tagged = candidates.map { track ->
            val src = if (intent.seedTrack != null && track.videoId == intent.seedTrack.videoId) {
                CandidateSource.SEED_TRACK
            } else {
                defaultSource
            }
            TaggedCandidate(track = track, source = src)
        }
        return rankAndDiversifyTagged(
            candidates = tagged,
            intent = intent,
            favoriteIds = favoriteIds,
            recentIds = recentIds,
            topArtists = topArtists
        )
    }

    /**
     * Source-aware, relevance-gated recommendation ranker for Song Radio, Artist Radio, and Mood/Genre Radio.
     *
     * Key guarantees:
     * 1. Cross-references targeted similar-artist/song queries with YouTube related tracks so
     *    consensus related artists rank highest.
     * 2. Rejects anonymous YouTube sidebar strangers from unrelated musical/language universes
     *    (`unrelated_sidebar_mismatch`) and drops unverified 1-off sidebar strangers
     *    (`low_relevance_sidebar`) whenever strong relevant candidates exist.
     * 3. Strictly deduplicates alternate uploads, lyric videos, and canonical title/artist clones.
     * 4. Gracefully falls back when a seed track has sparse/incomplete metadata instead of returning
     *    an empty queue or random non-music videos.
     */
    fun rankAndDiversifyTagged(
        candidates: List<TaggedCandidate>,
        intent: RecommendationIntent,
        favoriteIds: Set<String> = emptySet(),
        recentIds: Set<String> = emptySet(),
        topArtists: Set<String> = emptySet()
    ): List<MusicTrack> {
        val seenIds = HashSet<String>(intent.excludedVideoIds)
        val seenKeys = HashSet<String>(intent.excludedCanonicalKeys)
        val seenTitles = HashSet<String>(intent.excludedCanonicalTitles)
        val seedFp = intent.seedTrack?.let { canonicalRecordingFingerprint(it.title, it.artist) }
        val seedProfile = intent.seedTrack?.let(::extractTrackProfile)
            ?: intent.seedArtist?.takeIf { it.isNotBlank() }?.let { rawArtist ->
                extractTrackProfile(MusicTrack(videoId = "", title = intent.seedLabel, artist = rawArtist, thumbnailUrl = ""))
            }

        val anchorArtists = LinkedHashSet<String>().apply {
            seedProfile?.allArtists?.forEach { add(it) }
            intent.seedArtist?.let(::normalizeArtist)?.takeIf { it.isNotBlank() && it != "unknown artist" }?.let { add(it) }
            intent.anchorArtists.map(::normalizeArtist).filter { it.isNotBlank() && it != "unknown artist" }.forEach { add(it) }
        }

        // Pre-pass: gather artist provenance across candidate sources to discover consensus related artists
        val searchArtists = HashSet<String>()
        val sidebarArtistCounts = HashMap<String, Int>()
        val profilesByVideoId = HashMap<String, TrackStyleProfile>()
        val sourcesByVideoId = HashMap<String, MutableSet<CandidateSource>>()

        for (tc in candidates) {
            val profile = profilesByVideoId.getOrPut(tc.track.videoId) { extractTrackProfile(tc.track) }
            sourcesByVideoId.getOrPut(tc.track.videoId) { LinkedHashSet() }.add(tc.source)
            when (tc.source) {
                CandidateSource.SIMILAR_ARTIST_SEARCH,
                CandidateSource.COLLABORATOR_SEARCH,
                CandidateSource.SEED_ARTIST_CATALOG -> {
                    profile.allArtists.forEach { searchArtists.add(it) }
                }
                CandidateSource.YOUTUBE_RELATED_SIDEBAR -> {
                    if (profile.primaryArtist.isNotBlank() && profile.primaryArtist != "unknown artist") {
                        sidebarArtistCounts[profile.primaryArtist] = (sidebarArtistCounts[profile.primaryArtist] ?: 0) + 1
                    }
                }
                else -> Unit
            }
        }

        val consensusArtists = searchArtists.filter { it in sidebarArtistCounts && it !in anchorArtists }.toSet()
        val recurringSidebarArtists = sidebarArtistCounts.filter { it.value >= 2 && it.key !in anchorArtists }.keys
        val isSeedAnchoredRadio = intent.category == RadioCategory.SONG ||
            intent.category == RadioCategory.ARTIST ||
            intent.category == RadioCategory.SIMILAR_ARTISTS

        var duplicateCount = 0
        val rejectionCounts = LinkedHashMap<String, Int>()
        val strongAccepted = mutableListOf<CandidateEvaluation>()
        val weakSidebarFallback = mutableListOf<CandidateEvaluation>()

        for (tc in candidates) {
            val track = tc.track
            val isExactSeed = intent.seedTrack != null && track.videoId == intent.seedTrack.videoId
            val fp = canonicalRecordingFingerprint(track.title, track.artist)
            val legacyKey = UnifiedSearchEngine.normalizedTrackKey(track.title, track.artist)

            if (isExactSeed) {
                if (track.videoId !in intent.excludedVideoIds && seenIds.add(track.videoId)) {
                    seenKeys.add(fp.combinedKey)
                    seenKeys.add(legacyKey)
                    if (fp.canonicalTitle.isNotBlank()) seenTitles.add(fp.canonicalTitle)
                    strongAccepted.add(
                        CandidateEvaluation(
                            track = track,
                            accepted = true,
                            score = 1000f,
                            rankingReasons = listOf("seed_track")
                        )
                    )
                }
                continue
            }

            // Reject alternate uploads / lyric videos / remasters of the seed song or already-queued tracks!
            val isSeedTitleClone = seedFp != null &&
                seedFp.canonicalTitle.length >= 3 &&
                fp.canonicalTitle == seedFp.canonicalTitle
            val isExcludedTitleClone = fp.canonicalTitle.length >= 3 &&
                fp.canonicalTitle in intent.excludedCanonicalTitles

            if (isSeedTitleClone || isExcludedTitleClone ||
                track.videoId in seenIds ||
                fp.combinedKey in seenKeys ||
                legacyKey in seenKeys
            ) {
                duplicateCount++
                continue
            }

            val baseEval = evaluateCandidate(track, intent, favoriteIds, recentIds, topArtists)
            if (!baseEval.accepted) {
                val r = baseEval.rejectionReason?.substringBefore(":") ?: "rejected"
                rejectionCounts[r] = (rejectionCounts[r] ?: 0) + 1
                continue
            }

            val profile = profilesByVideoId[track.videoId] ?: extractTrackProfile(track)
            val allSources = sourcesByVideoId[track.videoId] ?: setOf(tc.source)
            var adjustedScore = baseEval.score
            val reasons = baseEval.rankingReasons.toMutableList()
            var isWeakSidebarStranger = false

            val matchesAnchor = profile.allArtists.any { it in anchorArtists }
            val matchesConsensus = profile.allArtists.any { it in consensusArtists }
            val matchesSearchArtist = profile.allArtists.any { it in searchArtists }
            val hasDirectSearchProvenance = CandidateSource.SIMILAR_ARTIST_SEARCH in allSources ||
                CandidateSource.COLLABORATOR_SEARCH in allSources ||
                CandidateSource.SEED_ARTIST_CATALOG in allSources ||
                CandidateSource.MOOD_GENRE_QUERY in allSources
            val isSidebarOnly = allSources.size == 1 && CandidateSource.YOUTUBE_RELATED_SIDEBAR in allSources

            if (isSeedAnchoredRadio) {
                if (matchesConsensus) {
                    adjustedScore += 34f
                    reasons.add("consensus_related_artist")
                } else if (CandidateSource.COLLABORATOR_SEARCH in allSources ||
                    (matchesAnchor && profile.primaryArtist != seedProfile?.primaryArtist)
                ) {
                    adjustedScore += 26f
                    reasons.add("seed_collaborator_match")
                } else if (CandidateSource.SIMILAR_ARTIST_SEARCH in allSources) {
                    adjustedScore += 20f
                    reasons.add("similar_artist_query_match")
                } else if (CandidateSource.SEED_ARTIST_CATALOG in allSources || matchesAnchor) {
                    adjustedScore += 14f
                    reasons.add("seed_artist_catalog")
                } else if (isSidebarOnly) {
                    val universeMismatch = seedProfile != null &&
                        seedProfile.hasRichMetadata &&
                        profile.universe != seedProfile.universe

                    if (universeMismatch && !matchesSearchArtist && !matchesAnchor) {
                        rejectionCounts["unrelated_sidebar_mismatch"] =
                            (rejectionCounts["unrelated_sidebar_mismatch"] ?: 0) + 1
                        continue
                    }

                    if (matchesSearchArtist) {
                        adjustedScore += 18f
                        reasons.add("sidebar_confirmed_by_search")
                    } else if (profile.primaryArtist in recurringSidebarArtists) {
                        adjustedScore += 6f
                        reasons.add("recurring_related_sidebar_artist")
                    } else {
                        // Unverified 1-off anonymous YouTube sidebar stranger
                        adjustedScore -= 32f
                        reasons.add("unverified_sidebar_stranger")
                        isWeakSidebarStranger = true
                    }
                } else if (hasDirectSearchProvenance) {
                    adjustedScore += 10f
                    reasons.add("catalog_query_match")
                }
            }

            // Dedup tracking once accepted into strong or fallback pool
            seenIds.add(track.videoId)
            seenKeys.add(fp.combinedKey)
            seenKeys.add(legacyKey)

            val finalEval = baseEval.copy(score = adjustedScore, rankingReasons = reasons)
            if (isWeakSidebarStranger) {
                weakSidebarFallback.add(finalEval)
            } else {
                strongAccepted.add(finalEval)
            }
        }

        // Relevance gate: if we have enough verified related tracks (>= 6), drop anonymous 1-off
        // YouTube sidebar strangers completely. Otherwise fall back gracefully for sparse metadata.
        val acceptedPool = if (isSeedAnchoredRadio && strongAccepted.size >= 6) {
            if (weakSidebarFallback.isNotEmpty()) {
                rejectionCounts["low_relevance_sidebar"] =
                    (rejectionCounts["low_relevance_sidebar"] ?: 0) + weakSidebarFallback.size
            }
            strongAccepted
        } else {
            val neededFallback = (intent.maxQueueSize - strongAccepted.size).coerceAtLeast(0)
            val keptFallback = weakSidebarFallback
                .sortedByDescending { it.score }
                .take(neededFallback)
            val droppedCount = weakSidebarFallback.size - keptFallback.size
            if (droppedCount > 0) {
                rejectionCounts["low_relevance_sidebar"] =
                    (rejectionCounts["low_relevance_sidebar"] ?: 0) + droppedCount
            }
            strongAccepted + keptFallback
        }

        val sorted = acceptedPool.sortedByDescending { it.score }

        // Artist-diversity sequencer: avoids consecutive identical artists & caps artist saturation
        val maxPerArtist = if (intent.category == RadioCategory.ARTIST) 3 else 2
        val artistCounts = HashMap<String, Int>()
        val remaining = sorted.toMutableList()
        val finalQueue = mutableListOf<MusicTrack>()
        var lastArtist = ""

        while (remaining.isNotEmpty() && finalQueue.size < intent.maxQueueSize) {
            val pickIdx = remaining.indexOfFirst { ev ->
                val a = normalizeArtist(ev.track.artist)
                val count = artistCounts[a] ?: 0
                val isSeed = intent.seedTrack != null && ev.track.videoId == intent.seedTrack.videoId
                isSeed || (a != lastArtist && count < maxPerArtist)
            }.takeIf { it >= 0 }
                ?: remaining.indexOfFirst { ev ->
                    val a = normalizeArtist(ev.track.artist)
                    (artistCounts[a] ?: 0) < maxPerArtist
                }

            if (pickIdx < 0) break
            val chosen = remaining.removeAt(pickIdx)
            val artistKey = normalizeArtist(chosen.track.artist)
            artistCounts[artistKey] = (artistCounts[artistKey] ?: 0) + 1
            lastArtist = artistKey
            finalQueue.add(chosen.track)
        }

        val uniqueArtists = finalQueue.map { normalizeArtist(it.artist) }.filter { it.isNotBlank() }.toSet().size
        val diag = RecommendationDiagnostic(
            seedContext = "${intent.category.name}:${intent.seedLabel}",
            totalCandidates = candidates.size,
            acceptedCount = finalQueue.size,
            rejectedCount = rejectionCounts.values.sum(),
            duplicateCount = duplicateCount,
            uniqueArtistCount = uniqueArtists,
            rejectionBreakdown = rejectionCounts,
            topSamples = finalQueue.take(5).map { "${it.title} — ${it.artist} (${it.duration})" }
        )
        lastDiagnostic = diag
        runCatching {
            Log.d(
                TAG,
                "[${diag.seedContext}] total=${diag.totalCandidates} accepted=${diag.acceptedCount} " +
                    "rejected=${diag.rejectedCount} dupes=${diag.duplicateCount} artists=${diag.uniqueArtistCount} " +
                    "rejections=${diag.rejectionBreakdown}"
            )
        }
        return finalQueue
    }

    internal fun parseDurationSeconds(duration: String): Int? {
        if (duration.isBlank()) return null
        val parts = duration.trim().split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> null
        }
    }

    internal fun normalizeArtist(artist: String): String = artist
        .replace(Regex("""\s*-\s*topic$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*vevo$""", RegexOption.IGNORE_CASE), "")
        .split(",", "&", "feat.", "ft.", ignoreCase = true)
        .firstOrNull()
        ?.trim()
        ?.lowercase()
        .orEmpty()

    private fun loadFeedbackLocked() {
        val sp = prefs ?: return
        runCatching {
            val skipsObj = JSONObject(sp.getString(KEY_SKIP_COUNTS, "{}") ?: "{}")
            trackSkipCounts.clear()
            skipsObj.keys().forEach { k -> trackSkipCounts[k] = skipsObj.optInt(k, 0) }
        }
        runCatching {
            val artObj = JSONObject(sp.getString(KEY_ARTIST_SKIPS, "{}") ?: "{}")
            artistSkipCounts.clear()
            artObj.keys().forEach { k -> artistSkipCounts[k] = artObj.optInt(k, 0) }
        }
        runCatching {
            val arr = JSONArray(sp.getString(KEY_NOT_INTERESTED, "[]") ?: "[]")
            notInterestedTrackIds.clear()
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { notInterestedTrackIds.add(it) }
            }
        }
    }

    private fun saveFeedbackLocked() {
        val sp = prefs ?: return
        val skipJson = JSONObject().apply { trackSkipCounts.forEach { (k, v) -> put(k, v) } }
        val artJson = JSONObject().apply { artistSkipCounts.forEach { (k, v) -> put(k, v) } }
        val niJson = JSONArray().apply { notInterestedTrackIds.forEach { put(it) } }
        sp.edit()
            .putString(KEY_SKIP_COUNTS, skipJson.toString())
            .putString(KEY_ARTIST_SKIPS, artJson.toString())
            .putString(KEY_NOT_INTERESTED, niJson.toString())
            .apply()
    }
}
