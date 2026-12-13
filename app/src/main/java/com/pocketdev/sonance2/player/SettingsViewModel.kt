package com.pocketdev.sonance2.player

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pocketdev.sonance2.data.AiEngineMode
import com.pocketdev.sonance2.data.AiPlaylistRepository
import com.pocketdev.sonance2.data.AppSettings
import com.pocketdev.sonance2.data.CacheManager
import com.pocketdev.sonance2.data.HapticIntensity
import com.pocketdev.sonance2.data.LyricsProviderPref
import com.pocketdev.sonance2.data.OpenRouterClient
import com.pocketdev.sonance2.data.PlaylistRepository
import com.pocketdev.sonance2.data.SettingsRepository
import com.pocketdev.sonance2.data.StreamingQualityPref
import com.pocketdev.sonance2.data.ThemeMode
import com.pocketdev.sonance2.data.VideoQualityPref
import com.pocketdev.sonance2.util.HapticManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class BackendHealthStatus(
    val isChecking: Boolean = false,
    val message: String? = null,
    val isConnected: Boolean = false,
    val aiConfigured: Boolean = false,
    val spotifyConfigured: Boolean = false
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    val settings: StateFlow<AppSettings> = SettingsRepository.settings

    private val _backendStatus = MutableStateFlow(BackendHealthStatus())
    val backendStatus: StateFlow<BackendHealthStatus> = _backendStatus.asStateFlow()

    val appVersionLabel: String = run {
        try {
            val pm = application.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(application.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(application.packageName, 0)
            }
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            "v${info.versionName ?: "1.0"} (build $code)"
        } catch (_: Exception) {
            "v1.0"
        }
    }

    fun setThemeMode(mode: ThemeMode) = SettingsRepository.setThemeMode(mode)
    fun setAmoledDarkEnabled(enabled: Boolean) = SettingsRepository.setAmoledDarkEnabled(enabled)
    fun setAccentColor(argb: Int) = SettingsRepository.setAccentColor(argb)
    fun resetAccentColor() = SettingsRepository.resetAccentColor()
    fun setFrostedIntensity(intensity: Float) = SettingsRepository.setFrostedIntensity(intensity)
    fun setAnimationsEnabled(enabled: Boolean) = SettingsRepository.setAnimationsEnabled(enabled)
    fun resetAppearanceToDefault() = SettingsRepository.resetAppearanceToDefault()

    fun setHapticsEnabled(enabled: Boolean) = SettingsRepository.setHapticsEnabled(enabled)
    fun setHapticIntensity(intensity: HapticIntensity) = SettingsRepository.setHapticIntensity(intensity)
    fun setNotificationsEnabled(enabled: Boolean) = SettingsRepository.setNotificationsEnabled(enabled)

    fun setAiEngineMode(mode: AiEngineMode) = SettingsRepository.setAiEngineMode(mode)
    fun setOpenRouterDailyLimit(limit: Int) {
        SettingsRepository.setOpenRouterDailyLimit(limit)
        OpenRouterClient.refreshConfigurationStatus()
    }

    fun setDefaultPlaylistDuration(minutes: Int) = SettingsRepository.setDefaultPlaylistDuration(minutes)
    fun togglePreferredGenre(genre: String) = SettingsRepository.togglePreferredGenre(genre)
    fun togglePreferredMood(mood: String) = SettingsRepository.togglePreferredMood(mood)
    fun setAllowExplicitContent(allow: Boolean) = SettingsRepository.setAllowExplicitContent(allow)
    fun setAvoidRecentlyPlayed(avoid: Boolean) = SettingsRepository.setAvoidRecentlyPlayed(avoid)

    fun setWifiStreamingQuality(pref: StreamingQualityPref) = SettingsRepository.setWifiStreamingQuality(pref)
    fun setMobileStreamingQuality(pref: StreamingQualityPref) = SettingsRepository.setMobileStreamingQuality(pref)
    fun setDownloadQuality(pref: StreamingQualityPref) = SettingsRepository.setDownloadQuality(pref)
    fun setVideoDefaultQuality(pref: VideoQualityPref) = SettingsRepository.setVideoDefaultQuality(pref)
    fun setVideoCaptionsEnabled(enabled: Boolean) = SettingsRepository.setVideoCaptionsEnabled(enabled)
    fun setLyricsAutoScroll(enabled: Boolean) = SettingsRepository.setLyricsAutoScroll(enabled)
    fun setLyricsProviderPref(pref: LyricsProviderPref) = SettingsRepository.setLyricsProviderPref(pref)
    fun setSpotifyClientId(clientId: String) = SettingsRepository.setSpotifyClientId(clientId)

    fun setAiBackendConfig(url: String, token: String? = null) {
        SettingsRepository.setAiBackendConfig(url, token)
        OpenRouterClient.refreshConfigurationStatus()
    }

    fun clearBackendConfig() {
        SettingsRepository.clearAiBackendConfig()
        OpenRouterClient.refreshConfigurationStatus()
        _backendStatus.value = BackendHealthStatus(
            isChecking = false,
            message = "Optional proxy cleared.",
            isConnected = false
        )
    }

    fun clearCache() = CacheManager.clearCache()
    fun clearSearchHistory() = PlaylistRepository.clearRecentSearches()

    fun resetAllSettings() {
        SettingsRepository.resetAllSettings()
        OpenRouterClient.refreshConfigurationStatus()
        _backendStatus.value = BackendHealthStatus()
    }

    fun testBackendConnection(urlOverride: String? = null, tokenOverride: String? = null) {
        val current = settings.value
        val candidateUrl = (urlOverride ?: current.aiBackendUrl).trim().trimEnd('/')
        val token = (tokenOverride ?: current.aiBackendToken).trim()
        val hasCustom = candidateUrl.isNotBlank()

        if (candidateUrl.isBlank()) {
            _backendStatus.value = BackendHealthStatus(
                isChecking = false,
                message = "No optional proxy URL entered. Local Qwen3 and direct OpenRouter do not require a proxy."
            )
            return
        }

        _backendStatus.value = BackendHealthStatus(isChecking = true, message = "Checking $candidateUrl...")
        viewModelScope.launch {
            val res = AiPlaylistRepository.checkBackendHealth(
                rawUrl = candidateUrl,
                hasCustomUrl = hasCustom,
                authToken = token
            )
            _backendStatus.value = BackendHealthStatus(
                isChecking = false,
                message = res.message,
                isConnected = res.reachable,
                aiConfigured = res.aiConfigured,
                spotifyConfigured = res.spotifyConfigured
            )
            if (res.reachable) HapticManager.success() else HapticManager.error()
        }
    }
}
