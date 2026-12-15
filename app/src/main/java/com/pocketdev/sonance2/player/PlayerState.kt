package com.pocketdev.sonance2.player

import com.pocketdev.sonance2.data.AudioQualityInfo
import com.pocketdev.sonance2.data.LyricsData
import com.pocketdev.sonance2.data.LyricsProviderCheck
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.StreamFailureReason
import com.pocketdev.sonance2.data.SubtitleTrackOption
import com.pocketdev.sonance2.data.VideoStreamOption

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}

data class LyricsUiState(
    val trackId: String? = null,
    val isLoading: Boolean = false,
    val data: LyricsData? = null,
    val error: String? = null,
    val providerChecks: List<LyricsProviderCheck> = emptyList(),
    val networkFailureOnly: Boolean = false
)

data class StreamFailureState(
    val trackVideoId: String,
    val userMessage: String,
    val reason: StreamFailureReason,
    val isRetryable: Boolean,
    val supportsAlternatives: Boolean,
    val isSearchingAlternatives: Boolean = false,
    val alternatives: List<MusicTrack> = emptyList(),
    val alternativesSearched: Boolean = false,
    val noAlternativesMessage: String? = null
)

data class VideoPlaybackState(
    val isVideoMode: Boolean = false,
    val isLoadingVideo: Boolean = false,
    val videoAvailable: Boolean = false,
    val unavailableReason: String? = null,
    val availableQualities: List<VideoStreamOption> = emptyList(),
    val selectedQuality: VideoStreamOption? = null,
    val availableSubtitles: List<SubtitleTrackOption> = emptyList(),
    val selectedSubtitle: SubtitleTrackOption? = null,
    val captionsEnabled: Boolean = true
)

data class PlayerState(
    val currentTrack: MusicTrack? = null,
    val queue: List<MusicTrack> = emptyList(),
    val currentIndex: Int = -1,
    val queueTitle: String? = null,
    val isRadioMode: Boolean = false,
    val radioStationTitle: String? = null,
    val isReplenishingRadio: Boolean = false,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Float = 0f,
    val currentPosition: Long = 0L,
    val duration: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val error: String? = null,
    val streamFailure: StreamFailureState? = null,
    val lyrics: LyricsUiState = LyricsUiState(),
    val audioQuality: AudioQualityInfo? = null,
    val video: VideoPlaybackState = VideoPlaybackState(),
    val sleepTimer: SleepTimerState = SleepTimerState()
)
