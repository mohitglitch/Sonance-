package com.pocketdev.sonance2.data

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Hybrid AI Playlist Coordinator supporting three independent engines:
 * 1. Local AI — Qwen3-1.7B via llama.cpp ([LocalAiModelManager])
 * 2. Cloud AI — OpenRouter free models only ([OpenRouterClient])
 * 3. Catalog Fallback — deterministic local parsing + real iTunes/YouTube catalog search
 *
 * CRITICAL: The LLM is NEVER the music catalog. Every recommended track is verified against
 * real catalog sources (iTunes + YouTube Music via [InnerTubeClient]) before entering a playlist.
 */
object AiPlaylistRepository {

    private const val TAG = "AiPlaylistRepository"

    private val healthClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private data class ItunesMetadata(
        val title: String,
        val artist: String,
        val album: String,
        val artworkUrl: String,
        val durationMs: Long,
        val genre: String,
        val releaseYear: String,
        val isExplicit: Boolean
    )

    suspend fun checkBackendHealth(
        rawUrl: String,
        hasCustomUrl: Boolean,
        authToken: String = ""
    ): BackendHealthCheckResult = withContext(Dispatchers.IO) {
        val resolution = BackendEnvironment.resolveEffectiveBackend(rawUrl, hasCustomUrl)
        if (!resolution.isConfigured || resolution.activeUrl.isBlank()) {
            return@withContext BackendHealthCheckResult(
                reachable = false,
                aiConfigured = false,
                message = resolution.guidanceMessage ?: "No optional proxy configured.",
                testedUrl = rawUrl.trim()
            )
        }

        val targetUrl = resolution.activeUrl
        try {
            val builder = Request.Builder()
                .url("$targetUrl/api/health")
                .header("Accept", "application/json")
                .get()
            if (authToken.isNotBlank()) {
                builder.header("Authorization", "Bearer $authToken")
            }

            healthClient.newCall(builder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext BackendHealthCheckResult(
                        reachable = false,
                        aiConfigured = false,
                        message = "Proxy returned HTTP ${resp.code} at $targetUrl.",
                        testedUrl = targetUrl
                    )
                }
                val json = JSONObject(body)
                val aiConfigured = json.optBoolean("aiConfigured", false)
                val spotifyConfigured = json.optBoolean("spotifyConfigured", false)
                val provider = json.optString("provider", "proxy")
                val model = json.optString("model", "")
                BackendHealthCheckResult(
                    reachable = true,
                    aiConfigured = aiConfigured,
                    spotifyConfigured = spotifyConfigured,
                    provider = provider,
                    model = model,
                    message = "Proxy connected at $targetUrl",
                    testedUrl = targetUrl
                )
            }
        } catch (e: Exception) {
            BackendHealthCheckResult(
                reachable = false,
                aiConfigured = false,
                message = "Could not reach optional proxy at $targetUrl (${e.javaClass.simpleName}).",
                testedUrl = targetUrl
            )
        }
    }

    suspend fun generatePlaylist(
        engineMode: AiEngineMode,
        request: AiPlaylistRequest,
        excludedTracks: List<MusicTrack>,
        onProgress: suspend (String) -> Unit
    ): AiGenerationOutcome = withContext(Dispatchers.IO) {
        when (engineMode) {
            AiEngineMode.LOCAL_QWEN3 -> generateWithLocalQwen3(request, excludedTracks, onProgress)
            AiEngineMode.CLOUD_OPENROUTER -> generateWithOpenRouter(request, excludedTracks, onProgress)
            AiEngineMode.CATALOG_FALLBACK -> generateWithCatalogFallback(request, excludedTracks, onProgress)
        }
    }

    suspend fun refinePlaylist(
        engineMode: AiEngineMode,
        request: AiPlaylistRequest,
        currentPlaylist: GeneratedPlaylistResult,
        refinementPrompt: String,
        excludedTracks: List<MusicTrack>,
        onProgress: suspend (String) -> Unit
    ): AiGenerationOutcome = withContext(Dispatchers.IO) {
        when (engineMode) {
            AiEngineMode.LOCAL_QWEN3 -> refineWithLocalQwen3(request, currentPlaylist, refinementPrompt, excludedTracks, onProgress)
            AiEngineMode.CLOUD_OPENROUTER -> refineWithOpenRouter(request, currentPlaylist, refinementPrompt, excludedTracks, onProgress)
            AiEngineMode.CATALOG_FALLBACK -> refineWithCatalogFallback(request, currentPlaylist, refinementPrompt, excludedTracks, onProgress)
        }
    }

    suspend fun regenerateSingleTrack(
        engineMode: AiEngineMode,
        request: AiPlaylistRequest,
        replacingTrack: AiGeneratedTrack,
        existingTracks: List<AiGeneratedTrack>,
        excludedTracks: List<MusicTrack>
    ): Result<AiGeneratedTrack> = withContext(Dispatchers.IO) {
        val existingSet = buildNormalizedKeySet(existingTracks.map { it.track } + excludedTracks)
        val existingVideoIds = existingTracks.map { it.track.videoId }.toMutableSet()

        val aiSuggestion: AiSuggestedTrack? = when (engineMode) {
            AiEngineMode.LOCAL_QWEN3 -> {
                if (LocalAiModelManager.state.value.isModelInstalled) {
                    val sys = "Return ONLY one valid JSON object for a real verifiable song replacement."
                    val user = AiPromptProtocol.buildSingleTrackUserPrompt(request, replacingTrack, existingTracks)
                    LocalAiModelManager.runLocalInference(
                        systemPrompt = sys,
                        userPrompt = user,
                        maxTokens = 320,
                        temperature = 0.25f,
                        jsonSchema = AiPromptProtocol.SINGLE_TRACK_JSON_SCHEMA
                    )
                        .getOrNull()
                        ?.let(AiPromptProtocol::parseSingleTrackSuggestion)
                } else null
            }
            AiEngineMode.CLOUD_OPENROUTER -> {
                val sys = "Return ONLY one valid JSON object for a real verifiable song replacement."
                val user = AiPromptProtocol.buildSingleTrackUserPrompt(request, replacingTrack, existingTracks)
                when (val res = OpenRouterClient.chatCompletion(sys, user, maxTokens = 320, temperature = 0.25, allowCache = false)) {
                    is OpenRouterResult.Success -> AiPromptProtocol.parseSingleTrackSuggestion(res.content)
                    is OpenRouterResult.Failure -> null
                }
            }
            AiEngineMode.CATALOG_FALLBACK -> null
        }

        if (aiSuggestion != null) {
            val verified = verifySingleSuggestion(aiSuggestion, request, existingSet, existingVideoIds)
            if (verified != null) return@withContext Result.success(verified)
        }

        // Real catalog discovery replacement
        val enrichedRequest = enrichRequestFromNaturalPrompt(request)
        val queries = buildCatalogDiscoveryQueries(enrichedRequest)
        for (query in queries.shuffled()) {
            val itunesHits = searchItunes(query, limit = 10)
            for (hit in itunesHits.shuffled()) {
                if (!enrichedRequest.explicitAllowed && hit.isExplicit) continue
                val key = normalizeKey(hit.title, hit.artist)
                if (key in existingSet) continue
                val ytMatch = findBestYouTubeMatch(hit.title, hit.artist, enrichedRequest.explicitAllowed) ?: continue
                if (ytMatch.videoId in existingVideoIds) continue
                return@withContext Result.success(
                    AiGeneratedTrack(
                        track = ytMatch.copy(
                            thumbnailUrl = ytMatch.thumbnailUrl.ifBlank { hit.artworkUrl }
                        ),
                        reason = buildCatalogReason(enrichedRequest, hit, query),
                        album = hit.album,
                        genre = hit.genre,
                        releaseYear = hit.releaseYear,
                        isExplicit = hit.isExplicit,
                        durationMs = hit.durationMs,
                        catalogSource = "iTunes + YouTube Music"
                    )
                )
            }
        }
        Result.failure(IllegalStateException("No alternative verified track found in catalog."))
    }

    private suspend fun generateWithLocalQwen3(
        request: AiPlaylistRequest,
        excludedTracks: List<MusicTrack>,
        onProgress: suspend (String) -> Unit
    ): AiGenerationOutcome {
        val sys = AiPromptProtocol.buildGenerationSystemPrompt(compactForSmallLocalModel = true)
        val user = AiPromptProtocol.buildGenerationUserPrompt(request, excludedTracks, maxTracks = 10)

        var parsed: AiPromptProtocol.ParsedAiPlaylistPlan? = null
        var lastErr: String? = null

        for (attempt in 1..2) {
            if (attempt == 2) {
                onProgress("Retrying Local Qwen3 with strict JSON constraint...")
            }
            val rawRes = try {
                LocalAiModelManager.runLocalInference(
                    systemPrompt = sys,
                    userPrompt = if (attempt == 1) user else "$user\nRespond ONLY with compact valid JSON starting with { and ending with }.",
                    maxTokens = 1200,
                    temperature = if (attempt == 1) 0.35f else 0.15f,
                    jsonSchema = AiPromptProtocol.PLAYLIST_JSON_SCHEMA,
                    onStatus = onProgress
                )
            } catch (ce: CancellationException) {
                throw ce
            }

            val rawText = rawRes.getOrElse { err ->
                return AiGenerationOutcome.EngineFailure(
                    engine = AiEngineMode.LOCAL_QWEN3,
                    message = err.message ?: "Local Qwen3 inference could not run."
                )
            }

            parsed = AiPromptProtocol.parsePlaylistPlan(rawText)
            if (parsed != null) break
            lastErr = "Local Qwen3 returned invalid JSON after $attempt attempt(s)."
        }

        val validPlan = parsed ?: return AiGenerationOutcome.EngineFailure(
            engine = AiEngineMode.LOCAL_QWEN3,
            message = "$lastErr Try simplifying your prompt, or switch to Cloud AI / Catalog Fallback."
        )

        val variantName = LocalAiModelManager.state.value.selectedVariant.displayName
        return resolvePlanAgainstRealCatalog(
            parsed = validPlan,
            request = request,
            excludedTracks = excludedTracks,
            keptTracks = emptyList(),
            source = PlaylistGenerationSource.LOCAL_QWEN3,
            modelInfo = variantName,
            onProgress = onProgress
        )
    }

    private suspend fun generateWithOpenRouter(
        request: AiPlaylistRequest,
        excludedTracks: List<MusicTrack>,
        onProgress: suspend (String) -> Unit
    ): AiGenerationOutcome {
        onProgress("Interpreting prompt with OpenRouter free model...")
        val sys = AiPromptProtocol.buildGenerationSystemPrompt(compactForSmallLocalModel = false)
        val user = AiPromptProtocol.buildGenerationUserPrompt(request, excludedTracks, maxTracks = 18)

        for (attempt in 1..2) {
            if (attempt == 2) {
                onProgress("Retrying OpenRouter with strict JSON-only instructions...")
            }
            val res = OpenRouterClient.chatCompletion(
                systemPrompt = sys,
                userPrompt = if (attempt == 1) user else "$user\nIMPORTANT: Return ONLY raw JSON object with playlistTitle and tracks array. No prose, no markdown, no tools.",
                maxTokens = 1300,
                temperature = if (attempt == 1) 0.35 else 0.15,
                allowCache = attempt == 1
            )
            when (res) {
                is OpenRouterResult.Failure -> return AiGenerationOutcome.EngineFailure(
                    engine = AiEngineMode.CLOUD_OPENROUTER,
                    message = res.message
                )
                is OpenRouterResult.Success -> {
                    val parsed = AiPromptProtocol.parsePlaylistPlan(res.content)
                    if (parsed != null) {
                        val cacheTag = if (res.fromCache) " • cached" else ""
                        return resolvePlanAgainstRealCatalog(
                            parsed = parsed,
                            request = request,
                            excludedTracks = excludedTracks,
                            keptTracks = emptyList(),
                            source = PlaylistGenerationSource.CLOUD_OPENROUTER,
                            modelInfo = "${res.actualModelId}$cacheTag",
                            onProgress = onProgress
                        )
                    }
                    if (attempt == 2) {
                        return AiGenerationOutcome.EngineFailure(
                            engine = AiEngineMode.CLOUD_OPENROUTER,
                            message = "OpenRouter free model (${res.actualModelId}) returned invalid JSON twice. Select another verified `:free` model or switch to Local Qwen3 / Catalog Fallback."
                        )
                    }
                }
            }
        }
        return AiGenerationOutcome.EngineFailure(
            engine = AiEngineMode.CLOUD_OPENROUTER,
            message = "OpenRouter could not generate a valid playlist plan."
        )
    }

    private suspend fun refineWithLocalQwen3(
        request: AiPlaylistRequest,
        currentPlaylist: GeneratedPlaylistResult,
        refinementPrompt: String,
        excludedTracks: List<MusicTrack>,
        onProgress: suspend (String) -> Unit
    ): AiGenerationOutcome {
        val sys = AiPromptProtocol.buildRefinementSystemPrompt()
        val user = AiPromptProtocol.buildRefinementUserPrompt(request, currentPlaylist.tracks, refinementPrompt, excludedTracks)

        val rawText = LocalAiModelManager.runLocalInference(
            systemPrompt = sys,
            userPrompt = user,
            maxTokens = 1000,
            temperature = 0.25f,
            jsonSchema = AiPromptProtocol.PLAYLIST_JSON_SCHEMA,
            onStatus = onProgress
        ).getOrElse { err ->
            return AiGenerationOutcome.EngineFailure(
                engine = AiEngineMode.LOCAL_QWEN3,
                message = err.message ?: "Local Qwen3 refinement failed."
            )
        }

        val parsed = AiPromptProtocol.parsePlaylistPlan(rawText, fallbackTitle = currentPlaylist.title)
            ?: return AiGenerationOutcome.EngineFailure(
                engine = AiEngineMode.LOCAL_QWEN3,
                message = "Local Qwen3 refinement returned malformed JSON. Try again or use Catalog Fallback."
            )

        val kept = selectKeptTracks(currentPlaylist.tracks, parsed.keepExistingIndices, refinementPrompt)
        return resolvePlanAgainstRealCatalog(
            parsed = parsed,
            request = request,
            excludedTracks = excludedTracks,
            keptTracks = kept,
            source = PlaylistGenerationSource.LOCAL_QWEN3,
            modelInfo = LocalAiModelManager.state.value.selectedVariant.displayName,
            onProgress = onProgress
        )
    }

    private suspend fun refineWithOpenRouter(
        request: AiPlaylistRequest,
        currentPlaylist: GeneratedPlaylistResult,
        refinementPrompt: String,
        excludedTracks: List<MusicTrack>,
        onProgress: suspend (String) -> Unit
    ): AiGenerationOutcome {
        onProgress("Refining playlist with OpenRouter free model...")
        val sys = AiPromptProtocol.buildRefinementSystemPrompt()
        val user = AiPromptProtocol.buildRefinementUserPrompt(request, currentPlaylist.tracks, refinementPrompt, excludedTracks)

        return when (val res = OpenRouterClient.chatCompletion(sys, user, maxTokens = 1100, allowCache = false)) {
            is OpenRouterResult.Failure -> AiGenerationOutcome.EngineFailure(
                engine = AiEngineMode.CLOUD_OPENROUTER,
                message = res.message
            )
            is OpenRouterResult.Success -> {
                val parsed = AiPromptProtocol.parsePlaylistPlan(res.content, fallbackTitle = currentPlaylist.title)
                    ?: return AiGenerationOutcome.EngineFailure(
                        engine = AiEngineMode.CLOUD_OPENROUTER,
                        message = "OpenRouter returned invalid refinement JSON. Retry or try Catalog Fallback."
                    )
                val kept = selectKeptTracks(currentPlaylist.tracks, parsed.keepExistingIndices, refinementPrompt)
                resolvePlanAgainstRealCatalog(
                    parsed = parsed,
                    request = request,
                    excludedTracks = excludedTracks,
                    keptTracks = kept,
                    source = PlaylistGenerationSource.CLOUD_OPENROUTER,
                    modelInfo = res.actualModelId,
                    onProgress = onProgress
                )
            }
        }
    }

    /**
     * Deterministic refinement for Catalog Fallback — preserves tracks that still match
     * instead of regenerating the whole playlist unnecessarily.
     */
    private suspend fun refineWithCatalogFallback(
        request: AiPlaylistRequest,
        currentPlaylist: GeneratedPlaylistResult,
        refinementPrompt: String,
        excludedTracks: List<MusicTrack>,
        onProgress: suspend (String) -> Unit
    ): AiGenerationOutcome {
        onProgress("Applying refinement to existing playlist...")
        val lower = refinementPrompt.lowercase()
        val currentTracks = currentPlaylist.tracks.toMutableList()

        // Handle "make it shorter"
        if ("shorter" in lower || "fewer" in lower) {
            val keepCount = (currentTracks.size * 0.65f).toInt().coerceAtLeast(3)
            val shortened = currentTracks.take(keepCount)
            return AiGenerationOutcome.Success(
                currentPlaylist.copy(
                    tracks = shortened,
                    source = PlaylistGenerationSource.CATALOG_FALLBACK,
                    modelInfo = "Catalog Fallback • Shortened"
                )
            )
        }

        // Handle "replace the last N tracks"
        val replaceLastMatch = Regex("""replace\s+(?:the\s+)?last\s+(\d+|one|two|three|four|five)""").find(lower)
        val replaceCount = replaceLastMatch?.groupValues?.getOrNull(1)?.let { token ->
            token.toIntOrNull() ?: when (token) {
                "one" -> 1
                "two" -> 2
                "three" -> 3
                "four" -> 4
                "five" -> 5
                else -> 3
            }
        }

        val keptTracks = when {
            replaceCount != null -> currentTracks.dropLast(replaceCount.coerceIn(1, currentTracks.size))
            "remove energetic" in lower || "less energetic" in lower || "calmer" in lower ->
                currentTracks.filterNot { (it.estimatedBpm ?: 0) >= 125 || "phonk" in it.genre.lowercase() || "metal" in it.genre.lowercase() }
            else -> currentTracks
        }

        val neededNew = when {
            replaceCount != null -> replaceCount
            "add more" in lower || "more " in lower -> 5
            else -> (currentTracks.size - keptTracks.size).coerceAtLeast(4)
        }

        val refinedRequest = enrichRequestFromNaturalPrompt(
            request.copy(
                naturalPrompt = buildString {
                    if ("similar to the first track" in lower && currentTracks.isNotEmpty()) {
                        append("${currentTracks.first().track.artist} ${currentTracks.first().track.title} ")
                    }
                    append(refinementPrompt)
                }.trim()
            )
        )

        val seenKeys = buildNormalizedKeySet(keptTracks.map { it.track } + currentTracks.map { it.track } + excludedTracks).toMutableSet()
        val seenIds = (keptTracks.map { it.track.videoId } + currentTracks.map { it.track.videoId } + excludedTracks.map { it.videoId }).toMutableSet()
        val added = discoverCatalogTracks(
            request = refinedRequest,
            extraQueries = listOf(refinementPrompt),
            seenKeys = seenKeys,
            seenVideoIds = seenIds,
            maxToFind = neededNew,
            onProgress = onProgress
        )

        val merged = keptTracks + added
        if (merged.isEmpty()) {
            return AiGenerationOutcome.CatalogFailure("Could not find verified tracks for that refinement.")
        }

        return AiGenerationOutcome.Success(
            currentPlaylist.copy(
                tracks = merged,
                source = PlaylistGenerationSource.CATALOG_FALLBACK,
                modelInfo = "Catalog Fallback • Refined"
            )
        )
    }

    private fun selectKeptTracks(
        currentTracks: List<AiGeneratedTrack>,
        keepIndices: List<Int>,
        refinementPrompt: String
    ): List<AiGeneratedTrack> {
        if (keepIndices.isNotEmpty()) {
            return keepIndices.mapNotNull { currentTracks.getOrNull(it) }.distinctBy { it.track.videoId }
        }
        val lower = refinementPrompt.lowercase()
        val replaceLast = Regex("""replace\s+(?:the\s+)?last\s+(\d+|five|four|three|two|one)""").find(lower)
        if (replaceLast != null) {
            val n = replaceLast.groupValues[1].toIntOrNull() ?: when (replaceLast.groupValues[1]) {
                "five" -> 5; "four" -> 4; "three" -> 3; "two" -> 2; else -> 1
            }
            return currentTracks.dropLast(n.coerceIn(1, currentTracks.size))
        }
        return emptyList()
    }

    private suspend fun resolvePlanAgainstRealCatalog(
        parsed: AiPromptProtocol.ParsedAiPlaylistPlan,
        request: AiPlaylistRequest,
        excludedTracks: List<MusicTrack>,
        keptTracks: List<AiGeneratedTrack>,
        source: PlaylistGenerationSource,
        modelInfo: String,
        onProgress: suspend (String) -> Unit
    ): AiGenerationOutcome {
        val seenKeys = buildNormalizedKeySet(keptTracks.map { it.track } + excludedTracks).toMutableSet()
        val seenVideoIds = (keptTracks.map { it.track.videoId } + excludedTracks.map { it.videoId }).toMutableSet()
        val verified = keptTracks.toMutableList()

        val targetMs = request.targetDurationMinutes.coerceIn(10, 120) * 60_000L
        val targetCount = (request.targetDurationMinutes / 3.5f).toInt().coerceIn(5, 28)
        var cumulativeMs = keptTracks.sumOf { if (it.durationMs > 0L) it.durationMs else 210_000L }

        for ((index, suggestion) in parsed.suggestions.withIndex()) {
            if (cumulativeMs >= targetMs * 1.12f && verified.size >= targetCount) break
            onProgress("Verifying in music catalog (${index + 1}/${parsed.suggestions.size})...")
            val item = verifySingleSuggestion(suggestion, request, seenKeys, seenVideoIds) ?: continue
            seenKeys.add(normalizeKey(item.track.title, item.track.artist))
            seenKeys.add(normalizeKey(suggestion.title, suggestion.artist))
            seenVideoIds.add(item.track.videoId)
            cumulativeMs += if (item.durationMs > 0L) item.durationMs else 210_000L
            verified.add(item)
        }

        // Supplement from AI's structured search queries if suggestions didn't reach target count
        if (verified.size < targetCount && parsed.searchQueries.isNotEmpty()) {
            val remaining = (targetCount - verified.size).coerceAtLeast(1)
            val supplemented = discoverCatalogTracks(
                request = enrichRequestFromNaturalPrompt(request),
                extraQueries = parsed.searchQueries,
                seenKeys = seenKeys,
                seenVideoIds = seenVideoIds,
                maxToFind = remaining,
                onProgress = onProgress
            )
            verified.addAll(supplemented)
        }

        if (verified.isEmpty()) {
            val offlineHint = if (source == PlaylistGenerationSource.LOCAL_QWEN3) {
                "Local Qwen3 interpreted your prompt offline, but resolving playable tracks requires internet access to search the YouTube/iTunes catalog."
            } else {
                "AI suggested ${parsed.suggestions.size} tracks, but none could be verified in the music catalog. Check your internet connection or broaden filters."
            }
            return AiGenerationOutcome.CatalogFailure(
                message = offlineHint,
                planOnly = parsed.curationPlan,
                engineUsed = source
            )
        }

        val notice = if (verified.size < (targetCount / 2).coerceAtLeast(3)) {
            "Found ${verified.size} verified playable tracks (fewer than requested for ${request.targetDurationMinutes}m). Try broadening your filters."
        } else null

        return AiGenerationOutcome.Success(
            GeneratedPlaylistResult(
                title = parsed.playlistTitle,
                description = parsed.description,
                vibeSummary = parsed.vibeSummary,
                curationPlan = parsed.curationPlan,
                tracks = verified,
                source = source,
                modelInfo = modelInfo,
                catalogNotice = notice
            )
        )
    }

    suspend fun generateWithCatalogFallback(
        request: AiPlaylistRequest,
        excludedTracks: List<MusicTrack>,
        onProgress: suspend (String) -> Unit
    ): AiGenerationOutcome = withContext(Dispatchers.IO) {
        onProgress("Parsing prompt & querying music catalogs...")
        val effectiveRequest = enrichRequestFromNaturalPrompt(request)
        val seenKeys = buildNormalizedKeySet(excludedTracks).toMutableSet()
        val seenVideoIds = excludedTracks.map { it.videoId }.toMutableSet()
        val targetCount = (effectiveRequest.targetDurationMinutes / 3.5f).toInt().coerceIn(5, 28)

        val collected = discoverCatalogTracks(
            request = effectiveRequest,
            extraQueries = emptyList(),
            seenKeys = seenKeys,
            seenVideoIds = seenVideoIds,
            maxToFind = targetCount,
            onProgress = onProgress
        )

        if (collected.isEmpty()) {
            return@withContext AiGenerationOutcome.CatalogFailure(
                "Could not find verifiable tracks matching your prompt/filters. Check your network connection or broaden your description."
            )
        }

        val moodLabel = (effectiveRequest.moods + listOfNotNull(effectiveRequest.customMood.takeIf { it.isNotBlank() }))
            .take(2)
            .joinToString(" & ")
            .ifBlank { effectiveRequest.activity.ifBlank { effectiveRequest.genres.firstOrNull() ?: "Catalog" } }

        AiGenerationOutcome.Success(
            GeneratedPlaylistResult(
                title = "$moodLabel Mix",
                description = "Built directly from iTunes & YouTube Music catalog search (no AI model used).",
                vibeSummary = listOfNotNull(
                    effectiveRequest.genres.take(2).joinToString(", ").takeIf { it.isNotBlank() },
                    effectiveRequest.language.takeIf { it != "Any" },
                    effectiveRequest.decade.takeIf { it != "Any" },
                    effectiveRequest.bpmRange.takeIf { it != "Any" }
                ).joinToString(" • "),
                curationPlan = AiCurationPlan(
                    interpretedMoods = effectiveRequest.moods,
                    interpretedGenres = effectiveRequest.genres,
                    languages = listOfNotNull(effectiveRequest.language.takeIf { it != "Any" }),
                    tempoRange = effectiveRequest.bpmRange.takeIf { it != "Any" }.orEmpty(),
                    sonicCharacter = "Deterministic catalog recommendation mode (no AI engine active)",
                    listeningContext = effectiveRequest.activity
                ),
                tracks = collected,
                source = PlaylistGenerationSource.CATALOG_FALLBACK,
                modelInfo = "Catalog Recommendation Mode"
            )
        )
    }

    private suspend fun discoverCatalogTracks(
        request: AiPlaylistRequest,
        extraQueries: List<String>,
        seenKeys: MutableSet<String>,
        seenVideoIds: MutableSet<String>,
        maxToFind: Int,
        onProgress: suspend (String) -> Unit
    ): List<AiGeneratedTrack> {
        val queries = (extraQueries + buildCatalogDiscoveryQueries(request)).distinct().filter { it.isNotBlank() }
        val candidates = mutableListOf<Pair<ItunesMetadata, String>>()

        for ((index, query) in queries.take(6).withIndex()) {
            onProgress("Searching music catalog (${index + 1}/${queries.take(6).size})...")
            val hits = searchItunes(query, limit = 12)
            for (hit in hits) {
                if (!request.explicitAllowed && hit.isExplicit) continue
                if (!matchesDecadeFilter(hit.releaseYear, request.decade)) continue
                val key = normalizeKey(hit.title, hit.artist)
                if (key !in seenKeys && candidates.none { normalizeKey(it.first.title, it.first.artist) == key }) {
                    candidates.add(hit to query)
                }
            }
            if (candidates.size >= maxToFind * 2) break
        }

        val collected = mutableListOf<AiGeneratedTrack>()
        for ((hit, matchedQuery) in candidates.take(maxToFind * 2)) {
            if (collected.size >= maxToFind) break
            onProgress("Verifying playable tracks (${collected.size}/$maxToFind)...")
            val ytTrack = findBestYouTubeMatch(hit.title, hit.artist, request.explicitAllowed) ?: continue
            val key = normalizeKey(hit.title, hit.artist)
            if (!seenVideoIds.add(ytTrack.videoId)) continue
            seenKeys.add(key)

            val durationMs = hit.durationMs.takeIf { it > 0L } ?: parseDurationMs(ytTrack.duration)
            collected.add(
                AiGeneratedTrack(
                    track = ytTrack.copy(
                        thumbnailUrl = ytTrack.thumbnailUrl.ifBlank { hit.artworkUrl },
                        album = ytTrack.album.ifBlank { hit.album },
                        genre = ytTrack.genre.ifBlank { hit.genre }
                    ),
                    reason = buildCatalogReason(request, hit, matchedQuery),
                    album = hit.album,
                    genre = hit.genre,
                    releaseYear = hit.releaseYear,
                    isExplicit = hit.isExplicit,
                    durationMs = durationMs,
                    catalogSource = "iTunes + YouTube Music"
                )
            )
        }

        if (collected.size < minOf(4, maxToFind)) {
            for (query in queries.take(4)) {
                if (collected.size >= maxToFind) break
                onProgress("Searching YouTube Music directly...")
                when (val ytRes = InnerTubeClient.searchWithResult(query)) {
                    is YouTubeSearchResult.Success -> {
                        for (track in ytRes.tracks) {
                            if (collected.size >= maxToFind) break
                            if (!request.explicitAllowed && isLikelyExplicitTitle(track.title)) continue
                            val key = normalizeKey(track.title, track.artist)
                            if (!seenKeys.add(key) || !seenVideoIds.add(track.videoId)) continue
                            collected.add(
                                AiGeneratedTrack(
                                    track = track,
                                    reason = "Verified YouTube Music catalog match for \"$query\".",
                                    durationMs = parseDurationMs(track.duration),
                                    catalogSource = "YouTube Music"
                                )
                            )
                        }
                    }
                    is YouTubeSearchResult.Failure -> Unit
                }
            }
        }
        return collected
    }

    internal fun enrichRequestFromNaturalPrompt(request: AiPlaylistRequest): AiPlaylistRequest {
        val prompt = request.naturalPrompt.trim()
        if (prompt.isBlank()) return request
        val lower = prompt.lowercase()

        val extractedDuration = Regex("""(\d{2,3})\s*[-]?\s*(?:min|minute|minutes|m)\b""")
            .find(lower)
            ?.groupValues?.getOrNull(1)
            ?.toIntOrNull()
            ?.coerceIn(10, 120)
            ?: request.targetDurationMinutes

        val knownMoods = listOf(
            "melancholic", "rainy", "dreamy", "nostalgic", "happy", "sad",
            "energetic", "aggressive", "relaxed", "chill", "romantic",
            "focus", "late night", "2 am", "midnight", "psychedelic"
        )
        val matchedMoods = (request.moods + knownMoods.filter { it in lower }
            .map { it.replaceFirstChar { c -> c.uppercase() } }).distinct()

        val knownGenres = listOf(
            "indie", "lo-fi", "lofi", "pop", "hip-hop", "hip hop", "phonk",
            "rock", "electronic", "jazz", "r&b", "ambient", "classical",
            "synthwave", "acoustic", "psychedelic", "dream pop"
        )
        val matchedGenres = (request.genres + knownGenres.filter { it in lower }
            .map {
                when (it) {
                    "lofi" -> "Lo-Fi"
                    "hip hop" -> "Hip-Hop"
                    "r&b" -> "R&B"
                    else -> it.replaceFirstChar { c -> c.uppercase() }
                }
            }).distinct()

        val detectedLanguages = listOf("Hindi", "Spanish", "Japanese", "Korean", "French", "English")
            .filter { it.lowercase() in lower }
        val lang = if (request.language == "Any" && detectedLanguages.isNotEmpty()) {
            detectedLanguages.joinToString(" & ")
        } else {
            request.language
        }

        val activity = when {
            request.activity.isNotBlank() -> request.activity
            "gym" in lower || "workout" in lower -> "Gym"
            "driv" in lower || "2 am" in lower -> "Driving"
            "study" in lower -> "Studying"
            "sleep" in lower -> "Sleeping"
            "walk" in lower -> "Walking"
            else -> ""
        }

        return request.copy(
            moods = matchedMoods,
            genres = matchedGenres,
            language = lang,
            activity = activity,
            targetDurationMinutes = extractedDuration
        )
    }

    private suspend fun verifySingleSuggestion(
        suggestion: AiSuggestedTrack,
        request: AiPlaylistRequest,
        seenKeys: Set<String>,
        seenVideoIds: Set<String>
    ): AiGeneratedTrack? {
        val rawKey = normalizeKey(suggestion.title, suggestion.artist)
        if (rawKey in seenKeys) return null

        val itunesMatches = searchItunes("${suggestion.artist} ${suggestion.title}", limit = 5)
        val nonExplicitItunes = itunesMatches.firstOrNull { !it.isExplicit }
        val chosenItunes = if (request.explicitAllowed) {
            itunesMatches.firstOrNull()
        } else {
            if (itunesMatches.isNotEmpty() && nonExplicitItunes == null) return null
            nonExplicitItunes
        }

        val canonicalTitle = chosenItunes?.title?.takeIf { it.isNotBlank() } ?: suggestion.title
        val canonicalArtist = chosenItunes?.artist?.takeIf { it.isNotBlank() } ?: suggestion.artist
        if (normalizeKey(canonicalTitle, canonicalArtist) in seenKeys) return null

        val ytTrack = findBestYouTubeMatch(canonicalTitle, canonicalArtist, request.explicitAllowed)
            ?: return null
        if (ytTrack.videoId in seenVideoIds) return null

        val durMs = chosenItunes?.durationMs?.takeIf { it > 0L } ?: parseDurationMs(ytTrack.duration)
        return AiGeneratedTrack(
            track = ytTrack.copy(
                thumbnailUrl = ytTrack.thumbnailUrl.ifBlank { chosenItunes?.artworkUrl.orEmpty() },
                album = chosenItunes?.album.orEmpty(),
                genre = chosenItunes?.genre?.ifBlank { suggestion.genre } ?: suggestion.genre
            ),
            reason = suggestion.reason,
            album = chosenItunes?.album.orEmpty(),
            genre = chosenItunes?.genre?.ifBlank { suggestion.genre } ?: suggestion.genre,
            releaseYear = chosenItunes?.releaseYear.orEmpty(),
            isExplicit = chosenItunes?.isExplicit ?: false,
            estimatedBpm = suggestion.estimatedBpm,
            durationMs = durMs,
            catalogSource = if (chosenItunes != null) "iTunes + YouTube Music" else "YouTube Music"
        )
    }

    private suspend fun findBestYouTubeMatch(
        title: String,
        artist: String,
        explicitAllowed: Boolean
    ): MusicTrack? {
        val query = if (explicitAllowed) "$artist $title" else "$artist $title clean"
        return when (val res = InnerTubeClient.searchWithResult(query)) {
            is YouTubeSearchResult.Success -> {
                val filtered = if (explicitAllowed) {
                    res.tracks
                } else {
                    res.tracks.filterNot { isLikelyExplicitTitle(it.title) }
                }
                val targetTitleNorm = normalizeToken(title)
                filtered.firstOrNull { track ->
                    val norm = normalizeToken(track.title)
                    norm.contains(targetTitleNorm) || targetTitleNorm.contains(norm)
                } ?: filtered.firstOrNull()
            }
            is YouTubeSearchResult.Failure -> null
        }
    }

    private fun searchItunes(query: String, limit: Int): List<ItunesMetadata> {
        val clean = query.trim()
        if (clean.isBlank()) return emptyList()
        return try {
            val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
                .addQueryParameter("term", clean)
                .addQueryParameter("media", "music")
                .addQueryParameter("entity", "song")
                .addQueryParameter("limit", limit.toString())
                .build()

            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()

            InnerTubeClient.httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string().orEmpty()
                val results = JSONObject(body).optJSONArray("results") ?: return emptyList()
                buildList {
                    for (i in 0 until results.length()) {
                        val obj = results.optJSONObject(i) ?: continue
                        val trackName = obj.optString("trackName", "").trim()
                        val artistName = obj.optString("artistName", "").trim()
                        if (trackName.isBlank() || artistName.isBlank()) continue
                        val artwork = obj.optString("artworkUrl100", "").replace("100x100bb", "600x600bb")
                        val releaseRaw = obj.optString("releaseDate", "")
                        val year = releaseRaw.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
                        val explicitness = obj.optString("trackExplicitness", "")
                        add(
                            ItunesMetadata(
                                title = trackName,
                                artist = artistName,
                                album = obj.optString("collectionName", "").trim(),
                                artworkUrl = artwork,
                                durationMs = obj.optLong("trackTimeMillis", 0L),
                                genre = obj.optString("primaryGenreName", "").trim(),
                                releaseYear = year,
                                isExplicit = explicitness.equals("explicit", ignoreCase = true)
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "iTunes catalog lookup failed for '$clean': ${e.message}")
            emptyList()
        }
    }

    private fun buildCatalogDiscoveryQueries(request: AiPlaylistRequest): List<String> {
        val queries = linkedSetOf<String>()
        val primaryMood = request.moods.firstOrNull().orEmpty()
        val activity = request.activity
        val decade = request.decade.takeIf { it != "Any" }.orEmpty()
        val langTokens = request.language
            .takeIf { it != "Any" }
            ?.split("&", ",")
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()

        if (request.naturalPrompt.isNotBlank()) {
            val condensed = request.naturalPrompt
                .replace(Regex("""\b(i want|make me|create|give me|a playlist|for|something|with|include|mixture of|songs|music|that sounds like)\b""", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (condensed.isNotBlank()) queries.add(condensed.take(80))
        }

        if (langTokens.size > 1) {
            langTokens.forEach { lang ->
                val combo = listOf(lang, request.genres.firstOrNull().orEmpty(), primaryMood)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                if (combo.isNotBlank()) queries.add(combo)
            }
        }

        request.favoriteArtists.forEach { artist ->
            val combo = listOf(artist, primaryMood, request.genres.firstOrNull().orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(" ")
            if (combo.isNotBlank()) queries.add(combo)
        }
        request.genres.forEach { genre ->
            val combo = listOf(primaryMood, activity, genre, decade, langTokens.firstOrNull().orEmpty())
                .filter { it.isNotBlank() }
                .joinToString(" ")
            if (combo.isNotBlank()) queries.add(combo)
        }
        if (request.customMood.isNotBlank()) {
            queries.add("${request.customMood} ${request.genres.firstOrNull().orEmpty()}".trim())
        }
        if (queries.isEmpty()) {
            val base = listOf(primaryMood, activity, decade, langTokens.firstOrNull().orEmpty(), "music")
                .filter { it.isNotBlank() }
                .joinToString(" ")
            queries.add(base.ifBlank { "chill indie music" })
        }
        return queries.toList()
    }

    private fun buildCatalogReason(request: AiPlaylistRequest, hit: ItunesMetadata, query: String): String {
        val parts = mutableListOf<String>()
        if (hit.genre.isNotBlank()) parts.add(hit.genre)
        if (hit.releaseYear.isNotBlank()) parts.add(hit.releaseYear)
        if (request.moods.isNotEmpty()) parts.add(request.moods.first())
        return if (parts.isNotEmpty()) {
            "Catalog match (${parts.joinToString(" • ")}) for \"$query\"."
        } else {
            "Catalog search match for \"$query\"."
        }
    }

    private fun buildNormalizedKeySet(tracks: List<MusicTrack>): Set<String> =
        tracks.map { normalizeKey(it.title, it.artist) }.toSet()

    private fun normalizeKey(title: String, artist: String): String =
        "${normalizeToken(title)}::${normalizeToken(artist)}"

    private fun normalizeToken(value: String): String =
        value.lowercase()
            .replace(Regex("""\([^)]*\)|\[[^\]]*]"""), "")
            .replace(Regex("[^a-z0-9]"), "")

    private fun isLikelyExplicitTitle(title: String): Boolean {
        val lower = title.lowercase()
        return "explicit" in lower || "uncensored" in lower || "(e)" in lower
    }

    private fun matchesDecadeFilter(releaseYear: String, decade: String): Boolean {
        if (decade == "Any" || releaseYear.length != 4) return true
        val yr = releaseYear.toIntOrNull() ?: return true
        return when (decade) {
            "2020s" -> yr >= 2020
            "2010s" -> yr in 2010..2019
            "2000s" -> yr in 2000..2009
            "1990s" -> yr in 1990..1999
            "1980s" -> yr in 1980..1989
            "1970s" -> yr in 1970..1979
            "Classic" -> yr < 1980
            else -> true
        }
    }

    private fun parseDurationMs(text: String): Long {
        if (text.isBlank()) return 0L
        val parts = text.split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
            else -> 0L
        }
    }
}
