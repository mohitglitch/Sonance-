package com.pocketdev.sonance2.player

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import com.pocketdev.sonance2.data.AppSettings
import com.pocketdev.sonance2.data.CacheManager
import com.pocketdev.sonance2.data.HapticIntensity
import com.pocketdev.sonance2.data.LyricsDisplayMode
import com.pocketdev.sonance2.data.LyricsProviderPref
import com.pocketdev.sonance2.data.PlaylistRepository
import com.pocketdev.sonance2.data.SettingsRepository
import com.pocketdev.sonance2.data.StreamingQualityPref
import com.pocketdev.sonance2.data.ThemeMode
import com.pocketdev.sonance2.data.VideoQualityPref
import kotlinx.coroutines.flow.StateFlow

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    val settings: StateFlow<AppSettings> = SettingsRepository.settings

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
    fun setDynamicColorsEnabled(enabled: Boolean) = SettingsRepository.setDynamicColorsEnabled(enabled)
    fun setLiquidGlassEnabled(enabled: Boolean) = SettingsRepository.setLiquidGlassEnabled(enabled)
    fun setAccentColor(argb: Int) = SettingsRepository.setAccentColor(argb)
    fun resetAccentColor() = SettingsRepository.resetAccentColor()
    fun setFrostedIntensity(intensity: Float) = SettingsRepository.setFrostedIntensity(intensity)
    fun setAnimationsEnabled(enabled: Boolean) = SettingsRepository.setAnimationsEnabled(enabled)
    fun resetAppearanceToDefault() = SettingsRepository.resetAppearanceToDefault()

    fun setHapticsEnabled(enabled: Boolean) = SettingsRepository.setHapticsEnabled(enabled)
    fun setHapticIntensity(intensity: HapticIntensity) = SettingsRepository.setHapticIntensity(intensity)
    fun setNotificationsEnabled(enabled: Boolean) = SettingsRepository.setNotificationsEnabled(enabled)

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
    fun setLyricsDisplayMode(mode: LyricsDisplayMode) = SettingsRepository.setLyricsDisplayMode(mode)
    fun setSpotifyClientId(clientId: String) = SettingsRepository.setSpotifyClientId(clientId)

    fun clearCache() = CacheManager.clearCache()
    fun clearSearchHistory() = PlaylistRepository.clearRecentSearches()
    fun resetAllSettings() = SettingsRepository.resetAllSettings()
}
