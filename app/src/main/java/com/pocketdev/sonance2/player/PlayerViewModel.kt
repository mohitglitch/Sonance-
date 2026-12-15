package com.pocketdev.sonance2.player

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.pocketdev.sonance2.data.LyricsProviderPref
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.RadioStation
import com.pocketdev.sonance2.data.StreamingQualityPref
import com.pocketdev.sonance2.data.SubtitleTrackOption
import com.pocketdev.sonance2.data.VideoStreamOption
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.StateFlow

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    val state: StateFlow<PlayerState> = PlaybackController.state

    init {
        PlaybackController.ensureConnected(application)
    }

    fun playTrack(
        track: MusicTrack,
        queueContext: List<MusicTrack>? = null,
        queueTitle: String? = null
    ) {
        PlaybackController.playTrack(track, queueContext, queueTitle)
    }

    fun playQueue(
        tracks: List<MusicTrack>,
        startIndex: Int = 0,
        title: String? = null,
        forceShuffle: Boolean? = null
    ) {
        PlaybackController.playQueue(tracks, startIndex, title, forceShuffle)
    }

    fun startRadioQueue(station: RadioStation, initialTracks: List<MusicTrack>) {
        PlaybackController.startRadioQueue(station, initialTracks)
    }

    fun playQueueIndex(index: Int) = PlaybackController.playQueueIndex(index)

    fun addToQueue(track: MusicTrack) = PlaybackController.addToQueue(track)

    fun playNext(track: MusicTrack) = PlaybackController.playNext(track)

    fun removeFromQueue(index: Int) = PlaybackController.removeFromQueue(index)

    fun togglePlayPause() = PlaybackController.togglePlayPause()

    fun seekTo(fraction: Float) = PlaybackController.seekTo(fraction)

    fun seekToPositionMs(positionMs: Long) = PlaybackController.seekToPositionMs(positionMs)

    fun skipNext() = PlaybackController.skipNext()

    fun skipPrevious() = PlaybackController.skipPrevious()

    fun toggleShuffle() = PlaybackController.toggleShuffle()

    fun cycleRepeatMode() = PlaybackController.cycleRepeatMode()

    fun retryCurrentTrack() = PlaybackController.retryCurrentTrack()

    fun searchAlternativesForCurrentTrack() = PlaybackController.searchAlternativesForCurrentTrack()

    fun selectAlternativeTrack(alternative: MusicTrack) = PlaybackController.selectAlternativeTrack(alternative)

    fun markTrackNotInterested(track: MusicTrack) = PlaybackController.markTrackNotInterested(track)

    fun retryLyrics() = PlaybackController.retryLyrics()

    fun selectLyricsProvider(pref: LyricsProviderPref) = PlaybackController.selectLyricsProvider(pref)

    fun setStreamQualityPreference(pref: StreamingQualityPref) = PlaybackController.setStreamQualityPreference(pref)

    fun upgradeToHighestAvailableQuality() = PlaybackController.upgradeToHighestAvailableQuality()

    fun startSleepTimerMinutes(minutes: Int, fadeOutSeconds: Int) =
        PlaybackController.sleepTimer.startCountdown(minutes, fadeOutSeconds)

    fun startSleepTimerEndOfTrack(fadeOutSeconds: Int) =
        PlaybackController.sleepTimer.startEndOfTrack(fadeOutSeconds)

    fun startSleepTimerEndOfPlaylist(fadeOutSeconds: Int) =
        PlaybackController.sleepTimer.startEndOfPlaylist(fadeOutSeconds)

    fun setSleepTimerFadeOut(seconds: Int) =
        PlaybackController.sleepTimer.setFadeOutSeconds(seconds)

    fun pauseSleepTimer() = PlaybackController.sleepTimer.pauseTimer()

    fun resumeSleepTimer() = PlaybackController.sleepTimer.resumeTimer()

    fun cancelSleepTimer() = PlaybackController.sleepTimer.cancelTimer()

    fun getPlayerInstance(): ExoPlayer? = PlaybackController.getPlayerInstance()

    fun setVideoMode(enabled: Boolean) = PlaybackController.setVideoMode(enabled)

    fun selectVideoQuality(option: VideoStreamOption) = PlaybackController.selectVideoQuality(option)

    fun selectSubtitle(subtitle: SubtitleTrackOption?) = PlaybackController.selectSubtitle(subtitle)

    fun toggleCaptions() = PlaybackController.toggleCaptions()
}
