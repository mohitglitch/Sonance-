package com.pocketdev.sonance2.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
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
 * Scans the device's MediaStore for local audio tracks so the user can browse,
 * queue, playlist, and play songs stored on their device.
 */
object LocalAudioRepository {

    private const val TAG = "LocalAudioRepository"
    private val ALBUM_ART_URI: Uri = Uri.parse("content://media/external/audio/albumart")

    private val _tracks = MutableStateFlow<List<MusicTrack>>(emptyList())
    val tracks: StateFlow<List<MusicTrack>> = _tracks.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _hasPermission = MutableStateFlow(false)
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun requiredPermission(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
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

    suspend fun scanDeviceSongs(context: Context) {
        if (!checkPermission(context)) {
            _tracks.value = emptyList()
            return
        }

        _isScanning.value = true
        _errorMessage.value = null

        val scanned = withContext(Dispatchers.IO) {
            val results = mutableListOf<MusicTrack>()
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.IS_MUSIC
            )

            val selection = "${MediaStore.Audio.Media.DURATION} >= ?"
            val selectionArgs = arrayOf("5000")
            val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

            try {
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    sortOrder
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                    val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val isMusicCol = cursor.getColumnIndex(MediaStore.Audio.Media.IS_MUSIC)

                    while (cursor.moveToNext()) {
                        if (isMusicCol >= 0 && cursor.getInt(isMusicCol) == 0) {
                            // Skip non-music system clips if flagged explicitly as non-music
                            continue
                        }
                        val id = cursor.getLong(idCol)
                        val title = cursor.getString(titleCol)?.trim().orEmpty()
                        if (title.isBlank()) continue

                        val rawArtist = cursor.getString(artistCol)?.trim().orEmpty()
                        val artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") {
                            "Unknown Artist"
                        } else {
                            rawArtist
                        }
                        val albumId = cursor.getLong(albumIdCol)
                        val durationMs = cursor.getLong(durationCol)

                        val contentUri = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            id
                        ).toString()
                        val artUri = if (albumId > 0L) {
                            ContentUris.withAppendedId(ALBUM_ART_URI, albumId).toString()
                        } else {
                            ""
                        }

                        results.add(
                            MusicTrack(
                                videoId = "local_$id",
                                title = title,
                                artist = artist,
                                thumbnailUrl = artUri,
                                duration = formatDurationMs(durationMs),
                                streamPageUrl = "",
                                localUri = contentUri
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to scan local audio library: ${e.message}", e)
                _errorMessage.value = "Could not read device songs: ${e.localizedMessage ?: "Unknown error"}"
            }
            results
        }

        _tracks.value = scanned
        _isScanning.value = false
    }

    private fun formatDurationMs(ms: Long): String {
        if (ms <= 0L) return ""
        val totalSec = ms / 1000L
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            "$hours:${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
        } else {
            "$mins:${secs.toString().padStart(2, '0')}"
        }
    }
}
