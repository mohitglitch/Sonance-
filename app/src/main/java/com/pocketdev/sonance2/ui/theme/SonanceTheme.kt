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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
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
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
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

val LocalSonanceColors = staticCompositionLocalOf {
    buildSonancePalette(
        isDark = true,
        isAmoled = false,
        accent = Color(AppSettings.DEFAULT_ACCENT_COLOR_ARGB),
        frostedIntensity = AppSettings.DEFAULT_FROSTED_INTENSITY,
        animationsEnabled = true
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
    animationsEnabled: Boolean
): SonanceColors {
    val safeAccent = accent.copy(alpha = 1f)
    val onAccent = contrastOnColor(safeAccent)
    val accentSoft = if (isDark) {
        lerp(safeAccent, Color(0xFF94A3B8), 0.48f)
    } else {
        lerp(safeAccent, Color(0xFF64748B), 0.42f)
    }

    return when {
        isDark && isAmoled -> SonanceColors(
            isDark = true,
            isAmoled = true,
            accent = safeAccent,
            onAccent = onAccent,
            accentSoft = accentSoft,
            backgroundTop = Color(0xFF000000),
            backgroundMid = Color(0xFF000000),
            backgroundBottom = Color(0xFF000000),
            surfaceBase = Color(0xFF0B0D10),
            surfaceElevated = Color(0xFF12151B),
            surfaceMuted = Color(0xFF1A1E26),
            frostMist = Color(0x0EFFFFFF),
            borderSubtle = Color(0x1AFFFFFF),
            borderMedium = Color(0x2AFFFFFF),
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
            accent = safeAccent,
            onAccent = onAccent,
            accentSoft = accentSoft,
            backgroundTop = Color(0xFF0E1117),
            backgroundMid = Color(0xFF0C0F15),
            backgroundBottom = Color(0xFF0A0D12),
            surfaceBase = Color(0xFF161B23),
            surfaceElevated = Color(0xFF1D232E),
            surfaceMuted = Color(0xFF252C38),
            frostMist = Color(0x12FFFFFF),
            borderSubtle = Color(0x16FFFFFF),
            borderMedium = Color(0x24FFFFFF),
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
            accent = safeAccent,
            onAccent = onAccent,
            accentSoft = accentSoft,
            backgroundTop = Color(0xFFF3F5F8),
            backgroundMid = Color(0xFFEEF1F6),
            backgroundBottom = Color(0xFFE8EDF4),
            surfaceBase = Color(0xFFFDFEFF),
            surfaceElevated = Color(0xFFFFFFFF),
            surfaceMuted = Color(0x140F172A),
            frostMist = Color(0xC0FFFFFF),
            borderSubtle = Color(0x160F172A),
            borderMedium = Color(0x24475569),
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
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val isAmoled = isDark && settings.amoledDarkEnabled

    val rawPalette = remember(
        isDark,
        isAmoled,
        settings.accentColorArgb,
        settings.frostedIntensity,
        settings.animationsEnabled
    ) {
        buildSonancePalette(
            isDark = isDark,
            isAmoled = isAmoled,
            accent = Color(settings.accentColorArgb),
            frostedIntensity = settings.frostedIntensity,
            animationsEnabled = settings.animationsEnabled
        )
    }

    val animDuration = if (settings.animationsEnabled) 240 else 0
    val animSpec = tween<Color>(durationMillis = animDuration)

    val accent by animateColorAsState(rawPalette.accent, animSpec, label = "accent")
    val onAccent by animateColorAsState(rawPalette.onAccent, animSpec, label = "onAccent")
    val accentSoft by animateColorAsState(rawPalette.accentSoft, animSpec, label = "accentSoft")
    val bgTop by animateColorAsState(rawPalette.backgroundTop, animSpec, label = "bgTop")
    val bgMid by animateColorAsState(rawPalette.backgroundMid, animSpec, label = "bgMid")
    val bgBottom by animateColorAsState(rawPalette.backgroundBottom, animSpec, label = "bgBottom")
    val surfaceBase by animateColorAsState(rawPalette.surfaceBase, animSpec, label = "surfaceBase")
    val surfaceElevated by animateColorAsState(rawPalette.surfaceElevated, animSpec, label = "surfaceElevated")
    val textPrimary by animateColorAsState(rawPalette.textPrimary, animSpec, label = "textPrimary")
    val textSecondary by animateColorAsState(rawPalette.textSecondary, animSpec, label = "textSecondary")
    val textTertiary by animateColorAsState(rawPalette.textTertiary, animSpec, label = "textTertiary")

    val animatedPalette = rawPalette.copy(
        accent = accent,
        onAccent = onAccent,
        accentSoft = accentSoft,
        backgroundTop = bgTop,
        backgroundMid = bgMid,
        backgroundBottom = bgBottom,
        surfaceBase = surfaceBase,
        surfaceElevated = surfaceElevated,
        textPrimary = textPrimary,
        textSecondary = textSecondary,
        textTertiary = textTertiary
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
