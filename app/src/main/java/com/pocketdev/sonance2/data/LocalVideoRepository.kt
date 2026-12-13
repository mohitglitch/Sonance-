package com.pocketdev.sonance2.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Scans device MediaStore for local video files so users can play local videos
 * seamlessly inside Sonance's Video Mode.
 */
object LocalVideoRepository {

    private const val TAG = "LocalVideoRepository"

    private val _videos = MutableStateFlow<List<MusicTrack>>(emptyList())
    val videos: StateFlow<List<MusicTrack>> = _videos.asStateFlow()

    private val _hasPermission = MutableStateFlow(false)
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    fun requiredPermission(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    fun checkPermission(context: Context): Boolean {
        val granted = ContextCompat.checkSelfPermission(
            context,
            requiredPermission()
        ) == PackageManager.PERMISSION_GRANTED
        _hasPermission.value = granted
        return granted
    }

    suspend fun scanDeviceVideos(context: Context) {
        if (!checkPermission(context)) {
            _videos.value = emptyList()
            return
        }
        val scanned = withContext(Dispatchers.IO) {
            val results = mutableListOf<MusicTrack>()
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.TITLE,
                MediaStore.Video.Media.ARTIST,
                MediaStore.Video.Media.DURATION
            )
            val selection = "${MediaStore.Video.Media.DURATION} >= ?"
            val args = arrayOf("3000")
            val sort = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"

            try {
                context.contentResolver.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    args,
                    sort
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
                    val artistCol = cursor.getColumnIndex(MediaStore.Video.Media.ARTIST)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val title = cursor.getString(titleCol)?.trim().orEmpty()
                        if (title.isBlank()) continue
                        val artist = if (artistCol >= 0) {
                            cursor.getString(artistCol)?.trim()?.takeIf { it.isNotBlank() && it != "<unknown>" }
                                ?: "Local Video"
                        } else {
                            "Local Video"
                        }
                        val durMs = cursor.getLong(durCol).coerceAtLeast(0L)
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                            id
                        ).toString()
                        results.add(
                            MusicTrack(
                                videoId = "local_video_$id",
                                title = title,
                                artist = artist,
                                thumbnailUrl = uri,
                                duration = formatDuration(durMs),
                                streamPageUrl = "",
                                localUri = uri,
                                isVideoFile = true
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed scanning device videos: ${e.message}")
            }
            results
        }
        _videos.value = scanned
    }

    private fun formatDuration(ms: Long): String {
        val totalSec = ms / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) "$h:${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
        else "$m:${s.toString().padStart(2, '0')}"
    }
}
