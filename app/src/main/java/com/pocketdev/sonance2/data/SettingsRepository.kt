package com.pocketdev.sonance2.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light");

    companion object {
        fun fromName(name: String?): ThemeMode =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

enum class HapticIntensity(val label: String, val scale: Float) {
    GENTLE("Gentle", 0.55f),
    STANDARD("Standard", 1.0f),
    STRONG("Strong", 1.35f);

    companion object {
        fun fromName(name: String?): HapticIntensity =
            entries.firstOrNull { it.name == name } ?: STANDARD
    }
}

enum class StreamingQualityPref(val label: String, val targetBitrateKbps: Int) {
    AUTOMATIC("Automatic", 0),
    LOW("Low", 64),
    NORMAL("Normal", 128),
    HIGH("High", 256),
    LOSSLESS("Lossless", Int.MAX_VALUE);

    companion object {
        fun fromName(name: String?): StreamingQualityPref =
            entries.firstOrNull { it.name == name } ?: AUTOMATIC
    }
}

enum class VideoQualityPref(val label: String, val maxHeight: Int) {
    AUTO("Auto", Int.MAX_VALUE),
    P360("360p", 360),
    P480("480p", 480),
    P720("720p", 720),
    P1080("1080p", 1080);

    companion object {
        fun fromName(name: String?): VideoQualityPref =
            entries.firstOrNull { it.name == name } ?: AUTO
    }
}

enum class AiEngineMode(val label: String, val shortLabel: String) {
    LOCAL_QWEN3("Local AI — Qwen3", "Local Qwen3"),
    CLOUD_OPENROUTER("Cloud AI — OpenRouter", "OpenRouter"),
    CATALOG_FALLBACK("Catalog Fallback", "Catalog");

    companion object {
        fun fromName(name: String?): AiEngineMode =
            entries.firstOrNull { it.name == name } ?: CATALOG_FALLBACK
    }
}

enum class LyricsProviderPref(val label: String) {
    AUTO("Automatic (Synced first)"),
    LRCLIB("LRCLIB only"),
    LYRICS_OVH("Lyrics.ovh fallback"),
    LOCAL_ONLY("Local .lrc files only");

    companion object {
        fun fromName(name: String?): LyricsProviderPref =
            entries.firstOrNull { it.name == name } ?: AUTO
    }
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val amoledDarkEnabled: Boolean = false,
    val accentColorArgb: Int = DEFAULT_ACCENT_COLOR_ARGB,
    val frostedIntensity: Float = DEFAULT_FROSTED_INTENSITY,
    val animationsEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val hapticIntensity: HapticIntensity = HapticIntensity.STANDARD,
    val hapticButtonPress: Boolean = true,
    val hapticNavigation: Boolean = true,
    val hapticAlerts: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val defaultPlaylistDurationMin: Int = 30,
    val preferredGenres: List<String> = listOf("Lo-Fi", "Indie", "Electronic"),
    val preferredMoods: List<String> = listOf("Focus", "Relaxed"),
    val allowExplicitContent: Boolean = true,
    val avoidRecentlyPlayed: Boolean = true,
    // Hybrid AI preferences
    val aiEngineMode: AiEngineMode = AiEngineMode.CATALOG_FALLBACK,
    val openRouterModel: String = "openrouter/free",
    val openRouterDailyLimit: Int = 25,
    val localAiVariantId: String = "qwen3_1_7b_q4_k_m",
    val localAiContextSize: Int = 2048,
    // Optional custom proxy (blank by default; no hardcoded 10.0.2.2:8787)
    val aiBackendUrl: String = BackendEnvironment.defaultUrlForEnvironment(),
    val aiBackendCustomConfigured: Boolean = false,
    val aiBackendToken: String = "",
    // Audio, Video & Lyrics preferences
    val wifiStreamingQuality: StreamingQualityPref = StreamingQualityPref.HIGH,
    val mobileStreamingQuality: StreamingQualityPref = StreamingQualityPref.NORMAL,
    val downloadQuality: StreamingQualityPref = StreamingQualityPref.HIGH,
    val videoDefaultQuality: VideoQualityPref = VideoQualityPref.AUTO,
    val videoCaptionsEnabled: Boolean = true,
    val lyricsAutoScroll: Boolean = true,
    val lyricsProviderPref: LyricsProviderPref = LyricsProviderPref.AUTO,
    val spotifyClientId: String = ""
) {
    companion object {
        const val DEFAULT_ACCENT_COLOR_ARGB: Int = 0xFF5C89D6.toInt()
        const val DEFAULT_FROSTED_INTENSITY: Float = 0.84f
    }
}

/**
 * Persistent user preferences backed by SharedPreferences and exposed as a reactive [StateFlow].
 */
object SettingsRepository {

    private const val PREFS_NAME = "sonance_settings"

    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_AMOLED_DARK = "amoled_dark_enabled"
    private const val KEY_ACCENT_ARGB = "accent_argb"
    private const val KEY_FROSTED_INTENSITY = "frosted_intensity"
    private const val KEY_ANIMATIONS_ENABLED = "animations_enabled"

    private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
    private const val KEY_HAPTIC_INTENSITY = "haptic_intensity"
    private const val KEY_HAPTIC_BUTTONS = "haptic_buttons"
    private const val KEY_HAPTIC_NAV = "haptic_nav"
    private const val KEY_HAPTIC_ALERTS = "haptic_alerts"
    private const val KEY_NOTIFICATIONS_ENABLED = "notifications_enabled"

    private const val KEY_PLAYLIST_DURATION = "playlist_duration_min"
    private const val KEY_PREFERRED_GENRES = "preferred_genres_json"
    private const val KEY_PREFERRED_MOODS = "preferred_moods_json"
    private const val KEY_ALLOW_EXPLICIT = "allow_explicit"
    private const val KEY_AVOID_RECENT = "avoid_recent"

    private const val KEY_AI_ENGINE_MODE = "ai_engine_mode"
    private const val KEY_OPENROUTER_MODEL = "openrouter_model"
    private const val KEY_OPENROUTER_DAILY_LIMIT = "openrouter_daily_limit"
    private const val KEY_LOCAL_AI_VARIANT = "local_ai_variant_id"
    private const val KEY_LOCAL_AI_CTX = "local_ai_ctx_size"

    private const val KEY_AI_BACKEND_URL = "ai_backend_url"
    private const val KEY_AI_BACKEND_CUSTOM = "ai_backend_custom"
    private const val KEY_AI_BACKEND_TOKEN = "ai_backend_token"

    private const val KEY_WIFI_QUALITY = "wifi_streaming_quality"
    private const val KEY_MOBILE_QUALITY = "mobile_streaming_quality"
    private const val KEY_DOWNLOAD_QUALITY = "download_quality"
    private const val KEY_VIDEO_QUALITY = "video_default_quality"
    private const val KEY_VIDEO_CAPTIONS = "video_captions_enabled"
    private const val KEY_LYRICS_AUTO_SCROLL = "lyrics_auto_scroll"
    private const val KEY_LYRICS_PROVIDER_PREF = "lyrics_provider_pref"
    private const val KEY_SPOTIFY_CLIENT_ID = "spotify_client_id"

    private var prefs: SharedPreferences? = null
    private val lock = Any()

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun init(context: Context) {
        synchronized(lock) {
            if (prefs == null) {
                prefs = context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }
            val loaded = loadLocked()
            _settings.value = loaded
            // Persist cleanup if obsolete 10.0.2.2:8787 default was purged
            saveLocked(loaded)
        }
    }

    private fun loadLocked(): AppSettings {
        val sp = prefs ?: return AppSettings()
        val defaults = AppSettings()
        val customConfigured = sp.getBoolean(KEY_AI_BACKEND_CUSTOM, false)
        val rawUrl = sp.getString(KEY_AI_BACKEND_URL, defaults.aiBackendUrl).orEmpty()
        val resolved = BackendEnvironment.resolveEffectiveBackend(rawUrl, customConfigured)
        val effectiveUrl = if (resolved.isInvalidConfig) rawUrl else resolved.activeUrl
        val effectiveCustom = customConfigured && effectiveUrl.isNotBlank()

        val savedOpenRouterModel = sp.getString(KEY_OPENROUTER_MODEL, defaults.openRouterModel)
            ?.trim()
            .orEmpty()
            .let { candidate ->
                // Enforce strict free-only invariant on load as well
                if (candidate == "openrouter/free" || candidate.endsWith(":free")) candidate
                else "openrouter/free"
            }

        return AppSettings(
            themeMode = ThemeMode.fromName(sp.getString(KEY_THEME_MODE, defaults.themeMode.name)),
            amoledDarkEnabled = sp.getBoolean(KEY_AMOLED_DARK, defaults.amoledDarkEnabled),
            accentColorArgb = sp.getInt(KEY_ACCENT_ARGB, defaults.accentColorArgb),
            frostedIntensity = sp.getFloat(KEY_FROSTED_INTENSITY, defaults.frostedIntensity)
                .coerceIn(0.35f, 1.0f),
            animationsEnabled = sp.getBoolean(KEY_ANIMATIONS_ENABLED, defaults.animationsEnabled),
            hapticsEnabled = sp.getBoolean(KEY_HAPTICS_ENABLED, defaults.hapticsEnabled),
            hapticIntensity = HapticIntensity.fromName(
                sp.getString(KEY_HAPTIC_INTENSITY, defaults.hapticIntensity.name)
            ),
            hapticButtonPress = sp.getBoolean(KEY_HAPTIC_BUTTONS, defaults.hapticButtonPress),
            hapticNavigation = sp.getBoolean(KEY_HAPTIC_NAV, defaults.hapticNavigation),
            hapticAlerts = sp.getBoolean(KEY_HAPTIC_ALERTS, defaults.hapticAlerts),
            notificationsEnabled = sp.getBoolean(KEY_NOTIFICATIONS_ENABLED, defaults.notificationsEnabled),
            defaultPlaylistDurationMin = sp.getInt(
                KEY_PLAYLIST_DURATION,
                defaults.defaultPlaylistDurationMin
            ).coerceIn(10, 120),
            preferredGenres = decodeStringList(
                sp.getString(KEY_PREFERRED_GENRES, null),
                defaults.preferredGenres
            ),
            preferredMoods = decodeStringList(
                sp.getString(KEY_PREFERRED_MOODS, null),
                defaults.preferredMoods
            ),
            allowExplicitContent = sp.getBoolean(KEY_ALLOW_EXPLICIT, defaults.allowExplicitContent),
            avoidRecentlyPlayed = sp.getBoolean(KEY_AVOID_RECENT, defaults.avoidRecentlyPlayed),
            aiEngineMode = AiEngineMode.fromName(
                sp.getString(KEY_AI_ENGINE_MODE, defaults.aiEngineMode.name)
            ),
            openRouterModel = savedOpenRouterModel,
            openRouterDailyLimit = sp.getInt(KEY_OPENROUTER_DAILY_LIMIT, defaults.openRouterDailyLimit)
                .coerceIn(5, 200),
            localAiVariantId = sp.getString(KEY_LOCAL_AI_VARIANT, defaults.localAiVariantId)
                ?.takeIf { it.isNotBlank() } ?: defaults.localAiVariantId,
            localAiContextSize = sp.getInt(KEY_LOCAL_AI_CTX, defaults.localAiContextSize)
                .coerceIn(1024, 4096),
            aiBackendUrl = effectiveUrl,
            aiBackendCustomConfigured = effectiveCustom,
            aiBackendToken = sp.getString(KEY_AI_BACKEND_TOKEN, "")?.trim().orEmpty(),
            wifiStreamingQuality = StreamingQualityPref.fromName(
                sp.getString(KEY_WIFI_QUALITY, defaults.wifiStreamingQuality.name)
            ),
            mobileStreamingQuality = StreamingQualityPref.fromName(
                sp.getString(KEY_MOBILE_QUALITY, defaults.mobileStreamingQuality.name)
            ),
            downloadQuality = StreamingQualityPref.fromName(
                sp.getString(KEY_DOWNLOAD_QUALITY, defaults.downloadQuality.name)
            ),
            videoDefaultQuality = VideoQualityPref.fromName(
                sp.getString(KEY_VIDEO_QUALITY, defaults.videoDefaultQuality.name)
            ),
            videoCaptionsEnabled = sp.getBoolean(KEY_VIDEO_CAPTIONS, defaults.videoCaptionsEnabled),
            lyricsAutoScroll = sp.getBoolean(KEY_LYRICS_AUTO_SCROLL, defaults.lyricsAutoScroll),
            lyricsProviderPref = LyricsProviderPref.fromName(
                sp.getString(KEY_LYRICS_PROVIDER_PREF, defaults.lyricsProviderPref.name)
            ),
            spotifyClientId = sp.getString(KEY_SPOTIFY_CLIENT_ID, "")?.trim().orEmpty()
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        synchronized(lock) {
            val updated = transform(_settings.value)
            _settings.value = updated
            saveLocked(updated)
        }
    }

    fun setThemeMode(mode: ThemeMode) = update { it.copy(themeMode = mode) }
    fun setAmoledDarkEnabled(enabled: Boolean) = update { it.copy(amoledDarkEnabled = enabled) }
    fun setAccentColor(argb: Int) = update { it.copy(accentColorArgb = argb) }
    fun resetAccentColor() = update { it.copy(accentColorArgb = AppSettings.DEFAULT_ACCENT_COLOR_ARGB) }
    fun setFrostedIntensity(intensity: Float) =
        update { it.copy(frostedIntensity = intensity.coerceIn(0.35f, 1.0f)) }
    fun setAnimationsEnabled(enabled: Boolean) = update { it.copy(animationsEnabled = enabled) }

    fun resetAppearanceToDefault() = update {
        it.copy(
            themeMode = ThemeMode.SYSTEM,
            amoledDarkEnabled = false,
            accentColorArgb = AppSettings.DEFAULT_ACCENT_COLOR_ARGB,
            frostedIntensity = AppSettings.DEFAULT_FROSTED_INTENSITY,
            animationsEnabled = true
        )
    }

    fun setHapticsEnabled(enabled: Boolean) = update { it.copy(hapticsEnabled = enabled) }
    fun setHapticIntensity(intensity: HapticIntensity) = update { it.copy(hapticIntensity = intensity) }
    fun setNotificationsEnabled(enabled: Boolean) = update { it.copy(notificationsEnabled = enabled) }

    fun setDefaultPlaylistDuration(minutes: Int) =
        update { it.copy(defaultPlaylistDurationMin = minutes.coerceIn(10, 120)) }

    fun togglePreferredGenre(genre: String) = update { current ->
        val updated = if (genre in current.preferredGenres) {
            current.preferredGenres - genre
        } else {
            current.preferredGenres + genre
        }
        current.copy(preferredGenres = updated)
    }

    fun togglePreferredMood(mood: String) = update { current ->
        val updated = if (mood in current.preferredMoods) {
            current.preferredMoods - mood
        } else {
            current.preferredMoods + mood
        }
        current.copy(preferredMoods = updated)
    }

    fun setAllowExplicitContent(allow: Boolean) = update { it.copy(allowExplicitContent = allow) }
    fun setAvoidRecentlyPlayed(avoid: Boolean) = update { it.copy(avoidRecentlyPlayed = avoid) }

    fun setAiEngineMode(mode: AiEngineMode) = update { it.copy(aiEngineMode = mode) }

    fun setOpenRouterModel(modelId: String) {
        val clean = modelId.trim()
        // Strictly reject any non-free model ID
        if (clean != "openrouter/free" && !clean.endsWith(":free")) return
        update { it.copy(openRouterModel = clean) }
    }

    fun setOpenRouterDailyLimit(limit: Int) =
        update { it.copy(openRouterDailyLimit = limit.coerceIn(5, 200)) }

    fun setLocalAiVariantId(variantId: String) =
        update { it.copy(localAiVariantId = variantId.trim().ifBlank { "qwen3_1_7b_q4_k_m" }) }

    fun setLocalAiContextSize(ctx: Int) =
        update { it.copy(localAiContextSize = ctx.coerceIn(1024, 4096)) }

    fun setAiBackendConfig(url: String, token: String? = null) {
        val clean = url.trim().trimEnd('/')
        update { cur ->
            cur.copy(
                aiBackendUrl = clean,
                aiBackendCustomConfigured = clean.isNotBlank(),
                aiBackendToken = token?.trim() ?: cur.aiBackendToken
            )
        }
    }

    fun setAiBackendUrl(url: String) = setAiBackendConfig(url, null)

    fun clearAiBackendConfig() {
        update {
            it.copy(
                aiBackendUrl = "",
                aiBackendCustomConfigured = false,
                aiBackendToken = ""
            )
        }
    }

    fun setWifiStreamingQuality(pref: StreamingQualityPref) = update { it.copy(wifiStreamingQuality = pref) }
    fun setMobileStreamingQuality(pref: StreamingQualityPref) = update { it.copy(mobileStreamingQuality = pref) }
    fun setDownloadQuality(pref: StreamingQualityPref) = update { it.copy(downloadQuality = pref) }
    fun setVideoDefaultQuality(pref: VideoQualityPref) = update { it.copy(videoDefaultQuality = pref) }
    fun setVideoCaptionsEnabled(enabled: Boolean) = update { it.copy(videoCaptionsEnabled = enabled) }
    fun setLyricsAutoScroll(enabled: Boolean) = update { it.copy(lyricsAutoScroll = enabled) }
    fun setLyricsProviderPref(pref: LyricsProviderPref) = update { it.copy(lyricsProviderPref = pref) }
    fun setSpotifyClientId(clientId: String) = update { it.copy(spotifyClientId = clientId.trim()) }

    fun resetAllSettings() {
        synchronized(lock) {
            val defaults = AppSettings()
            _settings.value = defaults
            saveLocked(defaults)
        }
    }

    private fun saveLocked(s: AppSettings) {
        prefs?.edit()?.apply {
            putString(KEY_THEME_MODE, s.themeMode.name)
            putBoolean(KEY_AMOLED_DARK, s.amoledDarkEnabled)
            putInt(KEY_ACCENT_ARGB, s.accentColorArgb)
            putFloat(KEY_FROSTED_INTENSITY, s.frostedIntensity)
            putBoolean(KEY_ANIMATIONS_ENABLED, s.animationsEnabled)
            putBoolean(KEY_HAPTICS_ENABLED, s.hapticsEnabled)
            putString(KEY_HAPTIC_INTENSITY, s.hapticIntensity.name)
            putBoolean(KEY_HAPTIC_BUTTONS, s.hapticButtonPress)
            putBoolean(KEY_HAPTIC_NAV, s.hapticNavigation)
            putBoolean(KEY_HAPTIC_ALERTS, s.hapticAlerts)
            putBoolean(KEY_NOTIFICATIONS_ENABLED, s.notificationsEnabled)
            putInt(KEY_PLAYLIST_DURATION, s.defaultPlaylistDurationMin)
            putString(KEY_PREFERRED_GENRES, encodeStringList(s.preferredGenres))
            putString(KEY_PREFERRED_MOODS, encodeStringList(s.preferredMoods))
            putBoolean(KEY_ALLOW_EXPLICIT, s.allowExplicitContent)
            putBoolean(KEY_AVOID_RECENT, s.avoidRecentlyPlayed)
            putString(KEY_AI_ENGINE_MODE, s.aiEngineMode.name)
            putString(KEY_OPENROUTER_MODEL, s.openRouterModel)
            putInt(KEY_OPENROUTER_DAILY_LIMIT, s.openRouterDailyLimit)
            putString(KEY_LOCAL_AI_VARIANT, s.localAiVariantId)
            putInt(KEY_LOCAL_AI_CTX, s.localAiContextSize)
            putString(KEY_AI_BACKEND_URL, s.aiBackendUrl)
            putBoolean(KEY_AI_BACKEND_CUSTOM, s.aiBackendCustomConfigured)
            putString(KEY_AI_BACKEND_TOKEN, s.aiBackendToken)
            putString(KEY_WIFI_QUALITY, s.wifiStreamingQuality.name)
            putString(KEY_MOBILE_QUALITY, s.mobileStreamingQuality.name)
            putString(KEY_DOWNLOAD_QUALITY, s.downloadQuality.name)
            putString(KEY_VIDEO_QUALITY, s.videoDefaultQuality.name)
            putBoolean(KEY_VIDEO_CAPTIONS, s.videoCaptionsEnabled)
            putBoolean(KEY_LYRICS_AUTO_SCROLL, s.lyricsAutoScroll)
            putString(KEY_LYRICS_PROVIDER_PREF, s.lyricsProviderPref.name)
            putString(KEY_SPOTIFY_CLIENT_ID, s.spotifyClientId)
            apply()
        }
    }

    private fun encodeStringList(list: List<String>): String {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun decodeStringList(raw: String?, fallback: List<String>): List<String> {
        if (raw == null) return fallback
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        } catch (_: Exception) {
            fallback
        }
    }
}
