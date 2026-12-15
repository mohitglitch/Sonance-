package com.pocketdev.sonance2.util

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.compose.runtime.staticCompositionLocalOf
import com.pocketdev.sonance2.data.HapticIntensity
import com.pocketdev.sonance2.data.SettingsRepository

enum class HapticCategory {
    BUTTON,
    NAVIGATION,
    ALERT
}

/**
 * Hardware-backed haptic feedback controller using Android's [Vibrator] / [VibrationEffect] APIs.
 * Respects both system-level haptic settings and user preferences in [SettingsRepository],
 * and gracefully no-ops on devices without vibration support.
 */
object HapticManager {

    private var appContext: Context? = null
    private var vibrator: Vibrator? = null
    private var supportsVibration: Boolean = false
    private var supportsAmplitude: Boolean = false

    fun init(context: Context) {
        val app = context.applicationContext
        appContext = app
        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = app.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vibrator = vib
            supportsVibration = vib?.hasVibrator() == true
            supportsAmplitude = vib?.hasAmplitudeControl() == true
        } catch (_: Throwable) {
            vibrator = null
            supportsVibration = false
            supportsAmplitude = false
        }
    }

    fun isHardwareSupported(): Boolean = supportsVibration

    fun isSystemHapticsEnabled(): Boolean {
        val ctx = appContext ?: return true
        return try {
            @Suppress("DEPRECATION")
            Settings.System.getInt(ctx.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 1
        } catch (_: Throwable) {
            true
        }
    }

    private fun canPerform(category: HapticCategory): Boolean {
        if (!supportsVibration) return false
        if (!isSystemHapticsEnabled()) return false
        val s = SettingsRepository.settings.value
        if (!s.hapticsEnabled) return false
        return when (category) {
            HapticCategory.BUTTON -> s.hapticButtonPress
            HapticCategory.NAVIGATION -> s.hapticNavigation
            HapticCategory.ALERT -> s.hapticAlerts
        }
    }

    private fun scaledAmplitude(base: Int): Int {
        val intensity = SettingsRepository.settings.value.hapticIntensity
        return (base * intensity.scale).toInt().coerceIn(1, 255)
    }

    private fun scaledDuration(baseMs: Long): Long {
        val intensity = SettingsRepository.settings.value.hapticIntensity
        val mult = when (intensity) {
            HapticIntensity.GENTLE -> 0.75f
            HapticIntensity.STANDARD -> 1.0f
            HapticIntensity.STRONG -> 1.3f
        }
        return (baseMs * mult).toLong().coerceAtLeast(8L)
    }

    private fun vibrateOneShot(durationMs: Long, amplitude: Int) {
        val vib = vibrator ?: return
        try {
            val amp = if (supportsAmplitude) amplitude.coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
            vib.vibrate(VibrationEffect.createOneShot(durationMs.coerceAtLeast(8L), amp))
        } catch (_: Throwable) {
            // Gracefully ignore restricted or unavailable vibrator calls
        }
    }

    private fun vibrateWaveform(timings: LongArray, amplitudes: IntArray) {
        val vib = vibrator ?: return
        try {
            val safeAmps = if (supportsAmplitude) {
                amplitudes
            } else {
                IntArray(amplitudes.size) { i ->
                    if (amplitudes[i] == 0) 0 else VibrationEffect.DEFAULT_AMPLITUDE
                }
            }
            vib.vibrate(VibrationEffect.createWaveform(timings, safeAmps, -1))
        } catch (_: Throwable) {
            // Gracefully ignore restricted or unavailable vibrator calls
        }
    }

    /** Light crisp tap for ordinary buttons, chips, and track cards. */
    fun light() {
        if (!canPerform(HapticCategory.BUTTON)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            SettingsRepository.settings.value.hapticIntensity == HapticIntensity.STANDARD
        ) {
            runCatching {
                vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
                return
            }
        }
        vibrateOneShot(scaledDuration(14L), scaledAmplitude(72))
    }

    /** Medium tactile confirmation for important actions (play, save, apply, delete). */
    fun medium() {
        if (!canPerform(HapticCategory.BUTTON)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            SettingsRepository.settings.value.hapticIntensity == HapticIntensity.STANDARD
        ) {
            runCatching {
                vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK))
                return
            }
        }
        vibrateOneShot(scaledDuration(26L), scaledAmplitude(145))
    }

    /** Subtle tick for toggles, sliders, lyric seek, and tab navigation switches. */
    fun selection() {
        if (!canPerform(HapticCategory.NAVIGATION)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            SettingsRepository.settings.value.hapticIntensity == HapticIntensity.STANDARD
        ) {
            runCatching {
                vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
                return
            }
        }
        vibrateOneShot(scaledDuration(11L), scaledAmplitude(58))
    }

    /** Distinct double-pulse confirmation when playlist generation or save succeeds. */
    fun success() {
        if (!canPerform(HapticCategory.ALERT)) return
        val d1 = scaledDuration(18L)
        val d2 = scaledDuration(28L)
        val a1 = scaledAmplitude(115)
        val a2 = scaledAmplitude(185)
        vibrateWaveform(
            timings = longArrayOf(0L, d1, 48L, d2),
            amplitudes = intArrayOf(0, a1, 0, a2)
        )
    }

    /** Distinct triple-pulse feedback when an operation or API request fails. */
    fun error() {
        if (!canPerform(HapticCategory.ALERT)) return
        val d = scaledDuration(26L)
        val a = scaledAmplitude(195)
        vibrateWaveform(
            timings = longArrayOf(0L, d, 42L, d, 42L, d + 10L),
            amplitudes = intArrayOf(0, a, 0, a, 0, a)
        )
    }
}

class HapticPerformer {
    fun light() = HapticManager.light()
    fun medium() = HapticManager.medium()
    fun selection() = HapticManager.selection()
    fun success() = HapticManager.success()
    fun error() = HapticManager.error()
}

val LocalHaptics = staticCompositionLocalOf { HapticPerformer() }
