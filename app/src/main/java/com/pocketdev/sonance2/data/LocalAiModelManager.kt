package com.pocketdev.sonance2.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.ladenthin.llama.GgufInspector
import net.ladenthin.llama.LlamaModel
import net.ladenthin.llama.callback.CancellationToken
import net.ladenthin.llama.parameters.InferenceParameters
import net.ladenthin.llama.parameters.ModelParameters
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class LocalModelSpec(
    val id: String,
    val displayName: String,
    val quantization: String,
    val fileName: String,
    val downloadUrl: String,
    val sourceRepo: String,
    val license: String,
    val expectedSizeBytes: Long,
    val expectedSha256: String,
    val minTotalRamGb: Double,
    val minAvailableRamMb: Long,
    val recommended: Boolean = false
)

enum class LocalAiStatus(val label: String) {
    MODEL_NOT_INSTALLED("Model not installed"),
    MODEL_DOWNLOAD_AVAILABLE("Model download available"),
    DOWNLOADING("Downloading"),
    VERIFYING("Verifying model"),
    VERIFICATION_FAILED("Model verification failed"),
    LOADING("Loading"),
    AI_READY("AI ready"),
    DEVICE_RESOURCES_INSUFFICIENT("Device resources insufficient"),
    MODEL_UNAVAILABLE("Model unavailable")
}

data class LocalAiUiState(
    val status: LocalAiStatus = LocalAiStatus.MODEL_NOT_INSTALLED,
    val selectedVariant: LocalModelSpec = LocalAiModelManager.DEFAULT_VARIANT,
    val isModelInstalled: Boolean = false,
    val isModelLoadedInRam: Boolean = false,
    val installedSizeBytes: Long = 0L,
    val availableStorageBytes: Long = 0L,
    val totalRamBytes: Long = 0L,
    val availableRamBytes: Long = 0L,
    val deviceSupported: Boolean = true,
    val deviceCompatibilityNote: String = "",
    val downloadBytesDone: Long = 0L,
    val downloadTotalBytes: Long = 0L,
    val downloadSpeedBytesPerSec: Long = 0L,
    val statusDetail: String = "",
    val lastError: String? = null,
    val verifiedArchitecture: String? = null
) {
    val downloadProgress: Float
        get() = if (downloadTotalBytes > 0L) {
            (downloadBytesDone.toFloat() / downloadTotalBytes.toFloat()).coerceIn(0f, 1f)
        } else 0f

    val remainingBytes: Long
        get() = (downloadTotalBytes - downloadBytesDone).coerceAtLeast(0L)
}

/**
 * Manages optional on-device Local AI powered by Qwen3-1.7B GGUF via llama.cpp (`net.ladenthin:llama-android`).
 *
 * CRITICAL INVARIANTS:
 * - NEVER downloads any model automatically (not on install, not on screen open, not on engine selection).
 * - Only downloads when the user explicitly clicks "Download and Install".
 * - Stores verified GGUF files in app-private storage (`filesDir/ai_models/`).
 * - Verifies downloaded file size, SHA-256 checksum, and GGUF header metadata via [GgufInspector].
 * - Lazy-loads into native memory only when inference is requested and unloads on idle, manual unload, or low memory.
 * - Gracefully handles low-RAM or unsupported ABI devices without crashing.
 */
object LocalAiModelManager {

    private const val TAG = "LocalAiModelManager"
    private const val MODEL_DIR = "ai_models"
    private const val IDLE_UNLOAD_MS = 5 * 60 * 1000L

    val AVAILABLE_VARIANTS: List<LocalModelSpec> = listOf(
        LocalModelSpec(
            id = "qwen3_1_7b_q4_k_m",
            displayName = "Qwen3-1.7B-Instruct (Q4_K_M)",
            quantization = "Q4_K_M (4-bit K-quant)",
            fileName = "Qwen3-1.7B-Q4_K_M.gguf",
            downloadUrl = "https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf",
            sourceRepo = "unsloth/Qwen3-1.7B-GGUF (from Qwen/Qwen3-1.7B)",
            license = "Apache 2.0",
            expectedSizeBytes = 1_107_409_472L,
            expectedSha256 = "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897",
            minTotalRamGb = 3.5,
            minAvailableRamMb = 1400L,
            recommended = true
        ),
        LocalModelSpec(
            id = "qwen3_1_7b_q8_0",
            displayName = "Qwen3-1.7B-Instruct (Official Q8_0)",
            quantization = "Q8_0 (8-bit high precision)",
            fileName = "Qwen3-1.7B-Q8_0.gguf",
            downloadUrl = "https://huggingface.co/Qwen/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q8_0.gguf",
            sourceRepo = "Qwen/Qwen3-1.7B-GGUF (Official Qwen)",
            license = "Apache 2.0",
            expectedSizeBytes = 1_834_426_016L,
            expectedSha256 = "061b54daade076b5d3362dac252678d17da8c68f07560be70818cace6590cb1a",
            minTotalRamGb = 5.5,
            minAvailableRamMb = 2300L,
            recommended = false
        )
    )

    val DEFAULT_VARIANT: LocalModelSpec = AVAILABLE_VARIANTS.first()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inferenceMutex = Mutex()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private var appContext: Context? = null
    private var modelDir: File? = null
    private var downloadJob: Job? = null
    private var idleUnloadJob: Job? = null

    @Volatile
    private var loadedModel: LlamaModel? = null

    @Volatile
    private var loadedVariantId: String? = null

    @Volatile
    private var activeCancelToken: CancellationToken? = null

    private val _state = MutableStateFlow(LocalAiUiState())
    val state: StateFlow<LocalAiUiState> = _state.asStateFlow()

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        val dir = File(app.filesDir, MODEL_DIR).apply { if (!exists()) mkdirs() }
        modelDir = dir
        refreshDeviceAndModelState()
    }

    fun selectVariant(variantId: String) {
        val spec = AVAILABLE_VARIANTS.firstOrNull { it.id == variantId } ?: DEFAULT_VARIANT
        SettingsRepository.setLocalAiVariantId(spec.id)
        if (loadedVariantId != null && loadedVariantId != spec.id) {
            unloadModel()
        }
        refreshDeviceAndModelState(spec)
    }

    fun refreshDeviceAndModelState(variantOverride: LocalModelSpec? = null) {
        val ctx = appContext ?: return
        val dir = modelDir ?: return
        val variantId = variantOverride?.id ?: SettingsRepository.settings.value.localAiVariantId
        val spec = variantOverride
            ?: AVAILABLE_VARIANTS.firstOrNull { it.id == variantId }
            ?: DEFAULT_VARIANT

        val supportedAbis = Build.SUPPORTED_ABIS.toList()
        val hasSupportedAbi = supportedAbis.any { it == "arm64-v8a" || it == "x86_64" }

        val memInfo = ActivityManager.MemoryInfo()
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        am?.getMemoryInfo(memInfo)
        val totalRam = memInfo.totalMem
        val availRam = memInfo.availMem
        val totalRamGb = totalRam / (1024.0 * 1024.0 * 1024.0)

        val availStorage = runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(0L)

        val modelFile = File(dir, spec.fileName)
        val installed = modelFile.exists() && modelFile.length() == spec.expectedSizeBytes
        val partialFile = File(dir, "${spec.fileName}.part")
        val partialBytes = if (partialFile.exists()) partialFile.length() else 0L

        val deviceSupported = hasSupportedAbi && totalRamGb >= spec.minTotalRamGb
        val compatNote = when {
            !hasSupportedAbi -> "Unsupported CPU architecture (${supportedAbis.joinToString()}). Requires 64-bit arm64-v8a or x86_64."
            totalRamGb < spec.minTotalRamGb -> "Device has ${"%.1f".format(totalRamGb)} GB RAM; ${spec.displayName} requires at least ${"%.1f".format(spec.minTotalRamGb)} GB RAM. Use Cloud AI (OpenRouter) or Catalog Fallback."
            memInfo.lowMemory -> "Device is currently under low memory pressure. Close background apps or use Cloud AI / Catalog Fallback."
            else -> "64-bit CPU (${supportedAbis.firstOrNull() ?: "arm64-v8a"}) • ${"%.1f".format(totalRamGb)} GB RAM"
        }

        val currentStatus = _state.value.status
        val nextStatus = when {
            currentStatus == LocalAiStatus.DOWNLOADING ||
                currentStatus == LocalAiStatus.VERIFYING ||
                currentStatus == LocalAiStatus.LOADING -> currentStatus
            !deviceSupported -> LocalAiStatus.DEVICE_RESOURCES_INSUFFICIENT
            installed && loadedModel != null && loadedVariantId == spec.id -> LocalAiStatus.AI_READY
            installed -> LocalAiStatus.AI_READY
            availStorage < (spec.expectedSizeBytes + 250_000_000L) -> LocalAiStatus.DEVICE_RESOURCES_INSUFFICIENT
            else -> LocalAiStatus.MODEL_DOWNLOAD_AVAILABLE
        }

        val detail = when (nextStatus) {
            LocalAiStatus.AI_READY -> if (loadedModel != null && loadedVariantId == spec.id) {
                "${spec.displayName} loaded in memory and ready offline."
            } else {
                "${spec.displayName} installed (${formatBytes(modelFile.length())}) • Ready offline (loads on demand)."
            }
            LocalAiStatus.MODEL_DOWNLOAD_AVAILABLE -> "Optional manual install (${formatBytes(spec.expectedSizeBytes)}). No automatic downloads."
            LocalAiStatus.DEVICE_RESOURCES_INSUFFICIENT -> if (!deviceSupported) compatNote else {
                "Need ${formatBytes(spec.expectedSizeBytes + 250_000_000L)} free storage (${formatBytes(availStorage)} available)."
            }
            else -> _state.value.statusDetail
        }

        _state.update {
            it.copy(
                status = nextStatus,
                selectedVariant = spec,
                isModelInstalled = installed,
                isModelLoadedInRam = loadedModel != null && loadedVariantId == spec.id,
                installedSizeBytes = if (installed) modelFile.length() else 0L,
                availableStorageBytes = availStorage,
                totalRamBytes = totalRam,
                availableRamBytes = availRam,
                deviceSupported = deviceSupported,
                deviceCompatibilityNote = compatNote,
                downloadBytesDone = if (nextStatus == LocalAiStatus.DOWNLOADING) it.downloadBytesDone else partialBytes,
                downloadTotalBytes = spec.expectedSizeBytes,
                statusDetail = detail
            )
        }
    }

    /**
     * Explicit user-triggered download and installation of the selected Qwen3 GGUF model.
     * Supports resume via HTTP Range headers, live progress/speed reporting, cancellation,
     * SHA-256 integrity verification, and GGUF header verification.
     */
    fun startManualDownload(variantId: String = _state.value.selectedVariant.id) {
        val dir = modelDir ?: return
        val spec = AVAILABLE_VARIANTS.firstOrNull { it.id == variantId } ?: DEFAULT_VARIANT
        SettingsRepository.setLocalAiVariantId(spec.id)

        refreshDeviceAndModelState(spec)
        if (!_state.value.deviceSupported) {
            _state.update {
                it.copy(
                    status = LocalAiStatus.DEVICE_RESOURCES_INSUFFICIENT,
                    lastError = it.deviceCompatibilityNote
                )
            }
            return
        }

        val finalFile = File(dir, spec.fileName)
        if (finalFile.exists() && finalFile.length() == spec.expectedSizeBytes) {
            refreshDeviceAndModelState(spec)
            return
        }

        val avail = runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(0L)
        val partFile = File(dir, "${spec.fileName}.part")
        val existingBytes = if (partFile.exists()) partFile.length() else 0L
        val neededBytes = (spec.expectedSizeBytes - existingBytes).coerceAtLeast(0L) + 250_000_000L
        if (avail < neededBytes) {
            _state.update {
                it.copy(
                    status = LocalAiStatus.DEVICE_RESOURCES_INSUFFICIENT,
                    lastError = "Insufficient storage space. Free at least ${formatBytes(neededBytes)} and retry."
                )
            }
            return
        }

        downloadJob?.cancel()
        downloadJob = scope.launch {
            var currentBytes = if (partFile.exists()) partFile.length() else 0L
            _state.update {
                it.copy(
                    status = LocalAiStatus.DOWNLOADING,
                    selectedVariant = spec,
                    downloadBytesDone = currentBytes,
                    downloadTotalBytes = spec.expectedSizeBytes,
                    downloadSpeedBytesPerSec = 0L,
                    statusDetail = "Connecting to Hugging Face...",
                    lastError = null
                )
            }

            try {
                val reqBuilder = Request.Builder()
                    .url(spec.downloadUrl)
                    .header("User-Agent", "Sonance2-Android/1.0")
                    .get()
                if (currentBytes > 0L && currentBytes < spec.expectedSizeBytes) {
                    reqBuilder.header("Range", "bytes=$currentBytes-")
                } else if (currentBytes >= spec.expectedSizeBytes) {
                    partFile.delete()
                    currentBytes = 0L
                }

                downloadClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        throw IllegalStateException("Download server returned HTTP ${resp.code}")
                    }
                    val resumed = resp.code == 206
                    if (!resumed && currentBytes > 0L) {
                        currentBytes = 0L
                    }
                    val contentLen = resp.body?.contentLength() ?: -1L
                    val totalBytes = when {
                        resumed && contentLen > 0L -> currentBytes + contentLen
                        contentLen > 0L -> contentLen
                        else -> spec.expectedSizeBytes
                    }
                    val bodyStream = resp.body?.byteStream()
                        ?: throw IllegalStateException("Empty download response stream")

                    RandomAccessFile(partFile, "rw").use { out ->
                        if (resumed) out.seek(currentBytes) else out.setLength(0L)
                        val buffer = ByteArray(64 * 1024)
                        var downloaded = currentBytes
                        var lastTickMs = System.currentTimeMillis()
                        var bytesSinceLastTick = 0L

                        bodyStream.use { input ->
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                out.write(buffer, 0, read)
                                downloaded += read
                                bytesSinceLastTick += read

                                val now = System.currentTimeMillis()
                                val dt = now - lastTickMs
                                if (dt >= 350L) {
                                    val speed = (bytesSinceLastTick * 1000L) / dt.coerceAtLeast(1L)
                                    lastTickMs = now
                                    bytesSinceLastTick = 0L
                                    _state.update {
                                        it.copy(
                                            status = LocalAiStatus.DOWNLOADING,
                                            downloadBytesDone = downloaded,
                                            downloadTotalBytes = totalBytes,
                                            downloadSpeedBytesPerSec = speed,
                                            statusDetail = "${formatBytes(downloaded)} / ${formatBytes(totalBytes)} • ${formatBytes(speed)}/s"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!isActive) return@launch

                // Step 1: Verify exact file size
                _state.update {
                    it.copy(
                        status = LocalAiStatus.VERIFYING,
                        downloadBytesDone = partFile.length(),
                        downloadSpeedBytesPerSec = 0L,
                        statusDetail = "Verifying GGUF header and SHA-256 integrity..."
                    )
                }

                val actualLen = partFile.length()
                if (actualLen != spec.expectedSizeBytes) {
                    throw SecurityException(
                        "Downloaded size mismatch (${formatBytes(actualLen)} vs expected ${formatBytes(spec.expectedSizeBytes)})."
                    )
                }

                // Step 2: Verify GGUF format header via pure-Java GgufInspector
                val ggufMeta = runCatching { GgufInspector.read(partFile.toPath()) }.getOrNull()
                    ?: throw SecurityException("File is not a valid GGUF model archive.")
                val arch = ggufMeta.architecture.orElse("unknown")

                // Step 3: Verify SHA-256 hash
                val actualSha = computeSha256(partFile)
                if (!actualSha.equals(spec.expectedSha256, ignoreCase = true)) {
                    partFile.delete()
                    throw SecurityException("SHA-256 checksum mismatch. File may be corrupted.")
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    throw IllegalStateException("Could not finalize installed model file.")
                }

                _state.update {
                    it.copy(
                        status = LocalAiStatus.AI_READY,
                        isModelInstalled = true,
                        installedSizeBytes = finalFile.length(),
                        verifiedArchitecture = arch,
                        statusDetail = "${spec.displayName} verified (GGUF $arch, SHA-256 OK) • Ready offline.",
                        lastError = null
                    )
                }
                refreshDeviceAndModelState(spec)
            } catch (ce: CancellationException) {
                _state.update {
                    it.copy(
                        status = LocalAiStatus.MODEL_DOWNLOAD_AVAILABLE,
                        downloadSpeedBytesPerSec = 0L,
                        statusDetail = "Download paused/cancelled. Press Download to resume or Retry.",
                        lastError = null
                    )
                }
                throw ce
            } catch (se: SecurityException) {
                Log.e(TAG, "Model verification failed", se)
                _state.update {
                    it.copy(
                        status = LocalAiStatus.VERIFICATION_FAILED,
                        downloadSpeedBytesPerSec = 0L,
                        statusDetail = "Model integrity check failed.",
                        lastError = se.message ?: "Model verification failed. Retry download."
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Model download failed", e)
                _state.update {
                    it.copy(
                        status = LocalAiStatus.MODEL_DOWNLOAD_AVAILABLE,
                        downloadSpeedBytesPerSec = 0L,
                        statusDetail = "Download interrupted.",
                        lastError = e.localizedMessage ?: "Download failed. Check connection and retry."
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun deleteInstalledModel(variantId: String = _state.value.selectedVariant.id) {
        downloadJob?.cancel()
        downloadJob = null
        if (loadedVariantId == variantId) {
            unloadModel()
        }
        val dir = modelDir ?: return
        val spec = AVAILABLE_VARIANTS.firstOrNull { it.id == variantId } ?: DEFAULT_VARIANT
        runCatching { File(dir, spec.fileName).delete() }
        runCatching { File(dir, "${spec.fileName}.part").delete() }
        _state.update {
            it.copy(
                status = LocalAiStatus.MODEL_NOT_INSTALLED,
                isModelInstalled = false,
                isModelLoadedInRam = false,
                installedSizeBytes = 0L,
                downloadBytesDone = 0L,
                verifiedArchitecture = null,
                lastError = null
            )
        }
        refreshDeviceAndModelState(spec)
    }

    fun cancelActiveInference() {
        activeCancelToken?.cancel()
    }

    fun unloadModel() {
        idleUnloadJob?.cancel()
        idleUnloadJob = null
        activeCancelToken?.cancel()
        val existing = loadedModel
        loadedModel = null
        loadedVariantId = null
        if (existing != null) {
            runCatching { existing.close() }
            Log.i(TAG, "Unloaded local Qwen3 model from memory")
        }
        refreshDeviceAndModelState()
    }

    fun onLowMemory() {
        if (loadedModel != null) {
            Log.w(TAG, "System low-memory callback received — unloading local Qwen3 model")
            unloadModel()
        }
    }

    /**
     * Runs real on-device Qwen3-1.7B inference through llama.cpp off the main thread.
     * Lazy-loads the model when needed and schedules automatic unload after idle period.
     */
    suspend fun runLocalInference(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 1200,
        temperature: Float = 0.35f,
        jsonSchema: String? = null,
        onStatus: suspend (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        val ctx = appContext ?: return@withContext Result.failure(IllegalStateException("Local AI not initialized"))
        val dir = modelDir ?: return@withContext Result.failure(IllegalStateException("Storage unavailable"))
        val spec = _state.value.selectedVariant
        val modelFile = File(dir, spec.fileName)

        if (!modelFile.exists() || modelFile.length() != spec.expectedSizeBytes) {
            refreshDeviceAndModelState(spec)
            return@withContext Result.failure(
                IllegalStateException("Local Qwen3 model is not installed. Download it manually in AI Playlist Maker, or switch to Cloud AI / Catalog Fallback.")
            )
        }

        if (!_state.value.deviceSupported) {
            return@withContext Result.failure(IllegalStateException(_state.value.deviceCompatibilityNote))
        }

        inferenceMutex.withLock {
            try {
                idleUnloadJob?.cancel()

                var model = loadedModel
                if (model == null || loadedVariantId != spec.id) {
                    val memInfo = ActivityManager.MemoryInfo()
                    val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                    am?.getMemoryInfo(memInfo)
                    val availMb = memInfo.availMem / (1024L * 1024L)
                    if (memInfo.lowMemory || availMb < spec.minAvailableRamMb / 2) {
                        _state.update {
                            it.copy(
                                status = LocalAiStatus.DEVICE_RESOURCES_INSUFFICIENT,
                                statusDetail = "Only $availMb MB RAM currently free (need ~${spec.minAvailableRamMb} MB).",
                                lastError = "Insufficient free memory to load ${spec.displayName}. Close background apps or switch to Cloud AI / Catalog Fallback."
                            )
                        }
                        return@withLock Result.failure(
                            IllegalStateException("Insufficient free memory ($availMb MB available) to load ${spec.displayName}.")
                        )
                    }

                    loadedModel?.let { runCatching { it.close() } }
                    loadedModel = null
                    loadedVariantId = null

                    _state.update {
                        it.copy(
                            status = LocalAiStatus.LOADING,
                            statusDetail = "Loading ${spec.displayName} into llama.cpp..."
                        )
                    }
                    onStatus("Loading local Qwen3-1.7B model...")

                    val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
                    val threads = (cpuCores / 2).coerceIn(2, 6)
                    val ctxSize = SettingsRepository.settings.value.localAiContextSize.coerceIn(1536, 4096)

                    val modelParams = ModelParameters()
                        .setModel(modelFile.absolutePath)
                        .setCtxSize(ctxSize)
                        .setThreads(threads)
                        .setThreadsBatch(threads)
                        .setGpuLayers(0)

                    model = LlamaModel(modelParams)
                    loadedModel = model
                    loadedVariantId = spec.id
                    _state.update {
                        it.copy(
                            status = LocalAiStatus.AI_READY,
                            isModelLoadedInRam = true,
                            statusDetail = "${spec.displayName} loaded (${threads} threads, ctx $ctxSize)."
                        )
                    }
                }

                onStatus("Generating structured JSON playlist plan with Qwen3...")

                // Qwen3 ChatML format with /no_think (clean start without manual `{` prefill so GBNF schema starts cleanly at `{`)
                val formattedPrompt = buildString {
                    append("<|im_start|>system\n")
                    append(systemPrompt)
                    append("<|im_end|>\n<|im_start|>user\n")
                    append(userPrompt)
                    append(" /no_think<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n")
                }

                val cancelToken = CancellationToken()
                activeCancelToken = cancelToken

                val baseParams = InferenceParameters.of(formattedPrompt)
                    .withNPredict(maxTokens)
                    .withTemperature(temperature)
                    .withTopP(0.9f)
                    .withRepeatPenalty(1.06f)
                    .withStopStrings("<|im_end|>", "<|endoftext|>")

                val rawOutput = try {
                    if (!jsonSchema.isNullOrBlank()) {
                        try {
                            model.complete(baseParams.withJsonSchema(jsonSchema), cancelToken)
                        } catch (schemaErr: Throwable) {
                            Log.w(TAG, "GBNF JSON schema fallback: ${schemaErr.message}")
                            model.complete(baseParams, cancelToken)
                        }
                    } else {
                        model.complete(baseParams, cancelToken)
                    }
                } finally {
                    activeCancelToken = null
                }

                scheduleIdleUnload()
                Result.success(rawOutput.trim())
            } catch (ce: CancellationException) {
                activeCancelToken?.cancel()
                throw ce
            } catch (oom: OutOfMemoryError) {
                Log.e(TAG, "OOM during local Qwen3 inference", oom)
                unloadModel()
                _state.update {
                    it.copy(
                        status = LocalAiStatus.DEVICE_RESOURCES_INSUFFICIENT,
                        lastError = "Device ran out of memory running Local Qwen3. Switch to Cloud AI (OpenRouter) or Catalog Fallback."
                    )
                }
                Result.failure(IllegalStateException("Device ran out of memory running Local Qwen3."))
            } catch (t: Throwable) {
                Log.e(TAG, "Local Qwen3 inference error", t)
                _state.update {
                    it.copy(
                        status = LocalAiStatus.MODEL_UNAVAILABLE,
                        lastError = t.localizedMessage ?: "Local AI inference failed"
                    )
                }
                Result.failure(Exception(t.localizedMessage ?: "Local AI inference failed", t))
            }
        }
    }

    private fun scheduleIdleUnload() {
        idleUnloadJob?.cancel()
        idleUnloadJob = scope.launch {
            delay(IDLE_UNLOAD_MS)
            unloadModel()
        }
    }

    private fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(64 * 1024).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> "%.2f GB".format(gb)
            mb >= 1.0 -> "%.1f MB".format(mb)
            kb >= 1.0 -> "%.0f KB".format(kb)
            else -> "$bytes B"
        }
    }
}
