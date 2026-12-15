package com.pocketdev.sonance2.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import java.io.File

/**
 * Derives verified [AudioQualityInfo] strictly from real stream metadata, ExoPlayer decoded [Format],
 * and Android [MediaMetadataRetriever] for local files. Never invents bitrate, sample rate, or bit depth.
 */
object AudioQualityResolver {

    fun probeLocalFile(context: Context, uriString: String): StreamInfo {
        val retriever = MediaMetadataRetriever()
        var mimeType: String
        var bitrateKbps = 0
        var sampleRateHz: Int? = null
        var bitDepth: Int? = null
        var fileSizeBytes: Long? = null

        try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                val f = File(uri.path!!)
                if (f.exists()) fileSizeBytes = f.length()
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }

            mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?.takeIf { it.isNotBlank() }
                ?: guessMimeFromUri(uriString)

            val rawBitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull()
            if (rawBitrateBps != null && rawBitrateBps > 0) {
                bitrateKbps = (rawBitrateBps / 1000).coerceAtLeast(1)
            }

            val rawSampleRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                ?.toIntOrNull()
            if (rawSampleRate != null && rawSampleRate > 0) {
                sampleRateHz = rawSampleRate
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val rawBits = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)
                    ?.toIntOrNull()
                if (rawBits != null && rawBits > 0) {
                    bitDepth = rawBits
                }
            }
        } catch (_: Exception) {
            mimeType = guessMimeFromUri(uriString)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        return StreamInfo(
            audioUrl = uriString,
            mimeType = mimeType,
            bitrate = bitrateKbps,
            sampleRateHz = sampleRateHz,
            bitDepth = bitDepth,
            isLossless = detectLossless(mimeType, null),
            contentLengthBytes = fileSizeBytes
        )
    }

    @OptIn(UnstableApi::class)
    fun buildQualityInfo(
        track: MusicTrack,
        streamInfo: StreamInfo?,
        exoAudioFormat: Format?,
        selectedPref: StreamingQualityPref,
        networkLabel: String
    ): AudioQualityInfo {
        val rawMime = exoAudioFormat?.sampleMimeType?.takeIf { it.isNotBlank() }
            ?: streamInfo?.mimeType?.takeIf { it.isNotBlank() }
            ?: ""
        val codec = exoAudioFormat?.codecs?.takeIf { it.isNotBlank() }
            ?: streamInfo?.codec?.takeIf { it.isNotBlank() }

        val exoBitrateKbps = exoAudioFormat?.bitrate
            ?.takeIf { it != Format.NO_VALUE && it > 0 }
            ?.let { (it / 1000).coerceAtLeast(1) }
        val streamBitrateKbps = streamInfo?.bitrate?.takeIf { it > 0 }
        val bitrateKbps = exoBitrateKbps ?: streamBitrateKbps

        val sampleRateHz = exoAudioFormat?.sampleRate
            ?.takeIf { it != Format.NO_VALUE && it > 0 }
            ?: streamInfo?.sampleRateHz?.takeIf { it > 0 }
        val sampleRateKhz = sampleRateHz?.let { it / 1000f }

        val exoChannels = exoAudioFormat?.channelCount?.takeIf { it != Format.NO_VALUE && it > 0 }
        val channelCount = exoChannels ?: streamInfo?.channelCount

        val isLossless = streamInfo?.isLossless ?: detectLossless(rawMime, codec)

        val pcmBitDepth = when (exoAudioFormat?.pcmEncoding) {
            C.ENCODING_PCM_8BIT -> 8
            C.ENCODING_PCM_16BIT -> 16
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 32
            else -> null
        }
        val verifiedBitDepth = streamInfo?.bitDepth
            ?: if (isLossless == true) pcmBitDepth else null

        val formatLabel = formatDisplayLabel(rawMime, codec, streamInfo?.isHls == true)
        val tier = deriveQualityTier(
            isLossless = isLossless,
            bitrateKbps = bitrateKbps,
            sampleRateKhz = sampleRateKhz,
            bitDepth = verifiedBitDepth
        )

        val sourceLabel = when {
            track.videoId.startsWith("offline_") -> "App-Managed Offline Audio"
            track.isLocal -> "Local Device Audio"
            track.videoId.startsWith("archive_") || OfflineDownloadRepository.isPermittedDirectAudioUrl(track.streamPageUrl) ->
                "Open-License Audio Stream"
            else -> "YouTube Music Stream"
        }

        val measurementSource = when {
            exoBitrateKbps != null || (exoAudioFormat?.sampleRate != null && exoAudioFormat.sampleRate != Format.NO_VALUE) ->
                AudioMeasurementSource.MEASURED
            streamBitrateKbps != null || streamInfo?.sampleRateHz != null ->
                AudioMeasurementSource.REPORTED
            else -> AudioMeasurementSource.UNKNOWN
        }

        return AudioQualityInfo(
            formatLabel = formatLabel,
            mimeType = rawMime.ifBlank { "Unavailable" },
            codec = codec,
            bitrateKbps = bitrateKbps,
            sampleRateKhz = sampleRateKhz,
            bitDepth = verifiedBitDepth,
            channelCount = channelCount,
            isLossless = isLossless,
            qualityTier = tier,
            selectedPreference = selectedPref,
            networkLabel = if (track.isLocal) "Offline" else networkLabel,
            sourceLabel = sourceLabel,
            measurementSource = measurementSource
        )
    }

    private fun deriveQualityTier(
        isLossless: Boolean?,
        bitrateKbps: Int?,
        sampleRateKhz: Float?,
        bitDepth: Int?
    ): QualityTier {
        if (isLossless == true) {
            return if ((sampleRateKhz != null && sampleRateKhz > 48f) || (bitDepth != null && bitDepth > 16)) {
                QualityTier.HI_RES_LOSSLESS
            } else {
                QualityTier.LOSSLESS
            }
        }
        if (bitrateKbps == null) return QualityTier.UNAVAILABLE
        return when {
            bitrateKbps < 96 -> QualityTier.LOW
            bitrateKbps < 192 -> QualityTier.STANDARD
            else -> QualityTier.HIGH
        }
    }

    fun detectLossless(mimeType: String, codec: String?): Boolean? {
        val m = mimeType.lowercase()
        val c = codec?.lowercase().orEmpty()
        return when {
            "flac" in m || "flac" in c -> true
            "alac" in m || "alac" in c -> true
            "wav" in m || "pcm" in m || "aiff" in m -> true
            "mp4a" in c || "aac" in m || "mp4" in m || "m4a" in m -> false
            "opus" in c || "opus" in m || "vorbis" in c || "webm" in m || "ogg" in m -> false
            "mpeg" in m || "mp3" in m -> false
            "mpegurl" in m -> false
            else -> null
        }
    }

    private fun formatDisplayLabel(mimeType: String, codec: String?, isHls: Boolean): String {
        val m = mimeType.lowercase()
        val c = codec?.lowercase().orEmpty()
        return when {
            isHls || "mpegurl" in m -> "HLS"
            "flac" in m || "flac" in c -> "FLAC"
            "alac" in m || "alac" in c -> "ALAC"
            "wav" in m || "pcm" in m -> "WAV / PCM"
            "opus" in c || "opus" in m -> "WebM / Opus"
            "webm" in m -> "WebM Audio"
            "mp4" in m || "aac" in m || "mp4a" in c -> "M4A / AAC"
            "mpeg" in m || "mp3" in m -> "MP3"
            "ogg" in m -> "OGG"
            m == "audio/*" || m.isBlank() -> "Unavailable"
            else -> m.removePrefix("audio/").uppercase()
        }
    }

    private fun guessMimeFromUri(uri: String): String {
        val lower = uri.lowercase()
        return when {
            lower.endsWith(".flac") -> "audio/flac"
            lower.endsWith(".wav") -> "audio/wav"
            lower.endsWith(".m4a") -> "audio/mp4"
            lower.endsWith(".mp3") -> "audio/mpeg"
            lower.endsWith(".ogg") || lower.endsWith(".opus") -> "audio/ogg"
            lower.endsWith(".webm") -> "audio/webm"
            else -> "audio/*"
        }
    }
}
