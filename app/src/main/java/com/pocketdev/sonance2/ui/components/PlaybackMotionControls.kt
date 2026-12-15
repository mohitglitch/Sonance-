package com.pocketdev.sonance2.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.ui.theme.SonanceMotion
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics
import kotlinx.coroutines.launch

/**
 * Tactile, animated Play / Pause control shared by MiniPlayer and NowPlayingScreen.
 *
 * - Smooth spring press scale (`0.90f -> 1f`).
 * - Smooth Play <-> Pause icon scale/fade morph driven strictly by real [isPlaying] state.
 * - Honest buffering spinner when [isLoading] is true (never displays a fake playing state).
 * - Remains tappable at all times during animations (never locks out user input).
 */
@Composable
fun AnimatedPlayPauseButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    accentColor: Color,
    onAccentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 40.dp,
    iconSize: Dp = 22.dp
) {
    val haptics = LocalHaptics.current
    val motionEnabled = SonanceMotion.effectiveAnimationsEnabled()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && motionEnabled) 0.90f else 1f,
        animationSpec = SonanceMotion.tactilePressSpring(motionEnabled),
        label = "playPausePress"
    )

    Box(
        modifier = modifier
            .size(buttonSize)
            .scale(pressScale)
            .clip(CircleShape)
            .background(if (isLoading) accentColor.copy(alpha = 0.22f) else accentColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptics.medium()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(iconSize),
                color = accentColor,
                strokeWidth = if (buttonSize >= 56.dp) 3.dp else 2.dp
            )
        } else {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    if (!motionEnabled) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        (scaleIn(initialScale = 0.65f, animationSpec = tween(SonanceMotion.DURATION_FAST_MS)) +
                            fadeIn(tween(SonanceMotion.DURATION_FAST_MS))) togetherWith
                            (scaleOut(targetScale = 0.65f, animationSpec = tween(SonanceMotion.DURATION_FAST_MS)) +
                                fadeOut(tween(SonanceMotion.DURATION_FAST_MS)))
                    }
                },
                label = "playPauseIconMorph"
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (playing) "Pause" else "Play",
                    tint = onAccentColor,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}

/**
 * Animated Favourite heart button with spring pop-bounce and smooth color fill strictly reflecting
 * the real saved [isFavorite] state. Always remains tappable during transitions.
 */
@Composable
fun AnimatedFavoriteButton(
    isFavorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    inactiveTint: Color = SonanceTheme.colors.textSecondary
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val motionEnabled = SonanceMotion.effectiveAnimationsEnabled()
    val popScale = remember { Animatable(1f) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (pressed && motionEnabled) 0.86f else 1f,
        animationSpec = SonanceMotion.tactilePressSpring(motionEnabled),
        label = "favPress"
    )
    val iconTint by animateColorAsState(
        targetValue = if (isFavorite) colors.danger else inactiveTint,
        animationSpec = SonanceMotion.colorSpec(motionEnabled, SonanceMotion.DURATION_FAST_MS),
        label = "favTint"
    )

    LaunchedEffect(isFavorite) {
        if (motionEnabled && isFavorite) {
            popScale.snapTo(0.84f)
            popScale.animateTo(
                targetValue = 1.26f,
                animationSpec = spring(dampingRatio = 0.45f, stiffness = 520f)
            )
            popScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f)
            )
        } else {
            popScale.snapTo(1f)
        }
    }

    Box(
        modifier = modifier
            .size(buttonSize)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptics.selection()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = if (isFavorite) "Unlike" else "Like",
            tint = iconTint,
            modifier = Modifier
                .size(iconSize)
                .scale(pressScale * popScale.value)
        )
    }
}

/**
 * Tactile Skip Next / Previous button with immediate spring nudge feedback (`±4.dp` kick)
 * without delaying actual playback command execution.
 */
@Composable
fun AnimatedSkipButton(
    isNext: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 36.dp,
    iconSize: Dp = 22.dp,
    tint: Color = SonanceTheme.colors.textPrimary,
    useGlassSurface: Boolean = false,
    backdropState: LiquidGlassBackdropState? = null
) {
    val haptics = LocalHaptics.current
    val motionEnabled = SonanceMotion.effectiveAnimationsEnabled()
    val scope = rememberCoroutineScope()
    val nudgePx = remember { Animatable(0f) }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && motionEnabled) 0.90f else 1f,
        animationSpec = SonanceMotion.tactilePressSpring(motionEnabled),
        label = "skipPress"
    )

    val surfaceMod = if (useGlassSurface) {
        Modifier.liquidGlassSurface(
            shape = CircleShape,
            elevated = true,
            elevation = 3.dp,
            backdropState = backdropState,
            refractionStrengthDp = 10.dp,
            bezelWidthDp = 16.dp,
            microBlurDp = 2.5.dp
        )
    } else {
        Modifier.clip(CircleShape)
    }

    Box(
        modifier = modifier
            .size(buttonSize)
            .scale(pressScale)
            .then(surfaceMod)
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptics.light()
                // Fire playback immediately — never wait for visual animation!
                onClick()
                if (motionEnabled) {
                    scope.launch {
                        val dir = if (isNext) 1f else -1f
                        nudgePx.snapTo(dir * 10f)
                        nudgePx.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f)
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isNext) Icons.Default.SkipNext else Icons.Default.SkipPrevious,
            contentDescription = if (isNext) "Next" else "Previous",
            tint = tint,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer { translationX = nudgePx.value }
        )
    }
}

/**
 * Coordinated title + artist transition when switching tracks (smooth directional crossfade
 * without blank flashes or abrupt text swaps).
 */
@Composable
fun AnimatedTrackMetadata(
    trackKey: String,
    title: String,
    artist: String,
    titleStyle: TextStyle,
    artistStyle: TextStyle,
    titleColor: Color,
    artistColor: Color,
    modifier: Modifier = Modifier
) {
    val motionEnabled = SonanceMotion.effectiveAnimationsEnabled()
    AnimatedContent(
        targetState = Triple(trackKey, title, artist),
        transitionSpec = {
            if (!motionEnabled) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                (fadeIn(tween(SonanceMotion.DURATION_STANDARD_MS, easing = SonanceMotion.EmphasizedDecelerate)) +
                    slideInHorizontally(
                        animationSpec = tween(SonanceMotion.DURATION_STANDARD_MS, easing = SonanceMotion.EmphasizedDecelerate),
                        initialOffsetX = { (it * 0.08f).toInt() }
                    )) togetherWith
                    (fadeOut(tween(SonanceMotion.DURATION_FAST_MS, easing = SonanceMotion.StandardEasing)) +
                        slideOutHorizontally(
                            animationSpec = tween(SonanceMotion.DURATION_FAST_MS, easing = SonanceMotion.StandardEasing),
                            targetOffsetX = { (-it * 0.06f).toInt() }
                        ))
            }
        },
        modifier = modifier,
        label = "trackMetaSwap"
    ) { (_, t, a) ->
        Column {
            Text(
                text = t,
                style = titleStyle,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = a,
                style = artistStyle,
                color = artistColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
