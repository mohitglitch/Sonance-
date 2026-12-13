package com.pocketdev.sonance2.data

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

enum class OfflineStorageCategory(val label: String) {
    APP_MANAGED("App-Managed Local Audio"),
    PROVIDER_MANAGED("Provider-Managed Offline"),
    STREAM_CACHE("Cached Streaming Content")
}

data class DownloadFormatOption(
    val formatLabel: String,
    val extension: String,
    val mimeType: String,
    val downloadUrl: String,
    val sizeBytes: Long = 0L
)

data class DownloadableCatalogTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val genre: String = "",
    val license: String = "Open License",
    val durationText: String = "",
    val downloadUrl: String,
    val artworkUrl: String = "",
    val mimeType: String = "audio/mpeg",
    val expectedSizeBytes: Long = 0L,
    val formatOptions: List<DownloadFormatOption> = emptyList()
) {
    fun toStreamableMusicTrack(): MusicTrack = MusicTrack(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = artworkUrl,
        duration = durationText,
        streamPageUrl = downloadUrl,
        localUri = null,
        album = album,
        genre = genre
    )
}

sealed class TrackDownloadEligibility {
    data class Permitted(
        val downloadId: String,
        val sourceUrl: String,
        val licenseInfo: String,
        val mimeType: String,
        val expectedSizeBytes: Long = 0L
    ) : TrackDownloadEligibility()

    data class AlreadySavedOffline(val item: OfflineDownloadItem) : TrackDownloadEligibility()

    data class NotAvailable(
        val reason: String,
        val providerNote: String? = null
    ) : TrackDownloadEligibility()
}

enum class TrackDownloadActionState {
    DOWNLOAD,
    DOWNLOADING,
    PAUSED,
    DOWNLOADED,
    FAILED,
    NOT_AVAILABLE
}

data class TrackDownloadUiState(
    val actionState: TrackDownloadActionState,
    val downloadId: String? = null,
    val progressFraction: Float = 0f,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val licenseInfo: String? = null,
    val message: String? = null,
    val providerNote: String? = null
)

data class OfflineDownloadItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val genre: String = "",
    val playlistName: String = "",
    val sourceUrl: String,
    val localFilePath: String,
    val artworkUrl: String = "",
    val durationText: String = "",
    val licenseInfo: String = "Licensed / User-Permitted Audio",
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val bytesDownloaded: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val formatLabel: String = "",
    val bitrateKbps: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val completedAtMs: Long = 0L,
    val errorMessage: String? = null
) {
    val progressFraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    fun toMusicTrack(): MusicTrack = MusicTrack(
        videoId = "offline_$id",
        title = title,
        artist = artist,
        thumbnailUrl = artworkUrl,
        duration = durationText,
        streamPageUrl = "",
        localUri = "file://$localFilePath",
        album = album,
        genre = genre
    )
}

data class StorageUsageSummary(
    val appManagedBytes: Long = 0L,
    val appManagedTrackCount: Int = 0,
    val streamCacheBytes: Long = 0L,
    val availableDeviceBytes: Long = 0L
)
