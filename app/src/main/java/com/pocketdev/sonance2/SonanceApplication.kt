package com.pocketdev.sonance2

import android.app.Application
import android.content.ComponentCallbacks2
import com.pocketdev.sonance2.data.CacheManager
import com.pocketdev.sonance2.data.InnerTubeClient
import com.pocketdev.sonance2.data.LocalAiModelManager
import com.pocketdev.sonance2.data.OfflineDownloadRepository
import com.pocketdev.sonance2.data.OpenRouterClient
import com.pocketdev.sonance2.data.PlaylistRepository
import com.pocketdev.sonance2.data.SecureCredentialStore
import com.pocketdev.sonance2.data.SettingsRepository
import com.pocketdev.sonance2.data.SoundCapsuleRepository
import com.pocketdev.sonance2.data.SpotifyAuthManager
import com.pocketdev.sonance2.util.HapticManager
import com.pocketdev.sonance2.util.SonanceNotificationManager

class SonanceApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsRepository.init(this)
        SecureCredentialStore.init(this)
        HapticManager.init(this)
        CacheManager.init(this)
        PlaylistRepository.init(this)
        SoundCapsuleRepository.init(this)
        OfflineDownloadRepository.init(this)
        SpotifyAuthManager.init(this)
        LocalAiModelManager.init(this)
        OpenRouterClient.init(this)
        SonanceNotificationManager.ensureChannels(this)
        InnerTubeClient.ensureInitialized()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            LocalAiModelManager.onLowMemory()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        LocalAiModelManager.onLowMemory()
    }
}
