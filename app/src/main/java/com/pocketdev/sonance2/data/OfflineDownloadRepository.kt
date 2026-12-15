package com.pocketdev.sonance2.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import android.util.Log
import com.pocketdev.sonance2.util.HapticManager
import com.pocketdev.sonance2.util.SonanceNotificationManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Manages real offline audio downloads into app-managed local storage (`filesDir/offline_audio/`).
 * Supports pause/resume via HTTP Range requests, cancellation, persistent manifest across restarts,
 * storage usage reporting, and searching Creative Commons / Public Domain tracks from Archive.org.
 *
 * Strictly enforces licensing boundaries: YouTube and Spotify streams are never extracted or saved.
 */
object OfflineDownloadRepository {

    private const val TAG = "OfflineDownloadRepo"
    private const val MANIFEST_FILE = "offline_downloads.json"
    private const val AUDIO_DIR = "offline_audio"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private var appContext: Context? = null
    private var audioDir: File? = null
    private var manifestFile: File? = null
    private val lock = Any()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val knownCatalogTracks = ConcurrentHashMap<String, DownloadableCatalogTrack>()

    private val _downloads = MutableStateFlow<List<OfflineDownloadItem>>(emptyList())
    val downloads: StateFlow<List<OfflineDownloadItem>> = _downloads.asStateFlow()

    private val _storageSummary = MutableStateFlow(StorageUsageSummary())
    val storageSummary: StateFlow<StorageUsageSummary> = _storageSummary.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            val app = context.applicationContext
            appContext = app
            val dir = File(app.filesDir, AUDIO_DIR).apply { if (!exists()) mkdirs() }
            audioDir = dir
            manifestFile = File(app.filesDir, MANIFEST_FILE)
            val loaded = loadLocked().map { item ->
                // Any in-flight downloads interrupted by process termination become PAUSED so user can resume
                if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED) {
                    val fileBytes = File(item.localFilePath).takeIf { it.exists() }?.length() ?: item.bytesDownloaded
                    item.copy(status = DownloadStatus.PAUSED, bytesDownloaded = fileBytes)
                } else {
                    item
                }
            }
            _downloads.value = loaded
            saveLocked(loaded)
        }
        refreshStorageSummary()
    }

    fun isProtectedStreamingTrack(track: MusicTrack): Boolean {
        if (track.isLocal) return false
        val page = track.streamPageUrl.trim().lowercase()
        if ("youtube.com" in page || "youtu.be" in page || "spotify.com" in page) return true
        if (track.videoId.startsWith("offline_") || track.videoId.startsWith("local_")) return false
        if (track.videoId.startsWith("archive_") && isPermittedDirectAudioUrl(track.streamPageUrl)) return false
        return !isPermittedDirectAudioUrl(track.streamPageUrl)
    }

    fun isPermittedDirectAudioUrl(url: String): Boolean {
        val clean = url.trim().lowercase()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) return false
        if ("youtube.com" in clean || "youtu.be" in clean || "googlevideo.com" in clean || "spotify.com" in clean) {
            return false
        }
        val path = clean.substringBefore('?')
        return "archive.org/download/" in clean ||
            path.endsWith(".mp3") ||
            path.endsWith(".flac") ||
            path.endsWith(".m4a") ||
            path.endsWith(".ogg") ||
            path.endsWith(".opus") ||
            path.endsWith(".wav")
    }

    fun evaluateTrackDownload(track: MusicTrack): TrackDownloadEligibility {
        val currentDownloads = _downloads.value
        val normalizedId = track.videoId.removePrefix("offline_")
        val existingCompleted = currentDownloads.firstOrNull { item ->
            item.status == DownloadStatus.COMPLETED && (
                item.id == track.videoId ||
                    item.id == normalizedId ||
                    (!track.localUri.isNullOrBlank() && track.localUri == "file://${item.localFilePath}") ||
                    (track.streamPageUrl.isNotBlank() && item.sourceUrl == track.streamPageUrl)
                )
        }
        if (existingCompleted != null) {
            return TrackDownloadEligibility.AlreadySavedOffline(existingCompleted)
        }

        if (track.isLocal) {
            return TrackDownloadEligibility.NotAvailable(
                reason = "This track is already stored locally on your device.",
                providerNote = "Device audio files do not need to be downloaded again."
            )
        }

        val page = track.streamPageUrl.trim().lowercase()
        if ("spotify.com" in page) {
            return TrackDownloadEligibility.NotAvailable(
                reason = "Not available for local download from Spotify.",
                providerNote = "Spotify only supports provider-managed offline playback inside the official Spotify app, which is separate from Sonance's app-managed local audio storage."
            )
        }

        if ("youtube.com" in page || "youtu.be" in page || isProtectedStreamingTrack(track)) {
            return TrackDownloadEligibility.NotAvailable(
                reason = "Not available for download from YouTube.",
                providerNote = "YouTube streams are playback-only and cannot be saved as local audio files. Provider-managed offline caching in official YouTube apps is distinct from Sonance's app-managed local audio files. Use Open-License (Archive.org) or permitted direct audio tracks for offline downloads."
            )
        }

        val catalogEntry = knownCatalogTracks[track.videoId]
        val downloadUrl = catalogEntry?.downloadUrl?.takeIf { it.isNotBlank() } ?: track.streamPageUrl.trim()
        if (!isPermittedDirectAudioUrl(downloadUrl)) {
            return TrackDownloadEligibility.NotAvailable(
                reason = "No downloadable audio file is available for this track.",
                providerNote = "Only sources that explicitly provide a permitted downloadable audio file can be saved offline."
            )
        }

        return TrackDownloadEligibility.Permitted(
            downloadId = track.videoId,
            sourceUrl = downloadUrl,
            licenseInfo = catalogEntry?.license ?: "Open / Permitted Direct Audio",
            mimeType = catalogEntry?.mimeType ?: "audio/mpeg",
            expectedSizeBytes = catalogEntry?.expectedSizeBytes ?: 0L
        )
    }

    fun resolveTrackDownloadState(
        track: MusicTrack,
        downloadsList: List<OfflineDownloadItem> = _downloads.value
    ): TrackDownloadUiState {
        val normalizedId = track.videoId.removePrefix("offline_")
        val activeOrSaved = downloadsList.firstOrNull { item ->
            item.id == track.videoId ||
                item.id == normalizedId ||
                (!track.localUri.isNullOrBlank() && track.localUri == "file://${item.localFilePath}") ||
                (track.streamPageUrl.isNotBlank() && item.sourceUrl == track.streamPageUrl)
        }

        if (activeOrSaved != null && activeOrSaved.status != DownloadStatus.CANCELLED) {
            return when (activeOrSaved.status) {
                DownloadStatus.COMPLETED -> TrackDownloadUiState(
                    actionState = TrackDownloadActionState.DOWNLOADED,
                    downloadId = activeOrSaved.id,
                    progressFraction = 1f,
                    bytesDownloaded = activeOrSaved.bytesDownloaded,
                    totalBytes = activeOrSaved.totalBytes,
                    licenseInfo = activeOrSaved.licenseInfo,
                    message = "Saved in Offline Music"
                )
                DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING -> TrackDownloadUiState(
                    actionState = TrackDownloadActionState.DOWNLOADING,
                    downloadId = activeOrSaved.id,
                    progressFraction = activeOrSaved.progressFraction,
                    bytesDownloaded = activeOrSaved.bytesDownloaded,
                    totalBytes = activeOrSaved.totalBytes,
                    licenseInfo = activeOrSaved.licenseInfo,
                    message = "Downloading..."
                )
                DownloadStatus.PAUSED -> TrackDownloadUiState(
                    actionState = TrackDownloadActionState.PAUSED,
                    downloadId = activeOrSaved.id,
                    progressFraction = activeOrSaved.progressFraction,
                    bytesDownloaded = activeOrSaved.bytesDownloaded,
                    totalBytes = activeOrSaved.totalBytes,
                    licenseInfo = activeOrSaved.licenseInfo,
                    message = "Download paused"
                )
                DownloadStatus.FAILED -> TrackDownloadUiState(
                    actionState = TrackDownloadActionState.FAILED,
                    downloadId = activeOrSaved.id,
                    progressFraction = activeOrSaved.progressFraction,
                    bytesDownloaded = activeOrSaved.bytesDownloaded,
                    totalBytes = activeOrSaved.totalBytes,
                    licenseInfo = activeOrSaved.licenseInfo,
                    message = activeOrSaved.errorMessage ?: "Download failed"
                )
                DownloadStatus.CANCELLED -> TrackDownloadUiState(actionState = TrackDownloadActionState.DOWNLOAD)
            }
        }

        return when (val eligibility = evaluateTrackDownload(track)) {
            is TrackDownloadEligibility.AlreadySavedOffline -> TrackDownloadUiState(
                actionState = TrackDownloadActionState.DOWNLOADED,
                downloadId = eligibility.item.id,
                progressFraction = 1f,
                bytesDownloaded = eligibility.item.bytesDownloaded,
                totalBytes = eligibility.item.totalBytes,
                licenseInfo = eligibility.item.licenseInfo,
                message = "Saved in Offline Music"
            )
            is TrackDownloadEligibility.Permitted -> TrackDownloadUiState(
                actionState = TrackDownloadActionState.DOWNLOAD,
                downloadId = eligibility.downloadId,
                totalBytes = eligibility.expectedSizeBytes,
                licenseInfo = eligibility.licenseInfo
            )
            is TrackDownloadEligibility.NotAvailable -> TrackDownloadUiState(
                actionState = TrackDownloadActionState.NOT_AVAILABLE,
                message = eligibility.reason,
                providerNote = eligibility.providerNote
            )
        }
    }

    fun requestTrackDownload(track: MusicTrack): Result<OfflineDownloadItem> {
        return when (val eligibility = evaluateTrackDownload(track)) {
            is TrackDownloadEligibility.AlreadySavedOffline -> Result.success(eligibility.item)
            is TrackDownloadEligibility.NotAvailable -> Result.failure(IllegalStateException(eligibility.reason))
            is TrackDownloadEligibility.Permitted -> {
                val started = startDownload(
                    id = eligibility.downloadId,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    genre = track.genre,
                    sourceUrl = eligibility.sourceUrl,
                    artworkUrl = track.thumbnailUrl,
                    durationText = track.duration,
                    licenseInfo = eligibility.licenseInfo,
                    expectedSizeBytes = eligibility.expectedSizeBytes
                )
                if (started != null) {
                    Result.success(started)
                } else {
                    Result.failure(IllegalStateException("Offline storage is unavailable or the file URL is invalid."))
                }
            }
        }
    }

    /**
     * Searches properly licensed Creative Commons / Public Domain audio on Internet Archive
     * and resolves real downloadable MP3/FLAC/OGG files.
     */
    suspend fun searchOpenLicenseMusic(query: String): Result<List<DownloadableCatalogTrack>> =
        withContext(Dispatchers.IO) {
            val clean = query.trim().ifBlank { "lofi ambient instrumental" }
            try {
                val searchUrl = "https://archive.org/advancedsearch.php".toHttpUrl().newBuilder()
                    .addQueryParameter("q", "($clean) AND mediatype:(audio)")
                    .addQueryParameter("fl[]", "identifier,title,creator,subject,licenseurl")
                    .addQueryParameter("rows", "15")
                    .addQueryParameter("page", "1")
                    .addQueryParameter("output", "json")
                    .build()

                val req = Request.Builder().url(searchUrl).get().build()
                val docs = downloadClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(IllegalStateException("Archive.org returned HTTP ${resp.code}"))
                    }
                    val root = JSONObject(resp.body?.string().orEmpty())
                    root.optJSONObject("response")?.optJSONArray("docs") ?: JSONArray()
                }

                val results = mutableListOf<DownloadableCatalogTrack>()
                for (i in 0 until docs.length()) {
                    if (results.size >= 8) break
                    val doc = docs.optJSONObject(i) ?: continue
                    val identifier = doc.optString("identifier", "").trim()
                    if (identifier.isBlank()) continue

                    val resolved = resolveArchiveMetadata(identifier, doc)
                    if (resolved != null) {
                        knownCatalogTracks[resolved.id] = resolved
                        results.add(resolved)
                    }
                }
                Result.success(results)
            } catch (e: Exception) {
                Log.w(TAG, "Open-license search failed", e)
                Result.failure(e)
            }
        }

    private fun resolveArchiveMetadata(identifier: String, doc: JSONObject): DownloadableCatalogTrack? {
        return try {
            val metaReq = Request.Builder()
                .url("https://archive.org/metadata/$identifier")
                .get()
                .build()
            downloadClient.newCall(metaReq).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                val files = json.optJSONArray("files") ?: return null
                val meta = json.optJSONObject("metadata")

                val formatCandidates = mutableListOf<Pair<Int, JSONObject>>()
                for (i in 0 until files.length()) {
                    val f = files.optJSONObject(i) ?: continue
                    val name = f.optString("name", "")
                    val lower = name.lowercase()
                    val rank = when {
                        lower.endsWith(".flac") -> 4
                        lower.endsWith(".m4a") -> 3
                        lower.endsWith(".mp3") -> 2
                        lower.endsWith(".ogg") -> 1
                        else -> -1
                    }
                    if (rank > 0) {
                        formatCandidates.add(rank to f)
                    }
                }

                if (formatCandidates.isEmpty()) return null

                val qualityPref = SettingsRepository.settings.value.downloadQuality
                val sortedByPref = when (qualityPref) {
                    StreamingQualityPref.LOSSLESS -> formatCandidates.sortedByDescending { it.first }
                    StreamingQualityPref.LOW, StreamingQualityPref.NORMAL -> formatCandidates.sortedBy { it.first }
                    else -> formatCandidates.sortedByDescending {
                        when (it.first) {
                            3 -> 4 // M4A preferred for High
                            2 -> 3 // MP3
                            4 -> 2 // FLAC
                            else -> 1
                        }
                    }
                }

                val chosen = sortedByPref.first().second
                val fileName = chosen.optString("name", "")
                if (fileName.isBlank()) return null

                val options = formatCandidates
                    .distinctBy { it.first }
                    .sortedByDescending { it.first }
                    .mapNotNull { (rank, obj) ->
                        val fn = obj.optString("name", "").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val enc = fn.split("/").joinToString("/") { Uri.encode(it) }
                        val url = "https://archive.org/download/$identifier/$enc"
                        val (label, ext, mime) = when (rank) {
                            4 -> Triple("FLAC (Lossless)", "flac", "audio/flac")
                            3 -> Triple("M4A (AAC)", "m4a", "audio/mp4")
                            2 -> Triple("MP3", "mp3", "audio/mpeg")
                            else -> Triple("OGG", "ogg", "audio/ogg")
                        }
                        DownloadFormatOption(
                            formatLabel = label,
                            extension = ext,
                            mimeType = mime,
                            downloadUrl = url,
                            sizeBytes = obj.optString("size", "").toLongOrNull() ?: 0L
                        )
                    }

                val title = chosen.optString("title", "").ifBlank {
                    meta?.optString("title", "").orEmpty().ifBlank { doc.optString("title", identifier) }
                }.trim()
                val artist = chosen.optString("artist", "").ifBlank {
                    meta?.optString("creator", "").orEmpty().ifBlank {
                        doc.optString("creator", "Open Archive Artist")
                    }
                }.trim()
                val album = chosen.optString("album", "").ifBlank {
                    meta?.optString("title", "").orEmpty()
                }.trim()
                val lengthSec = chosen.optString("length", "").toDoubleOrNull()?.toLong() ?: 0L
                val durationFormatted = if (lengthSec > 0L) {
                    "${lengthSec / 60}:${(lengthSec % 60).toString().padStart(2, '0')}"
                } else {
                    ""
                }
                val sizeBytes = chosen.optString("size", "").toLongOrNull() ?: 0L
                val encodedPath = fileName.split("/").joinToString("/") { Uri.encode(it) }
                val downloadUrl = "https://archive.org/download/$identifier/$encodedPath"
                val license = meta?.optString("licenseurl", "").orEmpty()
                    .ifBlank { doc.optString("licenseurl", "Public Domain / CC") }

                DownloadableCatalogTrack(
                    id = "archive_${identifier}_${fileName.hashCode()}",
                    title = title,
                    artist = artist.ifBlank { "Open Archive Artist" },
                    album = album,
                    genre = meta?.optString("subject", "")?.split(",")?.firstOrNull()?.trim().orEmpty(),
                    license = license,
                    durationText = durationFormatted,
                    downloadUrl = downloadUrl,
                    artworkUrl = "https://archive.org/services/img/$identifier",
                    mimeType = when {
                        fileName.endsWith(".flac", true) -> "audio/flac"
                        fileName.endsWith(".m4a", true) -> "audio/mp4"
                        fileName.endsWith(".ogg", true) -> "audio/ogg"
                        else -> "audio/mpeg"
                    },
                    expectedSizeBytes = sizeBytes,
                    formatOptions = options
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    fun startDownload(
        id: String = UUID.randomUUID().toString(),
        title: String,
        artist: String,
        album: String = "",
        genre: String = "",
        playlistName: String = "",
        sourceUrl: String,
        artworkUrl: String = "",
        durationText: String = "",
        licenseInfo: String = "Open / Permitted Audio",
        expectedSizeBytes: Long = 0L
    ): OfflineDownloadItem? {
        val dir = audioDir ?: return null
        val safeUrl = sourceUrl.trim()
        if (!safeUrl.startsWith("http://") && !safeUrl.startsWith("https://")) return null

        val cleanTitle = title.trim().ifBlank { "Offline Track" }
        val cleanArtist = artist.trim().ifBlank { "Unknown Artist" }
        val normalizedMetaKey = "${cleanTitle.lowercase()}::${cleanArtist.lowercase()}"

        val existing = _downloads.value.firstOrNull { item ->
            item.id == id ||
                item.sourceUrl == safeUrl ||
                (item.status == DownloadStatus.COMPLETED &&
                    "${item.title.trim().lowercase()}::${item.artist.trim().lowercase()}" == normalizedMetaKey &&
                    File(item.localFilePath).exists())
        }
        if (existing != null) {
            if (existing.status == DownloadStatus.COMPLETED ||
                existing.status == DownloadStatus.DOWNLOADING ||
                existing.status == DownloadStatus.QUEUED
            ) {
                return existing
            }
            if (existing.status == DownloadStatus.PAUSED ||
                existing.status == DownloadStatus.FAILED ||
                existing.status == DownloadStatus.CANCELLED
            ) {
                resumeDownload(existing.id)
                return existing
            }
        }

        val ext = guessExtension(safeUrl)
        val fileName = "${id.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.$ext"
        val destFile = File(dir, fileName)

        val item = OfflineDownloadItem(
            id = id,
            title = cleanTitle,
            artist = cleanArtist,
            album = album.trim(),
            genre = genre.trim(),
            playlistName = playlistName.trim(),
            sourceUrl = safeUrl,
            localFilePath = destFile.absolutePath,
            artworkUrl = artworkUrl,
            durationText = durationText,
            licenseInfo = licenseInfo,
            status = DownloadStatus.QUEUED,
            bytesDownloaded = 0L,
            totalBytes = expectedSizeBytes,
            formatLabel = ext.uppercase()
        )

        synchronized(lock) {
            _downloads.value = listOf(item) + _downloads.value
            saveLocked(_downloads.value)
        }
        launchDownloadJob(item)
        return item
    }

    fun downloadCatalogBatch(
        tracks: List<DownloadableCatalogTrack>,
        playlistName: String
    ) {
        tracks.forEach { t ->
            startDownload(
                id = t.id,
                title = t.title,
                artist = t.artist,
                album = t.album,
                genre = t.genre,
                playlistName = playlistName,
                sourceUrl = t.downloadUrl,
                artworkUrl = t.artworkUrl,
                durationText = t.durationText,
                licenseInfo = t.license,
                expectedSizeBytes = t.expectedSizeBytes
            )
        }
    }

    /**
     * Imports a user-chosen local audio document URI into app-managed offline storage.
     */
    suspend fun importLocalUriToOfflineStorage(
        context: Context,
        uri: Uri,
        playlistName: String = "Imported Offline"
    ): Result<OfflineDownloadItem> = withContext(Dispatchers.IO) {
        val dir = audioDir ?: return@withContext Result.failure(IllegalStateException("Storage uninitialized"))
        try {
            var displayName = "Offline Audio"
            var sizeBytes = 0L
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                    if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
                }
            }
            val id = UUID.randomUUID().toString()
            val ext = displayName.substringAfterLast('.', "mp3").lowercase()
            val destFile = File(dir, "$id.$ext")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext Result.failure(IllegalStateException("Could not open selected audio file"))

            val finalSize = destFile.length().takeIf { it > 0L } ?: sizeBytes
            val item = OfflineDownloadItem(
                id = id,
                title = displayName.substringBeforeLast('.'),
                artist = "Imported Audio",
                playlistName = playlistName,
                sourceUrl = uri.toString(),
                localFilePath = destFile.absolutePath,
                licenseInfo = "User-Imported Local File",
                status = DownloadStatus.COMPLETED,
                bytesDownloaded = finalSize,
                totalBytes = finalSize,
                completedAtMs = System.currentTimeMillis()
            )
            synchronized(lock) {
                _downloads.value = listOf(item) + _downloads.value
                saveLocked(_downloads.value)
            }
            refreshStorageSummary()
            Result.success(item)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun pauseDownload(id: String) {
        activeJobs.remove(id)?.cancel()
        updateItem(id) { item ->
            val currentBytes = File(item.localFilePath).takeIf { it.exists() }?.length() ?: item.bytesDownloaded
            if (item.status == DownloadStatus.COMPLETED) item
            else item.copy(status = DownloadStatus.PAUSED, bytesDownloaded = currentBytes)
        }
    }

    fun resumeDownload(id: String) {
        val item = _downloads.value.firstOrNull { it.id == id } ?: return
        if (item.status == DownloadStatus.COMPLETED || item.status == DownloadStatus.DOWNLOADING) return
        updateItem(id) { it.copy(status = DownloadStatus.QUEUED, errorMessage = null) }
        launchDownloadJob(item)
    }

    fun cancelDownload(id: String) {
        activeJobs.remove(id)?.cancel()
        val target = _downloads.value.firstOrNull { it.id == id } ?: return
        runCatching { File(target.localFilePath).delete() }
        updateItem(id) {
            it.copy(
                status = DownloadStatus.CANCELLED,
                bytesDownloaded = 0L,
                errorMessage = "Cancelled by user"
            )
        }
        refreshStorageSummary()
    }

    fun removeDownload(id: String) {
        activeJobs.remove(id)?.cancel()
        synchronized(lock) {
            val target = _downloads.value.firstOrNull { it.id == id }
            if (target != null) {
                runCatching { File(target.localFilePath).delete() }
            }
            val next = _downloads.value.filterNot { it.id == id }
            _downloads.value = next
            saveLocked(next)
        }
        refreshStorageSummary()
    }

    fun refreshStorageSummary() {
        val app = appContext ?: return
        val completed = _downloads.value.filter { it.status == DownloadStatus.COMPLETED }
        val appManagedBytes = completed.sumOf { item ->
            val f = File(item.localFilePath)
            if (f.exists()) f.length() else 0L
        }
        val cacheBytes = dirSizeBytes(app.cacheDir)
        val availableBytes = runCatching {
            val stat = StatFs(app.filesDir.absolutePath)
            stat.availableBytes
        }.getOrDefault(0L)

        _storageSummary.value = StorageUsageSummary(
            appManagedBytes = appManagedBytes,
            appManagedTrackCount = completed.size,
            streamCacheBytes = cacheBytes,
            availableDeviceBytes = availableBytes
        )
    }

    private fun launchDownloadJob(initialItem: OfflineDownloadItem) {
        activeJobs.remove(initialItem.id)?.cancel()
        val job = scope.launch {
            val destFile = File(initialItem.localFilePath)
            val partFile = File("${initialItem.localFilePath}.part")
            // Migrate any legacy partial bytes if present
            if (!partFile.exists() && destFile.exists() && initialItem.status != DownloadStatus.COMPLETED) {
                runCatching { destFile.renameTo(partFile) }
            }
            var existingBytes = if (partFile.exists()) partFile.length() else 0L
            updateItem(initialItem.id) {
                it.copy(status = DownloadStatus.DOWNLOADING, bytesDownloaded = existingBytes, errorMessage = null)
            }

            try {
                val reqBuilder = Request.Builder().url(initialItem.sourceUrl).get()
                if (existingBytes > 0L) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }

                downloadClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        throw IllegalStateException("Server returned HTTP ${resp.code}")
                    }
                    val respContentType = resp.header("Content-Type")?.lowercase().orEmpty()
                    if ("text/html" in respContentType || "application/json" in respContentType) {
                        throw IllegalStateException("Source did not return a downloadable audio file ($respContentType)")
                    }
                    val isResumed = resp.code == 206
                    if (!isResumed && existingBytes > 0L) {
                        existingBytes = 0L
                    }
                    val contentLength = resp.body?.contentLength() ?: -1L
                    val totalBytes = when {
                        isResumed && contentLength > 0L -> existingBytes + contentLength
                        contentLength > 0L -> contentLength
                        else -> initialItem.totalBytes
                    }

                    val bodyStream = resp.body?.byteStream()
                        ?: throw IllegalStateException("Empty download response")

                    // Write safely into temporary .part file first
                    RandomAccessFile(partFile, "rw").use { fileOut ->
                        if (isResumed) {
                            fileOut.seek(existingBytes)
                        } else {
                            fileOut.setLength(0L)
                        }
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = existingBytes
                        var lastUiPublish = System.currentTimeMillis()
                        var bytesSincePublish = 0L

                        bodyStream.use { input ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                fileOut.write(buffer, 0, read)
                                downloaded += read
                                bytesSincePublish += read
                                val now = System.currentTimeMillis()
                                val dt = now - lastUiPublish
                                if (dt >= 300L) {
                                    val speed = (bytesSincePublish * 1000L) / dt.coerceAtLeast(1L)
                                    lastUiPublish = now
                                    bytesSincePublish = 0L
                                    updateItem(initialItem.id) {
                                        it.copy(
                                            status = DownloadStatus.DOWNLOADING,
                                            bytesDownloaded = downloaded,
                                            totalBytes = totalBytes,
                                            speedBytesPerSec = speed
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val finalSize = partFile.length()
                    if (finalSize <= 1024L) {
                        runCatching { partFile.delete() }
                        throw IllegalStateException("Downloaded audio file was empty or incomplete")
                    }

                    // Verify playable audio BEFORE atomic promotion to final destination
                    val probed = probeDownloadedAudioMetadata(partFile)
                    if (!probed.isValidAudio) {
                        runCatching { partFile.delete() }
                        throw IllegalStateException("Downloaded file is not a valid playable audio file")
                    }

                    // Atomic move: .part -> final audio file
                    if (destFile.exists()) runCatching { destFile.delete() }
                    val promoted = partFile.renameTo(destFile) || runCatching {
                        partFile.copyTo(destFile, overwrite = true)
                        partFile.delete()
                        true
                    }.getOrDefault(false)
                    if (!promoted || !destFile.exists()) {
                        throw IllegalStateException("Could not finalize downloaded audio file on storage")
                    }

                    updateItem(initialItem.id) { cur ->
                        cur.copy(
                            title = cur.title.takeIf { it != "Offline Track" && it != "Offline Audio" }
                                ?: probed.title.ifBlank { cur.title },
                            artist = cur.artist.takeIf { it != "Unknown Artist" }
                                ?: probed.artist.ifBlank { cur.artist },
                            album = cur.album.ifBlank { probed.album },
                            durationText = cur.durationText.ifBlank { probed.durationText },
                            bitrateKbps = probed.bitrateKbps,
                            status = DownloadStatus.COMPLETED,
                            bytesDownloaded = finalSize,
                            totalBytes = if (totalBytes > 0L) totalBytes else finalSize,
                            speedBytesPerSec = 0L,
                            completedAtMs = System.currentTimeMillis(),
                            errorMessage = null
                        )
                    }
                    HapticManager.success()
                    appContext?.let { ctx ->
                        SonanceNotificationManager.notifyDownloadCompleted(
                            context = ctx,
                            downloadKey = initialItem.id,
                            title = "Download complete",
                            detail = "${initialItem.title} saved for offline playback"
                        )
                    }
                    // Non-blocking background sidecar lyrics fetch so Flow Lyrics works 100% offline
                    val completedTrack = _downloads.value.firstOrNull { it.id == initialItem.id }?.toMusicTrack()
                    if (completedTrack != null) {
                        scope.launch {
                            runCatching {
                                LyricsRepository.fetchAndSaveSidecarLyricsForDownload(
                                    track = completedTrack,
                                    audioFile = destFile
                                )
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                HapticManager.error()
                val partial = partFile.takeIf { it.exists() }?.length() ?: 0L
                updateItem(initialItem.id) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        bytesDownloaded = partial,
                        speedBytesPerSec = 0L,
                        errorMessage = e.localizedMessage ?: "Download failed"
                    )
                }
            } finally {
                activeJobs.remove(initialItem.id)
                refreshStorageSummary()
            }
        }
        activeJobs[initialItem.id] = job
    }

    private fun updateItem(id: String, transform: (OfflineDownloadItem) -> OfflineDownloadItem) {
        synchronized(lock) {
            val updated = _downloads.value.map { if (it.id == id) transform(it) else it }
            _downloads.value = updated
            saveLocked(updated)
        }
    }

    private fun dirSizeBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) total += f.length()
        }
        return total
    }

    private fun guessExtension(url: String): String {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".flac") -> "flac"
            path.endsWith(".m4a") -> "m4a"
            path.endsWith(".ogg") -> "ogg"
            path.endsWith(".opus") -> "opus"
            path.endsWith(".wav") -> "wav"
            else -> "mp3"
        }
    }

    private fun loadLocked(): List<OfflineDownloadItem> {
        val file = manifestFile ?: return emptyList()
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "")
                    val path = obj.optString("localFilePath", "")
                    if (id.isBlank() || path.isBlank()) continue
                    val status = runCatching {
                        DownloadStatus.valueOf(obj.optString("status", DownloadStatus.PAUSED.name))
                    }.getOrDefault(DownloadStatus.PAUSED)
                    if (status == DownloadStatus.COMPLETED && !File(path).exists()) {
                        continue
                    }
                    add(
                        OfflineDownloadItem(
                            id = id,
                            title = obj.optString("title", "Offline Track"),
                            artist = obj.optString("artist", "Unknown Artist"),
                            album = obj.optString("album", ""),
                            genre = obj.optString("genre", ""),
                            playlistName = obj.optString("playlistName", ""),
                            sourceUrl = obj.optString("sourceUrl", ""),
                            localFilePath = path,
                            artworkUrl = obj.optString("artworkUrl", ""),
                            durationText = obj.optString("durationText", ""),
                            licenseInfo = obj.optString("licenseInfo", "Licensed Audio"),
                            status = status,
                            bytesDownloaded = obj.optLong("bytesDownloaded", 0L),
                            totalBytes = obj.optLong("totalBytes", 0L),
                            formatLabel = obj.optString("formatLabel", guessExtension(path).uppercase()),
                            bitrateKbps = obj.optInt("bitrateKbps", 0),
                            createdAtMs = obj.optLong("createdAtMs", 0L),
                            completedAtMs = obj.optLong("completedAtMs", 0L),
                            errorMessage = obj.optString("errorMessage", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveLocked(list: List<OfflineDownloadItem>) {
        val file = manifestFile ?: return
        try {
            val arr = JSONArray()
            list.forEach { item ->
                arr.put(JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("artist", item.artist)
                    put("album", item.album)
                    put("genre", item.genre)
                    put("playlistName", item.playlistName)
                    put("sourceUrl", item.sourceUrl)
                    put("localFilePath", item.localFilePath)
                    put("artworkUrl", item.artworkUrl)
                    put("durationText", item.durationText)
                    put("licenseInfo", item.licenseInfo)
                    put("status", item.status.name)
                    put("bytesDownloaded", item.bytesDownloaded)
                    put("totalBytes", item.totalBytes)
                    put("formatLabel", item.formatLabel)
                    put("bitrateKbps", item.bitrateKbps)
                    put("createdAtMs", item.createdAtMs)
                    put("completedAtMs", item.completedAtMs)
                    put("errorMessage", item.errorMessage ?: "")
                })
            }
            file.writeText(arr.toString())
        } catch (_: Exception) {
        }
    }

    private data class ProbedAudioMetadata(
        val isValidAudio: Boolean,
        val title: String = "",
        val artist: String = "",
        val album: String = "",
        val durationText: String = "",
        val bitrateKbps: Int = 0
    )

    private fun probeDownloadedAudioMetadata(file: File): ProbedAudioMetadata {
        if (!file.exists() || file.length() <= 1024L) return ProbedAudioMetadata(false)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val valid = hasAudio.equals("yes", ignoreCase = true) || durMs > 0L
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim().orEmpty()
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim().orEmpty()
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim().orEmpty()
            val bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            val durStr = if (durMs > 0L) {
                val sec = durMs / 1000L
                "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"
            } else ""
            ProbedAudioMetadata(
                isValidAudio = valid,
                title = title,
                artist = artist,
                album = album,
                durationText = durStr,
                bitrateKbps = if (bitrateBps > 0) bitrateBps / 1000 else 0
            )
        } catch (_: Exception) {
            ProbedAudioMetadata(false)
        } finally {
            runCatching { retriever.release() }
        }
    }
}
