package com.pocketdev.sonance2.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Shared structured prompt builder, JSON schemas (for llama.cpp GBNF grammar constrained decoding),
 * and resilient JSON parser/repairer used by both Local AI (Qwen3) and Cloud AI (OpenRouter free).
 *
 * The LLM produces a validated recommendation plan + suggested real songs + search queries;
 * the existing YouTube/iTunes music catalog verifier resolves every track to real playable media.
 */
object AiPromptProtocol {

    /**
     * Compact JSON Schema passed to llama.cpp `withJsonSchema(...)` so Qwen3-1.7B is
     * constrained at the token-sampler level to emit syntactically valid JSON.
     */
    const val PLAYLIST_JSON_SCHEMA: String = """{"type":"object","properties":{"playlistTitle":{"type":"string"},"description":{"type":"string"},"vibeSummary":{"type":"string"},"keepExistingIndices":{"type":"array","items":{"type":"integer"}},"searchQueries":{"type":"array","items":{"type":"string"}},"tracks":{"type":"array","items":{"type":"object","properties":{"title":{"type":"string"},"artist":{"type":"string"},"reason":{"type":"string"},"genre":{"type":"string"},"estimatedBpm":{"type":"integer"},"estimatedDurationSec":{"type":"integer"}},"required":["title","artist"]}}},"required":["playlistTitle","tracks"]}"""

    const val SINGLE_TRACK_JSON_SCHEMA: String = """{"type":"object","properties":{"title":{"type":"string"},"artist":{"type":"string"},"reason":{"type":"string"},"genre":{"type":"string"},"estimatedBpm":{"type":"integer"},"estimatedDurationSec":{"type":"integer"}},"required":["title","artist"]}"""

    data class ParsedAiPlaylistPlan(
        val playlistTitle: String,
        val description: String,
        val vibeSummary: String,
        val curationPlan: AiCurationPlan,
        val suggestions: List<AiSuggestedTrack>,
        val searchQueries: List<String>,
        val keepExistingIndices: List<Int> = emptyList()
    )

    fun buildGenerationSystemPrompt(compactForSmallLocalModel: Boolean = false): String {
        if (compactForSmallLocalModel) {
            return """
You are a music curator. Output ONLY valid JSON matching this schema (no markdown, no extra text):
{"playlistTitle":"Title","description":"Short summary","vibeSummary":"Mood • Genre • Tempo","searchQueries":["q1","q2"],"tracks":[{"title":"Real Song","artist":"Real Artist","reason":"Short reason","genre":"Genre","estimatedBpm":100,"estimatedDurationSec":210}]}
Recommend ONLY real existing songs by real artists. Keep reasons under 10 words.
""".trimIndent()
        }
        return """
You are Sonance Music Curator, an expert musicologist.
Return ONLY a single valid raw JSON object. Do NOT wrap in markdown code fences. Do NOT call any tools or functions. Do NOT add commentary before or after the JSON.
Extract mood, genre, language, artist preferences, energy, tempo, duration, listening context, explicit rules, exclusions, and similarity references from the user's request.
Recommend ONLY real, well-known or authentic verifiable songs by real artists. NEVER invent fake songs, fake artists, or URLs.

Required JSON format:
{
  "playlistTitle": "Short evocative title",
  "description": "1-2 sentence description",
  "vibeSummary": "3 short descriptors separated by •",
  "curationPlan": {
    "interpretedMoods": ["mood1", "mood2"],
    "interpretedGenres": ["genre1", "genre2"],
    "languages": ["English"],
    "tempoRange": "e.g. 90-115 BPM",
    "sonicCharacter": "Concise sonic texture & context summary",
    "listeningContext": "e.g. Rainy late-night drive",
    "similarityReferences": ["Artist or Album"],
    "exclusions": ["excluded items"]
  },
  "searchQueries": ["query 1", "query 2", "query 3"],
  "tracks": [
    {
      "title": "Exact real song title",
      "artist": "Exact real primary artist",
      "reason": "Brief 1-sentence reason it matches",
      "genre": "Genre",
      "estimatedBpm": 100,
      "estimatedDurationSec": 215
    }
  ]
}
""".trimIndent()
    }

    fun buildGenerationUserPrompt(
        request: AiPlaylistRequest,
        excludedTracks: List<MusicTrack>,
        maxTracks: Int
    ): String = buildString {
        val targetCount = (request.targetDurationMinutes / 3.5f).toInt().coerceIn(5, maxTracks)
        if (request.naturalPrompt.isNotBlank()) {
            appendLine("Request: \"${request.naturalPrompt.trim()}\"")
        }
        if (request.moods.isNotEmpty() || request.customMood.isNotBlank()) {
            val allMoods = (request.moods + listOfNotNull(request.customMood.takeIf { it.isNotBlank() }))
            appendLine("Moods: ${allMoods.joinToString(", ")}")
        }
        if (request.activity.isNotBlank()) appendLine("Activity: ${request.activity}")
        if (request.genres.isNotEmpty()) appendLine("Genres: ${request.genres.joinToString(", ")}")
        if (request.favoriteArtists.isNotEmpty()) appendLine("Favorite Artists: ${request.favoriteArtists.joinToString(", ")}")
        if (request.language != "Any") appendLine("Languages: ${request.language}")
        if (request.decade != "Any") appendLine("Era: ${request.decade}")
        appendLine("Energy (0-1): ${"%.2f".format(request.energyLevel)}")
        if (request.bpmRange != "Any") appendLine("Tempo: ${request.bpmRange}")
        appendLine("Duration: ${request.targetDurationMinutes} minutes (~$targetCount songs)")
        appendLine("Explicit allowed: ${request.explicitAllowed}")
        if (excludedTracks.isNotEmpty()) {
            val exList = excludedTracks.take(10).joinToString("; ") { "${it.title} - ${it.artist}" }
            appendLine("Exclude: $exList")
        }
        appendLine("Return ONLY valid JSON with $targetCount real songs and 2-4 searchQueries.")
    }.trim()

    fun buildRefinementSystemPrompt(): String = """
You are Sonance Music Curator refining an EXISTING playlist.
Return ONLY a single valid raw JSON object (no markdown fences, no tool calls, no commentary).
Preserve existing tracks that still match by listing their 0-based indices in "keepExistingIndices". Put only new/replacement real songs in "tracks". Never invent fake tracks.
JSON keys: playlistTitle, description, vibeSummary, keepExistingIndices (array of ints), searchQueries (array of strings), tracks (array of {title, artist, reason, genre, estimatedBpm, estimatedDurationSec}).
""".trimIndent()

    fun buildRefinementUserPrompt(
        request: AiPlaylistRequest,
        currentTracks: List<AiGeneratedTrack>,
        refinementPrompt: String,
        excludedTracks: List<MusicTrack>
    ): String = buildString {
        appendLine("Refinement: \"${refinementPrompt.trim()}\"")
        if (request.naturalPrompt.isNotBlank()) {
            appendLine("Original request: \"${request.naturalPrompt.trim()}\"")
        }
        appendLine("Target duration: ${request.targetDurationMinutes} min; explicitAllowed=${request.explicitAllowed}")
        appendLine("Current tracks:")
        currentTracks.forEachIndexed { idx, item ->
            appendLine("[$idx] ${item.track.title} — ${item.track.artist}")
        }
        if (excludedTracks.isNotEmpty()) {
            val ex = excludedTracks.take(8).joinToString("; ") { "${it.title} - ${it.artist}" }
            appendLine("Avoid: $ex")
        }
        appendLine("Return ONLY valid JSON with keepExistingIndices and new replacement tracks.")
    }.trim()

    fun buildSingleTrackUserPrompt(
        request: AiPlaylistRequest,
        replacingTrack: AiGeneratedTrack,
        existingTracks: List<AiGeneratedTrack>
    ): String = buildString {
        appendLine("Return ONLY valid JSON for ONE real replacement song: {\"title\":\"...\",\"artist\":\"...\",\"reason\":\"...\",\"genre\":\"...\",\"estimatedBpm\":100,\"estimatedDurationSec\":210}")
        if (request.naturalPrompt.isNotBlank()) appendLine("Playlist vibe: ${request.naturalPrompt}")
        appendLine("Replacing: ${replacingTrack.track.title} — ${replacingTrack.track.artist}")
        appendLine("Do not repeat: ${existingTracks.take(15).joinToString("; ") { "${it.track.title} - ${it.track.artist}" }}")
        appendLine("Explicit allowed: ${request.explicitAllowed}")
    }.trim()

    /**
     * Resilient JSON extractor:
     * 1. Strips `<think>...</think>`, `<thought>...</thought>`, markdown fences, and BOM/control chars.
     * 2. Fixes double opening braces `{{` and trailing commas `,}` / `,]`.
     * 3. Extracts outermost balanced JSON object.
     * 4. If the model hit max_tokens and truncated the JSON mid-array, recovers all complete track objects
     *    and top-level metadata safely instead of discarding the entire output.
     */
    fun extractJsonObject(rawText: String): JSONObject? {
        if (rawText.isBlank()) return null

        var cleaned = rawText
            .replace("\uFEFF", "")
            .replace(Regex("""<think>[\s\S]*?</think>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""<thought>[\s\S]*?</thought>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""```(?:json|JSON)?\s*"""), "")
            .replace("```", "")
            .trim()

        // Strip unclosed <think> prefix if model stopped before </think>
        if (cleaned.startsWith("<think>", ignoreCase = true) && "{" in cleaned) {
            cleaned = cleaned.substring(cleaned.indexOf('{'))
        }

        // Fix accidental double brace from prefill mismatch (e.g. `{{ "playlistTitle": ...`)
        cleaned = cleaned.replace(Regex("""^\{\s*\{"""), "{")

        // Remove illegal trailing commas before } or ]
        val repaired = cleaned.replace(Regex(""",\s*([}\]])"""), "$1")

        // 1. Direct parse
        runCatching { return JSONObject(repaired) }

        // 2. Balanced outermost {...} slice
        val start = repaired.indexOf('{')
        if (start >= 0) {
            extractBalancedSlice(repaired, start)?.let { slice ->
                runCatching { return JSONObject(slice.replace(Regex(""",\s*([}\]])"""), "$1")) }
            }

            // 3. Truncated JSON recovery (e.g. small local model hit token limit mid-tracks array)
            recoverTruncatedPlaylistJson(repaired.substring(start))?.let { return it }
        }

        return null
    }

    private fun extractBalancedSlice(text: String, start: Int): String? {
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val ch = text[i]
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\' && inString) {
                escaped = true
                continue
            }
            if (ch == '"') {
                inString = !inString
                continue
            }
            if (!inString) {
                if (ch == '{') depth++
                else if (ch == '}') {
                    depth--
                    if (depth == 0) {
                        return text.substring(start, i + 1)
                    }
                }
            }
        }
        return null
    }

    /**
     * Recovers valid fields & complete track objects from a truncated JSON response.
     */
    private fun recoverTruncatedPlaylistJson(fragment: String): JSONObject? {
        val title = Regex(""""playlistTitle"\s*:\s*"((?:[^"\\]|\\.)*)"""").find(fragment)?.groupValues?.getOrNull(1)
        val desc = Regex(""""description"\s*:\s*"((?:[^"\\]|\\.)*)"""").find(fragment)?.groupValues?.getOrNull(1)
        val vibe = Regex(""""vibeSummary"\s*:\s*"((?:[^"\\]|\\.)*)"""").find(fragment)?.groupValues?.getOrNull(1)

        // Extract every complete `{...}` object containing both "title" and "artist"
        val tracks = JSONArray()
        var i = 0
        while (i < fragment.length) {
            val idx = fragment.indexOf('{', i)
            if (idx < 0) break
            if (idx == 0) {
                i = 1
                continue
            }
            val slice = extractBalancedSlice(fragment, idx)
            if (slice != null) {
                val obj = runCatching {
                    JSONObject(slice.replace(Regex(""",\s*([}\]])"""), "$1"))
                }.getOrNull()
                if (obj != null && obj.optString("title", "").isNotBlank() && obj.optString("artist", "").isNotBlank()) {
                    tracks.put(obj)
                }
                i = idx + slice.length
            } else {
                break
            }
        }

        val queries = JSONArray()
        Regex(""""searchQueries"\s*:\s*\[([^\]]*)]""").find(fragment)?.groupValues?.getOrNull(1)?.let { qBlock ->
            Regex(""""((?:[^"\\]|\\.)+)"""").findAll(qBlock).forEach { m ->
                queries.put(m.groupValues[1])
            }
        }

        if (tracks.length() == 0 && queries.length() == 0) return null

        return JSONObject().apply {
            put("playlistTitle", title?.ifBlank { "AI Curated Mix" } ?: "AI Curated Mix")
            if (!desc.isNullOrBlank()) put("description", desc)
            if (!vibe.isNullOrBlank()) put("vibeSummary", vibe)
            put("tracks", tracks)
            if (queries.length() > 0) put("searchQueries", queries)
        }
    }

    fun parsePlaylistPlan(rawText: String, fallbackTitle: String = "AI Curated Mix"): ParsedAiPlaylistPlan? {
        val root = extractJsonObject(rawText) ?: return null
        val title = root.optString("playlistTitle", "").trim()
            .ifBlank { root.optString("title", "").trim() }
            .ifBlank { fallbackTitle }
        val description = root.optString("description", "").trim()
        val vibeSummary = root.optString("vibeSummary", "").trim()

        val planObj = root.optJSONObject("curationPlan")
        val plan = AiCurationPlan(
            interpretedMoods = jsonStringList(planObj?.optJSONArray("interpretedMoods")),
            interpretedGenres = jsonStringList(planObj?.optJSONArray("interpretedGenres")),
            languages = jsonStringList(planObj?.optJSONArray("languages")),
            tempoRange = planObj?.optString("tempoRange", "")?.trim().orEmpty(),
            sonicCharacter = planObj?.optString("sonicCharacter", "")?.trim().orEmpty(),
            listeningContext = planObj?.optString("listeningContext", "")?.trim().orEmpty(),
            similarityReferences = jsonStringList(planObj?.optJSONArray("similarityReferences")),
            exclusions = jsonStringList(planObj?.optJSONArray("exclusions"))
        )

        val searchQueries = jsonStringList(root.optJSONArray("searchQueries"))
        val keepIndices = buildList {
            val arr = root.optJSONArray("keepExistingIndices")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val idx = arr.optInt(i, -1)
                    if (idx >= 0) add(idx)
                }
            }
        }.distinct()

        val tracksArr = root.optJSONArray("tracks") ?: root.optJSONArray("songs")
        val suggestions = buildList {
            if (tracksArr != null) {
                for (i in 0 until tracksArr.length()) {
                    val obj = tracksArr.optJSONObject(i) ?: continue
                    val tTitle = obj.optString("title", "").trim()
                        .ifBlank { obj.optString("song", "").trim() }
                        .ifBlank { obj.optString("name", "").trim() }
                    val tArtist = obj.optString("artist", "").trim()
                        .ifBlank { obj.optString("singer", "").trim() }
                    if (tTitle.isBlank() || tArtist.isBlank()) continue
                    add(
                        AiSuggestedTrack(
                            title = tTitle,
                            artist = tArtist,
                            reason = obj.optString("reason", "Selected to fit your playlist vibe.").trim(),
                            genre = obj.optString("genre", "").trim(),
                            estimatedBpm = obj.optInt("estimatedBpm", 0).takeIf { it in 40..240 },
                            estimatedDurationSec = obj.optInt("estimatedDurationSec", 210).coerceIn(60, 900)
                        )
                    )
                }
            }
        }

        if (suggestions.isEmpty() && searchQueries.isEmpty() && keepIndices.isEmpty()) {
            return null
        }

        return ParsedAiPlaylistPlan(
            playlistTitle = title,
            description = description,
            vibeSummary = vibeSummary,
            curationPlan = plan,
            suggestions = suggestions,
            searchQueries = searchQueries,
            keepExistingIndices = keepIndices
        )
    }

    fun parseSingleTrackSuggestion(rawText: String): AiSuggestedTrack? {
        val root = extractJsonObject(rawText) ?: return null
        val obj = root.optJSONObject("track") ?: root
        val title = obj.optString("title", "").trim().ifBlank { obj.optString("song", "").trim() }
        val artist = obj.optString("artist", "").trim()
        if (title.isBlank() || artist.isBlank()) return null
        return AiSuggestedTrack(
            title = title,
            artist = artist,
            reason = obj.optString("reason", "Replacement matching your playlist.").trim(),
            genre = obj.optString("genre", "").trim(),
            estimatedBpm = obj.optInt("estimatedBpm", 0).takeIf { it in 40..240 },
            estimatedDurationSec = obj.optInt("estimatedDurationSec", 210).coerceIn(60, 900)
        )
    }

    private fun jsonStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optString(i, "").trim().takeIf { it.isNotBlank() }?.let(::add)
            }
        }.distinct()
    }
}
