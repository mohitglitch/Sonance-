package com.pocketdev.sonance2.data

enum class CapsuleTimeFilter(val label: String) {
    TODAY("Today"),
    THIS_WEEK("This Week"),
    THIS_MONTH("This Month"),
    ALL_TIME("All Time")
}

enum class ListeningSource(val label: String) {
    LOCAL_PLAYBACK("Tracked in Sonance"),
    SPOTIFY_SYNCED("Synced from Spotify")
}

data class ListeningEvent(
    val id: String,
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val genre: String = "",
    val thumbnailUrl: String = "",
    val listenedMs: Long,
    val timestampMs: Long,
    val source: ListeningSource = ListeningSource.LOCAL_PLAYBACK
)

data class TopSongStat(
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val playCount: Int,
    val totalMs: Long
)

data class TopArtistStat(
    val artist: String,
    val playCount: Int,
    val totalMs: Long,
    val uniqueSongs: Int
)

data class TopAlbumStat(
    val album: String,
    val artist: String,
    val thumbnailUrl: String,
    val playCount: Int,
    val totalMs: Long
)

data class GenreStat(
    val genre: String,
    val playCount: Int,
    val fraction: Float
)

data class ActivityBucket(
    val label: String,
    val minutes: Int,
    val playCount: Int
)

data class ListeningMilestone(
    val title: String,
    val subtitle: String,
    val achieved: Boolean
)

data class SoundCapsuleSnapshot(
    val filter: CapsuleTimeFilter,
    val totalListenedMs: Long,
    val totalPlays: Int,
    val localPlays: Int,
    val spotifySyncedPlays: Int,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val topSongs: List<TopSongStat>,
    val topArtists: List<TopArtistStat>,
    val favoriteAlbums: List<TopAlbumStat>,
    val genreDistribution: List<GenreStat>,
    val activityBuckets: List<ActivityBucket>,
    val recentHistory: List<ListeningEvent>,
    val insights: List<String>,
    val milestones: List<ListeningMilestone>
)
