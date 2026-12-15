package com.pocketdev.sonance2.data

import org.json.JSONArray
import org.json.JSONObject

data class MusicTrack(
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val duration: String = "",
    val streamPageUrl: String = if (videoId.startsWith("local_")) "" else "https://www.youtube.com/watch?v=$videoId",
    val localUri: String? = null,
    val album: String = "",
    val genre: String = "",
    val isVideoFile: Boolean = false
) {
    val isLocal: Boolean get() = !localUri.isNullOrBlank()

    fun toJson(): JSONObject = JSONObject().apply {
        put("videoId", videoId)
        put("title", title)
        put("artist", artist)
        put("thumbnailUrl", thumbnailUrl)
        put("duration", duration)
        put("streamPageUrl", streamPageUrl)
        if (localUri != null) put("localUri", localUri)
        if (album.isNotBlank()) put("album", album)
        if (genre.isNotBlank()) put("genre", genre)
        if (isVideoFile) put("isVideoFile", true)
    }

    companion object {
        fun fromJson(obj: JSONObject): MusicTrack? {
            val videoId = obj.optString("videoId", "")
            val title = obj.optString("title", "")
            if (videoId.isBlank() || title.isBlank()) return null
            val localUri = obj.optString("localUri", "").takeIf { it.isNotBlank() }
            val defaultPageUrl = if (localUri != null || videoId.startsWith("local_")) {
                ""
            } else {
                "https://www.youtube.com/watch?v=$videoId"
            }
            return MusicTrack(
                videoId = videoId,
                title = title,
                artist = obj.optString("artist", "Unknown Artist"),
                thumbnailUrl = obj.optString("thumbnailUrl", ""),
                duration = obj.optString("duration", ""),
                streamPageUrl = obj.optString("streamPageUrl", defaultPageUrl),
                localUri = localUri,
                album = obj.optString("album", ""),
                genre = obj.optString("genre", ""),
                isVideoFile = obj.optBoolean("isVideoFile", false)
            )
        }

        fun listToJson(tracks: List<MusicTrack>): String {
            val arr = JSONArray()
            tracks.forEach { arr.put(it.toJson()) }
            return arr.toString()
        }

        fun listFromJson(raw: String): List<MusicTrack> {
            return try {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { obj ->
                            fromJson(obj)?.let { add(it) }
                        }
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

enum class QualityTier(val label: String) {
    LOW("Low Quality"),
    STANDARD("Standard Quality"),
    HIGH("High Quality"),
    LOSSLESS("Lossless"),
    HI_RES_LOSSLESS("Hi-Res Lossless"),
    UNAVAILABLE("Quality Unavailable")
}

enum class AudioMeasurementSource(val label: String) {
    MEASURED("Measured from decoder"),
    REPORTED("Reported by stream/file"),
    ESTIMATED("Estimated"),
    UNKNOWN("Unverified")
}

data class AudioQualityInfo(
    val formatLabel: String,
    val mimeType: String,
    val codec: String? = null,
    val bitrateKbps: Int? = null,
    val sampleRateKhz: Float? = null,
    val bitDepth: Int? = null,
    val channelCount: Int? = null,
    val isLossless: Boolean? = null,
    val qualityTier: QualityTier = QualityTier.UNAVAILABLE,
    val selectedPreference: StreamingQualityPref = StreamingQualityPref.AUTOMATIC,
    val networkLabel: String = "",
    val sourceLabel: String = "",
    val measurementSource: AudioMeasurementSource = AudioMeasurementSource.UNKNOWN,
    val higherQualityAvailable: Boolean = false
) {
    fun shortBadgeText(): String {
        val parts = mutableListOf<String>()
        if (formatLabel.isNotBlank() && formatLabel != "Unavailable") {
            parts.add(formatLabel)
        } else if (qualityTier != QualityTier.UNAVAILABLE) {
            parts.add(qualityTier.label)
        } else {
            return "Audio • Metadata unavailable"
        }
        bitrateKbps?.let { parts.add("$it kbps") }
        if (isLossless == true) {
            bitDepth?.let { parts.add("${it}-bit") }
            sampleRateKhz?.let { sr ->
                val formatted = if (sr % 1f == 0f) "${sr.toInt()} kHz" else String.format("%.1f kHz", sr)
                parts.add(formatted)
            }
        }
        return parts.joinToString(" · ")
    }
}

data class StreamInfo(
    val audioUrl: String,
    val mimeType: String,
    val bitrate: Int,
    val userAgent: String = "",
    val isHls: Boolean = false,
    val codec: String? = null,
    val sampleRateHz: Int? = null,
    val bitDepth: Int? = null,
    val channelCount: Int? = null,
    val isLossless: Boolean? = null,
    val contentLengthBytes: Long? = null,
    val verifiedReachable: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("audioUrl", audioUrl)
        put("mimeType", mimeType)
        put("bitrate", bitrate)
        put("userAgent", userAgent)
        put("isHls", isHls)
        put("verifiedReachable", verifiedReachable)
        if (!codec.isNullOrBlank()) put("codec", codec)
        if (sampleRateHz != null) put("sampleRateHz", sampleRateHz)
        if (bitDepth != null) put("bitDepth", bitDepth)
        if (channelCount != null) put("channelCount", channelCount)
        if (isLossless != null) put("isLossless", isLossless)
        if (contentLengthBytes != null) put("contentLengthBytes", contentLengthBytes)
    }

    companion object {
        fun fromJson(raw: String): StreamInfo? {
            return try {
                val obj = JSONObject(raw)
                val url = obj.optString("audioUrl", "")
                if (url.isBlank()) null
                else StreamInfo(
                    audioUrl = url,
                    mimeType = obj.optString("mimeType", ""),
                    bitrate = obj.optInt("bitrate", 0),
                    userAgent = obj.optString("userAgent", ""),
                    isHls = obj.optBoolean("isHls", false),
                    codec = obj.optString("codec", "").takeIf { it.isNotBlank() },
                    sampleRateHz = obj.optInt("sampleRateHz", -1).takeIf { it > 0 },
                    bitDepth = obj.optInt("bitDepth", -1).takeIf { it > 0 },
                    channelCount = obj.optInt("channelCount", -1).takeIf { it > 0 },
                    isLossless = if (obj.has("isLossless")) obj.optBoolean("isLossless") else null,
                    contentLengthBytes = obj.optLong("contentLengthBytes", -1L).takeIf { it > 0L },
                    verifiedReachable = obj.optBoolean("verifiedReachable", false)
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

enum class StreamFailureReason {
    AGE_RESTRICTED,
    BOT_CHECK,
    SIGN_IN_REQUIRED,
    REGION_RESTRICTED,
    PREMIUM_REQUIRED,
    UNAVAILABLE,
    NETWORK,
    UNKNOWN
}

sealed class StreamFetchResult {
    data class Success(val candidates: List<StreamInfo>) : StreamFetchResult()
    data class Failure(
        val errorMessage: String,
        val reason: StreamFailureReason = StreamFailureReason.UNKNOWN,
        val isRetryable: Boolean = true,
        val supportsAlternatives: Boolean = true,
        val technicalDetail: String = errorMessage
    ) : StreamFetchResult()
}

sealed class YouTubeSearchResult {
    data class Success(val tracks: List<MusicTrack>) : YouTubeSearchResult()
    data class Failure(val errorMessage: String) : YouTubeSearchResult()
}

data class VideoStreamOption(
    val url: String,
    val resolutionLabel: String,
    val height: Int,
    val mimeType: String,
    val isHls: Boolean = false,
    val userAgent: String = ""
)

data class SubtitleTrackOption(
    val url: String,
    val languageCode: String,
    val displayName: String,
    val mimeType: String
)

data class VideoOptionsResult(
    val available: Boolean,
    val streams: List<VideoStreamOption> = emptyList(),
    val subtitles: List<SubtitleTrackOption> = emptyList(),
    val unavailableReason: String? = null
)
