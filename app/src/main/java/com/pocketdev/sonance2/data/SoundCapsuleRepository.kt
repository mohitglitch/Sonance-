package com.pocketdev.sonance2.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Local persistent Sound Capsule engine.
 * Counts a play ONLY after passing a meaningful playback threshold (20s or 40% of duration, min 10s),
 * prevents duplicate play events per playback session, persists events across restarts,
 * and separates locally tracked plays from authorized Spotify history syncs.
 */
object SoundCapsuleRepository {

    private const val FILE_NAME = "sound_capsule_events.json"
    private const val MAX_EVENTS = 2500

    private var storageFile: File? = null
    private val lock = Any()

    private val _events = MutableStateFlow<List<ListeningEvent>>(emptyList())
    val events: StateFlow<List<ListeningEvent>> = _events.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (storageFile == null) {
                storageFile = File(context.applicationContext.filesDir, FILE_NAME)
            }
            _events.value = loadLocked()
        }
    }

    /**
     * Records or updates an active playback session once the meaningful listening threshold is met.
     * Using [sessionId] guarantees one play count per playback session while keeping [listenedMs]
     * accurate as the user continues listening.
     */
    fun recordOrUpdatePlaybackSession(
        sessionId: String,
        track: MusicTrack,
        listenedMs: Long
    ) {
        if (sessionId.isBlank() || listenedMs < 10_000L) return
        synchronized(lock) {
            val current = _events.value.toMutableList()
            val idx = current.indexOfFirst { it.id == sessionId }
            if (idx >= 0) {
                val existing = current[idx]
                if (listenedMs > existing.listenedMs) {
                    current[idx] = existing.copy(listenedMs = listenedMs)
                    _events.value = current
                    saveLocked(current)
                }
            } else {
                val event = ListeningEvent(
                    id = sessionId,
                    videoId = track.videoId,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    genre = track.genre,
                    thumbnailUrl = track.thumbnailUrl,
                    listenedMs = listenedMs,
                    timestampMs = System.currentTimeMillis(),
                    source = ListeningSource.LOCAL_PLAYBACK
                )
                val next = (listOf(event) + current).take(MAX_EVENTS)
                _events.value = next
                saveLocked(next)
            }
        }
    }

    /**
     * Imports authorized Spotify recently-played events without duplicating already synced timestamps.
     */
    fun mergeSpotifyHistory(syncedEvents: List<ListeningEvent>): Int {
        if (syncedEvents.isEmpty()) return 0
        return synchronized(lock) {
            val existingIds = _events.value.map { it.id }.toHashSet()
            val fresh = syncedEvents.filter { it.id !in existingIds }
            if (fresh.isEmpty()) return@synchronized 0
            val merged = (_events.value + fresh)
                .sortedByDescending { it.timestampMs }
                .take(MAX_EVENTS)
            _events.value = merged
            saveLocked(merged)
            fresh.size
        }
    }

    fun buildSnapshot(
        filter: CapsuleTimeFilter,
        includeSpotifySynced: Boolean = true
    ): SoundCapsuleSnapshot {
        val allEvents = _events.value.let { list ->
            if (includeSpotifySynced) list else list.filter { it.source == ListeningSource.LOCAL_PLAYBACK }
        }
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)

        val startEpochMs = when (filter) {
            CapsuleTimeFilter.TODAY -> today.atStartOfDay(zone).toInstant().toEpochMilli()
            CapsuleTimeFilter.THIS_WEEK -> today.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli()
            CapsuleTimeFilter.THIS_MONTH -> today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
            CapsuleTimeFilter.ALL_TIME -> 0L
        }

        val filtered = allEvents.filter { it.timestampMs >= startEpochMs }
        val totalMs = filtered.sumOf { it.listenedMs }
        val totalPlays = filtered.size
        val localPlays = filtered.count { it.source == ListeningSource.LOCAL_PLAYBACK }
        val spotifyPlays = filtered.count { it.source == ListeningSource.SPOTIFY_SYNCED }

        val topSongs = filtered
            .groupBy { "${it.title.lowercase()}::${it.artist.lowercase()}" }
            .values
            .map { group ->
                val rep = group.first()
                TopSongStat(
                    title = rep.title,
                    artist = rep.artist,
                    thumbnailUrl = group.firstOrNull { it.thumbnailUrl.isNotBlank() }?.thumbnailUrl.orEmpty(),
                    playCount = group.size,
                    totalMs = group.sumOf { it.listenedMs }
                )
            }
            .sortedWith(compareByDescending<TopSongStat> { it.playCount }.thenByDescending { it.totalMs })
            .take(10)

        val topArtists = filtered
            .groupBy { it.artist.trim().ifBlank { "Unknown Artist" } }
            .map { (artist, group) ->
                TopArtistStat(
                    artist = artist,
                    playCount = group.size,
                    totalMs = group.sumOf { it.listenedMs },
                    uniqueSongs = group.map { it.title.lowercase() }.distinct().size
                )
            }
            .sortedWith(compareByDescending<TopArtistStat> { it.playCount }.thenByDescending { it.totalMs })
            .take(10)

        val favoriteAlbums = filtered
            .filter { it.album.isNotBlank() }
            .groupBy { "${it.album.lowercase()}::${it.artist.lowercase()}" }
            .values
            .map { group ->
                val rep = group.first()
                TopAlbumStat(
                    album = rep.album,
                    artist = rep.artist,
                    thumbnailUrl = group.firstOrNull { it.thumbnailUrl.isNotBlank() }?.thumbnailUrl.orEmpty(),
                    playCount = group.size,
                    totalMs = group.sumOf { it.listenedMs }
                )
            }
            .sortedWith(compareByDescending<TopAlbumStat> { it.playCount }.thenByDescending { it.totalMs })
            .take(6)

        val genreEvents = filtered.filter { it.genre.isNotBlank() }
        val genreTotal = genreEvents.size.coerceAtLeast(1)
        val genreDist = genreEvents
            .groupBy { it.genre.trim() }
            .map { (genre, group) ->
                GenreStat(
                    genre = genre,
                    playCount = group.size,
                    fraction = group.size.toFloat() / genreTotal.toFloat()
                )
            }
            .sortedByDescending { it.playCount }
            .take(6)

        val buckets = buildActivityBuckets(filtered, filter, today, zone)
        val (currentStreak, longestStreak) = computeStreaks(allEvents, today, zone)
        val insights = buildRealInsights(allEvents, filtered, filter, topArtists, genreDist, zone)
        val milestones = buildMilestones(allEvents, longestStreak)

        return SoundCapsuleSnapshot(
            filter = filter,
            totalListenedMs = totalMs,
            totalPlays = totalPlays,
            localPlays = localPlays,
            spotifySyncedPlays = spotifyPlays,
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            topSongs = topSongs,
            topArtists = topArtists,
            favoriteAlbums = favoriteAlbums,
            genreDistribution = genreDist,
            activityBuckets = buckets,
            recentHistory = filtered.sortedByDescending { it.timestampMs }.take(30),
            insights = insights,
            milestones = milestones
        )
    }

    private fun buildActivityBuckets(
        events: List<ListeningEvent>,
        filter: CapsuleTimeFilter,
        today: LocalDate,
        zone: ZoneId
    ): List<ActivityBucket> {
        return when (filter) {
            CapsuleTimeFilter.TODAY -> {
                val slots = listOf(0 to "12a", 4 to "4a", 8 to "8a", 12 to "12p", 16 to "4p", 20 to "8p")
                val bySlot = events.groupBy {
                    val hour = Instant.ofEpochMilli(it.timestampMs).atZone(zone).hour
                    (hour / 4) * 4
                }
                slots.map { (slotHour, label) ->
                    val list = bySlot[slotHour].orEmpty()
                    ActivityBucket(
                        label = label,
                        minutes = (list.sumOf { it.listenedMs } / 60_000L).toInt(),
                        playCount = list.size
                    )
                }
            }
            CapsuleTimeFilter.THIS_WEEK -> {
                val byDate = events.groupBy {
                    Instant.ofEpochMilli(it.timestampMs).atZone(zone).toLocalDate()
                }
                val fmt = DateTimeFormatter.ofPattern("EEE")
                (6 downTo 0).map { offset ->
                    val d = today.minusDays(offset.toLong())
                    val list = byDate[d].orEmpty()
                    ActivityBucket(
                        label = d.format(fmt),
                        minutes = (list.sumOf { it.listenedMs } / 60_000L).toInt(),
                        playCount = list.size
                    )
                }
            }
            CapsuleTimeFilter.THIS_MONTH -> {
                val byWeek = events.groupBy {
                    val dom = Instant.ofEpochMilli(it.timestampMs).atZone(zone).dayOfMonth
                    ((dom - 1) / 7).coerceIn(0, 4)
                }
                (0..4).map { weekIdx ->
                    val list = byWeek[weekIdx].orEmpty()
                    ActivityBucket(
                        label = "W${weekIdx + 1}",
                        minutes = (list.sumOf { it.listenedMs } / 60_000L).toInt(),
                        playCount = list.size
                    )
                }
            }
            CapsuleTimeFilter.ALL_TIME -> {
                val fmt = DateTimeFormatter.ofPattern("MMM")
                val byMonth = events.groupBy {
                    val z = Instant.ofEpochMilli(it.timestampMs).atZone(zone)
                    z.year * 100 + z.monthValue
                }
                (5 downTo 0).map { offset ->
                    val m = today.minusMonths(offset.toLong())
                    val key = m.year * 100 + m.monthValue
                    val list = byMonth[key].orEmpty()
                    ActivityBucket(
                        label = m.format(fmt),
                        minutes = (list.sumOf { it.listenedMs } / 60_000L).toInt(),
                        playCount = list.size
                    )
                }
            }
        }
    }

    private fun computeStreaks(
        events: List<ListeningEvent>,
        today: LocalDate,
        zone: ZoneId
    ): Pair<Int, Int> {
        if (events.isEmpty()) return 0 to 0
        val activeDays = events
            .map { Instant.ofEpochMilli(it.timestampMs).atZone(zone).toLocalDate() }
            .distinct()
            .sorted()

        var longest = 1
        var run = 1
        for (i in 1 until activeDays.size) {
            if (activeDays[i - 1].plusDays(1) == activeDays[i]) {
                run++
                if (run > longest) longest = run
            } else {
                run = 1
            }
        }

        val daySet = activeDays.toHashSet()
        var current = 0
        var cursor = if (today in daySet) today else today.minusDays(1)
        while (cursor in daySet) {
            current++
            cursor = cursor.minusDays(1)
        }
        return current to longest
    }

    private fun buildRealInsights(
        allEvents: List<ListeningEvent>,
        filtered: List<ListeningEvent>,
        filter: CapsuleTimeFilter,
        topArtists: List<TopArtistStat>,
        genreDist: List<GenreStat>,
        zone: ZoneId
    ): List<String> {
        if (filtered.isEmpty()) return emptyList()
        val insights = mutableListOf<String>()

        topArtists.firstOrNull()?.let { top ->
            val periodPhrase = when (filter) {
                CapsuleTimeFilter.TODAY -> "today"
                CapsuleTimeFilter.THIS_WEEK -> "this week"
                CapsuleTimeFilter.THIS_MONTH -> "this month"
                CapsuleTimeFilter.ALL_TIME -> "overall"
            }
            insights.add("Your most played artist $periodPhrase was ${top.artist} (${top.playCount} plays).")
        }

        if (filtered.size >= 3) {
            val peakHour = filtered
                .groupBy { Instant.ofEpochMilli(it.timestampMs).atZone(zone).hour }
                .maxByOrNull { it.value.size }
                ?.key
            if (peakHour != null) {
                val window = when (peakHour) {
                    in 22..23, in 0..4 -> "late-night hours"
                    in 5..11 -> "morning hours"
                    in 12..16 -> "afternoon hours"
                    else -> "evening hours"
                }
                insights.add("Your listening activity peaks during $window.")
            }
        }

        genreDist.firstOrNull()?.let { topGenre ->
            if (filter == CapsuleTimeFilter.THIS_MONTH) {
                val now = LocalDate.now(zone)
                val thisMonthStart = now.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val prevMonthStart = now.minusMonths(1).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val prevCount = allEvents.count {
                    it.timestampMs in prevMonthStart until thisMonthStart &&
                        it.genre.equals(topGenre.genre, ignoreCase = true)
                }
                if (prevCount in 1 until topGenre.playCount) {
                    insights.add("You listened to ${topGenre.genre} music more frequently this month than last month.")
                } else {
                    insights.add("${topGenre.genre} leads your genre mix (${(topGenre.fraction * 100).toInt()}% of tagged plays).")
                }
            } else {
                insights.add("${topGenre.genre} leads your listening mix (${(topGenre.fraction * 100).toInt()}% of tagged plays).")
            }
        }

        return insights
    }

    private fun buildMilestones(allEvents: List<ListeningEvent>, longestStreak: Int): List<ListeningMilestone> {
        val totalPlays = allEvents.size
        val totalMin = allEvents.sumOf { it.listenedMs } / 60_000L
        return listOf(
            ListeningMilestone("First Note", "Complete 1 meaningful track play", totalPlays >= 1),
            ListeningMilestone("Warming Up", "Play 10 verified tracks", totalPlays >= 10),
            ListeningMilestone("Hour of Sound", "Accumulate 60 minutes of listening", totalMin >= 60),
            ListeningMilestone("Streak Builder", "Listen across 3 consecutive days", longestStreak >= 3),
            ListeningMilestone("Crate Digger", "Play 50 tracks in your library", totalPlays >= 50),
            ListeningMilestone("Deep Listener", "Accumulate 10 hours of listening", totalMin >= 600)
        )
    }

    private fun loadLocked(): List<ListeningEvent> {
        val file = storageFile ?: return emptyList()
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title", "").trim()
                    val artist = obj.optString("artist", "").trim()
                    if (title.isBlank() || artist.isBlank()) continue
                    add(
                        ListeningEvent(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            videoId = obj.optString("videoId", ""),
                            title = title,
                            artist = artist,
                            album = obj.optString("album", ""),
                            genre = obj.optString("genre", ""),
                            thumbnailUrl = obj.optString("thumbnailUrl", ""),
                            listenedMs = obj.optLong("listenedMs", 0L),
                            timestampMs = obj.optLong("timestampMs", 0L),
                            source = runCatching {
                                ListeningSource.valueOf(obj.optString("source", ListeningSource.LOCAL_PLAYBACK.name))
                            }.getOrDefault(ListeningSource.LOCAL_PLAYBACK)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveLocked(list: List<ListeningEvent>) {
        val file = storageFile ?: return
        try {
            val arr = JSONArray()
            list.forEach { ev ->
                arr.put(JSONObject().apply {
                    put("id", ev.id)
                    put("videoId", ev.videoId)
                    put("title", ev.title)
                    put("artist", ev.artist)
                    put("album", ev.album)
                    put("genre", ev.genre)
                    put("thumbnailUrl", ev.thumbnailUrl)
                    put("listenedMs", ev.listenedMs)
                    put("timestampMs", ev.timestampMs)
                    put("source", ev.source.name)
                })
            }
            file.writeText(arr.toString())
        } catch (_: Exception) {
        }
    }
}
