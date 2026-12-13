package com.pocketdev.sonance2.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalDate
import java.util.LinkedHashMap
import java.util.concurrent.TimeUnit

data class OpenRouterFreeModel(
    val id: String,
    val name: String,
    val contextLength: Int = 0,
    val supportsJson: Boolean = false,
    val isRouter: Boolean = false
)

enum class CloudAiStatus(val label: String) {
    NOT_CONFIGURED("Not configured"),
    API_KEY_REQUIRED("API key required"),
    CONNECTED("Connected"),
    REQUEST_IN_PROGRESS("Request in progress"),
    FREE_MODEL_UNAVAILABLE("Free model unavailable"),
    RATE_LIMITED("Rate limited"),
    NETWORK_ERROR("Network error")
}

data class CloudAiUiState(
    val status: CloudAiStatus = CloudAiStatus.API_KEY_REQUIRED,
    val statusDetail: String = "Add your OpenRouter API key (or configure a secure proxy) to use free cloud models.",
    val availableFreeModels: List<OpenRouterFreeModel> = listOf(OpenRouterClient.FREE_ROUTER_MODEL),
    val isRefreshingModels: Boolean = false,
    val lastModelsRefreshedMs: Long = 0L,
    val requestsToday: Int = 0,
    val dailyLimit: Int = 25,
    val usingProxy: Boolean = false,
    val lastUsedModel: String = ""
)

sealed class OpenRouterResult {
    data class Success(val content: String, val actualModelId: String, val fromCache: Boolean = false) : OpenRouterResult()
    data class Failure(val status: CloudAiStatus, val message: String) : OpenRouterResult()
}

/**
 * OpenRouter Cloud AI integration enforcing a STRICT NO-PAID-USAGE POLICY and safe JSON completions.
 *
 * Key guarantees:
 * 1. Never sends `tools` or `tool_choice` (eliminates "non-empty tools array is required" failures).
 * 2. Sends `response_format: { type: "json_object" }` ONLY when the target verified free model explicitly
 *    advertises `response_format` support, and retries cleanly without `response_format` or with
 *    system instructions folded into the user message for models (e.g. Gemma) that disallow `system` role.
 * 3. If `openrouter/free` hits an incompatible tool-only/unavailable upstream model, rotates ONLY across
 *    dynamically verified `$0/$0` `:free` chat models from `/api/v1/models` — NEVER any paid model.
 * 4. API keys are encrypted via Android Keystore ([SecureCredentialStore]) and never logged or hardcoded.
 */
object OpenRouterClient {

    private const val TAG = "OpenRouterClient"
    const val BASE_URL = "https://openrouter.ai/api/v1"
    const val FREE_ROUTER_ID = "openrouter/free"

    val FREE_ROUTER_MODEL = OpenRouterFreeModel(
        id = FREE_ROUTER_ID,
        name = "OpenRouter Free Auto-Router",
        contextLength = 32768,
        supportsJson = false,
        isRouter = true
    )

    private const val USAGE_PREFS = "sonance_openrouter_usage"
    private const val KEY_USAGE_DATE = "usage_date"
    private const val KEY_USAGE_COUNT = "usage_count"
    private const val CACHE_MAX_ENTRIES = 24
    private const val CACHE_TTL_MS = 15 * 60 * 1000L

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private var usagePrefs: SharedPreferences? = null
    private val lock = Any()
    private val verifiedFreeModelsMap = LinkedHashMap<String, OpenRouterFreeModel>().apply {
        put(FREE_ROUTER_ID, FREE_ROUTER_MODEL)
    }

    private data class CachedCompletion(val content: String, val modelId: String, val timestampMs: Long)
    private val responseCache = object : LinkedHashMap<String, CachedCompletion>(CACHE_MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedCompletion>?): Boolean {
            return size > CACHE_MAX_ENTRIES
        }
    }

    @Volatile
    private var activeCall: Call? = null

    @Volatile
    private var lastSubmitAtMs: Long = 0L

    private val _state = MutableStateFlow(CloudAiUiState())
    val state: StateFlow<CloudAiUiState> = _state.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (usagePrefs == null) {
                usagePrefs = context.applicationContext.getSharedPreferences(USAGE_PREFS, Context.MODE_PRIVATE)
            }
        }
        refreshConfigurationStatus()
    }

    fun isStrictlyVerifiedFreeModel(
        modelId: String,
        promptPriceRaw: String?,
        completionPriceRaw: String?
    ): Boolean {
        val id = modelId.trim()
        if (id == FREE_ROUTER_ID) return true
        if (!id.endsWith(":free")) return false
        val pPrompt = promptPriceRaw?.trim()?.toDoubleOrNull() ?: return false
        val pCompletion = completionPriceRaw?.trim()?.toDoubleOrNull() ?: return false
        return pPrompt == 0.0 && pCompletion == 0.0
    }

    fun isAllowedFreeModelId(modelId: String): Boolean {
        val clean = modelId.trim()
        if (clean == FREE_ROUTER_ID) return true
        if (!clean.endsWith(":free")) return false
        synchronized(lock) {
            return clean in verifiedFreeModelsMap
        }
    }

    fun refreshConfigurationStatus() {
        val settings = SettingsRepository.settings.value
        val hasKey = SecureCredentialStore.state.value.hasOpenRouterApiKey
        val proxyRes = BackendEnvironment.resolveEffectiveBackend(
            settings.aiBackendUrl,
            settings.aiBackendCustomConfigured
        )
        val hasProxy = proxyRes.isConfigured && !proxyRes.isInvalidConfig
        val todayCount = getRequestsToday()

        val status = if (hasKey || hasProxy) CloudAiStatus.CONNECTED else CloudAiStatus.API_KEY_REQUIRED
        val detail = when {
            hasProxy -> "Using configured proxy (${proxyRes.activeUrl}) • Free models only"
            hasKey -> "OpenRouter key stored securely • Model: ${settings.openRouterModel} • $todayCount/${settings.openRouterDailyLimit} requests today"
            else -> "Enter your OpenRouter API key (stored encrypted on device) to use free cloud models."
        }

        _state.update {
            it.copy(
                status = if (it.status == CloudAiStatus.REQUEST_IN_PROGRESS) it.status else status,
                statusDetail = detail,
                requestsToday = todayCount,
                dailyLimit = settings.openRouterDailyLimit,
                usingProxy = hasProxy
            )
        }
    }

    /**
     * Dynamically queries OpenRouter's `/api/v1/models` endpoint to discover currently available
     * strictly `$0/$0` free chat models (excluding embedding/vision-only/tool-only variants).
     */
    suspend fun refreshFreeModels(): Result<List<OpenRouterFreeModel>> = withContext(Dispatchers.IO) {
        _state.update { it.copy(isRefreshingModels = true) }
        try {
            val apiKey = SecureCredentialStore.getOpenRouterApiKey()
            val reqBuilder = Request.Builder()
                .url("$BASE_URL/models")
                .header("Accept", "application/json")
                .get()
            if (apiKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer $apiKey")
            }

            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val status = if (resp.code == 429) CloudAiStatus.RATE_LIMITED else CloudAiStatus.NETWORK_ERROR
                    _state.update {
                        it.copy(
                            isRefreshingModels = false,
                            status = status,
                            statusDetail = "Could not fetch OpenRouter model catalog (HTTP ${resp.code})."
                        )
                    }
                    return@withContext Result.failure(IllegalStateException("OpenRouter models returned HTTP ${resp.code}"))
                }

                val dataArr = JSONObject(raw).optJSONArray("data") ?: JSONArray()
                val discovered = mutableListOf(FREE_ROUTER_MODEL)
                val newMap = LinkedHashMap<String, OpenRouterFreeModel>().apply {
                    put(FREE_ROUTER_ID, FREE_ROUTER_MODEL)
                }

                for (i in 0 until dataArr.length()) {
                    val item = dataArr.optJSONObject(i) ?: continue
                    val id = item.optString("id", "").trim()
                    val pricing = item.optJSONObject("pricing")
                    val promptPrice = pricing?.optString("prompt", "")
                    val completionPrice = pricing?.optString("completion", "")
                    if (!isStrictlyVerifiedFreeModel(id, promptPrice, completionPrice)) continue
                    if (id == FREE_ROUTER_ID) continue

                    // Filter out non-chat models (embeddings, moderation, image-generation)
                    val lowerId = id.lowercase()
                    if ("embed" in lowerId || "guard" in lowerId || "moderation" in lowerId || "whisper" in lowerId) {
                        continue
                    }
                    val modality = item.optJSONObject("architecture")?.optString("modality", "").orEmpty().lowercase()
                    if (modality.isNotBlank() && !modality.endsWith("->text")) continue

                    val name = item.optString("name", id).trim()
                    val ctxLen = item.optInt("context_length", 0)
                    val supportedParams = item.optJSONArray("supported_parameters")
                    var supportsResponseFormat = false
                    if (supportedParams != null) {
                        for (j in 0 until supportedParams.length()) {
                            val p = supportedParams.optString(j, "")
                            if (p == "response_format") {
                                supportsResponseFormat = true
                                break
                            }
                        }
                    }

                    val model = OpenRouterFreeModel(
                        id = id,
                        name = name,
                        contextLength = ctxLen,
                        supportsJson = supportsResponseFormat,
                        isRouter = false
                    )
                    newMap[id] = model
                    discovered.add(model)
                }

                // Prefer models that support response_format first after openrouter/free
                val sorted = listOf(FREE_ROUTER_MODEL) + discovered.drop(1).sortedWith(
                    compareByDescending<OpenRouterFreeModel> { it.supportsJson }
                        .thenByDescending { it.contextLength }
                )

                synchronized(lock) {
                    verifiedFreeModelsMap.clear()
                    sorted.forEach { verifiedFreeModelsMap[it.id] = it }
                }

                val chosen = SettingsRepository.settings.value.openRouterModel
                if (chosen !in newMap) {
                    SettingsRepository.setOpenRouterModel(FREE_ROUTER_ID)
                }

                _state.update {
                    it.copy(
                        isRefreshingModels = false,
                        availableFreeModels = sorted,
                        lastModelsRefreshedMs = System.currentTimeMillis(),
                        status = if (SecureCredentialStore.state.value.hasOpenRouterApiKey || it.usingProxy) {
                            CloudAiStatus.CONNECTED
                        } else {
                            CloudAiStatus.API_KEY_REQUIRED
                        },
                        statusDetail = "${sorted.size - 1} verified free chat models + openrouter/free router available."
                    )
                }
                Result.success(sorted)
            }
        } catch (ce: CancellationException) {
            _state.update { it.copy(isRefreshingModels = false) }
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Failed to refresh OpenRouter free models: ${e.javaClass.simpleName}")
            _state.update {
                it.copy(
                    isRefreshingModels = false,
                    status = CloudAiStatus.NETWORK_ERROR,
                    statusDetail = "Network error checking OpenRouter models. Check internet connection."
                )
            }
            Result.failure(e)
        }
    }

    fun cancelActiveRequest() {
        activeCall?.cancel()
        activeCall = null
    }

    /**
     * Builds the exact OpenRouter chat-completions payload.
     * NEVER sets `tools` or `tool_choice`. Only sets `response_format: { type: "json_object" }`
     * when explicitly requested & supported by the model.
     */
    internal fun buildChatPayload(
        modelId: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Double,
        useJsonResponseFormat: Boolean,
        foldSystemIntoUser: Boolean
    ): JSONObject {
        val messages = JSONArray().apply {
            if (foldSystemIntoUser) {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", "$systemPrompt\n\n$userPrompt")
                })
            } else {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userPrompt)
                })
            }
        }

        return JSONObject().apply {
            put("model", modelId)
            put("temperature", temperature)
            put("max_tokens", maxTokens)
            put("messages", messages)
            if (useJsonResponseFormat) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }
    }

    suspend fun chatCompletion(
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 1200,
        temperature: Double = 0.35,
        allowCache: Boolean = true
    ): OpenRouterResult = withContext(Dispatchers.IO) {
        val settings = SettingsRepository.settings.value
        val apiKey = SecureCredentialStore.getOpenRouterApiKey()
        val proxyRes = BackendEnvironment.resolveEffectiveBackend(
            settings.aiBackendUrl,
            settings.aiBackendCustomConfigured
        )
        val useProxy = proxyRes.isConfigured && !proxyRes.isInvalidConfig

        if (apiKey.isBlank() && !useProxy) {
            _state.update {
                it.copy(
                    status = CloudAiStatus.API_KEY_REQUIRED,
                    statusDetail = "Configure your OpenRouter API key to use Cloud AI."
                )
            }
            return@withContext OpenRouterResult.Failure(
                status = CloudAiStatus.API_KEY_REQUIRED,
                message = "OpenRouter API key is required. Add your key in AI Playlist Maker or Settings, or switch to Local Qwen3 / Catalog Fallback."
            )
        }

        val now = System.currentTimeMillis()
        if (allowCache && now - lastSubmitAtMs < 1200L) {
            return@withContext OpenRouterResult.Failure(
                status = CloudAiStatus.RATE_LIMITED,
                message = "Please wait a moment before sending another Cloud AI request."
            )
        }
        lastSubmitAtMs = now

        val requestedModel = settings.openRouterModel.trim().ifBlank { FREE_ROUTER_ID }

        // STRICT NO-PAID-USAGE POLICY CHECK
        if (requestedModel != FREE_ROUTER_ID && !requestedModel.endsWith(":free")) {
            return@withContext OpenRouterResult.Failure(
                status = CloudAiStatus.FREE_MODEL_UNAVAILABLE,
                message = "Blocked non-free model \"$requestedModel\". Sonance only permits verified OpenRouter free models."
            )
        }

        // Refresh live free-model metadata if not yet fetched in this session
        if (_state.value.lastModelsRefreshedMs == 0L) {
            refreshFreeModels()
        }

        if (requestedModel != FREE_ROUTER_ID && !isAllowedFreeModelId(requestedModel)) {
            refreshFreeModels()
            if (!isAllowedFreeModelId(requestedModel)) {
                _state.update {
                    it.copy(
                        status = CloudAiStatus.FREE_MODEL_UNAVAILABLE,
                        statusDetail = "Selected free model is currently unavailable on OpenRouter."
                    )
                }
                return@withContext OpenRouterResult.Failure(
                    status = CloudAiStatus.FREE_MODEL_UNAVAILABLE,
                    message = "Free model \"$requestedModel\" is unavailable or no longer free. Select \"openrouter/free\", refresh free models, or switch to Local AI / Catalog Fallback."
                )
            }
        }

        val cacheKey = "$requestedModel|${systemPrompt.hashCode()}|${userPrompt.hashCode()}"
        if (allowCache) {
            val cached = synchronized(lock) { responseCache[cacheKey] }
            if (cached != null && now - cached.timestampMs <= CACHE_TTL_MS) {
                return@withContext OpenRouterResult.Success(
                    content = cached.content,
                    actualModelId = cached.modelId,
                    fromCache = true
                )
            }
        }

        val todayCount = getRequestsToday()
        if (todayCount >= settings.openRouterDailyLimit) {
            _state.update {
                it.copy(
                    status = CloudAiStatus.RATE_LIMITED,
                    requestsToday = todayCount,
                    statusDetail = "Daily Cloud AI cap reached ($todayCount/${settings.openRouterDailyLimit})."
                )
            }
            return@withContext OpenRouterResult.Failure(
                status = CloudAiStatus.RATE_LIMITED,
                message = "Daily Cloud AI request limit reached ($todayCount/${settings.openRouterDailyLimit}). Adjust the limit in Settings or switch to Local Qwen3 / Catalog Fallback."
            )
        }

        val endpointUrl = if (useProxy) {
            "${proxyRes.activeUrl}/api/openrouter/chat"
        } else {
            "$BASE_URL/chat/completions"
        }

        // Build strictly free-only candidate attempt list (never contains any paid model!)
        val candidateModels = buildVerifiedFreeAttemptList(requestedModel)

        var lastFailure: OpenRouterResult.Failure? = null

        for (candidate in candidateModels) {
            // Double-check strict free invariant before every single attempt
            if (!isAllowedFreeModelId(candidate.id)) continue

            _state.update {
                it.copy(
                    status = CloudAiStatus.REQUEST_IN_PROGRESS,
                    statusDetail = "Requesting ${candidate.id} (free only)..."
                )
            }

            // Try standard JSON-compatible payload first; if model rejects system role or response_format, retry once cleanly
            var useJsonFmt = candidate.supportsJson && !candidate.isRouter
            var foldSystem = false

            for (subAttempt in 1..2) {
                val payload = buildChatPayload(
                    modelId = candidate.id,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    maxTokens = maxTokens,
                    temperature = temperature,
                    useJsonResponseFormat = useJsonFmt,
                    foldSystemIntoUser = foldSystem
                )

                val attemptOutcome = executeSingleHttpCall(
                    endpointUrl = endpointUrl,
                    payload = payload,
                    useProxy = useProxy,
                    proxyToken = settings.aiBackendToken,
                    apiKey = apiKey,
                    requestedModelId = candidate.id
                )

                when (attemptOutcome) {
                    is SingleAttemptOutcome.Success -> {
                        incrementRequestsToday()
                        synchronized(lock) {
                            responseCache[cacheKey] = CachedCompletion(
                                attemptOutcome.content,
                                attemptOutcome.actualModelId,
                                System.currentTimeMillis()
                            )
                        }
                        _state.update {
                            it.copy(
                                status = CloudAiStatus.CONNECTED,
                                requestsToday = getRequestsToday(),
                                lastUsedModel = attemptOutcome.actualModelId,
                                statusDetail = "Connected • Last response from ${attemptOutcome.actualModelId}"
                            )
                        }
                        return@withContext OpenRouterResult.Success(
                            content = attemptOutcome.content,
                            actualModelId = attemptOutcome.actualModelId
                        )
                    }

                    is SingleAttemptOutcome.RetryWithoutSystemOrFormat -> {
                        if (subAttempt == 1) {
                            useJsonFmt = false
                            foldSystem = true
                            continue
                        }
                        lastFailure = OpenRouterResult.Failure(
                            CloudAiStatus.FREE_MODEL_UNAVAILABLE,
                            attemptOutcome.message
                        )
                        break
                    }

                    is SingleAttemptOutcome.TryNextFreeModel -> {
                        lastFailure = OpenRouterResult.Failure(attemptOutcome.status, attemptOutcome.message)
                        if (attemptOutcome.status == CloudAiStatus.RATE_LIMITED) {
                            delay(900L)
                        }
                        break // Move to next verified free model in candidateModels
                    }

                    is SingleAttemptOutcome.Fatal -> {
                        _state.update {
                            it.copy(status = attemptOutcome.status, statusDetail = attemptOutcome.message)
                        }
                        return@withContext OpenRouterResult.Failure(attemptOutcome.status, attemptOutcome.message)
                    }
                }
            }
        }

        val finalErr = lastFailure ?: OpenRouterResult.Failure(
            CloudAiStatus.FREE_MODEL_UNAVAILABLE,
            "No verified free OpenRouter model could complete the request right now. Switch to Local Qwen3 or Catalog Fallback."
        )
        _state.update { it.copy(status = finalErr.status, statusDetail = finalErr.message) }
        finalErr
    }

    private fun buildVerifiedFreeAttemptList(requestedModel: String): List<OpenRouterFreeModel> {
        synchronized(lock) {
            val primary = verifiedFreeModelsMap[requestedModel]
                ?: if (requestedModel == FREE_ROUTER_ID) FREE_ROUTER_MODEL else return emptyList()
            if (requestedModel != FREE_ROUTER_ID) {
                return listOf(primary)
            }
            // For `openrouter/free`, try JSON-capable verified `:free` models first if available,
            // plus `openrouter/free` so tool-only upstream routes never break playlist generation.
            val verifiedJsonFree = verifiedFreeModelsMap.values
                .filter { !it.isRouter && it.supportsJson && it.id.endsWith(":free") }
                .take(2)
            val verifiedOtherFree = verifiedFreeModelsMap.values
                .filter { !it.isRouter && !it.supportsJson && it.id.endsWith(":free") }
                .take(1)
            return (verifiedJsonFree + listOf(FREE_ROUTER_MODEL) + verifiedOtherFree).distinctBy { it.id }
        }
    }

    private sealed class SingleAttemptOutcome {
        data class Success(val content: String, val actualModelId: String) : SingleAttemptOutcome()
        data class RetryWithoutSystemOrFormat(val message: String) : SingleAttemptOutcome()
        data class TryNextFreeModel(val status: CloudAiStatus, val message: String) : SingleAttemptOutcome()
        data class Fatal(val status: CloudAiStatus, val message: String) : SingleAttemptOutcome()
    }

    private fun executeSingleHttpCall(
        endpointUrl: String,
        payload: JSONObject,
        useProxy: Boolean,
        proxyToken: String,
        apiKey: String,
        requestedModelId: String
    ): SingleAttemptOutcome {
        return try {
            val reqBuilder = Request.Builder()
                .url(endpointUrl)
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                .header("Accept", "application/json")
                .header("X-Title", "Sonance Music")
                .header("HTTP-Referer", "https://sonance.local")

            if (useProxy) {
                if (proxyToken.isNotBlank()) {
                    reqBuilder.header("Authorization", "Bearer $proxyToken")
                }
            } else {
                reqBuilder.header("Authorization", "Bearer $apiKey")
            }

            val call = client.newCall(reqBuilder.build())
            activeCall = call

            val outcome = call.execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                when (resp.code) {
                    in 200..299 -> {
                        val json = JSONObject(raw)
                        val actualModel = json.optString("model", requestedModelId).ifBlank { requestedModelId }
                        val choice = json.optJSONArray("choices")?.optJSONObject(0)
                        val msgObj = choice?.optJSONObject("message")
                        val content = msgObj?.optString("content", "")?.trim().orEmpty()
                        if (content.isBlank()) {
                            SingleAttemptOutcome.TryNextFreeModel(
                                CloudAiStatus.FREE_MODEL_UNAVAILABLE,
                                "OpenRouter model ($actualModel) returned an empty response."
                            )
                        } else {
                            SingleAttemptOutcome.Success(content, actualModel)
                        }
                    }
                    401, 403 -> SingleAttemptOutcome.Fatal(
                        CloudAiStatus.API_KEY_REQUIRED,
                        "OpenRouter rejected the API key (HTTP ${resp.code}). Verify your key in Settings."
                    )
                    402 -> SingleAttemptOutcome.Fatal(
                        CloudAiStatus.FREE_MODEL_UNAVAILABLE,
                        "OpenRouter indicated payment would be required (HTTP 402). Sonance blocked this to enforce strict free-only usage."
                    )
                    400 -> {
                        val errMsg = extractOpenRouterErrorMessage(raw)
                        val lower = errMsg.lowercase()
                        when {
                            "tools" in lower || "tool_choice" in lower || "function" in lower -> {
                                // Upstream free model requires tool definitions -> skip to next verified free chat model
                                SingleAttemptOutcome.TryNextFreeModel(
                                    CloudAiStatus.FREE_MODEL_UNAVAILABLE,
                                    "Free model ($requestedModelId) requires tool calling ($errMsg). Switching to another verified free chat model."
                                )
                            }
                            "developer instruction" in lower || "system" in lower || "response_format" in lower || "json_object" in lower -> {
                                SingleAttemptOutcome.RetryWithoutSystemOrFormat(
                                    "Adjusting request format for $requestedModelId ($errMsg)."
                                )
                            }
                            else -> SingleAttemptOutcome.TryNextFreeModel(
                                CloudAiStatus.FREE_MODEL_UNAVAILABLE,
                                "OpenRouter rejected request for $requestedModelId (HTTP 400): $errMsg"
                            )
                        }
                    }
                    429 -> SingleAttemptOutcome.TryNextFreeModel(
                        CloudAiStatus.RATE_LIMITED,
                        "OpenRouter free-tier rate limit reached (HTTP 429) on $requestedModelId."
                    )
                    404, 502, 503 -> SingleAttemptOutcome.TryNextFreeModel(
                        CloudAiStatus.FREE_MODEL_UNAVAILABLE,
                        "Free model \"$requestedModelId\" is temporarily unavailable (HTTP ${resp.code})."
                    )
                    else -> {
                        val errMsg = extractOpenRouterErrorMessage(raw)
                        SingleAttemptOutcome.TryNextFreeModel(
                            CloudAiStatus.NETWORK_ERROR,
                            "OpenRouter error (HTTP ${resp.code})${if (errMsg.isNotBlank()) ": $errMsg" else ""}"
                        )
                    }
                }
            }
            activeCall = null
            outcome
        } catch (ce: CancellationException) {
            activeCall?.cancel()
            activeCall = null
            refreshConfigurationStatus()
            throw ce
        } catch (e: IOException) {
            activeCall = null
            val msg = when (e) {
                is UnknownHostException -> "No internet connection to reach OpenRouter."
                is SocketTimeoutException -> "OpenRouter request timed out."
                else -> "Network error communicating with OpenRouter."
            }
            SingleAttemptOutcome.Fatal(CloudAiStatus.NETWORK_ERROR, msg)
        } catch (e: Exception) {
            activeCall = null
            SingleAttemptOutcome.TryNextFreeModel(
                CloudAiStatus.NETWORK_ERROR,
                "Unexpected OpenRouter error (${e.javaClass.simpleName})."
            )
        }
    }

    private fun extractOpenRouterErrorMessage(raw: String): String {
        return runCatching {
            val root = JSONObject(raw)
            val errObj = root.optJSONObject("error")
            val metadataRaw = errObj?.optJSONObject("metadata")?.optString("raw", "").orEmpty()
            val primary = errObj?.optString("message", "").orEmpty()
            listOf(primary, metadataRaw).filter { it.isNotBlank() }.joinToString(" — ").take(240)
        }.getOrDefault(raw.take(180))
    }

    private fun getRequestsToday(): Int {
        val sp = usagePrefs ?: return 0
        val today = LocalDate.now().toString()
        val storedDate = sp.getString(KEY_USAGE_DATE, "")
        return if (storedDate == today) sp.getInt(KEY_USAGE_COUNT, 0) else 0
    }

    private fun incrementRequestsToday() {
        val sp = usagePrefs ?: return
        val today = LocalDate.now().toString()
        val current = getRequestsToday()
        sp.edit()
            .putString(KEY_USAGE_DATE, today)
            .putInt(KEY_USAGE_COUNT, current + 1)
            .apply()
    }
}
