package com.pocketdev.sonance2.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.pocketdev.sonance2.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class DeviceEnvironment {
    EMULATOR,
    PHYSICAL_DEVICE
}

data class BackendResolution(
    val activeUrl: String,
    val environment: DeviceEnvironment,
    val isConfigured: Boolean,
    val isInvalidConfig: Boolean,
    val guidanceMessage: String? = null
)

/**
 * Environment-aware optional proxy URL & network helper.
 *
 * IMPORTANT: No hardcoded local server URL (such as the obsolete emulator 10.0.2.2:8787)
 * is assumed by default. An optional proxy is only active when explicitly configured by the
 * user or injected at build time via `SONANCE_BACKEND_URL`.
 */
object BackendEnvironment {

    private val OBSOLETE_DEFAULTS = setOf(
        "http://10.0.2.2:8787",
        "http://127.0.0.1:8787",
        "http://localhost:8787"
    )

    fun detectDeviceEnvironment(): DeviceEnvironment {
        val fp = Build.FINGERPRINT.lowercase()
        val model = Build.MODEL.lowercase()
        val brand = Build.BRAND.lowercase()
        val device = Build.DEVICE.lowercase()
        val product = Build.PRODUCT.lowercase()
        val hardware = Build.HARDWARE.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()

        val looksLikeEmulator =
            fp.startsWith("generic") ||
                fp.startsWith("unknown") ||
                fp.contains("emulator") ||
                model.contains("google_sdk") ||
                model.contains("emulator") ||
                model.contains("android sdk built for") ||
                manufacturer.contains("genymotion") ||
                hardware.contains("goldfish") ||
                hardware.contains("ranchu") ||
                product.contains("sdk") ||
                product.contains("emulator") ||
                product.contains("simulator") ||
                (brand.startsWith("generic") && device.startsWith("generic"))

        return if (looksLikeEmulator) DeviceEnvironment.EMULATOR else DeviceEnvironment.PHYSICAL_DEVICE
    }

    /**
     * Returns only an explicitly build-configured proxy URL, or empty string if none is configured.
     * Never falls back to an invented local endpoint.
     */
    fun defaultUrlForEnvironment(): String {
        val buildConfigured = BuildConfig.DEFAULT_BACKEND_URL.trim().trimEnd('/')
        if (buildConfigured.isBlank()) return ""
        return if (buildConfigured.lowercase() in OBSOLETE_DEFAULTS) "" else buildConfigured
    }

    fun isObsoleteDefaultUrl(url: String): Boolean {
        return url.trim().trimEnd('/').lowercase() in OBSOLETE_DEFAULTS
    }

    fun validateBackendUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) return null
        val parsed = trimmed.toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "http" && parsed.scheme != "https") return null
        if (parsed.host.isBlank()) return null
        return trimmed
    }

    fun resolveEffectiveBackend(savedUrl: String, hasCustomUrl: Boolean): BackendResolution {
        val env = detectDeviceEnvironment()
        val trimmed = savedUrl.trim().trimEnd('/')

        // Cleanly clear obsolete 10.0.2.2:8787 / 127.0.0.1:8787 defaults left over from older versions
        if (trimmed.isBlank() || (!hasCustomUrl && isObsoleteDefaultUrl(trimmed))) {
            return BackendResolution(
                activeUrl = "",
                environment = env,
                isConfigured = false,
                isInvalidConfig = false,
                guidanceMessage = null
            )
        }

        val validated = validateBackendUrl(trimmed)
        if (validated == null) {
            return BackendResolution(
                activeUrl = "",
                environment = env,
                isConfigured = false,
                isInvalidConfig = true,
                guidanceMessage = "Invalid proxy URL \"$trimmed\". Enter a full https:// or http:// URL, or leave blank."
            )
        }

        val warning = if (env == DeviceEnvironment.PHYSICAL_DEVICE && validated.contains("10.0.2.2")) {
            "10.0.2.2 is an Android Emulator address and is unreachable on a physical phone. Enter your HTTPS/LAN proxy URL or clear this field."
        } else {
            null
        }

        return BackendResolution(
            activeUrl = validated,
            environment = env,
            isConfigured = true,
            isInvalidConfig = false,
            guidanceMessage = warning
        )
    }

    fun isOnWifi(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val active = cm.activeNetwork ?: return true
            val caps = cm.getNetworkCapabilities(active) ?: return true
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } catch (_: Exception) {
            true
        }
    }

    fun isOnline(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            true
        }
    }
}
