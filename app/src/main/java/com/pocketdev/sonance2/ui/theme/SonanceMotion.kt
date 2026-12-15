package com.pocketdev.sonance2.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset

/**
 * Centralized, coherent motion and animation design system for Sonance.
 *
 * Every screen transition, sliding navigation pill, mini-player expansion, overlay, card press,
 * and dynamic palette crossfade shares these durations, easing curves, and spring physics,
 * automatically respecting both Sonance's [AppSettings.animationsEnabled] toggle and Android's
 * system animator duration scale (reduced-motion accessibility).
 */
object SonanceMotion {

    // Unified timing scale
    const val DURATION_FAST_MS = 160
    const val DURATION_STANDARD_MS = 250
    const val DURATION_TAB_MS = 260
    const val DURATION_PALETTE_MS = 380
    const val DURATION_OVERLAY_MS = 300

    // Material 3 Expressive-inspired emphasized deceleration / standard curves
    val StandardEasing: Easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

    fun isSystemMotionReduced(context: Context): Boolean {
        return try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        } catch (_: Exception) {
            false
        }
    }

    @Composable
    fun effectiveAnimationsEnabled(): Boolean {
        val colors = SonanceTheme.colors
        val context = LocalContext.current
        val reduced = remember(context) { isSystemMotionReduced(context) }
        return colors.animationsEnabled && !reduced
    }

    // Shared springs — critically-damped silkiness with restrained tactile settle
    fun <T> pillGlideSpring(enabled: Boolean): FiniteAnimationSpec<T> =
        if (enabled) spring(dampingRatio = 0.78f, stiffness = 380f) else snap()

    fun <T> pillStretchSpring(enabled: Boolean): FiniteAnimationSpec<T> =
        if (enabled) spring(dampingRatio = 0.72f, stiffness = 420f) else snap()

    fun <T> expressiveSpring(enabled: Boolean): FiniteAnimationSpec<T> =
        if (enabled) spring(dampingRatio = 0.88f, stiffness = 340f) else snap()

    fun <T> tactilePressSpring(enabled: Boolean): FiniteAnimationSpec<T> =
        if (enabled) spring(dampingRatio = 0.80f, stiffness = 480f) else snap()

    fun colorSpec(enabled: Boolean, durationMs: Int = DURATION_STANDARD_MS): FiniteAnimationSpec<Color> =
        if (enabled) tween(durationMillis = durationMs, easing = StandardEasing) else snap()

    fun paletteColorSpec(enabled: Boolean): FiniteAnimationSpec<Color> =
        if (enabled) tween(durationMillis = DURATION_PALETTE_MS, easing = StandardEasing) else snap()

    fun dpSpec(enabled: Boolean, durationMs: Int = DURATION_STANDARD_MS): FiniteAnimationSpec<Dp> =
        if (enabled) tween(durationMillis = durationMs, easing = StandardEasing) else snap()

    fun floatSpec(enabled: Boolean, durationMs: Int = DURATION_STANDARD_MS): FiniteAnimationSpec<Float> =
        if (enabled) tween(durationMillis = durationMs, easing = StandardEasing) else snap()

    /**
     * Unified directional slide + fade transition used identically across all 5 main tabs:
     * Home, Radio, Search, Library, and Tools.
     * [direction] is +1 when moving right along the nav pill, -1 when moving left, 0 for neutral fade.
     */
    fun mainTabEnter(direction: Int, enabled: Boolean): EnterTransition {
        if (!enabled) return EnterTransition.None
        val fade = fadeIn(tween(DURATION_TAB_MS, easing = EmphasizedDecelerate))
        if (direction == 0) return fade
        return fade + slideInHorizontally(
            animationSpec = tween(DURATION_TAB_MS, easing = EmphasizedDecelerate),
            initialOffsetX = { fullWidth -> (fullWidth * 0.045f * direction).toInt() }
        )
    }

    fun mainTabExit(direction: Int, enabled: Boolean): ExitTransition {
        if (!enabled) return ExitTransition.None
        val fade = fadeOut(tween((DURATION_TAB_MS * 0.75f).toInt(), easing = StandardEasing))
        if (direction == 0) return fade
        return fade + slideOutHorizontally(
            animationSpec = tween(DURATION_TAB_MS, easing = StandardEasing),
            targetOffsetX = { fullWidth -> (-fullWidth * 0.04f * direction).toInt() }
        )
    }

    /**
     * Unified sub-screen transition (Settings, Sound Capsule, Import, Offline Library, Ringtone Editor).
     */
    fun subScreenEnter(enabled: Boolean): EnterTransition {
        if (!enabled) return EnterTransition.None
        return fadeIn(tween(DURATION_STANDARD_MS, easing = EmphasizedDecelerate)) +
            slideInHorizontally(
                animationSpec = tween(DURATION_STANDARD_MS, easing = EmphasizedDecelerate),
                initialOffsetX = { (it * 0.08f).toInt() }
            )
    }

    fun subScreenExit(enabled: Boolean): ExitTransition {
        if (!enabled) return ExitTransition.None
        return fadeOut(tween(DURATION_FAST_MS, easing = StandardEasing)) +
            slideOutHorizontally(
                animationSpec = tween(DURATION_STANDARD_MS, easing = StandardEasing),
                targetOffsetX = { (it * 0.08f).toInt() }
            )
    }

    /**
     * Unified vertical sheet / full-player overlay transition.
     */
    fun overlayEnter(enabled: Boolean): EnterTransition {
        if (!enabled) return EnterTransition.None
        return slideInVertically(
            initialOffsetY = { it },
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f)
        ) + fadeIn(tween(DURATION_FAST_MS, easing = StandardEasing))
    }

    fun overlayExit(enabled: Boolean): ExitTransition {
        if (!enabled) return ExitTransition.None
        return slideOutVertically(
            targetOffsetY = { it },
            animationSpec = tween(DURATION_OVERLAY_MS, easing = EmphasizedAccelerate)
        ) + fadeOut(tween(DURATION_FAST_MS, easing = StandardEasing))
    }

    fun miniPlayerEnter(enabled: Boolean): EnterTransition {
        if (!enabled) return EnterTransition.None
        return slideInVertically(
            initialOffsetY = { it },
            animationSpec = spring(dampingRatio = 0.82f, stiffness = 380f)
        ) + fadeIn(tween(DURATION_FAST_MS, easing = StandardEasing))
    }

    fun miniPlayerExit(enabled: Boolean): ExitTransition {
        if (!enabled) return ExitTransition.None
        return slideOutVertically(
            targetOffsetY = { it },
            animationSpec = tween(DURATION_FAST_MS, easing = EmphasizedAccelerate)
        ) + fadeOut(tween(DURATION_FAST_MS, easing = StandardEasing))
    }

    fun contentSwapEnter(enabled: Boolean): EnterTransition =
        if (!enabled) EnterTransition.None
        else fadeIn(tween(DURATION_FAST_MS, easing = StandardEasing)) +
            scaleIn(initialScale = 0.98f, animationSpec = tween(DURATION_FAST_MS, easing = EmphasizedDecelerate))

    fun contentSwapExit(enabled: Boolean): ExitTransition =
        if (!enabled) ExitTransition.None
        else fadeOut(tween(DURATION_FAST_MS, easing = StandardEasing)) +
            scaleOut(targetScale = 0.98f, animationSpec = tween(DURATION_FAST_MS, easing = StandardEasing))

    fun intOffsetSpring(enabled: Boolean): FiniteAnimationSpec<IntOffset> =
        if (enabled) spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMedium) else snap()
}

/**
 * Lightweight, non-blocking tactile press scale driven by an existing [InteractionSource].
 * Never consumes pointer events or interferes with scrolling or rapid taps.
 */
fun Modifier.sonancePressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.96f
): Modifier = composed {
    val motionEnabled = SonanceMotion.effectiveAnimationsEnabled()
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && motionEnabled) pressedScale else 1f,
        animationSpec = SonanceMotion.tactilePressSpring(motionEnabled),
        label = "sonancePressScale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
