package com.pocketdev.sonance2.data

enum class ImportPlatform(val label: String) {
    SPOTIFY("Spotify"),
    YOUTUBE("YouTube"),
    YOUTUBE_MUSIC("YouTube Music"),
    UNKNOWN("Unsupported")
}

data class ParsedPlaylistInput(
    val platform: ImportPlatform,
    val playlistId: String?,
    val canonicalUrl: String?,
    val isBareId: Boolean = false,
    val validationError: String? = null
) {
    val isValid: Boolean get() = platform != ImportPlatform.UNKNOWN && !playlistId.isNullOrBlank()
}

enum class MatchStatus(val label: String) {
    MATCHED("Matched"),
    AMBIGUOUS("Ambiguous"),
    UNMATCHED("Unmatched"),
    UNAVAILABLE("Unavailable"),
    DUPLICATE("Duplicate")
}

data class SourcePlaylistTrack(
    val index: Int,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val artworkUrl: String = "",
    val isUnavailableInSource: Boolean = false,
    val unavailableReason: String? = null,
    val directYouTubeTrack: MusicTrack? = null
)

data class ImportedTrackMatch(
    val source: SourcePlaylistTrack,
    val status: MatchStatus,
    val confidence: Float?, // Null when confidence cannot be reliably computed (e.g. Unavailable / Duplicate)
    val selectedMatch: MusicTrack?,
    val alternatives: List<MusicTrack> = emptyList(),
    val isIncluded: Boolean = selectedMatch != null && status != MatchStatus.DUPLICATE && status != MatchStatus.UNAVAILABLE,
    val statusNote: String? = null
)

data class ImportedPlaylistPreview(
    val platform: ImportPlatform,
    val sourceUrl: String,
    val playlistName: String,
    val ownerName: String,
    val coverUrl: String,
    val declaredTrackCount: Int,
    val matches: List<ImportedTrackMatch>
) {
    val matchedCount: Int get() = matches.count { it.status == MatchStatus.MATCHED }
    val ambiguousCount: Int get() = matches.count { it.status == MatchStatus.AMBIGUOUS }
    val unmatchedCount: Int get() = matches.count { it.status == MatchStatus.UNMATCHED }
    val unavailableCount: Int get() = matches.count { it.status == MatchStatus.UNAVAILABLE }
    val duplicateCount: Int get() = matches.count { it.status == MatchStatus.DUPLICATE }
    val isCompleteTransfer: Boolean get() = unmatchedCount == 0 && unavailableCount == 0 && ambiguousCount == 0
}

sealed class PlaylistFetchOutcome {
    data class Success(val preview: ImportedPlaylistPreview) : PlaylistFetchOutcome()
    data class NeedsSpotifyAuthorization(
        val message: String,
        val publicPlaylistTitle: String? = null,
        val publicThumbnailUrl: String? = null
    ) : PlaylistFetchOutcome()
    data class Failure(val message: String) : PlaylistFetchOutcome()
}
