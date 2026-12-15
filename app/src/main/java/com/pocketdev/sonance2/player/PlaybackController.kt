package com.pocketdev.sonance2.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.pocketdev.sonance2.data.AudioQualityResolver
import com.pocketdev.sonance2.data.BackendEnvironment
import com.pocketdev.sonance2.data.HomeDiscoveryRepository
import com.pocketdev.sonance2.data.InnerTubeClient
import com.pocketdev.sonance2.data.LocalAudioRepository
import com.pocketdev.sonance2.data.LyricsProviderPref
import com.pocketdev.sonance2.data.LyricsRepository
import com.pocketdev.sonance2.data.MusicRecommendationEngine
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.PlaylistRepository
import com.pocketdev.sonance2.data.RadioStation
import com.pocketdev.sonance2.data.SettingsRepository
import com.pocketdev.sonance2.data.SoundCapsuleRepository
import com.pocketdev.sonance2.data.StreamFailureReason
import com.pocketdev.sonance2.data.StreamFetchResult
import com.pocketdev.sonance2.data.StreamInfo
import com.pocketdev.sonance2.data.StreamingQualityPref
import com.pocketdev.sonance2.data.SubtitleTrackOption
import com.pocketdev.sonance2.data.VideoQualityPref
import com.pocketdev.sonance2.data.VideoStreamOption
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Central coordinator for playback, queue management, shuffle/repeat, lyrics loading,
 * and communication with [SonancePlaybackService].
 */
object PlaybackController {

    private const val TAG = "PlaybackController"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    val sleepTimer = SleepTimerManager(
        scope = scope,
        onSetVolume = { vol -> exoPlayer?.volume = vol.coerceIn(0f, 1f) },
        onStopPlayback = {
            exoPlayer?.pause()
            _state.update { it.copy(isPlaying = false) }
        }
    )

    init {
        scope.launch {
            sleepTimer.state.collect { timerState ->
                _state.update { it.copy(sleepTimer = timerState) }
            }
        }
    }

    @Volatile
    var activeStreamUserAgent: String = ""
        private set

    private var appContext: Context? = null
    private var exoPlayer: ExoPlayer? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null

    private var originalQueue: List<MusicTrack> = emptyList()
    private var activeQueue: List<MusicTrack> = emptyList()
    private var currentIndex: Int = -1
    private var queueTitle: String? = null
    private var shuffleEnabled: Boolean = false
    private var repeatMode: RepeatMode = RepeatMode.OFF

    // Continuous endless Radio session state (strictly separated from manual queue playback)
    private data class ActiveRadioSession(
        val station: RadioStation,
        val seenVideoIds: MutableSet<String> = HashSet(),
        val seenCanonicalKeys: MutableSet<String> = HashSet(),
        val seenSeedTitles: MutableSet<String> = HashSet(),
        val failedVideoIds: MutableSet<String> = HashSet(),
        val usedPivotIds: MutableSet<String> = HashSet(),
        var batchNumber: Int = 1
    )

    private var activeRadioSession: ActiveRadioSession? = null
    private var radioReplenishJob: Job? = null
    private const val RADIO_REPLENISH_THRESHOLD = 6

    private var activeStreamCandidates: List<StreamInfo> = emptyList()
    private var activeCandidateIndex: Int = 0
    private var activeQualityPref: StreamingQualityPref = StreamingQualityPref.AUTOMATIC
    private var activeNetworkLabel: String = "Wi-Fi"
    private var lastRecordedVideoId: String? = null

    private var currentSessionId: String = ""
    private var accumulatedSessionListenedMs: Long = 0L
    private var lastTickRealtimeMs: Long = 0L

    private var playJob: Job? = null
    private var videoJob: Job? = null
    private var alternativeJob: Job? = null
    private var lyricsJob: Job? = null
    private var prefetchJob: Job? = null
    private var progressJob: Job? = null
    private var serviceAttachTimeoutJob: Job? = null
    private var pendingPlayAfterAttach: Boolean = false
    private var hasAutoRefreshedCurrentTrack: Boolean = false
    private val permanentlyRestrictedCache = mutableMapOf<String, StreamFetchResult.Failure>()

    fun getPlayerInstance(): ExoPlayer? = exoPlayer

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val player = exoPlayer ?: return
            when (playbackState) {
                Player.STATE_READY -> {
                    val dur = player.duration.takeIf { it > 0 } ?: 0L
                    refreshAudioQuality(player)
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isPlaying = player.isPlaying,
                            duration = dur,
                            error = null,
                            streamFailure = null
                        )
                    }
                    activeQueue.getOrNull(currentIndex)?.let { readyTrack ->
                        if (lastRecordedVideoId != readyTrack.videoId) {
                            lastRecordedVideoId = readyTrack.videoId
                            PlaylistRepository.recordRecentlyPlayed(readyTrack)
                        }
                        if (dur > 0L && (_state.value.lyrics.data == null && !_state.value.lyrics.isLoading)) {
                            loadLyricsForTrack(readyTrack, force = false, durationMs = dur)
                        }
                    }
                    if (player.isPlaying) {
                        lastTickRealtimeMs = android.os.SystemClock.elapsedRealtime()
                        startProgressUpdates()
                    }
                    prefetchNextTrack()
                }
                Player.STATE_BUFFERING -> {
                    flushSessionListeningDelta()
                    _state.update { it.copy(isLoading = true) }
                }
                Player.STATE_ENDED -> {
                    flushSessionListeningDelta()
                    stopProgressUpdates()
                    handleTrackEnded()
                }
                Player.STATE_IDLE -> {
                    if (playJob?.isActive != true && !pendingPlayAfterAttach) {
                        _state.update { it.copy(isLoading = false, isPlaying = false) }
                    }
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            exoPlayer?.let { refreshAudioQuality(it, tracks) }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                lastTickRealtimeMs = android.os.SystemClock.elapsedRealtime()
                startProgressUpdates()
            } else {
                flushSessionListeningDelta()
                stopProgressUpdates()
                syncProgressSnapshot()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            stopProgressUpdates()
            val track = activeQueue.getOrNull(currentIndex)
            val resumePosMs = exoPlayer?.currentPosition?.takeIf { it > 2_000L } ?: 0L
            Log.e(
                TAG,
                "ExoPlayer error on candidate $activeCandidateIndex/${activeStreamCandidates.size} " +
                    "for '${track?.title}': ${error.errorCodeName} - ${error.message}",
                error
            )
            if (track != null && activeCandidateIndex + 1 < activeStreamCandidates.size) {
                activeCandidateIndex += 1
                val nextCandidate = activeStreamCandidates[activeCandidateIndex]
                Log.i(TAG, "Falling back to stream candidate #$activeCandidateIndex (isHls=${nextCandidate.isHls}, mime=${nextCandidate.mimeType})")
                playCandidate(track, nextCandidate, startPositionMs = resumePosMs)
                return
            }
            if (track != null && !track.isLocal) {
                activeRadioSession?.failedVideoIds?.add(track.videoId)
                InnerTubeClient.invalidateStreamCache(track.videoId)
                // Auto-recover from expired / 403 signed YouTube stream URLs once before failing!
                if (!hasAutoRefreshedCurrentTrack) {
                    hasAutoRefreshedCurrentTrack = true
                    Log.i(TAG, "All stream candidates failed for '${track.title}'; auto-refreshing fresh stream URLs (resumePos=${resumePosMs}ms)")
                    loadAndPlayCurrentTrack(forceRefresh = true, resumePositionMs = resumePosMs)
                    return
                }
            }
            val isNetworkError = error.errorCode in listOf(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED
            )
            val msg = if (isNetworkError) {
                "Network error during playback. Check your connection and tap Retry."
            } else {
                "This track cannot currently be streamed."
            }
            _state.update {
                it.copy(
                    isLoading = false,
                    isPlaying = false,
                    error = msg,
                    streamFailure = track?.let { failed ->
                        StreamFailureState(
                            trackVideoId = failed.videoId,
                            userMessage = msg,
                            reason = if (isNetworkError) StreamFailureReason.NETWORK else StreamFailureReason.UNAVAILABLE,
                            isRetryable = true,
                            supportsAlternatives = !failed.isLocal
                        )
                    }
                )
            }
            if (track != null && !track.isLocal && !isNetworkError) {
                searchAlternativesForFailure(track)
            }
        }
    }

    fun ensureConnected(context: Context, forceReconnect: Boolean = false) {
        val app = context.applicationContext
        appContext = app
        if (exoPlayer != null && !forceReconnect) return
        val existingFuture = controllerFuture
        if (existingFuture != null && !forceReconnect && !existingFuture.isCancelled && !existingFuture.isDone) {
            return
        }
        if (existingFuture != null) {
            runCatching { MediaController.releaseFuture(existingFuture) }
            controllerFuture = null
        }
        val token = SessionToken(app, ComponentName(app, SonancePlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                try {
                    future.get()
                } catch (e: Exception) {
                    Log.e(TAG, "MediaController connection failed: ${e.message}", e)
                    if (controllerFuture === future) {
                        controllerFuture = null
                    }
                }
            },
            MoreExecutors.directExecutor()
        )
    }

    fun attachPlayer(player: ExoPlayer) {
        serviceAttachTimeoutJob?.cancel()
        serviceAttachTimeoutJob = null
        if (exoPlayer === player) return
        exoPlayer?.removeListener(playerListener)
        exoPlayer = player
        player.addListener(playerListener)

        if (pendingPlayAfterAttach && currentIndex in activeQueue.indices) {
            pendingPlayAfterAttach = false
            loadAndPlayCurrentTrack()
        } else {
            syncProgressSnapshot()
        }
    }

    fun detachPlayer(player: ExoPlayer) {
        if (exoPlayer === player) {
            stopProgressUpdates()
            player.removeListener(playerListener)
            exoPlayer = null
            // Clear stale future so next playback attempt cleanly rebinds & restarts the service!
            controllerFuture?.let { fut -> runCatching { MediaController.releaseFuture(fut) } }
            controllerFuture = null
        }
    }

    fun playTrack(track: MusicTrack, queueContext: List<MusicTrack>? = null, title: String? = null) {
        if (!queueContext.isNullOrEmpty()) {
            val idx = queueContext.indexOfFirst { it.videoId == track.videoId }.coerceAtLeast(0)
            playQueue(queueContext, startIndex = idx, title = title)
        } else {
            playQueue(listOf(track), startIndex = 0, title = title)
        }
    }

    fun playQueue(
        tracks: List<MusicTrack>,
        startIndex: Int = 0,
        title: String? = null,
        forceShuffle: Boolean? = null
    ) {
        if (tracks.isEmpty()) return
        appContext?.let { ensureConnected(it) }

        // Manual playback clears endless radio session cleanly
        activeRadioSession = null
        radioReplenishJob?.cancel()
        radioReplenishJob = null

        if (forceShuffle != null) {
            shuffleEnabled = forceShuffle
        }

        originalQueue = tracks
        queueTitle = title

        if (shuffleEnabled) {
            val pickedIndex = if (startIndex in tracks.indices) startIndex else tracks.indices.random()
            val startTrack = tracks[pickedIndex]
            val rest = tracks.filterIndexed { index, _ -> index != pickedIndex }.shuffled()
            activeQueue = listOf(startTrack) + rest
            currentIndex = 0
        } else {
            activeQueue = tracks
            currentIndex = startIndex.coerceIn(0, tracks.lastIndex)
        }

        loadAndPlayCurrentTrack()
    }

    /**
     * Starts a continuous, self-replenishing endless Radio station.
     * Distinct from manual [playQueue]: automatically fetches and appends verified fresh
     * recommendations before the upcoming queue gets low, without interrupting playback.
     */
    fun startRadioQueue(
        station: RadioStation,
        initialTracks: List<MusicTrack>
    ) {
        if (initialTracks.isEmpty()) return
        appContext?.let { ensureConnected(it) }
        radioReplenishJob?.cancel()
        radioReplenishJob = null

        val session = ActiveRadioSession(station = station)
        station.seedTrack?.let { seed ->
            val fp = MusicRecommendationEngine.canonicalRecordingFingerprint(seed.title, seed.artist)
            if (fp.canonicalTitle.isNotBlank()) session.seenSeedTitles.add(fp.canonicalTitle)
            session.seenVideoIds.add(seed.videoId)
            session.seenCanonicalKeys.add(fp.combinedKey)
        }
        initialTracks.forEach { t ->
            val fp = MusicRecommendationEngine.canonicalRecordingFingerprint(t.title, t.artist)
            session.seenVideoIds.add(t.videoId)
            session.seenCanonicalKeys.add(fp.combinedKey)
        }
        activeRadioSession = session

        shuffleEnabled = false
        originalQueue = initialTracks
        activeQueue = initialTracks
        queueTitle = station.title
        currentIndex = 0

        loadAndPlayCurrentTrack()
        maybeReplenishRadioQueue()
    }

    private fun maybeReplenishRadioQueue() {
        val session = activeRadioSession ?: return
        val remainingUpcoming = (activeQueue.lastIndex - currentIndex).coerceAtLeast(0)
        if (remainingUpcoming > RADIO_REPLENISH_THRESHOLD) return
        if (radioReplenishJob?.isActive == true) return

        val snapshotStation = session.station
        val snapshotQueue = activeQueue.toList()
        val batchIdx = session.batchNumber
        val excludedIds = (session.seenVideoIds + session.failedVideoIds).toSet()
        val excludedKeys = session.seenCanonicalKeys.toSet()
        val excludedTitles = session.seenSeedTitles.toSet()

        _state.update { it.copy(isReplenishingRadio = true) }
        radioReplenishJob = scope.launch {
            try {
                val recent = PlaylistRepository.recentlyPlayed.value
                val favArtists = HomeDiscoveryRepository.deriveFavouriteArtists(
                    recentlyPlayed = recent,
                    deviceTracks = LocalAudioRepository.tracks.value
                )
                val nextTracks = HomeDiscoveryRepository.fetchNextRadioBatch(
                    station = snapshotStation,
                    currentQueue = snapshotQueue,
                    batchIndex = batchIdx,
                    excludedVideoIds = excludedIds,
                    excludedCanonicalKeys = excludedKeys,
                    excludedCanonicalTitles = excludedTitles,
                    usedPivotIds = session.usedPivotIds,
                    recentlyPlayed = recent,
                    favArtists = favArtists
                )
                // Only append if the same radio session is still active
                if (activeRadioSession === session && nextTracks.isNotEmpty()) {
                    val fresh = nextTracks.filter { t ->
                        val fp = MusicRecommendationEngine.canonicalRecordingFingerprint(t.title, t.artist)
                        t.videoId !in session.seenVideoIds &&
                            t.videoId !in session.failedVideoIds &&
                            fp.combinedKey !in session.seenCanonicalKeys &&
                            (fp.canonicalTitle.length < 3 || fp.canonicalTitle !in session.seenSeedTitles)
                    }
                    if (fresh.isNotEmpty()) {
                        fresh.forEach { t ->
                            val fp = MusicRecommendationEngine.canonicalRecordingFingerprint(t.title, t.artist)
                            session.seenVideoIds.add(t.videoId)
                            session.seenCanonicalKeys.add(fp.combinedKey)
                        }
                        session.batchNumber += 1
                        activeQueue = activeQueue + fresh
                        originalQueue = originalQueue + fresh
                        publishQueueState()
                        Log.i(TAG, "Endless Radio '${snapshotStation.title}' appended ${fresh.size} fresh tracks (queue=${activeQueue.size})")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Radio replenishment batch failed: ${e.message}")
            } finally {
                _state.update { it.copy(isReplenishingRadio = false) }
            }
        }
    }

    fun playQueueIndex(index: Int) {
        if (index !in activeQueue.indices) return
        currentIndex = index
        loadAndPlayCurrentTrack()
    }

    fun addToQueue(track: MusicTrack) {
        if (activeQueue.isEmpty()) {
            playTrack(track)
            return
        }
        originalQueue = originalQueue + track
        activeQueue = activeQueue + track
        publishQueueState()
    }

    fun playNext(track: MusicTrack) {
        if (activeQueue.isEmpty() || currentIndex !in activeQueue.indices) {
            playTrack(track)
            return
        }
        val insertIdx = (currentIndex + 1).coerceAtMost(activeQueue.size)
        val mutableActive = activeQueue.toMutableList().apply { add(insertIdx, track) }
        activeQueue = mutableActive

        val origIdx = originalQueue.indexOfFirst { it.videoId == activeQueue[currentIndex].videoId }
        val mutableOrig = originalQueue.toMutableList()
        if (origIdx >= 0) {
            mutableOrig.add((origIdx + 1).coerceAtMost(mutableOrig.size), track)
        } else {
            mutableOrig.add(track)
        }
        originalQueue = mutableOrig
        publishQueueState()
    }

    fun removeFromQueue(index: Int) {
        if (index !in activeQueue.indices || index == currentIndex) return
        val removed = activeQueue[index]
        activeQueue = activeQueue.filterIndexed { i, _ -> i != index }
        originalQueue = originalQueue.filterNot { it === removed }
        if (index < currentIndex) {
            currentIndex -= 1
        }
        publishQueueState()
    }

    fun togglePlayPause() {
        val player = exoPlayer
        if (player == null) {
            if (currentIndex in activeQueue.indices) {
                pendingPlayAfterAttach = true
                appContext?.let { ensureConnected(it) }
            }
            return
        }
        if (player.isPlaying) {
            player.pause()
        } else {
            sleepTimer.onPlaybackResumedByUser()
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0)
            }
            if (player.playbackState == Player.STATE_IDLE && currentIndex in activeQueue.indices) {
                loadAndPlayCurrentTrack()
            } else {
                player.play()
            }
        }
    }

    fun seekTo(fraction: Float) {
        val player = exoPlayer ?: return
        val dur = player.duration
        if (dur <= 0L) return
        val pos = (fraction.coerceIn(0f, 1f) * dur).toLong()
        player.seekTo(pos)
        _state.update {
            it.copy(
                currentPosition = pos,
                duration = dur,
                progress = (pos.toFloat() / dur).coerceIn(0f, 1f)
            )
        }
    }

    fun seekToPositionMs(positionMs: Long) {
        val player = exoPlayer ?: return
        val dur = player.duration
        if (dur <= 0L) return
        val clamped = positionMs.coerceIn(0L, dur)
        player.seekTo(clamped)
        _state.update {
            it.copy(
                currentPosition = clamped,
                duration = dur,
                progress = (clamped.toFloat() / dur).coerceIn(0f, 1f)
            )
        }
    }

    fun hasNext(): Boolean {
        if (activeQueue.isEmpty()) return false
        return currentIndex < activeQueue.lastIndex || repeatMode == RepeatMode.ALL
    }

    fun hasPrevious(): Boolean {
        if (activeQueue.isEmpty()) return false
        return currentIndex > 0 || repeatMode == RepeatMode.ALL ||
            (exoPlayer?.currentPosition ?: 0L) > 3000L
    }

    fun skipNext() {
        if (activeQueue.isEmpty()) return
        // Learn from early skips (<25% played or <20s) for smarter recommendations
        val skippedTrack = activeQueue.getOrNull(currentIndex)
        val posMs = exoPlayer?.currentPosition ?: 0L
        val durMs = exoPlayer?.duration ?: 0L
        if (skippedTrack != null && durMs > 30_000L && posMs in 2_500L..minOf(20_000L, (durMs * 0.25).toLong())) {
            MusicRecommendationEngine.recordEarlySkip(skippedTrack)
        }
        when {
            currentIndex < activeQueue.lastIndex -> {
                currentIndex += 1
                loadAndPlayCurrentTrack()
            }
            repeatMode == RepeatMode.ALL || repeatMode == RepeatMode.ONE -> {
                currentIndex = 0
                loadAndPlayCurrentTrack()
            }
        }
    }

    fun markTrackNotInterested(track: MusicTrack) {
        MusicRecommendationEngine.markNotInterested(track)
        if (_state.value.currentTrack?.videoId == track.videoId && hasNext()) {
            skipNext()
        }
    }

    fun skipPrevious() {
        if (activeQueue.isEmpty()) return
        val currentPos = exoPlayer?.currentPosition ?: 0L
        if (currentPos > 3000L) {
            seekToPositionMs(0L)
            return
        }
        when {
            currentIndex > 0 -> {
                currentIndex -= 1
                loadAndPlayCurrentTrack()
            }
            repeatMode == RepeatMode.ALL -> {
                currentIndex = activeQueue.lastIndex
                loadAndPlayCurrentTrack()
            }
            else -> seekToPositionMs(0L)
        }
    }

    fun toggleShuffle() {
        setShuffle(!shuffleEnabled)
    }

    fun setShuffle(enabled: Boolean) {
        if (shuffleEnabled == enabled) return
        shuffleEnabled = enabled
        val current = activeQueue.getOrNull(currentIndex)
        if (activeQueue.isNotEmpty()) {
            if (enabled) {
                if (current != null) {
                    val others = originalQueue.filterNot { it.videoId == current.videoId }.shuffled()
                    activeQueue = listOf(current) + others
                    currentIndex = 0
                } else {
                    activeQueue = originalQueue.shuffled()
                    currentIndex = 0
                }
            } else {
                activeQueue = originalQueue
                currentIndex = if (current != null) {
                    originalQueue.indexOfFirst { it.videoId == current.videoId }.coerceAtLeast(0)
                } else {
                    0
                }
            }
        }
        publishQueueState()
    }

    fun cycleRepeatMode() {
        repeatMode = when (repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        publishQueueState()
    }

    fun setRepeatMode(mode: RepeatMode) {
        if (repeatMode == mode) return
        repeatMode = mode
        publishQueueState()
    }

    fun retryCurrentTrack() {
        val track = activeQueue.getOrNull(currentIndex) ?: return
        val restricted = permanentlyRestrictedCache[track.videoId]
        if (restricted != null) {
            // Avoid repeatedly retrying a permanently restricted video; search playable alternatives instead.
            searchAlternativesForFailure(track)
            return
        }
        if (!track.isLocal) {
            InnerTubeClient.invalidateStreamCache(track.videoId)
        }
        loadAndPlayCurrentTrack(forceRefresh = true)
    }

    fun searchAlternativesForCurrentTrack() {
        val track = activeQueue.getOrNull(currentIndex) ?: return
        if (track.isLocal) return
        searchAlternativesForFailure(track)
    }

    fun selectAlternativeTrack(alternative: MusicTrack) {
        if (currentIndex !in activeQueue.indices) return
        val previousTrack = activeQueue[currentIndex]
        activeQueue = activeQueue.toMutableList().apply { set(currentIndex, alternative) }
        val origIdx = originalQueue.indexOfFirst { it.videoId == previousTrack.videoId }
        if (origIdx >= 0) {
            originalQueue = originalQueue.toMutableList().apply { set(origIdx, alternative) }
        }
        loadAndPlayCurrentTrack()
    }

    fun retryLyrics() {
        val track = activeQueue.getOrNull(currentIndex) ?: return
        loadLyricsForTrack(track, force = true)
    }

    fun selectLyricsProvider(pref: LyricsProviderPref) {
        SettingsRepository.setLyricsProviderPref(pref)
        val track = activeQueue.getOrNull(currentIndex) ?: return
        loadLyricsForTrack(track, force = true, providerOverride = pref)
    }

    fun setStreamQualityPreference(pref: StreamingQualityPref) {
        val onWifi = appContext?.let { BackendEnvironment.isOnWifi(it) } ?: true
        if (onWifi) {
            SettingsRepository.setWifiStreamingQuality(pref)
        } else {
            SettingsRepository.setMobileStreamingQuality(pref)
        }
        activeQualityPref = pref
        val track = activeQueue.getOrNull(currentIndex) ?: return
        val player = exoPlayer ?: return
        if (track.isLocal) return
        val posMs = player.currentPosition.coerceAtLeast(0L)
        val shouldPlay = player.playWhenReady
        playJob?.cancel()
        playJob = scope.launch {
            when (
                val res = InnerTubeClient.getStreamCandidates(
                    track = track,
                    qualityPref = pref,
                    forceRefresh = false,
                    context = appContext
                )
            ) {
                is StreamFetchResult.Success -> {
                    val best = res.candidates.firstOrNull() ?: return@launch
                    activeStreamCandidates = res.candidates
                    activeCandidateIndex = 0
                    playCandidate(track, best, startPositionMs = posMs, autoPlay = shouldPlay)
                }
                is StreamFetchResult.Failure -> Unit
            }
        }
    }

    /**
     * Checks if a verified higher-bitrate audio candidate is available for the active stream
     * and switches cleanly while preserving playback position (falls back safely on any error).
     */
    fun upgradeToHighestAvailableQuality() {
        val track = activeQueue.getOrNull(currentIndex) ?: return
        val player = exoPlayer ?: return
        if (track.isLocal || activeStreamCandidates.size <= 1) return
        val current = activeStreamCandidates.getOrNull(activeCandidateIndex)
        val bestIndex = activeStreamCandidates.indices.maxByOrNull { idx ->
            val c = activeStreamCandidates[idx]
            (if (c.isLossless == true) 10_000 else 0) + c.bitrate
        } ?: return
        val best = activeStreamCandidates[bestIndex]
        if (bestIndex == activeCandidateIndex || (current != null && best.bitrate <= current.bitrate && best.isLossless != true)) {
            return
        }
        activeCandidateIndex = bestIndex
        playCandidate(
            track = track,
            streamInfo = best,
            startPositionMs = player.currentPosition.coerceAtLeast(0L),
            autoPlay = player.playWhenReady
        )
    }

    fun setVideoMode(enabled: Boolean) {
        val track = activeQueue.getOrNull(currentIndex) ?: return
        val player = exoPlayer ?: return
        val resumePositionMs = player.currentPosition.coerceAtLeast(0L)
        val shouldPlay = player.playWhenReady

        if (!enabled) {
            videoJob?.cancel()
            _state.update {
                it.copy(video = it.video.copy(isVideoMode = false, isLoadingVideo = false, unavailableReason = null))
            }
            if (!track.isVideoFile) {
                val audioCand = activeStreamCandidates.getOrNull(activeCandidateIndex)
                if (audioCand != null) {
                    playCandidate(track, audioCand, startPositionMs = resumePositionMs, autoPlay = shouldPlay)
                }
            }
            return
        }

        // Entering Video Mode
        videoJob?.cancel()
        _state.update {
            it.copy(
                video = it.video.copy(
                    isVideoMode = true,
                    isLoadingVideo = true,
                    unavailableReason = null
                )
            )
        }

        videoJob = scope.launch {
            val options = InnerTubeClient.getVideoOptions(track)
            if (_state.value.currentTrack?.videoId != track.videoId) return@launch
            if (!options.available || options.streams.isEmpty()) {
                _state.update {
                    it.copy(
                        video = VideoPlaybackState(
                            isVideoMode = false,
                            isLoadingVideo = false,
                            videoAvailable = false,
                            unavailableReason = options.unavailableReason
                                ?: "Video mode is not available for this track."
                        )
                    )
                }
                return@launch
            }

            val pref = SettingsRepository.settings.value.videoDefaultQuality
            val chosenStream = pickVideoQuality(options.streams, pref)
            val captionsOn = SettingsRepository.settings.value.videoCaptionsEnabled
            val chosenSub = if (captionsOn) {
                options.subtitles.firstOrNull { it.languageCode.startsWith("en", ignoreCase = true) }
                    ?: options.subtitles.firstOrNull()
            } else null

            _state.update {
                it.copy(
                    video = VideoPlaybackState(
                        isVideoMode = true,
                        isLoadingVideo = false,
                        videoAvailable = true,
                        unavailableReason = null,
                        availableQualities = options.streams,
                        selectedQuality = chosenStream,
                        availableSubtitles = options.subtitles,
                        selectedSubtitle = chosenSub,
                        captionsEnabled = captionsOn
                    )
                )
            }

            val currentPos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: resumePositionMs
            val playNow = exoPlayer?.playWhenReady ?: shouldPlay
            playVideoOption(track, chosenStream, chosenSub, startPositionMs = currentPos, autoPlay = playNow)
        }
    }

    fun selectVideoQuality(option: VideoStreamOption) {
        val track = activeQueue.getOrNull(currentIndex) ?: return
        val player = exoPlayer ?: return
        val pos = player.currentPosition.coerceAtLeast(0L)
        val playNow = player.playWhenReady
        val sub = if (_state.value.video.captionsEnabled) _state.value.video.selectedSubtitle else null
        _state.update { it.copy(video = it.video.copy(selectedQuality = option)) }
        playVideoOption(track, option, sub, startPositionMs = pos, autoPlay = playNow)
    }

    fun selectSubtitle(subtitle: SubtitleTrackOption?) {
        val track = activeQueue.getOrNull(currentIndex) ?: return
        val player = exoPlayer ?: return
        val quality = _state.value.video.selectedQuality ?: return
        val pos = player.currentPosition.coerceAtLeast(0L)
        val playNow = player.playWhenReady
        val enabled = subtitle != null
        _state.update {
            it.copy(video = it.video.copy(selectedSubtitle = subtitle, captionsEnabled = enabled))
        }
        playVideoOption(track, quality, subtitle, startPositionMs = pos, autoPlay = playNow)
    }

    fun toggleCaptions() {
        val cur = _state.value.video
        val nextEnabled = !cur.captionsEnabled
        val nextSub = if (nextEnabled) {
            cur.selectedSubtitle ?: cur.availableSubtitles.firstOrNull()
        } else null
        selectSubtitle(nextSub)
    }

    private fun pickVideoQuality(
        streams: List<VideoStreamOption>,
        pref: VideoQualityPref
    ): VideoStreamOption {
        if (pref == VideoQualityPref.AUTO) {
            return streams.firstOrNull { it.isHls } ?: streams.first()
        }
        val progressive = streams.filterNot { it.isHls }
        if (progressive.isEmpty()) return streams.first()
        return progressive
            .filter { it.height <= pref.maxHeight }
            .maxByOrNull { it.height }
            ?: progressive.minByOrNull { it.height }
            ?: streams.first()
    }

    private fun playVideoOption(
        track: MusicTrack,
        option: VideoStreamOption,
        subtitle: SubtitleTrackOption?,
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true
    ) {
        val player = exoPlayer ?: return
        activeStreamUserAgent = option.userAgent

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .apply {
                if (track.thumbnailUrl.isNotBlank()) {
                    setArtworkUri(Uri.parse(track.thumbnailUrl))
                }
            }
            .build()

        val builder = MediaItem.Builder()
            .setMediaId(track.videoId)
            .setUri(Uri.parse(option.url))
            .setMediaMetadata(metadata)

        if (option.isHls) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        if (subtitle != null) {
            val subConfig = MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle.url))
                .setMimeType(subtitle.mimeType)
                .setLanguage(subtitle.languageCode)
                .setLabel(subtitle.displayName)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            builder.setSubtitleConfigurations(listOf(subConfig))
        }

        player.stop()
        player.setMediaItem(builder.build(), startPositionMs.coerceAtLeast(0L))
        player.prepare()
        player.playWhenReady = autoPlay
    }

    private fun handleTrackEnded() {
        val isLastTrack = currentIndex >= activeQueue.lastIndex
        if (sleepTimer.handleTrackEnded(isLastTrackInQueue = isLastTrack)) {
            _state.update { it.copy(isPlaying = false) }
            return
        }
        val player = exoPlayer
        when {
            repeatMode == RepeatMode.ONE && player != null -> {
                player.seekTo(0)
                player.play()
            }
            currentIndex < activeQueue.lastIndex -> {
                currentIndex += 1
                loadAndPlayCurrentTrack()
            }
            repeatMode == RepeatMode.ALL && activeQueue.isNotEmpty() -> {
                currentIndex = 0
                loadAndPlayCurrentTrack()
            }
            else -> {
                _state.update { it.copy(isPlaying = false, progress = 1f) }
            }
        }
    }

    private fun loadAndPlayCurrentTrack(
        forceRefresh: Boolean = false,
        resumePositionMs: Long = 0L
    ) {
        flushSessionListeningDelta()
        val track = activeQueue.getOrNull(currentIndex) ?: return
        val keepVideoMode = track.isVideoFile || _state.value.video.isVideoMode
        playJob?.cancel()
        videoJob?.cancel()
        alternativeJob?.cancel()
        prefetchJob?.cancel()
        serviceAttachTimeoutJob?.cancel()
        stopProgressUpdates()
        activeStreamCandidates = emptyList()
        activeCandidateIndex = 0
        if (!forceRefresh) {
            hasAutoRefreshedCurrentTrack = false
        }
        currentSessionId = UUID.randomUUID().toString()
        accumulatedSessionListenedMs = 0L
        lastTickRealtimeMs = 0L

        val settings = SettingsRepository.settings.value
        val onWifi = appContext?.let { BackendEnvironment.isOnWifi(it) } ?: true
        activeQualityPref = if (track.isLocal) {
            StreamingQualityPref.LOSSLESS
        } else if (onWifi) {
            settings.wifiStreamingQuality
        } else {
            settings.mobileStreamingQuality
        }
        activeNetworkLabel = if (track.isLocal) "Offline" else if (onWifi) "Wi-Fi" else "Mobile Data"

        _state.update {
            it.copy(
                currentTrack = track,
                queue = activeQueue,
                currentIndex = currentIndex,
                queueTitle = queueTitle,
                isRadioMode = activeRadioSession != null,
                radioStationTitle = activeRadioSession?.station?.title,
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode,
                isLoading = true,
                isPlaying = false,
                progress = 0f,
                currentPosition = resumePositionMs.coerceAtLeast(0L),
                duration = 0L,
                error = null,
                streamFailure = null,
                audioQuality = null,
                video = VideoPlaybackState(
                    isVideoMode = keepVideoMode,
                    isLoadingVideo = keepVideoMode,
                    videoAvailable = track.isVideoFile,
                    captionsEnabled = settings.videoCaptionsEnabled
                )
            )
        }

        loadLyricsForTrack(track, force = false)
        maybeReplenishRadioQueue()

        val knownRestriction = if (!track.isLocal) permanentlyRestrictedCache[track.videoId] else null
        if (knownRestriction != null) {
            applyStreamFailure(track, knownRestriction)
            return
        }

        if (exoPlayer == null) {
            pendingPlayAfterAttach = true
            appContext?.let { ensureConnected(it, forceReconnect = false) }
            serviceAttachTimeoutJob = scope.launch {
                delay(12_000L)
                if (exoPlayer == null && pendingPlayAfterAttach) {
                    pendingPlayAfterAttach = false
                    applyStreamFailure(
                        track,
                        StreamFetchResult.Failure(
                            errorMessage = "Playback service did not start in time. Tap Retry to try again.",
                            reason = StreamFailureReason.UNKNOWN,
                            isRetryable = true,
                            supportsAlternatives = false
                        )
                    )
                }
            }
            return
        }

        if (track.isVideoFile && !track.localUri.isNullOrBlank()) {
            setVideoMode(true)
            return
        }

        playJob = scope.launch {
            val result = withTimeoutOrNull(22_000L) {
                InnerTubeClient.getStreamCandidates(
                    track = track,
                    qualityPref = activeQualityPref,
                    forceRefresh = forceRefresh,
                    context = appContext
                )
            } ?: StreamFetchResult.Failure(
                errorMessage = "Timed out while loading stream. Check your connection and tap Retry.",
                reason = StreamFailureReason.NETWORK,
                isRetryable = true,
                supportsAlternatives = !track.isLocal
            )

            when (result) {
                is StreamFetchResult.Failure -> {
                    if (!result.isRetryable && !track.isLocal) {
                        permanentlyRestrictedCache[track.videoId] = result
                    }
                    applyStreamFailure(track, result)
                }
                is StreamFetchResult.Success -> {
                    activeStreamCandidates = result.candidates
                    activeCandidateIndex = 0
                    val first = result.candidates.firstOrNull()
                    if (first == null) {
                        val fallbackFailure = StreamFetchResult.Failure(
                            errorMessage = "This track cannot currently be streamed.",
                            reason = StreamFailureReason.UNAVAILABLE,
                            isRetryable = false,
                            supportsAlternatives = !track.isLocal
                        )
                        applyStreamFailure(track, fallbackFailure)
                    } else if (keepVideoMode) {
                        setVideoMode(true)
                    } else {
                        playCandidate(track, first, startPositionMs = resumePositionMs)
                    }
                }
            }
        }
    }

    private fun playCandidate(
        track: MusicTrack,
        streamInfo: StreamInfo,
        startPositionMs: Long = 0L,
        autoPlay: Boolean = true
    ) {
        val player = exoPlayer ?: return
        activeStreamUserAgent = streamInfo.userAgent
        if (sleepTimer.state.value.mode == SleepTimerMode.OFF) {
            player.volume = 1f
        }

        val initialQuality = AudioQualityResolver.buildQualityInfo(
            track = track,
            streamInfo = streamInfo,
            exoAudioFormat = null,
            selectedPref = activeQualityPref,
            networkLabel = activeNetworkLabel
        )
        _state.update { it.copy(audioQuality = initialQuality) }

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .apply {
                if (track.thumbnailUrl.isNotBlank()) {
                    setArtworkUri(Uri.parse(track.thumbnailUrl))
                }
            }
            .build()

        val mediaItemBuilder = MediaItem.Builder()
            .setMediaId(track.videoId)
            .setUri(Uri.parse(streamInfo.audioUrl))
            .setMediaMetadata(metadata)

        if (streamInfo.isHls) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }

        player.stop()
        player.setMediaItem(mediaItemBuilder.build(), startPositionMs.coerceAtLeast(0L))
        player.prepare()
        player.playWhenReady = autoPlay
    }

    private fun applyStreamFailure(track: MusicTrack, failure: StreamFetchResult.Failure) {
        val failureState = StreamFailureState(
            trackVideoId = track.videoId,
            userMessage = failure.errorMessage,
            reason = failure.reason,
            isRetryable = failure.isRetryable,
            supportsAlternatives = failure.supportsAlternatives && !track.isLocal,
            isSearchingAlternatives = failure.supportsAlternatives && !track.isLocal
        )
        _state.update {
            it.copy(
                isLoading = false,
                isPlaying = false,
                error = failure.errorMessage,
                streamFailure = failureState
            )
        }
        if (failureState.supportsAlternatives) {
            searchAlternativesForFailure(track)
        }
    }

    private fun searchAlternativesForFailure(track: MusicTrack) {
        alternativeJob?.cancel()
        _state.update { cur ->
            val sf = cur.streamFailure
            if (sf != null && sf.trackVideoId == track.videoId) {
                cur.copy(
                    streamFailure = sf.copy(
                        isSearchingAlternatives = true,
                        noAlternativesMessage = null
                    )
                )
            } else {
                cur
            }
        }
        alternativeJob = scope.launch {
            val excluded = permanentlyRestrictedCache.keys + track.videoId
            val found = InnerTubeClient.findPlayableAlternatives(
                track = track,
                excludedVideoIds = excluded,
                maxAlternatives = 4
            )
            _state.update { cur ->
                val sf = cur.streamFailure ?: return@update cur
                if (sf.trackVideoId != track.videoId) return@update cur
                cur.copy(
                    streamFailure = sf.copy(
                        isSearchingAlternatives = false,
                        alternatives = found,
                        alternativesSearched = true,
                        noAlternativesMessage = if (found.isEmpty()) {
                            "We couldn't find another playable version."
                        } else {
                            null
                        }
                    )
                )
            }
        }
    }

    private fun loadLyricsForTrack(
        track: MusicTrack,
        force: Boolean,
        durationMs: Long = 0L,
        providerOverride: LyricsProviderPref? = null
    ) {
        val existing = _state.value.lyrics
        if (!force && existing.trackId == track.videoId && (existing.data != null || existing.isLoading)) {
            return
        }
        lyricsJob?.cancel()
        _state.update {
            it.copy(
                lyrics = LyricsUiState(
                    trackId = track.videoId,
                    isLoading = true,
                    data = null,
                    error = null,
                    providerChecks = emptyList(),
                    networkFailureOnly = false
                )
            )
        }
        lyricsJob = scope.launch {
            LyricsRepository.resolveLyricsProgressive(
                track = track,
                durationMs = durationMs.takeIf { it > 0L } ?: _state.value.duration,
                forceRefresh = force,
                providerOverride = providerOverride
            ) { outcome, isFinal ->
                if (_state.value.currentTrack?.videoId == track.videoId) {
                    _state.update {
                        it.copy(
                            lyrics = LyricsUiState(
                                trackId = track.videoId,
                                isLoading = !isFinal,
                                data = outcome.data ?: it.lyrics.data,
                                error = if (isFinal && outcome.data == null) {
                                    outcome.statusMessage ?: "Lyrics not available for this track"
                                } else null,
                                providerChecks = outcome.providerChecks,
                                networkFailureOnly = outcome.networkFailureOnly
                            )
                        )
                    }
                }
            }
        }
    }

    private fun prefetchNextTrack() {
        val nextIdx = when {
            currentIndex + 1 < activeQueue.size -> currentIndex + 1
            repeatMode == RepeatMode.ALL && activeQueue.size > 1 -> 0
            else -> return
        }
        val nextTrack = activeQueue.getOrNull(nextIdx) ?: return
        if (nextTrack.isLocal) return
        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            delay(1500)
            InnerTubeClient.getStreamUrl(nextTrack)
        }
    }

    private fun publishQueueState() {
        _state.update {
            it.copy(
                queue = activeQueue,
                currentIndex = currentIndex,
                queueTitle = queueTitle,
                isRadioMode = activeRadioSession != null,
                radioStationTitle = activeRadioSession?.station?.title,
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode
            )
        }
    }

    private fun startProgressUpdates() {
        stopProgressUpdates()
        progressJob = scope.launch {
            while (true) {
                syncProgressSnapshot()
                delay(250)
            }
        }
    }

    private fun syncProgressSnapshot() {
        val player = exoPlayer ?: return
        if (player.isPlaying) {
            flushSessionListeningDelta()
        }
        val dur = player.duration
        val pos = player.currentPosition.coerceAtLeast(0L)
        if (dur > 0L) {
            _state.update {
                it.copy(
                    currentPosition = pos,
                    duration = dur,
                    progress = (pos.toFloat() / dur).coerceIn(0f, 1f)
                )
            }
        }
    }

    private fun flushSessionListeningDelta() {
        val track = activeQueue.getOrNull(currentIndex) ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastTickRealtimeMs > 0L && now > lastTickRealtimeMs) {
            val delta = (now - lastTickRealtimeMs).coerceAtMost(5_000L)
            accumulatedSessionListenedMs += delta
        }
        lastTickRealtimeMs = if (exoPlayer?.isPlaying == true) now else 0L

        val dur = (exoPlayer?.duration ?: 0L).takeIf { it > 0L } ?: 0L
        val thresholdMs = if (dur > 0L) {
            minOf(20_000L, (dur * 0.40).toLong().coerceAtLeast(10_000L))
        } else {
            20_000L
        }
        if (accumulatedSessionListenedMs >= thresholdMs && currentSessionId.isNotBlank()) {
            SoundCapsuleRepository.recordOrUpdatePlaybackSession(
                sessionId = currentSessionId,
                track = track,
                listenedMs = accumulatedSessionListenedMs
            )
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun refreshAudioQuality(player: ExoPlayer, tracks: Tracks? = null) {
        val track = activeQueue.getOrNull(currentIndex) ?: return
        val stream = activeStreamCandidates.getOrNull(activeCandidateIndex)
        var audioFormat: Format? = player.audioFormat
        if (audioFormat == null && tracks != null) {
            outer@ for (group in tracks.groups) {
                if (group.type == C.TRACK_TYPE_AUDIO && group.isSelected) {
                    for (i in 0 until group.length) {
                        if (group.isTrackSelected(i)) {
                            audioFormat = group.getTrackFormat(i)
                            break@outer
                        }
                    }
                }
            }
        }
        val higherAvailable = !track.isLocal && activeStreamCandidates.any { cand ->
            val curRate = stream?.bitrate ?: 0
            (cand.isLossless == true && stream?.isLossless != true) || (cand.bitrate > curRate + 24)
        }
        val quality = AudioQualityResolver.buildQualityInfo(
            track = track,
            streamInfo = stream,
            exoAudioFormat = audioFormat,
            selectedPref = activeQualityPref,
            networkLabel = activeNetworkLabel
        ).copy(higherQualityAvailable = higherAvailable)
        _state.update { it.copy(audioQuality = quality) }
    }

    private fun stopProgressUpdates() {
        progressJob?.cancel()
        progressJob = null
    }
}
