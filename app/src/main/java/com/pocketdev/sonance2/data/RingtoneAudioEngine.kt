package com.pocketdev.sonance2.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

data class AudioWaveformData(
    val durationMs: Long,
    val peaks: List<Float>,
    val sampleRate: Int,
    val channelCount: Int,
    val mimeType: String
)

data class ExportedRingtoneResult(
    val mediaStoreUri: Uri,
    val displayName: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val verifiedPlayable: Boolean = true
)

/**
 * Real local audio waveform decoder, deadlock-free MediaCodec trimmer/encoder,
 * post-export verifier, and Android Ringtone publisher.
 *
 * Strictly operates ONLY on eligible local audio files (`content://` or `file://`).
 * Never modifies the original source file and never processes DRM/online streaming URLs.
 */
object RingtoneAudioEngine {

    private const val TAG = "RingtoneAudioEngine"
    private const val WAVEFORM_BINS = 120
    private val exportInFlight = AtomicBoolean(false)

    fun isEligibleLocalTrack(track: MusicTrack): Boolean {
        val uriStr = track.localUri?.trim().orEmpty()
        if (!track.isLocal || track.isVideoFile || uriStr.isBlank()) return false
        val lower = uriStr.lowercase()
        return lower.startsWith("content://") || lower.startsWith("file://")
    }

    fun canWriteSystemSettings(context: Context): Boolean = Settings.System.canWrite(context)

    fun buildWriteSettingsPermissionIntent(context: Context): Intent {
        return Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun extractWaveform(
        context: Context,
        localUriString: String
    ): Result<AudioWaveformData> = withContext(Dispatchers.IO) {
        val uri = Uri.parse(localUriString)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            setExtractorSource(context, extractor, uri)
            val audioTrackIdx = findAudioTrackIndex(extractor)
                ?: return@withContext Result.failure(IllegalStateException("No audio track found in selected file."))
            extractor.selectTrack(audioTrackIdx)

            val format = extractor.getTrackFormat(audioTrackIdx)
            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: return@withContext Result.failure(IllegalStateException("Unsupported audio format."))
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else 0L

            if (durationUs <= 0L) {
                val retriever = MediaMetadataRetriever()
                try {
                    if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                        retriever.setDataSource(uri.path)
                    } else {
                        retriever.setDataSource(context, uri)
                    }
                    val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    durationUs = ms * 1000L
                } finally {
                    runCatching { retriever.release() }
                }
            }
            if (durationUs <= 0L) {
                return@withContext Result.failure(IllegalStateException("Could not determine audio duration."))
            }

            val binMax = FloatArray(WAVEFORM_BINS) { 0f }
            val stepUs = (durationUs / WAVEFORM_BINS).coerceAtLeast(50_000L)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            for (bin in 0 until WAVEFORM_BINS) {
                val targetUs = bin * stepUs
                extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec.flush()

                var framesRead = 0
                var maxAmp = 0
                while (framesRead < 6) {
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx) ?: break
                        val read = extractor.readSampleData(inBuf, 0)
                        if (read < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            break
                        } else {
                            codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                            extractor.advance()
                            framesRead++
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 8_000L)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortBuf = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val count = shortBuf.remaining()
                            val stride = (count / 64).coerceAtLeast(1)
                            var p = 0
                            while (p < count) {
                                val sample = abs(shortBuf.get(p).toInt())
                                if (sample > maxAmp) maxAmp = sample
                                p += stride
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (maxAmp > 0 && framesRead >= 2) break
                    }
                }
                binMax[bin] = (maxAmp / 32768f).coerceIn(0f, 1f)
            }

            val globalPeak = binMax.maxOrNull()?.takeIf { it > 0.01f } ?: 1f
            val normalized = binMax.map { ((it / globalPeak) * 0.92f + 0.08f).coerceIn(0.08f, 1f) }

            Result.success(
                AudioWaveformData(
                    durationMs = durationUs / 1000L,
                    peaks = normalized,
                    sampleRate = sampleRate,
                    channelCount = channels,
                    mimeType = mime
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Waveform extraction failed", e)
            Result.failure(IllegalStateException("Could not decode waveform: ${e.localizedMessage ?: e.javaClass.simpleName}"))
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /**
     * Trims `[startMs, endMs]` from a local audio file, verifies the resulting `.m4a` audio file
     * (existence, non-zero size, audio track & valid duration), publishes to MediaStore Ringtones,
     * and re-verifies the MediaStore URI before returning success.
     */
    suspend fun exportTrimmedRingtone(
        context: Context,
        localUriString: String,
        outputTitle: String,
        startMs: Long,
        endMs: Long,
        onProgress: suspend (Float) -> Unit = {}
    ): Result<ExportedRingtoneResult> = withContext(Dispatchers.IO) {
        if (!exportInFlight.compareAndSet(false, true)) {
            return@withContext Result.failure(IllegalStateException("An export is already in progress."))
        }
        val cleanName = outputTitle.trim()
            .replace(Regex("""[^a-zA-Z0-9 _-]"""), "")
            .ifBlank { "Sonance Ringtone" }
        val fileName = "${cleanName}_${System.currentTimeMillis() % 100000}.m4a"
        val tempFile = File(context.cacheDir, "trim_$fileName")

        try {
            if (endMs - startMs < 1_000L) {
                return@withContext Result.failure(IllegalArgumentException("Ringtone selection must be at least 1 second long."))
            }

            val uri = Uri.parse(localUriString)
            val requestedDurationMs = (endMs - startMs).coerceAtLeast(1_000L)
            val extractor = MediaExtractor()
            var isPlainAacLc = false
            val mime = try {
                setExtractorSource(context, extractor, uri)
                val idx = findAudioTrackIndex(extractor)
                    ?: return@withContext Result.failure(IllegalStateException("No audio track found in source file."))
                val fmt = extractor.getTrackFormat(idx)
                val detectedMime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                val sr = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0
                val profile = if (fmt.containsKey(MediaFormat.KEY_AAC_PROFILE)) fmt.getInteger(MediaFormat.KEY_AAC_PROFILE) else -1
                // Skip raw stream copy for HE-AAC / SBR (sampleRate < 32kHz or non-LC profile) which plays back at half speed when remuxed!
                isPlainAacLc = detectedMime.equals(MediaFormat.MIMETYPE_AUDIO_AAC, ignoreCase = true) &&
                    sr >= 32_000 &&
                    (profile == -1 || profile == MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                detectedMime
            } finally {
                extractor.release()
            }

            // 1. Try fast lossless stream remux ONLY for verified plain AAC-LC, and verify duration matches selection (rejects 2x slowdown remuxes)
            var verifiedDurationMs = 0L
            if (isPlainAacLc) {
                val remuxOk = runCatching {
                    trimAacStreamCopy(context, uri, tempFile, startMs * 1000L, endMs * 1000L, onProgress)
                    verifyLocalAudioFile(tempFile)
                }.getOrDefault(0L)
                if (remuxOk >= 800L && isExportDurationAccurate(remuxOk, requestedDurationMs)) {
                    verifiedDurationMs = remuxOk
                } else {
                    Log.w(TAG, "Stream copy remux duration mismatch (got ${remuxOk}ms vs expected ${requestedDurationMs}ms); transcoding cleanly to AAC-LC")
                    runCatching { tempFile.delete() }
                }
            }

            // 2. Full PCM decode -> normalized 16-bit PCM -> AAC-LC 192 kbps encode -> M4A mux (handles MP3/WAV/FLAC/OGG/HE-AAC/multi-channel)
            if (verifiedDurationMs < 800L) {
                trimAndTranscodeToAac(context, uri, tempFile, startMs * 1000L, endMs * 1000L, onProgress)
                verifiedDurationMs = verifyLocalAudioFile(tempFile)
            }

            if (verifiedDurationMs < 800L || !tempFile.exists() || tempFile.length() <= 1024L) {
                return@withContext Result.failure(
                    IllegalStateException("Trimmed audio verification failed: exported file was empty or unplayable.")
                )
            }

            // 3. Publish to MediaStore Ringtones & verify published URI playability
            val exportedUri = publishToRingtoneMediaStore(
                context = context,
                sourceM4a = tempFile,
                title = cleanName,
                fileName = fileName,
                durationMs = verifiedDurationMs
            ) ?: return@withContext Result.failure(IllegalStateException("Could not save ringtone to Android MediaStore."))

            val mediaStoreVerifiedMs = verifyMediaStoreRingtoneUri(context, exportedUri)
            if (mediaStoreVerifiedMs < 800L) {
                runCatching { context.contentResolver.delete(exportedUri, null, null) }
                return@withContext Result.failure(
                    IllegalStateException("Exported ringtone failed MediaStore verification and was discarded.")
                )
            }

            onProgress(1f)
            Result.success(
                ExportedRingtoneResult(
                    mediaStoreUri = exportedUri,
                    displayName = cleanName,
                    durationMs = mediaStoreVerifiedMs,
                    fileSizeBytes = tempFile.length(),
                    verifiedPlayable = true
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Ringtone export failed", e)
            Result.failure(IllegalStateException("Export failed: ${e.localizedMessage ?: e.javaClass.simpleName}"))
        } finally {
            runCatching { tempFile.delete() }
            exportInFlight.set(false)
        }
    }

    /**
     * Publishes an existing eligible local audio file (e.g. a downloaded offline song)
     * into MediaStore Ringtones and sets it as the default system ringtone.
     */
    suspend fun setLocalTrackAsRingtone(
        context: Context,
        track: MusicTrack
    ): Result<ExportedRingtoneResult> = withContext(Dispatchers.IO) {
        if (!isEligibleLocalTrack(track)) {
            return@withContext Result.failure(IllegalStateException("Only eligible local audio files can be set as a ringtone."))
        }
        if (!canWriteSystemSettings(context)) {
            return@withContext Result.failure(SecurityException("Modify System Settings permission is required."))
        }
        val uri = Uri.parse(track.localUri!!)
        val retriever = MediaMetadataRetriever()
        val durationMs = try {
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            runCatching { retriever.release() }
        }

        if (durationMs < 1_000L) {
            return@withContext Result.failure(IllegalStateException("Local audio file is too short or unreadable."))
        }

        // Export first 30 seconds (or full track if <= 30s) as verified M4A ringtone in MediaStore
        val exportRes = exportTrimmedRingtone(
            context = context,
            localUriString = track.localUri,
            outputTitle = track.title,
            startMs = 0L,
            endMs = minOf(durationMs, 30_000L)
        )
        val exported = exportRes.getOrElse { return@withContext Result.failure(it) }
        val setRes = setAsDefaultRingtone(context, exported.mediaStoreUri)
        if (setRes.isFailure) {
            return@withContext Result.failure(setRes.exceptionOrNull() ?: IllegalStateException("Could not set default ringtone."))
        }
        Result.success(exported)
    }

    fun setAsDefaultRingtone(context: Context, ringtoneUri: Uri): Result<Unit> {
        if (!canWriteSystemSettings(context)) {
            return Result.failure(SecurityException("Modify System Settings permission is required to set the default ringtone."))
        }
        return try {
            RingtoneManager.setActualDefaultRingtoneUri(
                context,
                RingtoneManager.TYPE_RINGTONE,
                ringtoneUri
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun verifyLocalAudioFile(file: File): Long {
        if (!file.exists() || file.length() <= 1024L) return 0L
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (hasAudio.equals("yes", ignoreCase = true) || durMs > 0L) durMs else 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun verifyMediaStoreRingtoneUri(context: Context, uri: Uri): Long {
        val afdSize = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
        }.getOrDefault(0L)
        if (afdSize in 0L..1024L) return 0L

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (hasAudio.equals("yes", ignoreCase = true) || durMs > 0L) durMs else 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private suspend fun trimAacStreamCopy(
        context: Context,
        uri: Uri,
        destFile: File,
        startUs: Long,
        endUs: Long,
        onProgress: suspend (Float) -> Unit
    ) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            setExtractorSource(context, extractor, uri)
            val trackIdx = findAudioTrackIndex(extractor)
                ?: throw IllegalStateException("No audio track")
            extractor.selectTrack(trackIdx)
            val format = extractor.getTrackFormat(trackIdx)

            muxer = MediaMuxer(destFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxTrack = muxer.addTrack(format)
            muxer.start()

            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val maxBuf = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(128 * 1024)
            } else 256 * 1024
            val buffer = ByteBuffer.allocate(maxBuf)
            val info = MediaCodec.BufferInfo()
            val spanUs = (endUs - startUs).coerceAtLeast(1L)
            var basePtsUs = -1L

            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val pts = extractor.sampleTime
                if (pts > endUs) break
                if (pts >= startUs) {
                    if (basePtsUs < 0L) basePtsUs = pts
                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = (pts - basePtsUs).coerceAtLeast(0L)
                    @Suppress("WrongConstant")
                    info.flags = extractor.sampleFlags
                    muxer.writeSampleData(muxTrack, buffer, info)
                    onProgress(((pts - startUs).toFloat() / spanUs.toFloat()).coerceIn(0f, 0.92f))
                }
                extractor.advance()
            }
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    /**
     * Verifies that the exported ringtone duration matches the requested trim range so speed/pitch
     * bugs (such as HE-AAC SBR half-speed remuxing or PCM bit-depth mismatch) are caught immediately.
     */
    internal fun isExportDurationAccurate(actualDurationMs: Long, expectedDurationMs: Long): Boolean {
        if (actualDurationMs < 800L || expectedDurationMs < 1_000L) return false
        val ratio = actualDurationMs.toDouble() / expectedDurationMs.toDouble()
        return ratio in 0.78..1.25
    }

    /**
     * Converts decoded PCM bytes of any Android [AudioFormat] encoding (16-bit, 8-bit, 24-bit packed,
     * 32-bit int, or 32-bit float) and any channel count into frame-aligned 16-bit signed little-endian
     * PCM (1 or 2 channels) required by Android's AAC MediaCodec encoder.
     *
     * This prevents the classic 2x slowdown / pitch-drop bug when decoders output PCM_FLOAT / 24-bit
     * or >2 channels into an AAC encoder expecting 16-bit mono/stereo PCM.
     */
    internal fun normalizePcmTo16Bit(
        rawBytes: ByteArray,
        pcmEncoding: Int,
        sourceChannels: Int
    ): Pair<ByteArray, Int> {
        val safeSrcChannels = sourceChannels.coerceAtLeast(1)
        val outChannels = safeSrcChannels.coerceAtMost(2)

        // Fast path: already 16-bit PCM and 1 or 2 channels
        if (pcmEncoding == AudioFormat.ENCODING_PCM_16BIT && safeSrcChannels == outChannels) {
            val frameBytes = 2 * outChannels
            val alignedLen = (rawBytes.size / frameBytes) * frameBytes
            val out = if (alignedLen == rawBytes.size) rawBytes else rawBytes.copyOf(alignedLen)
            return out to outChannels
        }

        val bytesPerSample = when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_16BIT -> 2
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 4
            else -> 2
        }
        val srcFrameBytes = bytesPerSample * safeSrcChannels
        if (srcFrameBytes <= 0 || rawBytes.size < srcFrameBytes) {
            return ByteArray(0) to outChannels
        }
        val frameCount = rawBytes.size / srcFrameBytes
        val outBytes = ByteArray(frameCount * outChannels * 2)
        val srcBuf = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)
        val dstBuf = ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN)

        fun readNormalizedSample(byteOffset: Int): Float = when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_8BIT -> {
                val unsigned = rawBytes[byteOffset].toInt() and 0xFF
                (unsigned - 128) / 128f
            }
            AudioFormat.ENCODING_PCM_16BIT -> {
                srcBuf.getShort(byteOffset) / 32768f
            }
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> {
                val b0 = rawBytes[byteOffset].toInt() and 0xFF
                val b1 = rawBytes[byteOffset + 1].toInt() and 0xFF
                val b2 = rawBytes[byteOffset + 2].toInt() // sign-extended MSB
                val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                sample24 / 8388608f
            }
            AudioFormat.ENCODING_PCM_32BIT -> {
                srcBuf.getInt(byteOffset) / 2147483648f
            }
            AudioFormat.ENCODING_PCM_FLOAT -> {
                srcBuf.getFloat(byteOffset)
            }
            else -> {
                srcBuf.getShort(byteOffset) / 32768f
            }
        }

        fun floatToPcm16(v: Float): Short {
            val clamped = v.coerceIn(-1f, 1f)
            return (clamped * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        }

        for (frame in 0 until frameCount) {
            val base = frame * srcFrameBytes
            if (outChannels == 1) {
                dstBuf.putShort(floatToPcm16(readNormalizedSample(base)))
            } else if (safeSrcChannels == 2) {
                dstBuf.putShort(floatToPcm16(readNormalizedSample(base)))
                dstBuf.putShort(floatToPcm16(readNormalizedSample(base + bytesPerSample)))
            } else {
                // Clean downmix for >2 channels (e.g., 5.1 surround -> stereo)
                var leftSum = 0f
                var rightSum = 0f
                var leftCount = 0
                var rightCount = 0
                for (ch in 0 until safeSrcChannels) {
                    val s = readNormalizedSample(base + ch * bytesPerSample)
                    if (ch % 2 == 0) {
                        leftSum += s
                        leftCount++
                    } else {
                        rightSum += s
                        rightCount++
                    }
                }
                dstBuf.putShort(floatToPcm16(if (leftCount > 0) leftSum / leftCount else 0f))
                dstBuf.putShort(floatToPcm16(if (rightCount > 0) rightSum / rightCount else 0f))
            }
        }
        return outBytes to outChannels
    }

    /**
     * Deadlock-free PCM decode -> normalized 16-bit PCM -> AAC-LC encode -> M4A mux pipeline.
     * Dynamically reads the decoder's actual output format (sample rate, channel count & PCM encoding)
     * and continuously drains encoder output inside the feed loop so hardware codecs never stall
     * and exported ringtones always preserve exact original playback speed and pitch.
     */
    private suspend fun trimAndTranscodeToAac(
        context: Context,
        uri: Uri,
        destFile: File,
        startUs: Long,
        endUs: Long,
        onProgress: suspend (Float) -> Unit
    ) {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            setExtractorSource(context, extractor, uri)
            val trackIdx = findAudioTrackIndex(extractor)
                ?: throw IllegalStateException("No audio track")
            extractor.selectTrack(trackIdx)
            val inputFormat = extractor.getTrackFormat(trackIdx)
            val inputMime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalStateException("Missing audio MIME type")

            var pcmSampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var srcChannels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            var encChannels = srcChannels.coerceIn(1, 2)
            var srcPcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            decoder = MediaCodec.createDecoderByType(inputMime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            fun syncDecoderOutputFormat() {
                runCatching {
                    val outFmt = decoder.outputFormat
                    if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        val sr = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (sr > 0) pcmSampleRate = sr
                    }
                    if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        val ch = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (ch > 0) {
                            srcChannels = ch
                            encChannels = ch.coerceIn(1, 2)
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        srcPcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }
                }
            }

            muxer = MediaMuxer(destFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var muxTrackIdx = -1

            fun ensureEncoderStarted(): MediaCodec {
                encoder?.let { return it }
                // Always query the decoder's live output format right before configuring encoder
                syncDecoderOutputFormat()
                val encFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, pcmSampleRate, encChannels).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
                }
                val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                enc.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                enc.start()
                encoder = enc
                return enc
            }

            val encInfo = MediaCodec.BufferInfo()
            var encoderDone = false

            fun drainEncoderOnce(enc: MediaCodec): Boolean {
                var drainedAny = false
                while (true) {
                    val encOutIdx = enc.dequeueOutputBuffer(encInfo, 2_000L)
                    when {
                        encOutIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                        encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                muxTrackIdx = muxer.addTrack(enc.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                            drainedAny = true
                        }
                        encOutIdx >= 0 -> {
                            drainedAny = true
                            val encOutBuf = enc.getOutputBuffer(encOutIdx)
                            val isConfig = (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (encOutBuf != null && encInfo.size > 0 && !isConfig && muxerStarted) {
                                encOutBuf.position(encInfo.offset)
                                encOutBuf.limit(encInfo.offset + encInfo.size)
                                muxer.writeSampleData(muxTrackIdx, encOutBuf, encInfo)
                            }
                            val isEos = (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            enc.releaseOutputBuffer(encOutIdx, false)
                            if (isEos) {
                                encoderDone = true
                                break
                            }
                        }
                        else -> break
                    }
                }
                return drainedAny
            }

            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val decInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var decoderDone = false
            var encoderEosQueued = false
            var encodedFramesTotal = 0L
            val spanUs = (endUs - startUs).coerceAtLeast(1L)
            var stallIterations = 0

            while (!encoderDone && stallIterations < 1200) {
                var progressed = false

                // 1. Feed compressed samples -> decoder
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(4_000L)
                    if (inIdx >= 0) {
                        progressed = true
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        val pts = extractor.sampleTime
                        if (sampleSize < 0 || pts > endUs) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                            extractor.advance()
                        }
                    }
                }

                // 2. Drain decoder PCM -> normalize to 16-bit -> feed encoder (while draining encoder!)
                if (!decoderDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decInfo, 4_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            progressed = true
                            syncDecoderOutputFormat()
                        }
                        outIdx >= 0 -> {
                            progressed = true
                            val outBuf = decoder.getOutputBuffer(outIdx)
                            val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            if (outBuf != null && decInfo.size > 0 && decInfo.presentationTimeUs in startUs..endUs) {
                                val enc = ensureEncoderStarted()
                                val rawPcmBytes = ByteArray(decInfo.size)
                                outBuf.position(decInfo.offset)
                                outBuf.get(rawPcmBytes)

                                val (pcmBytes, outCh) = normalizePcmTo16Bit(rawPcmBytes, srcPcmEncoding, srcChannels)
                                val frameBytes = 2 * outCh

                                var offset = 0
                                var feedTries = 0
                                while (offset + frameBytes <= pcmBytes.size && feedTries < 400) {
                                    feedTries++
                                    // Always drain encoder output BEFORE trying to queue more input (prevents deadlock!)
                                    drainEncoderOnce(enc)
                                    val encInIdx = enc.dequeueInputBuffer(4_000L)
                                    if (encInIdx >= 0) {
                                        val encInBuf = enc.getInputBuffer(encInIdx)!!
                                        val maxChunk = minOf(encInBuf.capacity(), pcmBytes.size - offset)
                                        // Always align chunk to an exact whole 16-bit PCM frame
                                        val chunk = (maxChunk / frameBytes) * frameBytes
                                        if (chunk <= 0) break
                                        encInBuf.clear()
                                        encInBuf.put(pcmBytes, offset, chunk)
                                        val ptsUs = (encodedFramesTotal * 1_000_000L) / pcmSampleRate.toLong()
                                        enc.queueInputBuffer(encInIdx, 0, chunk, ptsUs, 0)
                                        encodedFramesTotal += chunk / frameBytes.toLong()
                                        offset += chunk
                                        feedTries = 0
                                    }
                                }
                                onProgress(((decInfo.presentationTimeUs - startUs).toFloat() / spanUs.toFloat()).coerceIn(0f, 0.92f))
                            }
                            decoder.releaseOutputBuffer(outIdx, false)
                            if (isEos) decoderDone = true
                        }
                    }
                }

                // 3. Queue encoder EOS once decoder finishes
                if (decoderDone && !encoderEosQueued) {
                    val enc = encoder
                    if (enc == null) {
                        // No PCM samples fell in range
                        break
                    }
                    drainEncoderOnce(enc)
                    val encInIdx = enc.dequeueInputBuffer(4_000L)
                    if (encInIdx >= 0) {
                        progressed = true
                        val ptsUs = (encodedFramesTotal * 1_000_000L) / pcmSampleRate.toLong()
                        enc.queueInputBuffer(encInIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        encoderEosQueued = true
                    }
                }

                // 4. Drain encoder output -> muxer
                encoder?.let { enc ->
                    if (drainEncoderOnce(enc)) progressed = true
                }

                if (progressed) stallIterations = 0 else stallIterations++
            }
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun publishToRingtoneMediaStore(
        context: Context,
        sourceM4a: File,
        title: String,
        fileName: String,
        durationMs: Long
    ): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.TITLE, title)
            put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
            put(MediaStore.Audio.Media.DURATION, durationMs)
            put(MediaStore.Audio.Media.IS_RINGTONE, true)
            put(MediaStore.Audio.Media.IS_MUSIC, false)
            put(MediaStore.Audio.Media.IS_NOTIFICATION, false)
            put(MediaStore.Audio.Media.IS_ALARM, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_RINGTONES)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        val wroteOk = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                sourceM4a.inputStream().use { input -> input.copyTo(out) }
            } != null
        }.getOrDefault(false)

        if (!wroteOk) {
            runCatching { resolver.delete(uri, null, null) }
            return null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val ready = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            resolver.update(uri, ready, null, null)
        }
        return uri
    }

    private fun setExtractorSource(context: Context, extractor: MediaExtractor, uri: Uri) {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            extractor.setDataSource(uri.path!!)
        } else {
            extractor.setDataSource(context, uri, null)
        }
    }

    private fun findAudioTrackIndex(extractor: MediaExtractor): Int? {
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("audio/")) return i
        }
        return null
    }
}
