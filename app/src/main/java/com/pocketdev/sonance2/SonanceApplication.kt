package com.pocketdev.sonance2

import android.app.Application
import com.pocketdev.sonance2.data.CacheManager
import com.pocketdev.sonance2.data.HomeDiscoveryRepository
import com.pocketdev.sonance2.data.InnerTubeClient
import com.pocketdev.sonance2.data.MusicRecommendationEngine
import com.pocketdev.sonance2.data.OfflineDownloadRepository
import com.pocketdev.sonance2.data.PlaylistRepository
import com.pocketdev.sonance2.data.SettingsRepository
import com.pocketdev.sonance2.data.SoundCapsuleRepository
import com.pocketdev.sonance2.data.SpotifyAuthManager
import com.pocketdev.sonance2.util.HapticManager
import com.pocketdev.sonance2.util.SonanceNotificationManager

class SonanceApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsRepository.init(this)
        HapticManager.init(this)
        CacheManager.init(this)
        PlaylistRepository.init(this)
        HomeDiscoveryRepository.init(this)
        MusicRecommendationEngine.init(this)
        SoundCapsuleRepository.init(this)
        OfflineDownloadRepository.init(this)
        SpotifyAuthManager.init(this)
        SonanceNotificationManager.ensureChannels(this)
        InnerTubeClient.ensureInitialized()
    }
}
