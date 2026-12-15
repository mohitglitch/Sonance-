package com.pocketdev.sonance2.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.pocketdev.sonance2.data.AppSettings
import com.pocketdev.sonance2.data.ThemeMode
import com.pocketdev.sonance2.util.HapticPerformer
import com.pocketdev.sonance2.util.LocalHaptics

@Immutable
data class SonanceColors(
    val isDark: Boolean,
    val isAmoled: Boolean,
    val dynamicColorsActive: Boolean,
    val liquidGlassEnabled: Boolean,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val lyricHighlight: Color,
    val backgroundTop: Color,
    val backgroundMid: Color,
    val backgroundBottom: Color,
    val surfaceBase: Color,
    val surfaceElevated: Color,
    val surfaceMuted: Color,
    val frostMist: Color,
    val borderSubtle: Color,
    val borderMedium: Color,
    val shadowColor: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val danger: Color,
    val success: Color,
    val shimmerBase: Color,
    val shimmerHighlight: Color,
    val frostedIntensity: Float,
    val animationsEnabled: Boolean
)

val LocalSonanceColors = compositionLocalOf {
    buildSonancePalette(
        isDark = true,
        isAmoled = false,
        accent = Color(AppSettings.DEFAULT_ACCENT_COLOR_ARGB),
        frostedIntensity = AppSettings.DEFAULT_FROSTED_INTENSITY,
        animationsEnabled = true,
        liquidGlassEnabled = true
    )
}

object SonanceTheme {
    val colors: SonanceColors
        @Composable
        @ReadOnlyComposable
        get() = LocalSonanceColors.current
}

fun contrastOnColor(color: Color): Color {
    return if (color.luminance() > 0.44f) Color(0xFF0F172A) else Color(0xFFF8FAFC)
}

fun buildSonancePalette(
    isDark: Boolean,
    isAmoled: Boolean,
    accent: Color,
    frostedIntensity: Float,
    animationsEnabled: Boolean,
    liquidGlassEnabled: Boolean = true,
    dynamicArtworkPalette: DynamicArtworkPalette? = null,
    dynamicColorsEnabled: Boolean = false
): SonanceColors {
    val useArtwork = dynamicColorsEnabled && dynamicArtworkPalette?.isFromArtwork == true
    val safeAccent = (if (useArtwork) dynamicArtworkPalette!!.accent else accent).copy(alpha = 1f)
    val onAccent = contrastOnColor(safeAccent)
    val accentSoft = if (isDark) {
        lerp(safeAccent, Color(0xFF94A3B8), 0.44f)
    } else {
        lerp(safeAccent, Color(0xFF64748B), 0.40f)
    }
    val lyricHi = when {
        useArtwork -> dynamicArtworkPalette!!.lyricHighlight
        isDark -> lerp(safeAccent, Color.White, 0.35f)
        else -> lerp(safeAccent, Color(0xFF0F172A), 0.25f)
    }

    return when {
        isDark && isAmoled -> SonanceColors(
            isDark = true,
            isAmoled = true,
            dynamicColorsActive = useArtwork,
            liquidGlassEnabled = liquidGlassEnabled,
            accent = safeAccent,
            onAccent = onAccent,
            accentSoft = accentSoft,
            lyricHighlight = lyricHi,
            backgroundTop = Color(0xFF000000),
            backgroundMid = Color(0xFF000000),
            backgroundBottom = Color(0xFF000000),
            surfaceBase = if (useArtwork) lerp(Color(0xFF0B0D10), safeAccent, 0.08f) else Color(0xFF0B0D10),
            surfaceElevated = if (useArtwork) lerp(Color(0xFF12151B), safeAccent, 0.11f) else Color(0xFF12151B),
            surfaceMuted = if (useArtwork) lerp(Color(0xFF1A1E26), safeAccent, 0.13f) else Color(0xFF1A1E26),
            frostMist = Color(0x0EFFFFFF),
            borderSubtle = if (useArtwork) lerp(Color(0x1AFFFFFF), safeAccent, 0.20f) else Color(0x1AFFFFFF),
            borderMedium = if (useArtwork) lerp(Color(0x2AFFFFFF), safeAccent, 0.26f) else Color(0x2AFFFFFF),
            shadowColor = Color.Transparent,
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFFB8C0CC),
            textTertiary = Color(0xFF838C9B),
            danger = Color(0xFFE87885),
            success = Color(0xFF4ADEA0),
            shimmerBase = Color(0xFF0E1116),
            shimmerHighlight = Color(0xFF1B2029),
            frostedIntensity = frostedIntensity,
            animationsEnabled = animationsEnabled
        )

        isDark -> SonanceColors(
            isDark = true,
            isAmoled = false,
            dynamicColorsActive = useArtwork,
            liquidGlassEnabled = liquidGlassEnabled,
            accent = safeAccent,
            onAccent = onAccent,
            accentSoft = accentSoft,
            lyricHighlight = lyricHi,
            backgroundTop = if (useArtwork) lerp(Color(0xFF0E1117), dynamicArtworkPalette!!.backgroundTop, 0.62f) else Color(0xFF0E1117),
            backgroundMid = if (useArtwork) lerp(Color(0xFF0C0F15), dynamicArtworkPalette!!.backgroundMid, 0.56f) else Color(0xFF0C0F15),
            backgroundBottom = if (useArtwork) lerp(Color(0xFF0A0D12), dynamicArtworkPalette!!.backgroundBottom, 0.50f) else Color(0xFF0A0D12),
            surfaceBase = if (useArtwork) lerp(Color(0xFF161B23), safeAccent, 0.10f) else Color(0xFF161B23),
            surfaceElevated = if (useArtwork) lerp(Color(0xFF1D232E), safeAccent, 0.13f) else Color(0xFF1D232E),
            surfaceMuted = if (useArtwork) lerp(Color(0xFF252C38), safeAccent, 0.16f) else Color(0xFF252C38),
            frostMist = Color(0x12FFFFFF),
            borderSubtle = if (useArtwork) lerp(Color(0x18FFFFFF), safeAccent, 0.22f) else Color(0x16FFFFFF),
            borderMedium = if (useArtwork) lerp(Color(0x28FFFFFF), safeAccent, 0.28f) else Color(0x24FFFFFF),
            shadowColor = Color.Transparent,
            textPrimary = Color(0xFFF5F7FA),
            textSecondary = Color(0xFFB3BCC9),
            textTertiary = Color(0xFF808A99),
            danger = Color(0xFFE57380),
            success = Color(0xFF4ADEA0),
            shimmerBase = Color(0xFF161B23),
            shimmerHighlight = Color(0xFF242B37),
            frostedIntensity = frostedIntensity,
            animationsEnabled = animationsEnabled
        )

        else -> SonanceColors(
            isDark = false,
            isAmoled = false,
            dynamicColorsActive = useArtwork,
            liquidGlassEnabled = liquidGlassEnabled,
            accent = safeAccent,
            onAccent = onAccent,
            accentSoft = accentSoft,
            lyricHighlight = lyricHi,
            backgroundTop = if (useArtwork) lerp(Color(0xFFF3F5F8), dynamicArtworkPalette!!.backgroundTop, 0.72f) else Color(0xFFF3F5F8),
            backgroundMid = if (useArtwork) lerp(Color(0xFFEEF1F6), dynamicArtworkPalette!!.backgroundMid, 0.68f) else Color(0xFFEEF1F6),
            backgroundBottom = if (useArtwork) lerp(Color(0xFFE8EDF4), dynamicArtworkPalette!!.backgroundBottom, 0.64f) else Color(0xFFE8EDF4),
            surfaceBase = if (useArtwork) lerp(Color(0xFFFDFEFF), safeAccent, 0.05f) else Color(0xFFFDFEFF),
            surfaceElevated = if (useArtwork) lerp(Color(0xFFFFFFFF), safeAccent, 0.03f) else Color(0xFFFFFFFF),
            surfaceMuted = if (useArtwork) safeAccent.copy(alpha = 0.10f) else Color(0x140F172A),
            frostMist = Color(0xC0FFFFFF),
            borderSubtle = if (useArtwork) safeAccent.copy(alpha = 0.16f) else Color(0x160F172A),
            borderMedium = if (useArtwork) safeAccent.copy(alpha = 0.26f) else Color(0x24475569),
            shadowColor = Color(0x0D0F172A),
            textPrimary = Color(0xFF0F172A),
            textSecondary = Color(0xFF475569),
            textTertiary = Color(0xFF64748B),
            danger = Color(0xFFC94A5A),
            success = Color(0xFF1F9D71),
            shimmerBase = Color(0x140F172A),
            shimmerHighlight = Color(0x2464748B),
            frostedIntensity = frostedIntensity,
            animationsEnabled = animationsEnabled
        )
    }
}

@Composable
fun SonanceTheme(
    settings: AppSettings = AppSettings(),
    currentArtworkUrl: String? = null,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val isAmoled = isDark && settings.amoledDarkEnabled

    val baseManualPalette = remember(
        isDark,
        isAmoled,
        settings.accentColorArgb,
        settings.frostedIntensity,
        settings.animationsEnabled,
        settings.liquidGlassEnabled
    ) {
        buildSonancePalette(
            isDark = isDark,
            isAmoled = isAmoled,
            accent = Color(settings.accentColorArgb),
            frostedIntensity = settings.frostedIntensity,
            animationsEnabled = settings.animationsEnabled,
            liquidGlassEnabled = settings.liquidGlassEnabled,
            dynamicArtworkPalette = null,
            dynamicColorsEnabled = false
        )
    }

    // Extract artwork palette ONLY when Dynamic Colors is ON (restores manual palette immediately when OFF!)
    val extractedArtworkPalette = rememberDynamicArtworkPalette(
        artworkUrl = if (settings.dynamicColorsEnabled) currentArtworkUrl else null,
        fallbackOverride = baseManualPalette
    )

    val rawPalette = remember(
        baseManualPalette,
        extractedArtworkPalette,
        settings.dynamicColorsEnabled
    ) {
        buildSonancePalette(
            isDark = isDark,
            isAmoled = isAmoled,
            accent = Color(settings.accentColorArgb),
            frostedIntensity = settings.frostedIntensity,
            animationsEnabled = settings.animationsEnabled,
            liquidGlassEnabled = settings.liquidGlassEnabled,
            dynamicArtworkPalette = extractedArtworkPalette,
            dynamicColorsEnabled = settings.dynamicColorsEnabled
        )
    }

    // Smoothly transition accent & artwork tint shifts using SonanceMotion, while keeping
    // Dark <-> Light flips atomic so no screen ever shows half-dark / half-light frames.
    val paletteSpec = SonanceMotion.paletteColorSpec(settings.animationsEnabled)
    val accent by animateColorAsState(rawPalette.accent, paletteSpec, label = "accent")
    val onAccent by animateColorAsState(rawPalette.onAccent, paletteSpec, label = "onAccent")
    val accentSoft by animateColorAsState(rawPalette.accentSoft, paletteSpec, label = "accentSoft")
    val lyricHi by animateColorAsState(rawPalette.lyricHighlight, paletteSpec, label = "lyricHi")

    val animatedPalette = rawPalette.copy(
        accent = accent,
        onAccent = onAccent,
        accentSoft = accentSoft,
        lyricHighlight = lyricHi
    )

    val materialScheme = if (isDark) {
        darkColorScheme(
            primary = animatedPalette.accent,
            onPrimary = animatedPalette.onAccent,
            secondary = animatedPalette.accentSoft,
            tertiary = animatedPalette.danger,
            background = animatedPalette.backgroundTop,
            surface = animatedPalette.surfaceElevated,
            surfaceVariant = animatedPalette.surfaceMuted,
            onBackground = animatedPalette.textPrimary,
            onSurface = animatedPalette.textPrimary,
            onSurfaceVariant = animatedPalette.textSecondary,
            outline = animatedPalette.borderMedium,
            error = animatedPalette.danger
        )
    } else {
        lightColorScheme(
            primary = animatedPalette.accent,
            onPrimary = animatedPalette.onAccent,
            secondary = animatedPalette.accentSoft,
            tertiary = animatedPalette.danger,
            background = animatedPalette.backgroundTop,
            surface = animatedPalette.surfaceElevated,
            surfaceVariant = animatedPalette.surfaceMuted,
            onBackground = animatedPalette.textPrimary,
            onSurface = animatedPalette.textPrimary,
            onSurfaceVariant = animatedPalette.textSecondary,
            outline = animatedPalette.borderMedium,
            error = animatedPalette.danger
        )
    }

    val hapticPerformer = remember { HapticPerformer() }

    CompositionLocalProvider(
        LocalSonanceColors provides animatedPalette,
        LocalHaptics provides hapticPerformer
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = SonanceTypography,
            content = content
        )
    }
}
