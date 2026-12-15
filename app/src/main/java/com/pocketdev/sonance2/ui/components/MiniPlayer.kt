package com.pocketdev.sonance2.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.player.PlayerState
import com.pocketdev.sonance2.ui.theme.SonanceMotion
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.ui.theme.contrastOnColor
import com.pocketdev.sonance2.util.LocalHaptics

@Composable
fun MiniPlayer(
    playerState: PlayerState,
    isFavorite: Boolean,
    dynamicAccent: Color? = null,
    backdropState: LiquidGlassBackdropState? = null,
    onTap: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playerState.currentTrack ?: return
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val motionEnabled = SonanceMotion.effectiveAnimationsEnabled()
    val shape = RoundedCornerShape(22.dp)

    val targetAccent = dynamicAccent ?: colors.accent
    val animAccent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = SonanceMotion.paletteColorSpec(motionEnabled),
        label = "miniPlayerAccent"
    )
    val onAccent = remember(animAccent) { contrastOnColor(animAccent) }
    val smoothProgress by animateFloatAsState(
        targetValue = playerState.progress.coerceIn(0f, 1f),
        animationSpec = SonanceMotion.floatSpec(motionEnabled, durationMs = 220),
        label = "miniProgress"
    )

    var dragAccumulatedY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .fillMaxWidth()
            .liquidGlassSurface(
                shape = shape,
                tintColor = animAccent,
                tintStrength = 0.09f,
                elevated = true,
                elevation = 10.dp,
                backdropState = backdropState ?: LocalOverlayBackdropState.current,
                refractionStrengthDp = 14.dp,
                bezelWidthDp = 24.dp,
                microBlurDp = 3.2.dp,
                dispersion = 0.075f
            )
            .clickable {
                haptics.light()
                onTap()
            }
            .pointerInput(track.videoId) {
                detectVerticalDragGestures(
                    onDragStart = { dragAccumulatedY = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        dragAccumulatedY += dragAmount
                    },
                    onDragEnd = {
                        // Swipe up smoothly expands Now Playing
                        if (dragAccumulatedY < -44f) {
                            haptics.light()
                            onTap()
                        }
                        dragAccumulatedY = 0f
                    },
                    onDragCancel = { dragAccumulatedY = 0f }
                )
            }
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedContent(
                    targetState = track.videoId to track.thumbnailUrl,
                    transitionSpec = {
                        if (!motionEnabled) {
                            fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        } else {
                            (fadeIn(tween(SonanceMotion.DURATION_STANDARD_MS)) +
                                scaleIn(initialScale = 0.92f, animationSpec = tween(SonanceMotion.DURATION_STANDARD_MS))) togetherWith
                                (fadeOut(tween(SonanceMotion.DURATION_FAST_MS)) +
                                    scaleOut(targetScale = 0.94f, animationSpec = tween(SonanceMotion.DURATION_FAST_MS)))
                        }
                    },
                    label = "miniArtMorph"
                ) { (_, artUrl) ->
                    TrackArtwork(
                        imageUrl = artUrl,
                        contentDescription = track.title,
                        fallbackIcon = if (track.isLocal) Icons.Default.PhoneAndroid else Icons.Default.MusicNote,
                        iconSize = 20.dp,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceMuted)
                    )
                }

                Spacer(Modifier.width(12.dp))

                AnimatedTrackMetadata(
                    trackKey = track.videoId,
                    title = track.title,
                    artist = track.artist,
                    titleStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    artistStyle = MaterialTheme.typography.bodySmall,
                    titleColor = colors.textPrimary,
                    artistColor = colors.textSecondary,
                    modifier = Modifier.weight(1f)
                )

                AnimatedFavoriteButton(
                    isFavorite = isFavorite,
                    onClick = onToggleFavorite,
                    buttonSize = 34.dp,
                    iconSize = 19.dp
                )

                Spacer(Modifier.width(4.dp))

                AnimatedPlayPauseButton(
                    isPlaying = playerState.isPlaying,
                    isLoading = playerState.isLoading,
                    accentColor = animAccent,
                    onAccentColor = onAccent,
                    onClick = onPlayPause,
                    buttonSize = 36.dp,
                    iconSize = 20.dp
                )

                Spacer(Modifier.width(2.dp))

                AnimatedSkipButton(
                    isNext = true,
                    onClick = onSkipNext,
                    buttonSize = 34.dp,
                    iconSize = 22.dp,
                    tint = colors.textPrimary
                )
            }

            LinearProgressIndicator(
                progress = { smoothProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = animAccent,
                trackColor = colors.surfaceMuted
            )
        }
    }
}
