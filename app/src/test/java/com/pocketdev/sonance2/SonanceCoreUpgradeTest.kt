package com.pocketdev.sonance2

import com.pocketdev.sonance2.data.AiPromptProtocol
import com.pocketdev.sonance2.data.BackendEnvironment
import com.pocketdev.sonance2.data.DownloadStatus
import com.pocketdev.sonance2.data.LocalAiModelManager
import com.pocketdev.sonance2.data.LyricsRepository
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.OfflineDownloadItem
import com.pocketdev.sonance2.data.OpenRouterClient
import com.pocketdev.sonance2.data.PlaylistImportRepository
import com.pocketdev.sonance2.data.SourcePlaylistTrack
import com.pocketdev.sonance2.data.UnifiedSearchEngine
import com.pocketdev.sonance2.player.SearchSourceFilter
import com.pocketdev.sonance2.player.SearchState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SonanceCoreUpgradeTest {

    @Test
    fun openRouterStrictNoPaidUsagePolicy() {
        assertTrue(OpenRouterClient.isStrictlyVerifiedFreeModel("openrouter/free", null, null))
        assertTrue(OpenRouterClient.isStrictlyVerifiedFreeModel("qwen/qwen3-8b:free", "0", "0"))
        assertTrue(OpenRouterClient.isStrictlyVerifiedFreeModel("meta-llama/llama-3.3-70b-instruct:free", "0.0", "0.00"))

        // Reject paid models and non-zero pricing even if suffixed :free
        assertFalse(OpenRouterClient.isStrictlyVerifiedFreeModel("openai/gpt-4o", "0.000005", "0.000015"))
        assertFalse(OpenRouterClient.isStrictlyVerifiedFreeModel("anthropic/claude-3.5-sonnet", "0", "0"))
        assertFalse(OpenRouterClient.isStrictlyVerifiedFreeModel("fake/model:free", "0.0001", "0"))
        assertFalse(OpenRouterClient.isStrictlyVerifiedFreeModel("fake/model:free", "0", "0.0001"))
        assertFalse(OpenRouterClient.isStrictlyVerifiedFreeModel("fake/model:free", null, "0"))
    }

    @Test
    fun aiPromptProtocolHandlesQwenThinkTagsAndMalformedOutputSafely() {
        val rawQwenOutput = """
            <think>
            User wants rainy night dreamy indie songs.
            </think>
            ```json
            {
              "playlistTitle": "Rainy Neon Indie",
              "description": "Dreamy guitars for rainy nights.",
              "vibeSummary": "Dreamy • Melancholic • Nostalgic",
              "keepExistingIndices": [0, 2],
              "curationPlan": {
                "interpretedMoods": ["Dreamy", "Nostalgic"],
                "interpretedGenres": ["Indie", "Dream Pop"],
                "languages": ["English", "Hindi"],
                "tempoRange": "85-105 BPM",
                "sonicCharacter": "Lush reverb guitars",
                "listeningContext": "Rainy night",
                "similarityReferences": ["Tame Impala"],
                "exclusions": ["Metal"]
              },
              "searchQueries": ["dreamy indie rainy night", "hindi indie melancholic"],
              "tracks": [
                {
                  "title": "Let It Happen",
                  "artist": "Tame Impala",
                  "reason": "Dreamy synths and nostalgic build.",
                  "genre": "Psychedelic Pop",
                  "estimatedBpm": 125,
                  "estimatedDurationSec": 467
                }
              ]
            }
            ```
        """.trimIndent()

        val parsed = AiPromptProtocol.parsePlaylistPlan(rawQwenOutput)
        assertNotNull(parsed)
        assertEquals("Rainy Neon Indie", parsed!!.playlistTitle)
        assertEquals(listOf(0, 2), parsed.keepExistingIndices)
        assertEquals(1, parsed.suggestions.size)
        assertEquals("Let It Happen", parsed.suggestions[0].title)
        assertEquals("Rainy night", parsed.curationPlan.listeningContext)
        assertEquals(listOf("Tame Impala"), parsed.curationPlan.similarityReferences)

        // Malformed output must return null safely, never throw
        assertNull(AiPromptProtocol.parsePlaylistPlan("not json at all {{{"))
        assertNull(AiPromptProtocol.parsePlaylistPlan(""))
    }

    @Test
    fun obsoleteEmulatorBackendDefaultIsRemoved() {
        assertTrue(BackendEnvironment.isObsoleteDefaultUrl("http://10.0.2.2:8787"))
        assertTrue(BackendEnvironment.isObsoleteDefaultUrl("http://127.0.0.1:8787"))
        assertEquals("", BackendEnvironment.defaultUrlForEnvironment())
    }

    @Test
    fun spotifyDeterministicMatcherPrefersStudioOverRemixOrCover() {
        val source = SourcePlaylistTrack(
            index = 0,
            title = "Let It Happen",
            artist = "Tame Impala",
            album = "Currents",
            durationMs = 467_000L
        )
        val studioTrack = MusicTrack(
            videoId = "yt_studio",
            title = "Let It Happen",
            artist = "Tame Impala - Topic",
            thumbnailUrl = "",
            duration = "7:47"
        )
        val remixTrack = MusicTrack(
            videoId = "yt_remix",
            title = "Let It Happen (Slowed + Reverb Remix)",
            artist = "Random DJ",
            thumbnailUrl = "",
            duration = "8:40"
        )
        val unrelatedTrack = MusicTrack(
            videoId = "yt_wrong",
            title = "Completely Different Song",
            artist = "Other Band",
            thumbnailUrl = "",
            duration = "3:15"
        )

        val studioScore = PlaylistImportRepository.scoreCandidateDeterministically(source, studioTrack)
        val remixScore = PlaylistImportRepository.scoreCandidateDeterministically(source, remixTrack)
        val wrongScore = PlaylistImportRepository.scoreCandidateDeterministically(source, unrelatedTrack)

        assertTrue("Studio ($studioScore) must outscore remix ($remixScore)", studioScore > remixScore + 0.25f)
        assertTrue("Studio score ($studioScore) should be high confidence", studioScore >= 0.74f)
        assertTrue("Unrelated track ($wrongScore) must be rejected below 0.48", wrongScore < 0.48f)
    }

    @Test
    fun lyricsLrcParsingAndTrackValidation() {
        val lrc = """
            [00:12.50]First line here
            [01:05.00]Second line here
        """.trimIndent()
        val parsed = LyricsRepository.parseLrc(lrc)
        assertEquals(2, parsed.size)
        assertEquals(12_500L, parsed[0].timeMs)
        assertEquals("First line here", parsed[0].text)
        assertEquals(65_000L, parsed[1].timeMs)

        assertTrue(LyricsRepository.isPlausibleLyricsMatch("Let It Happen", "Tame Impala", "Let It Happen", "Tame Impala"))
        assertFalse(LyricsRepository.isPlausibleLyricsMatch("Let It Happen", "Tame Impala", "Bohemian Rhapsody", "Queen"))
    }

    @Test
    fun localQwen3ModelSpecsHaveValidChecksumsAndLicense() {
        assertTrue(LocalAiModelManager.AVAILABLE_VARIANTS.isNotEmpty())
        for (spec in LocalAiModelManager.AVAILABLE_VARIANTS) {
            assertEquals("Apache 2.0", spec.license)
            assertEquals(64, spec.expectedSha256.length)
            assertTrue(spec.expectedSizeBytes > 500_000_000L)
            assertTrue(spec.downloadUrl.startsWith("https://huggingface.co/"))
        }
    }

    @Test
    fun aiPromptProtocolRepairsDoubleBraceTrailingCommasAndTruncatedJson() {
        // Case 1: Double opening brace + trailing commas
        val messyOutput = """
            {{
              "playlistTitle": "Late Night Phonk",
              "description": "Heavy bass phonk for gym.",
              "vibeSummary": "Energetic • Dark",
              "searchQueries": ["drift phonk gym",],
              "tracks": [
                {"title": "Metamorphosis", "artist": "Interworld", "reason": "Classic drift phonk",},
                {"title": "Sahara", "artist": "Hensonn", "reason": "High tempo bass",},
              ],
            }
        """.trimIndent()

        val parsedMessy = AiPromptProtocol.parsePlaylistPlan(messyOutput)
        assertNotNull("Should recover double-brace and trailing commas", parsedMessy)
        assertEquals("Late Night Phonk", parsedMessy!!.playlistTitle)
        assertEquals(2, parsedMessy.suggestions.size)
        assertEquals("Metamorphosis", parsedMessy.suggestions[0].title)
        assertEquals("Sahara", parsedMessy.suggestions[1].title)

        // Case 2: Truncated local LLM output mid-array
        val truncatedOutput = """
            <think>Planning 6 rainy indie songs</think>
            {
              "playlistTitle": "Rainy Window",
              "description": "Soft acoustic indie.",
              "vibeSummary": "Calm • Rainy",
              "tracks": [
                {"title": "Holocene", "artist": "Bon Iver", "reason": "Warm folk texture"},
                {"title": "Roslyn", "artist": "Bon Iver", "reason": "Quiet melancholic mood"},
                {"title": "Incomplete Song", "artist": "Cut off mid str
        """.trimIndent()

        val parsedTruncated = AiPromptProtocol.parsePlaylistPlan(truncatedOutput)
        assertNotNull("Should recover complete track objects from truncated JSON", parsedTruncated)
        assertEquals("Rainy Window", parsedTruncated!!.playlistTitle)
        assertEquals(2, parsedTruncated.suggestions.size)
        assertEquals("Holocene", parsedTruncated.suggestions[0].title)
        assertEquals("Roslyn", parsedTruncated.suggestions[1].title)

        // Case 3: Embedded GBNF JSON schemas are themselves valid JSON
        assertEquals("object", JSONObject(AiPromptProtocol.PLAYLIST_JSON_SCHEMA).getString("type"))
        assertEquals("object", JSONObject(AiPromptProtocol.SINGLE_TRACK_JSON_SCHEMA).getString("type"))
    }

    @Test
    fun openRouterPayloadNeverEmitsToolsOrToolChoice() {
        val standardPayload = OpenRouterClient.buildChatPayload(
            modelId = "openrouter/free",
            systemPrompt = "Return JSON only.",
            userPrompt = "Make a chill playlist",
            maxTokens = 1000,
            temperature = 0.35,
            useJsonResponseFormat = true,
            foldSystemIntoUser = false
        )
        assertFalse("Must never emit tools key", standardPayload.has("tools"))
        assertFalse("Must never emit tool_choice key", standardPayload.has("tool_choice"))
        assertEquals("json_object", standardPayload.getJSONObject("response_format").getString("type"))
        assertEquals(2, standardPayload.getJSONArray("messages").length())
        assertEquals("system", standardPayload.getJSONArray("messages").getJSONObject(0).getString("role"))

        // Folded fallback payload for models rejecting system role / response_format
        val foldedPayload = OpenRouterClient.buildChatPayload(
            modelId = "google/gemma-3-12b-it:free",
            systemPrompt = "Return JSON only.",
            userPrompt = "Make a chill playlist",
            maxTokens = 1000,
            temperature = 0.2,
            useJsonResponseFormat = false,
            foldSystemIntoUser = true
        )
        assertFalse("Must never emit tools key", foldedPayload.has("tools"))
        assertFalse("Must never emit tool_choice key", foldedPayload.has("tool_choice"))
        assertFalse("Should omit response_format when disabled", foldedPayload.has("response_format"))
        assertEquals(1, foldedPayload.getJSONArray("messages").length())
        assertEquals("user", foldedPayload.getJSONArray("messages").getJSONObject(0).getString("role"))
    }

    @Test
    fun unifiedSearchCombinesDeduplicatesAndPreservesSourceLabels() {
        val localOnly = MusicTrack(
            videoId = "local_1",
            title = "Midnight Rain Demo",
            artist = "Bedroom Artist",
            thumbnailUrl = "",
            duration = "3:12",
            localUri = "content://media/external/audio/media/101"
        )
        val missingLocal = MusicTrack(
            videoId = "local_missing",
            title = "Deleted Song",
            artist = "Ghost",
            thumbnailUrl = "",
            duration = "2:40",
            localUri = "file:///nonexistent/deleted.mp3"
        )
        val offlineDownload = OfflineDownloadItem(
            id = "dl_1",
            title = "Let It Happen",
            artist = "Tame Impala",
            album = "Currents",
            durationText = "7:47",
            artworkUrl = "",
            sourceUrl = "https://archive.org/download/sample/let_it_happen.mp3",
            localFilePath = "/data/user/0/app/files/offline_music/let_it_happen.mp3",
            status = DownloadStatus.COMPLETED
        )
        // Duplicate MediaStore copy of the same song should be deduplicated locally
        val duplicateDeviceCopy = MusicTrack(
            videoId = "local_dup",
            title = "Let It Happen",
            artist = "Tame Impala",
            thumbnailUrl = "",
            duration = "7:47",
            localUri = "content://media/external/audio/media/202"
        )

        val localPool = UnifiedSearchEngine.collectAvailableLocalTracks(
            deviceTracks = listOf(localOnly, missingLocal, duplicateDeviceCopy),
            downloads = listOf(offlineDownload),
            verifyFileExists = { path -> path.endsWith("let_it_happen.mp3") }
        )

        // Missing file filtered out; duplicate local copy removed; 2 unique verified local tracks remain
        assertEquals(2, localPool.size)
        assertTrue(localPool.all { it.isLocal })
        assertTrue(localPool.none { it.title == "Deleted Song" })

        // Local-only search works offline and matches accurately
        val localRainMatches = UnifiedSearchEngine.searchLocalTracks("midnight rain", localPool)
        assertEquals(1, localRainMatches.size)
        assertEquals("Midnight Rain Demo", localRainMatches[0].title)
        assertTrue("Local result must stay marked local", localRainMatches[0].isLocal)

        // YouTube search returns a track ALSO present locally + a YouTube-only track
        val ytDuplicateOfLocal = MusicTrack(
            videoId = "yt_let_it_happen",
            title = "Let It Happen (Official Audio)",
            artist = "Tame Impala - Topic",
            thumbnailUrl = "",
            duration = "7:47",
            localUri = null
        )
        val ytOnly = MusicTrack(
            videoId = "yt_less_i_know",
            title = "The Less I Know The Better",
            artist = "Tame Impala",
            thumbnailUrl = "",
            duration = "3:36",
            localUri = null
        )

        val dedupedYoutube = UnifiedSearchEngine.deduplicateYouTubeResults(
            youtubeTracks = listOf(ytDuplicateOfLocal, ytOnly),
            localPool = localPool
        )
        // "Let It Happen" already exists locally, so YouTube duplicate is removed while local stays preferred
        assertEquals(1, dedupedYoutube.size)
        assertEquals("The Less I Know The Better", dedupedYoutube[0].title)
        assertFalse("YouTube result must never be mislabeled as local", dedupedYoutube[0].isLocal)

        // Filter switching keeps query intact and filters visible sections correctly
        val stateAll = SearchState(
            query = "Tame Impala",
            sourceFilter = SearchSourceFilter.ALL,
            localResults = UnifiedSearchEngine.searchLocalTracks("Tame Impala", localPool),
            youtubeResults = dedupedYoutube,
            hasSearched = true
        )
        assertEquals(1, stateAll.visibleLocalResults.size)
        assertEquals(1, stateAll.visibleYoutubeResults.size)

        val stateLocal = stateAll.copy(sourceFilter = SearchSourceFilter.LOCAL)
        assertEquals("Tame Impala", stateLocal.query)
        assertEquals(1, stateLocal.visibleLocalResults.size)
        assertEquals(0, stateLocal.visibleYoutubeResults.size)

        val stateYoutube = stateAll.copy(sourceFilter = SearchSourceFilter.YOUTUBE)
        assertEquals("Tame Impala", stateYoutube.query)
        assertEquals(0, stateYoutube.visibleLocalResults.size)
        assertEquals(1, stateYoutube.visibleYoutubeResults.size)
    }
}
