package com.pocketdev.sonance2

import android.media.AudioFormat
import com.pocketdev.sonance2.data.BackendEnvironment
import com.pocketdev.sonance2.data.CandidateSource
import com.pocketdev.sonance2.data.DownloadStatus
import com.pocketdev.sonance2.data.HomeDiscoveryRepository
import com.pocketdev.sonance2.data.InnerTubeClient
import com.pocketdev.sonance2.data.LyricLine
import com.pocketdev.sonance2.data.LyricsRepository
import com.pocketdev.sonance2.data.MusicRecommendationEngine
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.OfflineDownloadItem
import com.pocketdev.sonance2.data.PlaylistImportRepository
import com.pocketdev.sonance2.data.RadioCategory
import com.pocketdev.sonance2.data.RecommendationIntent
import com.pocketdev.sonance2.data.RingtoneAudioEngine
import com.pocketdev.sonance2.data.SonanceExternalLinks
import com.pocketdev.sonance2.data.SourcePlaylistTrack
import com.pocketdev.sonance2.data.StreamInfo
import com.pocketdev.sonance2.data.StreamingQualityPref
import com.pocketdev.sonance2.data.TaggedCandidate
import com.pocketdev.sonance2.data.UnifiedSearchEngine
import com.pocketdev.sonance2.player.SearchSourceFilter
import com.pocketdev.sonance2.player.SearchState
import com.pocketdev.sonance2.player.SleepTimerManager
import com.pocketdev.sonance2.player.SleepTimerMode
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.ui.components.LiquidGlassEngine
import com.pocketdev.sonance2.ui.components.findActiveLyricIndex
import com.pocketdev.sonance2.ui.theme.ArtworkPaletteExtractor
import com.pocketdev.sonance2.ui.theme.DynamicArtworkPalette
import com.pocketdev.sonance2.ui.theme.buildSonancePalette
import com.pocketdev.sonance2.ui.theme.contrastOnColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SonanceCoreUpgradeTest {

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
    fun lyricsActiveIndexTracksPlaybackSeekingAndBoundariesAccurately() {
        val lines = listOf(
            LyricLine(timeMs = 10_000L, text = "Line 1"),
            LyricLine(timeMs = 20_000L, text = "Line 2"),
            LyricLine(timeMs = 35_000L, text = "Line 3"),
            LyricLine(timeMs = 50_000L, text = "Line 4")
        )

        // Before first line (minus anticipation window)
        assertEquals(-1, findActiveLyricIndex(lines, positionMs = 0L))
        assertEquals(-1, findActiveLyricIndex(lines, positionMs = 5_000L))
        // Right at first line and mid-line
        assertEquals(0, findActiveLyricIndex(lines, positionMs = 10_000L))
        assertEquals(0, findActiveLyricIndex(lines, positionMs = 19_000L))
        // Transition to line 2
        assertEquals(1, findActiveLyricIndex(lines, positionMs = 20_000L))
        // Forward seek directly to line 4
        assertEquals(3, findActiveLyricIndex(lines, positionMs = 55_000L))
        // Backward seek to line 2
        assertEquals(1, findActiveLyricIndex(lines, positionMs = 24_500L))
        // Empty lyrics returns -1
        assertEquals(-1, findActiveLyricIndex(emptyList(), positionMs = 20_000L))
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

        assertEquals(2, localPool.size)
        assertTrue(localPool.all { it.isLocal })
        assertTrue(localPool.none { it.title == "Deleted Song" })

        val localRainMatches = UnifiedSearchEngine.searchLocalTracks("midnight rain", localPool)
        assertEquals(1, localRainMatches.size)
        assertEquals("Midnight Rain Demo", localRainMatches[0].title)
        assertTrue("Local result must stay marked local", localRainMatches[0].isLocal)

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
        assertEquals(1, dedupedYoutube.size)
        assertEquals("The Less I Know The Better", dedupedYoutube[0].title)
        assertFalse("YouTube result must never be mislabeled as local", dedupedYoutube[0].isLocal)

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

    @Test
    fun ringtonePcmNormalizationPreventsSlowdownAndDurationGuardRejectsHalfSpeed() {
        val floatBuf = ByteBuffer.allocate(4 * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(8) { floatBuf.putFloat(0.5f) }
        val (norm16, outCh) = RingtoneAudioEngine.normalizePcmTo16Bit(
            rawBytes = floatBuf.array(),
            pcmEncoding = AudioFormat.ENCODING_PCM_FLOAT,
            sourceChannels = 2
        )
        assertEquals(2, outCh)
        assertEquals(16, norm16.size)

        val surroundBuf = ByteBuffer.allocate(4 * 6 * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(24) { surroundBuf.putShort(8000) }
        val (downmixed, downCh) = RingtoneAudioEngine.normalizePcmTo16Bit(
            rawBytes = surroundBuf.array(),
            pcmEncoding = AudioFormat.ENCODING_PCM_16BIT,
            sourceChannels = 6
        )
        assertEquals(2, downCh)
        assertEquals(16, downmixed.size)

        assertTrue(RingtoneAudioEngine.isExportDurationAccurate(actualDurationMs = 15_100L, expectedDurationMs = 15_000L))
        assertFalse(RingtoneAudioEngine.isExportDurationAccurate(actualDurationMs = 30_000L, expectedDurationMs = 15_000L))
    }

    @Test
    fun unifiedLyricsParsersSupportEnhancedLrcTtmlNetEaseYrcAndRejectVersionMismatches() {
        val elrc = "[00:10.00]<00:10.00>Hello <00:10.60>world <00:11.20>again"
        val elrcLines = LyricsRepository.parseEnhancedLrc(elrc)
        assertEquals(1, elrcLines.size)
        assertTrue(elrcLines[0].hasWordSync)
        assertEquals(3, elrcLines[0].words.size)
        assertEquals(10_000L, elrcLines[0].words[0].startMs)
        assertEquals("Hello ", elrcLines[0].words[0].text)

        val plainLrc = "[00:10.00]Hello world again"
        val stdLines = LyricsRepository.parseEnhancedLrc(plainLrc)
        assertEquals(1, stdLines.size)
        assertFalse("Standard LRC must NOT fabricate word timestamps", stdLines[0].hasWordSync)

        val ttml = """<p begin="00:05.00" end="00:08.00"><span begin="00:05.00" end="00:06.20">Dream</span><span begin="00:06.20" end="00:07.80">away</span></p>"""
        val ttmlLines = LyricsRepository.parseTtml(ttml)
        assertEquals(1, ttmlLines.size)
        assertTrue(ttmlLines[0].hasWordSync)
        assertEquals(2, ttmlLines[0].words.size)

        val yrc = "[12000,3000](12000,500,0)Let (12500,700,0)it (13200,900,0)happen"
        val yrcLines = LyricsRepository.parseNetEaseYrc(yrc)
        assertEquals(1, yrcLines.size)
        assertTrue(yrcLines[0].hasWordSync)
        assertEquals("Let it happen", yrcLines[0].text)

        assertFalse(LyricsRepository.isPlausibleLyricsMatch("Let It Happen", "Tame Impala", "Let It Happen (Live at Glastonbury)", "Tame Impala"))
        assertFalse(LyricsRepository.isPlausibleLyricsMatch("Let It Happen", "Tame Impala", "Let It Happen (Slowed + Reverb Remix)", "Tame Impala"))
        assertFalse(LyricsRepository.isPlausibleLyricsMatch("Let It Happen", "Tame Impala", "Let It Happen", "Tame Impala", requestedDurationSec = 467, candidateDurationSec = 200))
        assertTrue(LyricsRepository.isPlausibleLyricsMatch("Let It Happen", "Tame Impala", "Let It Happen", "Tame Impala", requestedDurationSec = 467, candidateDurationSec = 465))
    }

    @Test
    fun sleepTimerEndOfTrackEndOfPlaylistAndFadeVolumeMath() {
        var volume = 1f
        var stopped = false
        val mgr = SleepTimerManager(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            onSetVolume = { volume = it },
            onStopPlayback = { stopped = true },
            clockMs = { 100_000L }
        )

        assertEquals(1f, mgr.computeFadeVolume(remainingMs = 20_000L, fadeOutSeconds = 15), 0.001f)
        assertEquals(0.5f, mgr.computeFadeVolume(remainingMs = 10_000L, fadeOutSeconds = 20), 0.001f)
        assertTrue(mgr.computeFadeVolume(remainingMs = 100L, fadeOutSeconds = 20) >= 0.02f)

        mgr.startEndOfTrack(fadeOutSeconds = 10)
        assertEquals(SleepTimerMode.END_OF_TRACK, mgr.state.value.mode)
        assertTrue(mgr.handleTrackEnded(isLastTrackInQueue = false))
        assertTrue(stopped)
        assertEquals(1f, volume, 0.001f)
        assertEquals(SleepTimerMode.OFF, mgr.state.value.mode)

        stopped = false
        mgr.startEndOfPlaylist(fadeOutSeconds = 10)
        assertFalse(mgr.handleTrackEnded(isLastTrackInQueue = false))
        assertFalse(stopped)
        assertTrue(mgr.handleTrackEnded(isLastTrackInQueue = true))
        assertTrue(stopped)
    }

    @Test
    fun recommendationEngineRejectsLofiAmbienceCompilationsAndDiversifiesRealSongs() {
        MusicRecommendationEngine.resetFeedbackForTesting()

        val mixedRelaxCandidates = listOf(
            // Real recognizable songs (should be ACCEPTED)
            MusicTrack("song_1", "Kasoor", "Prateek Kuhad - Topic", "", duration = "3:22"),
            MusicTrack("song_2", "Baarishein", "Anuv Jain - Topic", "", duration = "3:27"),
            MusicTrack("song_3", "Ocean Eyes", "Billie Eilish - Topic", "", duration = "3:20"),
            MusicTrack("song_4", "Apocalypse", "Cigarettes After Sex - Topic", "", duration = "4:50"),
            MusicTrack("song_5", "Tum Se Hi", "Mohit Chauhan - Topic", "", duration = "5:21"),
            MusicTrack("song_6", "Cold/Mess", "Prateek Kuhad - Topic", "", duration = "4:43"),
            // Duplicate of Kasoor (should be DEDUPLICATED)
            MusicTrack("song_1_dup", "Kasoor (Official Audio)", "Prateek Kuhad", "", duration = "3:22"),
            // Junk candidates that MUST BE REJECTED for Relax Radio:
            MusicTrack("junk_lofi", "Lofi Hip Hop Beats to Relax/Study to", "Lofi Girl", "", duration = "1:02:15"),
            MusicTrack("junk_rain", "Heavy Rain Sounds for Deep Sleep 8 Hour", "Soothing Relaxation", "", duration = "8:00:00"),
            MusicTrack("junk_piano", "Relaxing Piano Music for Stress Relief", "Yellow Brick Cinema", "", duration = "45:00"),
            MusicTrack("junk_jukebox", "Bollywood Chill Songs Audio Jukebox Nonstop", "T-Series", "", duration = "32:10"),
            MusicTrack("junk_slowed", "Baarishein (Slowed + Reverb)", "Aesthetic Vibes", "", duration = "4:15"),
            MusicTrack("junk_karaoke", "Tum Se Hi Karaoke Track", "Sing Along", "", duration = "5:10"),
            MusicTrack("junk_short", "Relaxing Clip", "Shorts Creator", "", duration = "0:42"),
            MusicTrack("junk_live", "Ocean Eyes (Live at Coachella)", "Fan Cam", "", duration = "3:40")
        )

        val result = MusicRecommendationEngine.rankAndDiversify(
            candidates = mixedRelaxCandidates,
            intent = RecommendationIntent(
                seedLabel = "Relax Radio",
                category = RadioCategory.MOOD,
                allowAmbientOrInstrumental = false,
                allowRemixesOrLive = false
            )
        )

        val diag = MusicRecommendationEngine.lastDiagnostic
        assertNotNull(diag)

        // All 6 real unique songs accepted; 0 junk/lofi/ambient/compilations leaked (0% irrelevant rate)
        assertEquals(6, result.size)
        assertTrue("Zero junk tracks allowed in Relax Radio", result.none { it.videoId.startsWith("junk_") })
        assertEquals(1, diag!!.duplicateCount)
        assertEquals(8, diag.rejectedCount)
        assertEquals(5, diag.uniqueArtistCount)

        // Artist diversity: no two consecutive songs by the same artist (Prateek Kuhad has 2 songs)
        for (i in 1 until result.size) {
            val prevArtist = MusicRecommendationEngine.normalizeArtist(result[i - 1].artist)
            val currArtist = MusicRecommendationEngine.normalizeArtist(result[i].artist)
            assertFalse(
                "Consecutive duplicate artist found at index $i: $currArtist",
                prevArtist == currArtist
            )
        }

        // Verify song-first query pools never use literal ambient search strings
        val relaxQueries = MusicRecommendationEngine.getSongFirstQueriesForStation("mood_relax", "relax")
        assertTrue("Must produce multiple targeted artist/song queries", relaxQueries.size >= 3)
        assertTrue("Must never query for lofi/ambient loops", relaxQueries.none { "lofi" in it.lowercase() || "ambient" in it.lowercase() })
    }

    @Test
    fun recommendationEngineLearnsFromEarlySkipsAndNotInterestedFeedback() {
        MusicRecommendationEngine.resetFeedbackForTesting()

        val trackA = MusicTrack("a1", "Kesariya", "Arijit Singh - Topic", "", duration = "4:28")
        val trackB = MusicTrack("b1", "Raataan Lambiyan", "Jubin Nautiyal - Topic", "", duration = "3:50")
        val trackC = MusicTrack("c1", "Apna Bana Le", "Arijit Singh - Topic", "", duration = "4:21")
        val seedTrack = MusicTrack("seed_1", "Agar Tum Saath Ho", "Alka Yagnik - Topic", "", duration = "5:41")

        // User marks trackB as "Not interested" -> must be permanently excluded
        MusicRecommendationEngine.markNotInterested(trackB)
        assertTrue(MusicRecommendationEngine.isNotInterested(trackB))

        // User skips trackA early 3 times -> must be heavily down-ranked / excluded
        repeat(3) { MusicRecommendationEngine.recordEarlySkip(trackA) }

        val intent = RecommendationIntent(
            seedLabel = "Song Radio: Agar Tum Saath Ho",
            category = RadioCategory.SONG,
            seedArtist = "Alka Yagnik",
            seedTrack = seedTrack
        )
        val ranked = MusicRecommendationEngine.rankAndDiversify(
            candidates = listOf(seedTrack, trackA, trackB, trackC),
            intent = intent
        )

        // Seed track is always kept first in Song Radio
        assertEquals("seed_1", ranked.first().videoId)
        // Not-interested trackB must never appear
        assertTrue(ranked.none { it.videoId == "b1" })
        // Repeatedly skipped trackA is filtered below score floor
        assertTrue(ranked.none { it.videoId == "a1" })
        // Healthy trackC remains in the queue
        assertTrue(ranked.any { it.videoId == "c1" })

        MusicRecommendationEngine.resetFeedbackForTesting()
    }

    @Test
    fun radioDeduplicationRemovesNormalizedDuplicates() {
        val t1 = MusicTrack("id1", "Kesariya", "Arijit Singh", "")
        val t2 = MusicTrack("id2", "Kesariya (Official Video)", "Arijit Singh - Topic", "")
        val t3 = MusicTrack("id3", "Channa Mereya", "Arijit Singh", "")
        val deduped = HomeDiscoveryRepository.dedupeRadioQueue(listOf(t1, t2, t3))
        assertEquals(2, deduped.size)
    }

    @Test
    fun navigationPolicyCoversAllTopLevelTabsAndSubRoutesDeterministically() {
        val expectedOrder = listOf("home", "radio", "search", "library", "tools")
        assertEquals(expectedOrder, SonanceNavPolicy.TOP_LEVEL_ROUTES)
        expectedOrder.forEachIndexed { idx, route ->
            assertTrue("$route must be top-level", SonanceNavPolicy.isTopLevelRoute(route))
            assertFalse("$route must not be sub-route", SonanceNavPolicy.isSubRoute(route))
            assertEquals(idx, SonanceNavPolicy.resolveTabIndex(route))
        }
        assertEquals(0, SonanceNavPolicy.resolveTabIndex(null))
        assertEquals(0, SonanceNavPolicy.resolveTabIndex("unknown_route"))

        for (sub in listOf("settings", "about", "sound_capsule", "import_playlist", "offline_library", "ringtone_editor")) {
            assertTrue("$sub must be sub-route", SonanceNavPolicy.isSubRoute(sub))
            assertFalse("$sub must not be top-level", SonanceNavPolicy.isTopLevelRoute(sub))
        }

        // Re-tapping Library while viewing a playlist detail resets selection cleanly
        assertTrue(SonanceNavPolicy.shouldResetLibrarySelection("library", "library", "playlist_1"))
        assertFalse(SonanceNavPolicy.shouldResetLibrarySelection("library", "library", null))
        assertFalse(SonanceNavPolicy.shouldResetLibrarySelection("library", "home", "playlist_1"))
    }

    @Test
    fun streamOrderingStrictlyPrioritizesVerifiedReachableAudioOverUnverifiedAndHls() {
        val unverifiedHigh = StreamInfo(
            audioUrl = "https://example.com/unverified_256.m4a",
            mimeType = "audio/mp4",
            bitrate = 256,
            verifiedReachable = false
        )
        val verifiedMed = StreamInfo(
            audioUrl = "https://example.com/verified_128.m4a",
            mimeType = "audio/mp4",
            bitrate = 128,
            verifiedReachable = true
        )
        val verifiedLow = StreamInfo(
            audioUrl = "https://example.com/verified_64.m4a",
            mimeType = "audio/mp4",
            bitrate = 64,
            verifiedReachable = true
        )
        val hls = StreamInfo(
            audioUrl = "https://example.com/manifest.m3u8",
            mimeType = "application/x-mpegURL",
            bitrate = 0,
            isHls = true
        )
        val muxedVideo = StreamInfo(
            audioUrl = "https://example.com/fallback.mp4",
            mimeType = "video/mp4",
            bitrate = 0
        )

        val highOrdered = InnerTubeClient.orderByQualityPref(
            listOf(unverifiedHigh, muxedVideo, hls, verifiedLow, verifiedMed),
            StreamingQualityPref.HIGH
        )
        // Verified audio MUST come first (128 before 64), then HLS, then unverified 256, then muxed video
        assertEquals(verifiedMed.audioUrl, highOrdered[0].audioUrl)
        assertEquals(verifiedLow.audioUrl, highOrdered[1].audioUrl)
        assertEquals(hls.audioUrl, highOrdered[2].audioUrl)
        assertEquals(unverifiedHigh.audioUrl, highOrdered[3].audioUrl)
        assertEquals(muxedVideo.audioUrl, highOrdered[4].audioUrl)

        val lowOrdered = InnerTubeClient.orderByQualityPref(
            listOf(unverifiedHigh, verifiedMed, verifiedLow, hls),
            StreamingQualityPref.LOW
        )
        assertEquals(verifiedLow.audioUrl, lowOrdered[0].audioUrl)
        assertEquals(verifiedMed.audioUrl, lowOrdered[1].audioUrl)

        // JSON serialization round-trips verifiedReachable cleanly
        val roundTripped = StreamInfo.fromJson(verifiedMed.toJson().toString())
        assertNotNull(roundTripped)
        assertTrue(roundTripped!!.verifiedReachable)
    }

    @Test
    fun lightDarkAndAmoledThemePalettesHaveDistinctReadableLuminanceAndFallbackMatching() {
        val accent = Color(0xFF5C89D6)
        val light = buildSonancePalette(
            isDark = false,
            isAmoled = false,
            accent = accent,
            frostedIntensity = 0.72f,
            animationsEnabled = true
        )
        val dark = buildSonancePalette(
            isDark = true,
            isAmoled = false,
            accent = accent,
            frostedIntensity = 0.72f,
            animationsEnabled = true
        )
        val amoled = buildSonancePalette(
            isDark = true,
            isAmoled = true,
            accent = accent,
            frostedIntensity = 0.72f,
            animationsEnabled = true
        )

        // Light mode: bright background/surfaces + dark primary text
        assertFalse(light.isDark)
        assertTrue("Light bg must be bright", light.backgroundTop.luminance() > 0.85f)
        assertTrue("Light elevated surface must be bright", light.surfaceElevated.luminance() > 0.90f)
        assertTrue("Light textPrimary must be dark", light.textPrimary.luminance() < 0.08f)

        // Dark mode: dark background/surfaces + bright primary text
        assertTrue(dark.isDark)
        assertTrue("Dark bg must be dark", dark.backgroundTop.luminance() < 0.05f)
        assertTrue("Dark textPrimary must be bright", dark.textPrimary.luminance() > 0.85f)

        // AMOLED mode: pure black background
        assertTrue(amoled.isAmoled)
        assertEquals(Color.Black, amoled.backgroundTop)
        assertEquals(Color.Black, amoled.backgroundBottom)

        // Contrast helper flips dark-on-bright vs light-on-dark accurately
        assertTrue(contrastOnColor(Color.White).luminance() < 0.1f)
        assertTrue(contrastOnColor(Color.Black).luminance() > 0.85f)

        // Artwork fallback palette stays synchronized with active theme mode
        val lightFallback = ArtworkPaletteExtractor.fallbackPalette(light)
        val darkFallback = ArtworkPaletteExtractor.fallbackPalette(dark)
        assertEquals(light.backgroundTop, lightFallback.backgroundTop)
        assertEquals(dark.backgroundTop, darkFallback.backgroundTop)
    }

    @Test
    fun thunderSongRadioRejectsAlternateUploadsLyricsAndReplenishesWithoutRepeats() {
        MusicRecommendationEngine.resetFeedbackForTesting()

        val thunderSeed = MusicTrack(
            videoId = "yt_thunder_orig",
            title = "Thunder",
            artist = "Imagine Dragons",
            thumbnailUrl = "",
            duration = "3:07"
        )

        // Batch 1 includes 4 disguised alternate uploads/lyric videos of Thunder with DIFFERENT video IDs
        val batch1Candidates = listOf(
            thunderSeed,
            MusicTrack("yt_thunder_7clouds", "Imagine Dragons - Thunder (Lyrics)", "7clouds", "", duration = "3:07"),
            MusicTrack("yt_thunder_vevo", "Thunder (Official Music Video)", "Imagine DragonsVEVO", "", duration = "3:24"),
            MusicTrack("yt_thunder_topic", "Thunder [Official Audio]", "Imagine Dragons - Topic", "", duration = "3:07"),
            MusicTrack("yt_thunder_remaster", "Imagine Dragons - Thunder (4K Remaster) | Lyrics", "Unique Vibes", "", duration = "3:08"),
            MusicTrack("yt_rel_1", "Counting Stars", "OneRepublic - Topic", "", duration = "4:17"),
            MusicTrack("yt_rel_2", "Pompeii", "Bastille - Topic", "", duration = "3:34"),
            MusicTrack("yt_rel_3", "Centuries", "Fall Out Boy - Topic", "", duration = "3:48"),
            MusicTrack("yt_rel_4", "Believer", "Imagine Dragons - Topic", "", duration = "3:24")
        )

        val batch1 = MusicRecommendationEngine.rankAndDiversify(
            candidates = batch1Candidates,
            intent = RecommendationIntent(
                seedLabel = "Thunder Radio",
                category = RadioCategory.SONG,
                seedArtist = thunderSeed.artist,
                seedTrack = thunderSeed
            )
        )

        // Seed Thunder appears ONCE at index 0; ZERO alternate uploads of Thunder slip through!
        assertEquals("yt_thunder_orig", batch1.first().videoId)
        assertEquals(
            "Thunder must appear only once (seed), never duplicated via alternate uploads",
            1,
            batch1.count { MusicRecommendationEngine.canonicalRecordingFingerprint(it.title, it.artist).canonicalTitle == "thunder" }
        )
        assertEquals(5, batch1.size)

        // Simulate continuous Batch 2 replenishment with seen IDs, keys, and seed title excluded
        val seenIds = batch1.map { it.videoId }.toSet()
        val seenKeys = batch1.map { MusicRecommendationEngine.canonicalRecordingFingerprint(it.title, it.artist).combinedKey }.toSet()
        val seedTitles = setOf(MusicRecommendationEngine.canonicalRecordingFingerprint(thunderSeed.title, thunderSeed.artist).canonicalTitle)

        val batch2Candidates = listOf(
            MusicTrack("yt_thunder_again", "Thunder", "Imagine Dragons - Topic", "", duration = "3:07"),
            MusicTrack("yt_rel_1_dup", "Counting Stars (Official Audio)", "OneRepublic", "", duration = "4:17"),
            MusicTrack("yt_rel_5", "Radioactive", "Imagine Dragons - Topic", "", duration = "3:06"),
            MusicTrack("yt_rel_6", "High Hopes", "Panic! At The Disco - Topic", "", duration = "3:10"),
            MusicTrack("yt_rel_7", "Hall of Fame", "The Script - Topic", "", duration = "3:22")
        )

        val batch2 = MusicRecommendationEngine.rankAndDiversify(
            candidates = batch2Candidates,
            intent = RecommendationIntent(
                seedLabel = "Thunder Radio (Batch #2)",
                category = RadioCategory.SONG,
                seedArtist = "OneRepublic",
                seedTrack = thunderSeed,
                excludedVideoIds = seenIds,
                excludedCanonicalKeys = seenKeys,
                excludedCanonicalTitles = seedTitles
            )
        )

        // Batch 2 contains ONLY the 3 net-new songs, ZERO Thunder repeats, ZERO Counting Stars repeats
        assertEquals(3, batch2.size)
        assertTrue(batch2.none { it.videoId == "yt_thunder_again" || it.videoId == "yt_rel_1_dup" })
        assertTrue(batch2.map { it.videoId }.containsAll(listOf("yt_rel_5", "yt_rel_6", "yt_rel_7")))

        // Verify continuous query rotation across moods & genres
        val q0 = MusicRecommendationEngine.getSongFirstQueriesForStation("mood_discover", "discover", batchIndex = 0)
        val q1 = MusicRecommendationEngine.getSongFirstQueriesForStation("mood_discover", "discover", batchIndex = 1)
        assertTrue(q0.isNotEmpty() && q1.isNotEmpty())
        assertFalse("Subsequent replenishment batch should rotate query seeds", q0 == q1)
        assertTrue(MusicRecommendationEngine.getSongFirstQueriesForStation("genre_ambient", "ambient").size >= 3)
    }

    @Test
    fun dynamicColorsAndLiquidGlassCombinationsPreserveManualPaletteAndThemeContrast() {
        val manualUserAccent = Color(0xFFE0527A) // User's manually picked rose accent
        val artworkAccent = Color(0xFF1DB954)    // Emerald artwork accent
        val mockArtworkDark = DynamicArtworkPalette(
            accent = artworkAccent,
            backgroundTop = Color(0xFF0E2A1A),
            backgroundMid = Color(0xFF0A1D12),
            backgroundBottom = Color(0xFF06120B),
            lyricHighlight = Color(0xFF8EF0B0),
            isFromArtwork = true
        )
        val mockArtworkLight = DynamicArtworkPalette(
            accent = artworkAccent,
            backgroundTop = Color(0xFFEAF7EE),
            backgroundMid = Color(0xFFE2F2E7),
            backgroundBottom = Color(0xFFD9ECDF),
            lyricHighlight = Color(0xFF147A38),
            isFromArtwork = true
        )

        // Test all 4 combinations in BOTH Dark and Light modes
        for (isDark in listOf(true, false)) {
            val art = if (isDark) mockArtworkDark else mockArtworkLight

            // 1. Dynamic ON + Liquid Glass ON
            val onOn = buildSonancePalette(
                isDark = isDark, isAmoled = false, accent = manualUserAccent,
                frostedIntensity = 0.84f, animationsEnabled = true,
                liquidGlassEnabled = true, dynamicArtworkPalette = art, dynamicColorsEnabled = true
            )
            assertTrue(onOn.dynamicColorsActive)
            assertTrue(onOn.liquidGlassEnabled)
            assertEquals(artworkAccent, onOn.accent)

            // 2. Dynamic ON + Liquid Glass OFF
            val onOff = buildSonancePalette(
                isDark = isDark, isAmoled = false, accent = manualUserAccent,
                frostedIntensity = 0.84f, animationsEnabled = true,
                liquidGlassEnabled = false, dynamicArtworkPalette = art, dynamicColorsEnabled = true
            )
            assertTrue(onOff.dynamicColorsActive)
            assertFalse(onOff.liquidGlassEnabled)
            assertEquals(artworkAccent, onOff.accent)

            // 3. Dynamic OFF + Liquid Glass ON -> MUST restore manual user accent!
            val offOn = buildSonancePalette(
                isDark = isDark, isAmoled = false, accent = manualUserAccent,
                frostedIntensity = 0.84f, animationsEnabled = true,
                liquidGlassEnabled = true, dynamicArtworkPalette = art, dynamicColorsEnabled = false
            )
            assertFalse(offOn.dynamicColorsActive)
            assertTrue(offOn.liquidGlassEnabled)
            assertEquals("Dynamic OFF must restore manual accent", manualUserAccent, offOn.accent)

            // 4. Dynamic OFF + Liquid Glass OFF -> MUST restore manual user accent + lightweight fallback!
            val offOff = buildSonancePalette(
                isDark = isDark, isAmoled = false, accent = manualUserAccent,
                frostedIntensity = 0.84f, animationsEnabled = true,
                liquidGlassEnabled = false, dynamicArtworkPalette = art, dynamicColorsEnabled = false
            )
            assertFalse(offOff.dynamicColorsActive)
            assertFalse(offOff.liquidGlassEnabled)
            assertEquals("Dynamic OFF must restore manual accent", manualUserAccent, offOff.accent)

            // Verify contrast holds in Light vs Dark for all 4 combinations
            listOf(onOn, onOff, offOn, offOff).forEach { p ->
                if (isDark) {
                    assertTrue(p.backgroundTop.luminance() < 0.08f)
                    assertTrue(p.textPrimary.luminance() > 0.85f)
                } else {
                    assertTrue(p.backgroundTop.luminance() > 0.80f)
                    assertTrue(p.textPrimary.luminance() < 0.08f)
                }
            }
        }
    }

    @Test
    fun opticalLiquidGlassAgslShaderAndGeometryContractIsValid() {
        val shaderSrc = LiquidGlassEngine.OPTICAL_LIQUID_GLASS_AGSL
        // Verify genuine live-content optical shader uniforms & physics functions exist
        assertTrue(shaderSrc.contains("uniform shader content;"))
        assertTrue(shaderSrc.contains("sdRoundedBox"))
        assertTrue(shaderSrc.contains("roundedBoxNormal"))
        assertTrue(shaderSrc.contains("refractionStrength"))
        assertTrue(shaderSrc.contains("dispersionStrength"))
        assertTrue(shaderSrc.contains("content.eval(uvR)"))
        assertTrue(shaderSrc.contains("content.eval(uvG)"))
        assertTrue(shaderSrc.contains("content.eval(uvB)"))
        assertTrue(shaderSrc.contains("fresnel"))

        // Verify exact SDF corner radius geometry clamping for pill, circle, and rounded cards
        val density = Density(density = 2f, fontScale = 1f)
        val capsuleSize = Size(width = 600f, height = 108f)
        assertEquals(54f, LiquidGlassEngine.resolveCornerRadiusPx(RoundedCornerShape(999.dp), capsuleSize, density), 0.01f)
        assertEquals(54f, LiquidGlassEngine.resolveCornerRadiusPx(CircleShape, capsuleSize, density), 0.01f)
        assertEquals(44f, LiquidGlassEngine.resolveCornerRadiusPx(RoundedCornerShape(22.dp), capsuleSize, density), 0.01f)
    }

    @Test
    fun frostedGlassIntensityZeroMediumAndFullProducesDistinctBlurAndOpacityWithoutBrighteningEdges() {
        // Verify AGSL shader wires frostIntensity + contextual accentTint and damps specular edges at high frost
        val shaderSrc = LiquidGlassEngine.OPTICAL_LIQUID_GLASS_AGSL
        assertTrue(shaderSrc.contains("uniform float frostIntensity;"))
        assertTrue(shaderSrc.contains("uniform float4 accentTint;"))
        assertTrue(shaderSrc.contains("frostDampen"))

        for (isDark in listOf(true, false)) {
            val clear0 = LiquidGlassEngine.resolveFrostParameters(
                frostedIntensity = 0.0f,
                baseMicroBlurDp = 3.5f,
                isDark = isDark,
                isAmoled = false,
                elevated = true
            )
            val balanced35 = LiquidGlassEngine.resolveFrostParameters(
                frostedIntensity = 0.35f,
                baseMicroBlurDp = 3.5f,
                isDark = isDark,
                isAmoled = false,
                elevated = true
            )
            val matte100 = LiquidGlassEngine.resolveFrostParameters(
                frostedIntensity = 1.0f,
                baseMicroBlurDp = 3.5f,
                isDark = isDark,
                isAmoled = false,
                elevated = true
            )

            // 0% -> clear optical glass (minimal blur & low tint opacity)
            assertTrue("0% blur must be minimal", clear0.blurRadiusDp < 1.2f)
            assertTrue("0% tint must be clear", clear0.materialTintAlpha < 0.14f)

            // Strictly increasing blur, frost matte tint, and fallback opacity across 0% -> 35% -> 100%
            assertTrue("35% blur must exceed 0%", balanced35.blurRadiusDp > clear0.blurRadiusDp + 1.5f)
            assertTrue("100% blur must exceed 35%", matte100.blurRadiusDp > balanced35.blurRadiusDp + 6.0f)

            assertTrue("35% tint must exceed 0%", balanced35.materialTintAlpha > clear0.materialTintAlpha + 0.10f)
            assertTrue("100% tint must exceed 35%", matte100.materialTintAlpha > balanced35.materialTintAlpha + 0.25f)

            assertTrue("35% fallback fill must exceed 0%", balanced35.fallbackFillAlpha > clear0.fallbackFillAlpha)
            assertTrue("100% fallback fill must exceed 35%", matte100.fallbackFillAlpha > balanced35.fallbackFillAlpha)

            // 100% -> strong matte frost diffusion
            assertTrue("100% blur must be strongly frosted", matte100.blurRadiusDp > 12f)
            assertTrue("100% tint must be noticeably matte", matte100.materialTintAlpha > 0.60f)
        }
    }

    @Test
    fun songRadioRejectsUnrelatedSidebarStrangersAndPrioritizesConsensusRelatedArtists() {
        MusicRecommendationEngine.resetFeedbackForTesting()

        val thunderSeed = MusicTrack(
            videoId = "yt_seed_thunder",
            title = "Thunder",
            artist = "Imagine Dragons",
            thumbnailUrl = "",
            duration = "3:07"
        )
        val countingStars = MusicTrack("rel_1", "Counting Stars", "OneRepublic - Topic", "", duration = "4:17")
        val pompeii = MusicTrack("rel_2", "Pompeii", "Bastille - Topic", "", duration = "3:34")
        val centuries = MusicTrack("rel_3", "Centuries", "Fall Out Boy - Topic", "", duration = "3:48")
        val highHopes = MusicTrack("rel_4", "High Hopes", "Panic! At The Disco - Topic", "", duration = "3:10")
        val hallOfFame = MusicTrack("rel_5", "Hall of Fame", "The Script - Topic", "", duration = "3:22")
        val believer = MusicTrack("rel_6", "Believer", "Imagine Dragons - Topic", "", duration = "3:24")

        // Anonymous YouTube sidebar noise: unrelated cross-universe hits + 1-off unrelated stranger
        val sidebarHindi = MusicTrack("junk_hindi", "Kesariya", "Arijit Singh - Topic", "", duration = "4:28")
        val sidebarLatin = MusicTrack("junk_latin", "Titi Me Pregunto", "Bad Bunny - Topic", "", duration = "4:03")
        val sidebarKpop = MusicTrack("junk_kpop", "Dynamite", "BTS - Topic", "", duration = "3:19")
        val sidebarRandom = MusicTrack("junk_stranger", "Weird Unrelated Viral Track", "Random Viral Channel - Topic", "", duration = "3:12")
        val thunderLyricClone = MusicTrack("clone_thunder", "Imagine Dragons - Thunder (Lyrics)", "7clouds", "", duration = "3:07")

        val tagged = listOf(
            TaggedCandidate(thunderSeed, CandidateSource.SEED_TRACK),
            // Consensus related artists (present in BOTH similar-artist search and YouTube related sidebar)
            TaggedCandidate(countingStars, CandidateSource.SIMILAR_ARTIST_SEARCH),
            TaggedCandidate(countingStars, CandidateSource.YOUTUBE_RELATED_SIDEBAR),
            TaggedCandidate(pompeii, CandidateSource.SIMILAR_ARTIST_SEARCH),
            TaggedCandidate(pompeii, CandidateSource.YOUTUBE_RELATED_SIDEBAR),
            TaggedCandidate(centuries, CandidateSource.SIMILAR_ARTIST_SEARCH),
            TaggedCandidate(highHopes, CandidateSource.SIMILAR_ARTIST_SEARCH),
            TaggedCandidate(hallOfFame, CandidateSource.SIMILAR_ARTIST_SEARCH),
            TaggedCandidate(believer, CandidateSource.SEED_ARTIST_CATALOG),
            // Anonymous unrelated YouTube sidebar noise & Thunder duplicate
            TaggedCandidate(thunderLyricClone, CandidateSource.YOUTUBE_RELATED_SIDEBAR),
            TaggedCandidate(sidebarHindi, CandidateSource.YOUTUBE_RELATED_SIDEBAR),
            TaggedCandidate(sidebarLatin, CandidateSource.YOUTUBE_RELATED_SIDEBAR),
            TaggedCandidate(sidebarKpop, CandidateSource.YOUTUBE_RELATED_SIDEBAR),
            TaggedCandidate(sidebarRandom, CandidateSource.YOUTUBE_RELATED_SIDEBAR)
        )

        val result = MusicRecommendationEngine.rankAndDiversifyTagged(
            candidates = tagged,
            intent = RecommendationIntent(
                seedLabel = "Thunder Radio",
                category = RadioCategory.SONG,
                seedArtist = thunderSeed.artist,
                seedTrack = thunderSeed,
                anchorArtists = setOf("imagine dragons")
            )
        )

        val diag = MusicRecommendationEngine.lastDiagnostic
        assertNotNull(diag)

        // Seed track is first, zero unrelated sidebar tracks or Thunder clones leaked
        assertEquals("yt_seed_thunder", result.first().videoId)
        assertTrue("Cross-universe sidebar tracks must be rejected", result.none { it.videoId.startsWith("junk_") })
        assertTrue("Thunder lyric clone must be rejected", result.none { it.videoId == "clone_thunder" })

        // Consensus related artists (OneRepublic & Bastille) rank right after seed
        val topRecommendedIds = result.drop(1).take(2).map { it.videoId }.toSet()
        assertEquals(setOf("rel_1", "rel_2"), topRecommendedIds)

        // Diagnostics explicitly track both universe mismatch and low-relevance sidebar filtering
        assertEquals(3, diag!!.rejectionBreakdown["unrelated_sidebar_mismatch"])
        assertEquals(1, diag.rejectionBreakdown["low_relevance_sidebar"])

        // Graceful incomplete-metadata fallback: sparse seed still produces a usable station
        val obscureSeed = MusicTrack("obs_0", "Untitled Demo", "Unknown Artist", "", duration = "3:20")
        val sparseCandidates = listOf(
            TaggedCandidate(obscureSeed, CandidateSource.SEED_TRACK),
            TaggedCandidate(MusicTrack("obs_1", "Night Drive", "Indie Band A", "", duration = "3:30"), CandidateSource.SIMILAR_ARTIST_SEARCH),
            TaggedCandidate(MusicTrack("obs_2", "City Glow", "Indie Band B", "", duration = "3:40"), CandidateSource.YOUTUBE_RELATED_SIDEBAR),
            TaggedCandidate(MusicTrack("obs_3", "Evening Sun", "Indie Band C", "", duration = "3:50"), CandidateSource.YOUTUBE_RELATED_SIDEBAR)
        )
        val sparseResult = MusicRecommendationEngine.rankAndDiversifyTagged(
            candidates = sparseCandidates,
            intent = RecommendationIntent(
                seedLabel = "Untitled Demo Radio",
                category = RadioCategory.SONG,
                seedArtist = obscureSeed.artist,
                seedTrack = obscureSeed
            )
        )
        assertEquals(4, sparseResult.size)
        assertEquals("obs_0", sparseResult.first().videoId)
    }

    @Test
    fun aboutExternalLinksValidateGitHubRealBuyMeAChaiAndRejectPlaceholders() {
        // Official GitHub repository link
        assertEquals(
            "https://github.com/mohitglitch/Sonance-",
            SonanceExternalLinks.GITHUB_REPOSITORY_URL
        )
        assertTrue(SonanceExternalLinks.isConfiguredExternalUrl(SonanceExternalLinks.GITHUB_REPOSITORY_URL))

        // Final real creator support link ("Buy me a chai" via Buy Me a Coffee)
        assertEquals(
            "https://buymeacoffee.com/mohitwadhwani",
            SonanceExternalLinks.CREATOR_SUPPORT_URL
        )
        assertTrue(SonanceExternalLinks.isCreatorSupportConfigured())
        assertTrue(SonanceExternalLinks.isCreatorSupportConfigured(SonanceExternalLinks.CREATOR_SUPPORT_URL))

        // Verify unconfigured, blank, non-HTTPS, and placeholder URLs are rejected safely
        assertFalse(SonanceExternalLinks.isCreatorSupportConfigured(null))
        assertFalse(SonanceExternalLinks.isCreatorSupportConfigured(""))
        assertFalse(SonanceExternalLinks.isCreatorSupportConfigured("   "))
        assertFalse(SonanceExternalLinks.isCreatorSupportConfigured("http://buymeacoffee.com/mohitwadhwani"))
        assertFalse(SonanceExternalLinks.isCreatorSupportConfigured("https://buymeacoffee.com/PLACEHOLDER"))
        assertFalse(SonanceExternalLinks.isCreatorSupportConfigured("https://buymeacoffee.com/your-username"))
        assertFalse(SonanceExternalLinks.isCreatorSupportConfigured("https://example.com/chai"))
        assertFalse(SonanceExternalLinks.isConfiguredExternalUrl("upi://pay?pa=test@upi"))
        assertFalse(SonanceExternalLinks.isConfiguredExternalUrl("javascript:alert(1)"))

        // Build intent returns null for unconfigured/invalid URLs (never dispatches broken links)
        assertEquals(null, SonanceExternalLinks.buildExternalBrowserIntent(""))
        assertEquals(null, SonanceExternalLinks.buildExternalBrowserIntent("https://buymeacoffee.com/PLACEHOLDER"))
    }
}
