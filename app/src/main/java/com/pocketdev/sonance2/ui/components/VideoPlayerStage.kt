package com.pocketdev.sonance2.ui.components

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionDisabled
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.pocketdev.sonance2.data.SubtitleTrackOption
import com.pocketdev.sonance2.data.VideoStreamOption
import com.pocketdev.sonance2.player.VideoPlaybackState
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics
import kotlinx.coroutines.delay

/**
 * Namida-inspired integrated Video Player Stage built on Media3 [PlayerView].
 * Supports quality selection, captions/subtitles, double-tap ±10s seek, vertical
 * brightness/volume gestures in fullscreen, and safe landscape orientation lifecycle.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerStage(
    exoPlayer: ExoPlayer?,
    videoState: VideoPlaybackState,
    isPlaying: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    isFullScreen: Boolean,
    onToggleFullScreen: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onSelectQuality: (VideoStreamOption) -> Unit,
    onSelectSubtitle: (SubtitleTrackOption?) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current
    val activity = context as? Activity

    var controlsVisible by remember { mutableStateOf(true) }
    var gestureFeedback by remember { mutableStateOf<String?>(null) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }

    // Manage screen orientation cleanly when entering/exiting fullscreen video
    DisposableEffect(isFullScreen) {
        if (isFullScreen) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(gestureFeedback) {
        if (gestureFeedback != null) {
            delay(900)
            gestureFeedback = null
        }
    }

    LaunchedEffect(controlsVisible, isPlaying) {
        if (controlsVisible && isPlaying) {
            delay(3500)
            controlsVisible = false
        }
    }

    Box(
        modifier = modifier
            .clip(if (isFullScreen) RoundedCornerShape(0.dp) else RoundedCornerShape(20.dp))
            .background(Color.Black)
            .pointerInput(currentPositionMs, durationMs) {
                detectTapGestures(
                    onTap = { controlsVisible = !controlsVisible },
                    onDoubleTap = { offset ->
                        val isLeft = offset.x < size.width / 2f
                        val delta = if (isLeft) -10_000L else 10_000L
                        val next = (currentPositionMs + delta).coerceIn(0L, durationMs.coerceAtLeast(0L))
                        haptics.selection()
                        onSeekMs(next)
                        gestureFeedback = if (isLeft) "-10s" else "+10s"
                    }
                )
            }
            .pointerInput(isFullScreen) {
                if (!isFullScreen) return@pointerInput
                detectVerticalDragGestures { change, dragAmount ->
                    val isLeft = change.position.x < size.width / 2f
                    if (isLeft) {
                        val window = activity?.window ?: return@detectVerticalDragGestures
                        val lp = window.attributes
                        val cur = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                        val next = (cur - dragAmount / 600f).coerceIn(0.05f, 1.0f)
                        lp.screenBrightness = next
                        window.attributes = lp
                        gestureFeedback = "Brightness ${(next * 100).toInt()}%"
                    } else {
                        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                            ?: return@detectVerticalDragGestures
                        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                        val step = if (dragAmount < -14f) 1 else if (dragAmount > 14f) -1 else 0
                        if (step != 0) {
                            val next = (cur + step).coerceIn(0, max)
                            am.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                            gestureFeedback = "Volume ${(next * 100 / max)}%"
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (exoPlayer != null && !videoState.isLoadingVideo) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        player = exoPlayer
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (videoState.isLoadingVideo) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(34.dp))
                Spacer(Modifier.height(8.dp))
                Text("Loading video stream...", style = MaterialTheme.typography.bodySmall, color = Color.White)
            }
        }

        // Transient gesture feedback pill (e.g. +10s / Brightness / Volume)
        AnimatedVisibility(
            visible = gestureFeedback != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = gestureFeedback.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Controls Overlay
        AnimatedVisibility(
            visible = controlsVisible && !videoState.isLoadingVideo,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.32f))
                    .padding(10.dp)
            ) {
                // Top-right quality + captions pills
                Row(
                    modifier = Modifier.align(Alignment.TopEnd),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (videoState.availableSubtitles.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .clickable { showSubtitleDialog = true }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (videoState.captionsEnabled && videoState.selectedSubtitle != null) {
                                    Icons.Default.ClosedCaption
                                } else {
                                    Icons.Default.ClosedCaptionDisabled
                                },
                                contentDescription = "Subtitles",
                                tint = if (videoState.captionsEnabled) colors.accent else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = videoState.selectedSubtitle?.languageCode?.uppercase() ?: "CC Off",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }

                    if (videoState.availableQualities.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black.copy(alpha = 0.65f))
                                .clickable { showQualityDialog = true }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.HighQuality,
                                contentDescription = "Video quality",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = videoState.selectedQuality?.resolutionLabel ?: "Auto",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }

                // Center transport overlay (Replay 10 / Play-Pause / Forward 10)
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            haptics.selection()
                            onSeekMs((currentPositionMs - 10_000L).coerceAtLeast(0L))
                            gestureFeedback = "-10s"
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Icon(Icons.Default.Replay10, contentDescription = "Back 10 seconds", tint = Color.White)
                    }
                    IconButton(
                        onClick = {
                            haptics.medium()
                            onPlayPause()
                        },
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.68f))
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            haptics.selection()
                            onSeekMs((currentPositionMs + 10_000L).coerceAtMost(durationMs.coerceAtLeast(0L)))
                            gestureFeedback = "+10s"
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Icon(Icons.Default.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White)
                    }
                }

                // Bottom-right fullscreen toggle
                IconButton(
                    onClick = {
                        haptics.light()
                        onToggleFullScreen()
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                ) {
                    Icon(
                        imageVector = if (isFullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = if (isFullScreen) "Exit fullscreen" else "Fullscreen",
                        tint = Color.White
                    )
                }
            }
        }
    }

    if (showQualityDialog) {
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            containerColor = colors.surfaceElevated,
            title = { Text("Video Quality", color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    videoState.availableQualities.forEach { opt ->
                        val selected = opt.url == videoState.selectedQuality?.url
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) colors.accent.copy(alpha = 0.14f) else colors.surfaceMuted)
                                .clickable {
                                    onSelectQuality(opt)
                                    showQualityDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(opt.resolutionLabel, color = if (selected) colors.accent else colors.textPrimary)
                            Text(if (opt.isHls) "Adaptive" else "Direct", style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQualityDialog = false }) { Text("Close", color = colors.accent) }
            }
        )
    }

    if (showSubtitleDialog) {
        AlertDialog(
            onDismissRequest = { showSubtitleDialog = false },
            containerColor = colors.surfaceElevated,
            title = { Text("Subtitles & Captions", color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val offSelected = !videoState.captionsEnabled || videoState.selectedSubtitle == null
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (offSelected) colors.accent.copy(alpha = 0.14f) else colors.surfaceMuted)
                            .clickable {
                                onSelectSubtitle(null)
                                showSubtitleDialog = false
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text("Off", color = if (offSelected) colors.accent else colors.textPrimary)
                    }
                    videoState.availableSubtitles.forEach { sub ->
                        val selected = videoState.captionsEnabled && videoState.selectedSubtitle?.url == sub.url
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) colors.accent.copy(alpha = 0.14f) else colors.surfaceMuted)
                                .clickable {
                                    onSelectSubtitle(sub)
                                    showSubtitleDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(sub.displayName, color = if (selected) colors.accent else colors.textPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSubtitleDialog = false }) { Text("Close", color = colors.accent) }
            }
        )
    }
}
