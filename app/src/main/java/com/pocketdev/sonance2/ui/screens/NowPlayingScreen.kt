package com.pocketdev.sonance2.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.exoplayer.ExoPlayer
import com.pocketdev.sonance2.data.AudioQualityInfo
import com.pocketdev.sonance2.data.LyricsDisplayMode
import com.pocketdev.sonance2.data.LyricsProviderPref
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.QualityTier
import com.pocketdev.sonance2.data.StreamingQualityPref
import com.pocketdev.sonance2.data.SubtitleTrackOption
import com.pocketdev.sonance2.data.TrackDownloadActionState
import com.pocketdev.sonance2.data.TrackDownloadUiState
import com.pocketdev.sonance2.data.VideoStreamOption
import com.pocketdev.sonance2.player.LyricsUiState
import com.pocketdev.sonance2.player.PlayerState
import com.pocketdev.sonance2.player.RepeatMode
import com.pocketdev.sonance2.player.SleepTimerMode
import com.pocketdev.sonance2.player.SleepTimerState
import com.pocketdev.sonance2.player.StreamFailureState
import com.pocketdev.sonance2.ui.components.AnimatedFavoriteButton
import com.pocketdev.sonance2.ui.components.AnimatedPlayPauseButton
import com.pocketdev.sonance2.ui.components.AnimatedSkipButton
import com.pocketdev.sonance2.ui.components.AnimatedTrackMetadata
import com.pocketdev.sonance2.ui.components.FlowLyricsPanel
import com.pocketdev.sonance2.ui.components.FrostedCard
import com.pocketdev.sonance2.ui.components.FrostedGlassBackdrop
import com.pocketdev.sonance2.ui.components.QueueSheet
import com.pocketdev.sonance2.ui.components.TrackArtwork
import com.pocketdev.sonance2.ui.components.TrackSourceBadge
import com.pocketdev.sonance2.ui.components.VideoPlayerStage
import com.pocketdev.sonance2.ui.components.frostedGlassSurface
import com.pocketdev.sonance2.ui.components.liquidGlassBackdropEffect
import com.pocketdev.sonance2.ui.components.liquidGlassBackdropSource
import com.pocketdev.sonance2.ui.components.liquidGlassSurface
import com.pocketdev.sonance2.ui.components.rememberLiquidGlassBackdropState
import com.pocketdev.sonance2.ui.theme.SonanceMotion
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.ui.theme.contrastOnColor
import com.pocketdev.sonance2.ui.theme.rememberDynamicArtworkPalette
import com.pocketdev.sonance2.util.LocalHaptics
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun NowPlayingScreen(
    playerState: PlayerState,
    exoPlayer: ExoPlayer?,
    isFavorite: Boolean,
    lyricsAutoScroll: Boolean,
    lyricsDisplayMode: LyricsDisplayMode = LyricsDisplayMode.FLOW,
    selectedLyricsProvider: LyricsProviderPref = LyricsProviderPref.AUTO,
    trackDownloadState: TrackDownloadUiState,
    onPlayPause: () -> Unit,
    onSeek: (Float) -> Unit,
    onSeekMs: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (MusicTrack) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onSetVideoMode: (Boolean) -> Unit,
    onSelectVideoQuality: (VideoStreamOption) -> Unit,
    onSelectSubtitle: (SubtitleTrackOption?) -> Unit,
    onOpenRingtoneEditor: (MusicTrack) -> Unit,
    onRequestDownload: (MusicTrack) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onOpenOfflineLibrary: () -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onRemoveQueueIndex: (Int) -> Unit,
    onRetryTrack: () -> Unit,
    onSearchAlternatives: () -> Unit,
    onSelectAlternative: (MusicTrack) -> Unit,
    onRetryLyrics: () -> Unit,
    onSelectLyricsProvider: (LyricsProviderPref) -> Unit = {},
    onSelectLyricsDisplayMode: (LyricsDisplayMode) -> Unit = {},
    onSelectStreamQuality: (StreamingQualityPref) -> Unit = {},
    onUpgradeStreamQuality: () -> Unit = {},
    onStartSleepTimerMinutes: (Int, Int) -> Unit = { _, _ -> },
    onStartSleepTimerEndOfTrack: (Int) -> Unit = {},
    onStartSleepTimerEndOfPlaylist: (Int) -> Unit = {},
    onPauseSleepTimer: () -> Unit = {},
    onResumeSleepTimer: () -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    onSetSleepFadeOut: (Int) -> Unit = {},
    onCollapseDragDelta: ((Float) -> Unit)? = null,
    onCollapseDragEnd: (() -> Unit)? = null,
    onBack: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current
    val track = playerState.currentTrack ?: return

    // Respect app-wide Dynamic Colors toggle: when OFF, preserve user's manually selected palette!
    val motionEnabled = SonanceMotion.effectiveAnimationsEnabled()
    val paletteSpec = SonanceMotion.paletteColorSpec(motionEnabled)
    val rawDynamic = rememberDynamicArtworkPalette(
        artworkUrl = if (colors.dynamicColorsActive) track.thumbnailUrl else null
    )
    val dynAccent by animateColorAsState(
        if (colors.dynamicColorsActive) rawDynamic.accent else colors.accent,
        paletteSpec,
        label = "npAccent"
    )
    val dynBgTop by animateColorAsState(
        if (colors.dynamicColorsActive) rawDynamic.backgroundTop else colors.backgroundTop,
        paletteSpec,
        label = "npBgTop"
    )
    val dynBgMid by animateColorAsState(
        if (colors.dynamicColorsActive) rawDynamic.backgroundMid else colors.backgroundMid,
        paletteSpec,
        label = "npBgMid"
    )
    val dynBgBottom by animateColorAsState(
        if (colors.dynamicColorsActive) rawDynamic.backgroundBottom else colors.backgroundBottom,
        paletteSpec,
        label = "npBgBot"
    )
    val dynLyricHi by animateColorAsState(
        if (colors.dynamicColorsActive) rawDynamic.lyricHighlight else colors.lyricHighlight,
        paletteSpec,
        label = "npLyricHi"
    )
    val dynOnAccent = remember(dynAccent) { contrastOnColor(dynAccent) }

    var showLyrics by remember { mutableStateOf(false) }
    var isFullScreenLyrics by remember { mutableStateOf(false) }
    var isFullScreenVideo by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showDownloadPolicyDialog by remember { mutableStateOf(false) }
    var showAlternativesDialog by remember { mutableStateOf(false) }
    var headerDragY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(playerState.video.unavailableReason) {
        val reason = playerState.video.unavailableReason
        if (!reason.isNullOrBlank()) {
            Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(playerState.video.isVideoMode) {
        if (!playerState.video.isVideoMode && isFullScreenVideo) {
            isFullScreenVideo = false
        }
    }

    var isDragging by remember(track.videoId) { mutableStateOf(false) }
    var dragProgress by remember(track.videoId) { mutableFloatStateOf(0f) }

    val smoothPlaybackProgress by animateFloatAsState(
        targetValue = playerState.progress.coerceIn(0f, 1f),
        animationSpec = SonanceMotion.floatSpec(motionEnabled, durationMs = 220),
        label = "npSeekSmooth"
    )
    val displayedProgress = if (isDragging) dragProgress else smoothPlaybackProgress
    val displayedPositionMs = if (isDragging && playerState.duration > 0L) {
        (dragProgress * playerState.duration).toLong()
    } else {
        playerState.currentPosition
    }

    val handleDownloadTap: () -> Unit = {
        when (trackDownloadState.actionState) {
            TrackDownloadActionState.DOWNLOAD -> {
                haptics.medium()
                onRequestDownload(track)
                Toast.makeText(context, "Starting download for \"${track.title}\"", Toast.LENGTH_SHORT).show()
            }
            TrackDownloadActionState.DOWNLOADING -> {
                haptics.light()
                trackDownloadState.downloadId?.let(onPauseDownload)
            }
            TrackDownloadActionState.PAUSED -> {
                haptics.medium()
                trackDownloadState.downloadId?.let(onResumeDownload)
            }
            TrackDownloadActionState.FAILED -> {
                haptics.medium()
                val id = trackDownloadState.downloadId
                if (id != null) onResumeDownload(id) else onRequestDownload(track)
            }
            TrackDownloadActionState.DOWNLOADED -> {
                haptics.light()
                Toast.makeText(context, "Already saved in Offline Music", Toast.LENGTH_SHORT).show()
            }
            TrackDownloadActionState.NOT_AVAILABLE -> {
                haptics.light()
                showDownloadPolicyDialog = true
            }
        }
    }

    BackHandler {
        if (isFullScreenVideo) {
            isFullScreenVideo = false
        } else if (isFullScreenLyrics) {
            isFullScreenLyrics = false
        } else if (showSleepTimerSheet) {
            showSleepTimerSheet = false
        } else if (showAlternativesDialog) {
            showAlternativesDialog = false
        } else if (showDownloadPolicyDialog) {
            showDownloadPolicyDialog = false
        } else if (showQualitySheet) {
            showQualitySheet = false
        } else if (showQueueSheet) {
            showQueueSheet = false
        } else if (showLyrics) {
            showLyrics = false
        } else {
            onBack()
        }
    }

    if (isFullScreenVideo && playerState.video.isVideoMode) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            VideoPlayerStage(
                exoPlayer = exoPlayer,
                videoState = playerState.video,
                isPlaying = playerState.isPlaying,
                currentPositionMs = displayedPositionMs,
                durationMs = playerState.duration,
                isFullScreen = true,
                onToggleFullScreen = { isFullScreenVideo = false },
                onPlayPause = onPlayPause,
                onSeekMs = onSeekMs,
                onSelectQuality = onSelectVideoQuality,
                onSelectSubtitle = onSelectSubtitle,
                modifier = Modifier.fillMaxSize()
            )
        }
        return
    }

    // Local GPU RenderNode backdrop inside Now Playing so glass cards & floating playback
    // controls refract the live album artwork & dynamic gradient directly behind them!
    val nowPlayingBackdrop = rememberLiquidGlassBackdropState("SonanceNowPlayingBg")

    Box(modifier = Modifier.fillMaxSize()) {
        // Non-visual clickable backdrop so empty-area taps inside Now Playing never fall through
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        )

        // Dynamic album-art adaptive backdrop recorded into local RenderNode for real glass refraction
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquidGlassBackdropSource(
                    state = nowPlayingBackdrop,
                    enabled = colors.liquidGlassEnabled
                )
        ) {
            if (colors.dynamicColorsActive && rawDynamic.isFromArtwork && track.thumbnailUrl.isNotBlank()) {
                TrackArtwork(
                    imageUrl = track.thumbnailUrl,
                    contentDescription = null,
                    fallbackIcon = Icons.Default.MusicNote,
                    modifier = Modifier
                        .fillMaxSize()
                        .liquidGlassBackdropEffect(
                            enabled = colors.liquidGlassEnabled,
                            blurRadiusDp = 44.dp,
                            refractionStrengthPx = 6.0f
                        )
                        .alpha(if (colors.isDark) 0.30f else 0.16f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    dynBgTop.copy(alpha = if (colors.isDark) 0.86f else 0.88f),
                                    dynBgMid.copy(alpha = if (colors.isDark) 0.92f else 0.94f),
                                    dynBgBottom.copy(alpha = if (colors.isDark) 0.97f else 0.98f)
                                )
                            )
                        )
                )
            } else {
                FrostedGlassBackdrop()
            }
        }

        // Full-screen Flow Lyrics overlay mode
        if (isFullScreenLyrics && showLyrics) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = {
                        haptics.medium()
                        onPlayPause()
                    }) {
                        Icon(
                            if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            tint = colors.textPrimary
                        )
                    }
                }
                FlowLyricsPanel(
                    lyricsState = playerState.lyrics,
                    currentPositionMs = displayedPositionMs,
                    autoScrollEnabled = lyricsAutoScroll,
                    displayMode = lyricsDisplayMode,
                    dynamicAccent = dynAccent,
                    lyricHighlight = dynLyricHi,
                    isFullScreen = true,
                    selectedProviderPref = selectedLyricsProvider,
                    onSelectDisplayMode = onSelectLyricsDisplayMode,
                    onToggleFullScreen = { isFullScreenLyrics = false },
                    onSeekMs = onSeekMs,
                    onRetry = onRetryLyrics,
                    onSelectProvider = onSelectLyricsProvider,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
            return
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar with continuous swipe-down-to-collapse gesture
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(track.videoId) {
                        detectVerticalDragGestures(
                            onDragStart = { headerDragY = 0f },
                            onVerticalDrag = { _, dragAmount ->
                                headerDragY += dragAmount
                                onCollapseDragDelta?.invoke(dragAmount)
                            },
                            onDragEnd = {
                                if (onCollapseDragEnd != null) {
                                    onCollapseDragEnd()
                                } else if (headerDragY > 56f) {
                                    haptics.light()
                                    onBack()
                                }
                                headerDragY = 0f
                            },
                            onDragCancel = {
                                onCollapseDragEnd?.invoke()
                                headerDragY = 0f
                            }
                        )
                    }
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = {
                    haptics.light()
                    onBack()
                }) {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = "Collapse player",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (playerState.sleepTimer.isActive) {
                            "Sleep • ${playerState.sleepTimer.formattedRemaining()}"
                        } else {
                            "Now Playing"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (playerState.sleepTimer.isActive) dynAccent else colors.textSecondary
                    )
                    if (!playerState.queueTitle.isNullOrBlank()) {
                        Text(
                            text = playerState.queueTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = dynAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            haptics.light()
                            showSleepTimerSheet = true
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Default.Bedtime,
                            contentDescription = "Sleep timer",
                            tint = if (playerState.sleepTimer.isActive) dynAccent else colors.textSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            haptics.selection()
                            val nextVideo = !playerState.video.isVideoMode
                            if (nextVideo) showLyrics = false
                            onSetVideoMode(nextVideo)
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Default.Videocam,
                            contentDescription = if (playerState.video.isVideoMode) "Switch to audio mode" else "Switch to video mode",
                            tint = if (playerState.video.isVideoMode) dynAccent else colors.textSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            haptics.selection()
                            showLyrics = !showLyrics
                            if (showLyrics && playerState.video.isVideoMode) {
                                onSetVideoMode(false)
                            }
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Default.Lyrics,
                            contentDescription = if (showLyrics) "Show artwork" else "Show Flow Lyrics",
                            tint = if (showLyrics) dynAccent else colors.textSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            haptics.light()
                            showQueueSheet = true
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = "Queue",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }

            // Artwork OR Lyrics OR Video center stage
            val centerMode = when {
                playerState.video.isVideoMode -> 2
                showLyrics -> 1
                else -> 0
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                val centerMotionEnabled = SonanceMotion.effectiveAnimationsEnabled()
                AnimatedContent(
                    targetState = centerMode,
                    transitionSpec = {
                        SonanceMotion.contentSwapEnter(centerMotionEnabled) togetherWith
                            SonanceMotion.contentSwapExit(centerMotionEnabled)
                    },
                    label = "artworkLyricsVideo"
                ) { mode ->
                    when (mode) {
                        2 -> {
                            VideoPlayerStage(
                                exoPlayer = exoPlayer,
                                videoState = playerState.video,
                                isPlaying = playerState.isPlaying,
                                currentPositionMs = displayedPositionMs,
                                durationMs = playerState.duration,
                                isFullScreen = false,
                                onToggleFullScreen = { isFullScreenVideo = true },
                                onPlayPause = onPlayPause,
                                onSeekMs = onSeekMs,
                                onSelectQuality = onSelectVideoQuality,
                                onSelectSubtitle = onSelectSubtitle,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                            )
                        }
                        1 -> {
                            FlowLyricsPanel(
                                lyricsState = playerState.lyrics,
                                currentPositionMs = displayedPositionMs,
                                autoScrollEnabled = lyricsAutoScroll,
                                displayMode = lyricsDisplayMode,
                                dynamicAccent = dynAccent,
                                lyricHighlight = dynLyricHi,
                                isFullScreen = false,
                                selectedProviderPref = selectedLyricsProvider,
                                onSelectDisplayMode = onSelectLyricsDisplayMode,
                                onToggleFullScreen = { isFullScreenLyrics = true },
                                onSeekMs = {
                                    haptics.selection()
                                    onSeekMs(it)
                                },
                                onRetry = {
                                    haptics.light()
                                    onRetryLyrics()
                                },
                                onSelectProvider = onSelectLyricsProvider,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(vertical = 6.dp)
                            )
                        }
                        else -> {
                            ArtworkStage(
                                track = track,
                                isPlaying = playerState.isPlaying,
                                hasMultipleTracks = playerState.queue.size > 1,
                                onSwipeNext = {
                                    haptics.selection()
                                    onSkipNext()
                                },
                                onSwipePrevious = {
                                    haptics.selection()
                                    onSkipPrevious()
                                },
                                onTapLyrics = {
                                    haptics.selection()
                                    showLyrics = true
                                },
                                onTapVideo = {
                                    haptics.selection()
                                    onSetVideoMode(true)
                                }
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Track info + Seekbar inside optical Liquid Glass card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassSurface(
                        shape = RoundedCornerShape(22.dp),
                        tintColor = dynAccent,
                        tintStrength = 0.08f,
                        elevated = true,
                        elevation = 6.dp,
                        backdropState = nowPlayingBackdrop,
                        refractionStrengthDp = 12.dp,
                        bezelWidthDp = 24.dp,
                        microBlurDp = 3.5.dp
                    )
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            AnimatedTrackMetadata(
                                trackKey = track.videoId,
                                title = track.title,
                                artist = track.artist,
                                titleStyle = MaterialTheme.typography.headlineMedium,
                                artistStyle = MaterialTheme.typography.bodyLarge,
                                titleColor = colors.textPrimary,
                                artistColor = colors.textSecondary
                            )
                            Spacer(Modifier.height(4.dp))
                            TrackSourceBadge(isLocal = track.isLocal)
                        }

                        if (track.isLocal && !track.isVideoFile) {
                            IconButton(onClick = {
                                haptics.light()
                                onOpenRingtoneEditor(track)
                            }) {
                                Icon(
                                    Icons.Default.ContentCut,
                                    contentDescription = "Trim as ringtone",
                                    tint = colors.textSecondary
                                )
                            }
                        }

                        IconButton(onClick = handleDownloadTap) {
                            TrackDownloadButtonIcon(downloadState = trackDownloadState)
                        }

                        AnimatedFavoriteButton(
                            isFavorite = isFavorite,
                            onClick = { onToggleFavorite(track) },
                            buttonSize = 44.dp,
                            iconSize = 24.dp
                        )

                        IconButton(onClick = {
                            haptics.light()
                            onAddToPlaylist(track)
                        }) {
                            Icon(
                                Icons.AutoMirrored.Filled.PlaylistAdd,
                                contentDescription = "Add to playlist",
                                tint = colors.textSecondary
                            )
                        }
                    }

                    if (trackDownloadState.actionState == TrackDownloadActionState.DOWNLOADING ||
                        trackDownloadState.actionState == TrackDownloadActionState.PAUSED ||
                        trackDownloadState.actionState == TrackDownloadActionState.FAILED
                    ) {
                        Spacer(Modifier.height(6.dp))
                        TrackDownloadProgressBanner(
                            downloadState = trackDownloadState,
                            onPrimaryAction = handleDownloadTap,
                            onCancel = {
                                trackDownloadState.downloadId?.let { id ->
                                    haptics.light()
                                    onCancelDownload(id)
                                    Toast.makeText(context, "Download cancelled", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }

                    Spacer(Modifier.height(6.dp))

                    // Verified Audio Quality Pill
                    playerState.audioQuality?.let { quality ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceMuted)
                                .clickable {
                                    haptics.light()
                                    showQualitySheet = true
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = if (quality.qualityTier == QualityTier.LOSSLESS || quality.qualityTier == QualityTier.HI_RES_LOSSLESS) {
                                    colors.success
                                } else {
                                    colors.accent
                                },
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = quality.shortBadgeText(),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    }

                    Slider(
                        value = displayedProgress,
                        onValueChange = { value ->
                            isDragging = true
                            dragProgress = value.coerceIn(0f, 1f)
                        },
                        onValueChangeFinished = {
                            haptics.selection()
                            onSeek(dragProgress)
                            isDragging = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = SliderDefaults.colors(
                            thumbColor = dynAccent,
                            activeTrackColor = dynAccent,
                            inactiveTrackColor = colors.surfaceMuted
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatTime(displayedPositionMs),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                        Text(
                            text = formatTime(playerState.duration),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
            }

            Spacer(Modifier.height(14.dp))

            // Playback Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = {
                        haptics.selection()
                        onToggleShuffle()
                    }, modifier = Modifier.size(44.dp)) {
                        Icon(
                            Icons.Default.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (playerState.shuffleEnabled) colors.accent else colors.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(if (playerState.shuffleEnabled) colors.accent else Color.Transparent)
                    )
                }

                AnimatedSkipButton(
                    isNext = false,
                    onClick = onSkipPrevious,
                    buttonSize = 52.dp,
                    iconSize = 30.dp,
                    tint = colors.textPrimary,
                    useGlassSurface = true,
                    backdropState = nowPlayingBackdrop
                )

                AnimatedPlayPauseButton(
                    isPlaying = playerState.isPlaying,
                    isLoading = playerState.isLoading,
                    accentColor = dynAccent,
                    onAccentColor = dynOnAccent,
                    onClick = onPlayPause,
                    buttonSize = 68.dp,
                    iconSize = 34.dp
                )

                AnimatedSkipButton(
                    isNext = true,
                    onClick = onSkipNext,
                    buttonSize = 52.dp,
                    iconSize = 30.dp,
                    tint = colors.textPrimary,
                    useGlassSurface = true,
                    backdropState = nowPlayingBackdrop
                )

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = {
                        haptics.selection()
                        onCycleRepeat()
                    }, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = if (playerState.repeatMode == RepeatMode.ONE) {
                                Icons.Default.RepeatOne
                            } else {
                                Icons.Default.Repeat
                            },
                            contentDescription = "Repeat mode",
                            tint = if (playerState.repeatMode != RepeatMode.OFF) colors.accent else colors.textSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(
                                if (playerState.repeatMode != RepeatMode.OFF) colors.accent else Color.Transparent
                            )
                    )
                }
            }

            val failure = playerState.streamFailure
            if (failure != null) {
                StreamFailureRecoveryCard(
                    failure = failure,
                    onRetry = {
                        haptics.light()
                        onRetryTrack()
                    },
                    onFindAlternatives = {
                        haptics.light()
                        onSearchAlternatives()
                    },
                    onShowAlternatives = {
                        haptics.light()
                        showAlternativesDialog = true
                    },
                    onSelectAlternative = { alt ->
                        haptics.medium()
                        onSelectAlternative(alt)
                    }
                )
            } else if (playerState.error != null) {
                FrostedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    tintColor = colors.danger,
                    tintStrength = 0.08f,
                    selected = true,
                    cornerRadius = 14.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = playerState.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            haptics.light()
                            onRetryTrack()
                        }) {
                            Text("Retry", color = colors.accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    if (showQueueSheet) {
        QueueSheet(
            playerState = playerState,
            onPlayIndex = onPlayQueueIndex,
            onRemoveIndex = onRemoveQueueIndex,
            onToggleShuffle = onToggleShuffle,
            onCycleRepeat = onCycleRepeat,
            onDismiss = { showQueueSheet = false }
        )
    }

    if (showQualitySheet && playerState.audioQuality != null) {
        AudioQualityDetailsDialog(
            quality = playerState.audioQuality,
            isLocalTrack = track.isLocal,
            onSelectQuality = { pref ->
                showQualitySheet = false
                onSelectStreamQuality(pref)
            },
            onUpgradeHighest = {
                showQualitySheet = false
                onUpgradeStreamQuality()
            },
            onDismiss = { showQualitySheet = false }
        )
    }

    if (showSleepTimerSheet) {
        SleepTimerDialog(
            state = playerState.sleepTimer,
            onStartMinutes = { mins, fade ->
                onStartSleepTimerMinutes(mins, fade)
                showSleepTimerSheet = false
            },
            onStartEndOfTrack = { fade ->
                onStartSleepTimerEndOfTrack(fade)
                showSleepTimerSheet = false
            },
            onStartEndOfPlaylist = { fade ->
                onStartSleepTimerEndOfPlaylist(fade)
                showSleepTimerSheet = false
            },
            onPause = onPauseSleepTimer,
            onResume = onResumeSleepTimer,
            onCancel = {
                onCancelSleepTimer()
                showSleepTimerSheet = false
            },
            onSetFadeOut = onSetSleepFadeOut,
            onDismiss = { showSleepTimerSheet = false }
        )
    }

    if (showDownloadPolicyDialog) {
        DownloadPolicyExplanationDialog(
            track = track,
            downloadState = trackDownloadState,
            onOpenOfflineLibrary = {
                showDownloadPolicyDialog = false
                onBack()
                onOpenOfflineLibrary()
            },
            onDismiss = { showDownloadPolicyDialog = false }
        )
    }

    if (showAlternativesDialog && playerState.streamFailure != null) {
        PlayableAlternativesDialog(
            alternatives = playerState.streamFailure.alternatives,
            onSelect = { alt ->
                showAlternativesDialog = false
                onSelectAlternative(alt)
            },
            onDismiss = { showAlternativesDialog = false }
        )
    }
}

@Composable
private fun ArtworkStage(
    track: MusicTrack,
    isPlaying: Boolean,
    hasMultipleTracks: Boolean,
    onSwipeNext: () -> Unit,
    onSwipePrevious: () -> Unit,
    onTapLyrics: () -> Unit,
    onTapVideo: () -> Unit
) {
    val colors = SonanceTheme.colors
    val motionEnabled = SonanceMotion.effectiveAnimationsEnabled()
    val density = LocalDensity.current
    val thresholdPx = with(density) { 88.dp.toPx() }

    var rawDragOffset by remember(track.videoId) { mutableFloatStateOf(0f) }
    val animatedOffset by animateFloatAsState(
        targetValue = rawDragOffset,
        animationSpec = SonanceMotion.tactilePressSpring(motionEnabled),
        label = "artworkSwipeOffset"
    )
    // Subtle play/pause breathing scale for tactile continuity without affecting tap targets
    val playbackBreathScale by animateFloatAsState(
        targetValue = if (!motionEnabled || isPlaying) 1.0f else 0.94f,
        animationSpec = SonanceMotion.expressiveSpring(motionEnabled),
        label = "artworkPlaybackScale"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(track.videoId) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        when {
                            rawDragOffset <= -thresholdPx -> onSwipeNext()
                            rawDragOffset >= thresholdPx -> onSwipePrevious()
                        }
                        rawDragOffset = 0f
                    },
                    onDragCancel = { rawDragOffset = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        rawDragOffset = (rawDragOffset + dragAmount * 0.72f)
                            .coerceIn(-thresholdPx * 1.6f, thresholdPx * 1.6f)
                    }
                )
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .sizeIn(maxWidth = 276.dp, maxHeight = 276.dp)
                .fillMaxWidth(0.78f)
                .aspectRatio(1f)
                .offset { IntOffset(animatedOffset.roundToInt(), 0) }
                .graphicsLayer {
                    scaleX = playbackBreathScale
                    scaleY = playbackBreathScale
                }
        ) {
            AnimatedContent(
                targetState = track,
                contentKey = { it.videoId },
                transitionSpec = {
                    SonanceMotion.contentSwapEnter(motionEnabled) togetherWith
                        SonanceMotion.contentSwapExit(motionEnabled)
                },
                label = "artworkTrackCrossfade"
            ) { animatedTrack ->
                TrackArtwork(
                    imageUrl = animatedTrack.thumbnailUrl,
                    contentDescription = animatedTrack.title,
                    fallbackIcon = if (animatedTrack.isLocal) Icons.Default.PhoneAndroid else Icons.Default.MusicNote,
                    iconSize = 68.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .frostedGlassSurface(
                            shape = RoundedCornerShape(26.dp),
                            elevated = true,
                            elevation = 8.dp
                        )
                        .padding(6.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surfaceMuted)
                )
            }

            if (abs(rawDragOffset) > thresholdPx * 0.45f) {
                val goingNext = rawDragOffset < 0f
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (goingNext) "Release for Next Track" else "Release for Previous Track",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .frostedGlassSurface(
                        shape = RoundedCornerShape(16.dp),
                        elevation = 2.dp
                    )
                    .clickable(onClick = onTapLyrics)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Lyrics,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Lyrics",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.textPrimary
                )
            }

            if (!track.isLocal || track.isVideoFile) {
                Row(
                    modifier = Modifier
                        .frostedGlassSurface(
                            shape = RoundedCornerShape(16.dp),
                            elevation = 2.dp
                        )
                        .clickable(onClick = onTapVideo)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Videocam,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Video",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textPrimary
                    )
                }
            }
        }

        if (hasMultipleTracks) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Swipe artwork left / right to skip tracks",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textTertiary
            )
        }
    }
}

@Composable
private fun LyricsPanel(
    lyricsState: LyricsUiState,
    currentPositionMs: Long,
    autoScrollEnabled: Boolean,
    downloadState: TrackDownloadUiState,
    onDownloadAction: () -> Unit,
    onCancelDownload: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = SonanceTheme.colors
    FrostedCard(
        modifier = modifier,
        cornerRadius = 22.dp,
        elevated = true
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact, non-intrusive Lyrics header with direct Download control
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val headerLabel = when {
                    lyricsState.data?.isSynced == true ->
                        "SYNCED LYRICS • ${lyricsState.data.source.uppercase()}"
                    !lyricsState.data?.plainLyrics.isNullOrBlank() ->
                        "LYRICS • ${lyricsState.data!!.source.uppercase()}"
                    lyricsState.data?.isInstrumental == true -> "INSTRUMENTAL"
                    else -> "LYRICS"
                }
                Text(
                    text = headerLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.6.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                LyricsDownloadPill(
                    downloadState = downloadState,
                    onClick = onDownloadAction,
                    onCancel = onCancelDownload
                )
            }

            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                when {
                    lyricsState.isLoading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(
                                    color = colors.accent,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(34.dp)
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = "Loading lyrics...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }

                    lyricsState.data?.isInstrumental == true -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = "Instrumental Track",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "No spoken lyrics for this track (Source: ${lyricsState.data.source})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    lyricsState.data?.isSynced == true -> {
                        val lines = lyricsState.data.syncedLines
                        val listState = rememberLazyListState()
                        val activeIndex = remember(lines, currentPositionMs) {
                            var idx = -1
                            for (i in lines.indices) {
                                if (lines[i].timeMs <= currentPositionMs + 250L) {
                                    idx = i
                                } else {
                                    break
                                }
                            }
                            idx
                        }

                        LaunchedEffect(activeIndex, autoScrollEnabled) {
                            if (autoScrollEnabled && activeIndex >= 0 && !listState.isScrollInProgress) {
                                val target = (activeIndex - 2).coerceAtLeast(0)
                                listState.animateScrollToItem(target)
                            }
                        }

                        Column(modifier = Modifier.fillMaxSize()) {
                            Text(
                                text = "Tap any line to seek",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textTertiary,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
                            )

                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                itemsIndexed(
                                    items = lines,
                                    key = { index, line -> "${line.timeMs}_$index" }
                                ) { index, line ->
                                    val isActive = index == activeIndex
                                    val isPast = index < activeIndex
                                    Text(
                                        text = line.text,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontSize = if (isActive) 21.sp else 17.sp,
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                            lineHeight = 28.sp
                                        ),
                                        color = when {
                                            isActive -> colors.textPrimary
                                            isPast -> colors.textTertiary
                                            else -> colors.textSecondary
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .then(
                                                if (isActive) {
                                                    Modifier.background(colors.accent.copy(alpha = 0.16f))
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .clickable { onSeekMs(line.timeMs) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                            .alpha(if (isActive) 1f else 0.85f)
                                    )
                                }
                            }
                        }
                    }

                    !lyricsState.data?.plainLyrics.isNullOrBlank() -> {
                        Text(
                            text = lyricsState.data!!.plainLyrics!!,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 17.sp,
                                lineHeight = 28.sp
                            ),
                            color = colors.textPrimary.copy(alpha = 0.92f),
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }

                    else -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Icon(
                                    Icons.Default.Lyrics,
                                    contentDescription = null,
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = lyricsState.error ?: "Lyrics not available",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(12.dp))
                                TextButton(onClick = onRetry) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Try again", color = colors.accent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "$min:${sec.toString().padStart(2, '0')}"
}

@Composable
private fun AudioQualityDetailsDialog(
    quality: AudioQualityInfo,
    isLocalTrack: Boolean,
    onSelectQuality: (StreamingQualityPref) -> Unit,
    onUpgradeHighest: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = SonanceTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = {
            Text("Verified Audio Quality", color = colors.textPrimary, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QualityDetailRow("Source", quality.sourceLabel.ifBlank { "Unavailable" })
                QualityDetailRow("Stream Format", quality.formatLabel)
                QualityDetailRow("Codec", quality.codec ?: "Unavailable")
                QualityDetailRow("Bitrate", quality.bitrateKbps?.let { "$it kbps" } ?: "Unavailable")
                QualityDetailRow(
                    "Sample Rate",
                    quality.sampleRateKhz?.let {
                        if (it % 1f == 0f) "${it.toInt()} kHz" else String.format("%.1f kHz", it)
                    } ?: "Unavailable"
                )
                QualityDetailRow("Bit Depth", quality.bitDepth?.let { "$it-bit" } ?: "Not reported (lossy)")
                QualityDetailRow(
                    "Channels",
                    when (quality.channelCount) {
                        1 -> "Mono (1 ch)"
                        2 -> "Stereo (2 ch)"
                        null -> "Unavailable"
                        else -> "${quality.channelCount} ch"
                    }
                )
                QualityDetailRow(
                    "Compression",
                    when (quality.isLossless) {
                        true -> "Lossless"
                        false -> "Lossy"
                        null -> "Unavailable"
                    }
                )
                QualityDetailRow("Measurement", quality.measurementSource.label)
                QualityDetailRow("Preference", "${quality.selectedPreference.label} (${quality.networkLabel})")

                if (!isLocalTrack) {
                    if (quality.higherQualityAvailable) {
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = onUpgradeHighest,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent)
                        ) {
                            Text("Switch to Highest Available Stream", color = colors.onAccent)
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Streaming Quality",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary
                    )
                    val choices = listOf(
                        StreamingQualityPref.AUTOMATIC to "Auto",
                        StreamingQualityPref.LOSSLESS to "Highest Available",
                        StreamingQualityPref.HIGH to "High Quality",
                        StreamingQualityPref.LOW to "Data Saver"
                    )
                    choices.forEach { (pref, label) ->
                        val active = quality.selectedPreference == pref
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) colors.accent.copy(alpha = 0.16f) else colors.surfaceMuted.copy(alpha = 0.4f))
                                .clickable { onSelectQuality(pref) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(label, style = MaterialTheme.typography.bodySmall, color = if (active) colors.accent else colors.textPrimary)
                            if (active) Text("Active", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = colors.accent, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun SleepTimerDialog(
    state: SleepTimerState,
    onStartMinutes: (Int, Int) -> Unit,
    onStartEndOfTrack: (Int) -> Unit,
    onStartEndOfPlaylist: (Int) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onSetFadeOut: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = SonanceTheme.colors
    var customMinutes by remember { mutableStateOf("20") }
    var selectedFade by remember(state.fadeOutSeconds) { mutableIntStateOf(state.fadeOutSeconds) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = {
            Text("Sleep Timer", color = colors.textPrimary, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.isActive) {
                    FrostedCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 14.dp,
                        tintColor = colors.accent,
                        tintStrength = 0.14f,
                        selected = true
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Active: ${state.formattedRemaining()}" +
                                    if (state.isPaused) " (Paused)" else if (state.isFadingOut) " (Fading out...)" else "",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.textPrimary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state.mode == SleepTimerMode.DURATION) {
                                    OutlinedButton(onClick = if (state.isPaused) onResume else onPause) {
                                        Text(if (state.isPaused) "Resume" else "Pause", color = colors.accent)
                                    }
                                }
                                OutlinedButton(onClick = onCancel) {
                                    Text("Cancel Timer", color = colors.danger)
                                }
                            }
                        }
                    }
                }

                Text("Fade-Out Duration", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0, 10, 20, 30).forEach { sec ->
                        val active = selectedFade == sec
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) colors.accent.copy(alpha = 0.2f) else colors.surfaceMuted)
                                .clickable {
                                    selectedFade = sec
                                    onSetFadeOut(sec)
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (sec == 0) "Off" else "${sec}s",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) colors.accent else colors.textPrimary
                            )
                        }
                    }
                }

                Text("Preset Timers", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(15, 30, 45, 60).forEach { mins ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.surfaceMuted)
                                .clickable { onStartMinutes(mins, selectedFade) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${mins}m", style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customMinutes,
                        onValueChange = { input -> customMinutes = input.filter { it.isDigit() }.take(3) },
                        label = { Text("Custom minutes") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val mins = customMinutes.toIntOrNull()?.coerceIn(1, 360) ?: 20
                            onStartMinutes(mins, selectedFade)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent)
                    ) {
                        Text("Set", color = colors.onAccent)
                    }
                }

                HorizontalDivider(color = colors.borderSubtle)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceMuted.copy(alpha = 0.55f))
                        .clickable { onStartEndOfTrack(selectedFade) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("End of current track", style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceMuted.copy(alpha = 0.55f))
                        .clickable { onStartEndOfPlaylist(selectedFade) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("End of playlist / queue", style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = colors.accent, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun QualityDetailRow(label: String, value: String) {
    val colors = SonanceTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        Text(value, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary)
    }
}

@Composable
private fun LyricsDownloadPill(
    downloadState: TrackDownloadUiState,
    onClick: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = SonanceTheme.colors
    val pct = (downloadState.progressFraction * 100).toInt().coerceIn(0, 100)
    val (label, tint) = when (downloadState.actionState) {
        TrackDownloadActionState.DOWNLOAD -> "Download" to colors.accent
        TrackDownloadActionState.DOWNLOADING ->
            (if (pct > 0) "Downloading $pct%" else "Downloading") to colors.accent
        TrackDownloadActionState.PAUSED -> "Paused" to colors.accent
        TrackDownloadActionState.DOWNLOADED -> "Downloaded" to colors.success
        TrackDownloadActionState.FAILED -> "Retry" to colors.danger
        TrackDownloadActionState.NOT_AVAILABLE -> "Unavailable" to colors.textTertiary
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .frostedGlassSurface(
                    shape = RoundedCornerShape(12.dp),
                    tintColor = tint,
                    tintStrength = if (downloadState.actionState == TrackDownloadActionState.NOT_AVAILABLE) 0.02f else 0.08f,
                    elevation = 0.dp
                )
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when (downloadState.actionState) {
                TrackDownloadActionState.DOWNLOADING -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        color = colors.accent,
                        strokeWidth = 1.8.dp
                    )
                }
                TrackDownloadActionState.DOWNLOADED -> {
                    Icon(
                        Icons.Default.DownloadDone,
                        contentDescription = "Downloaded",
                        tint = colors.success,
                        modifier = Modifier.size(14.dp)
                    )
                }
                TrackDownloadActionState.PAUSED -> {
                    Icon(
                        Icons.Default.PlayArrow,
                        contentDescription = "Resume download",
                        tint = colors.accent,
                        modifier = Modifier.size(14.dp)
                    )
                }
                TrackDownloadActionState.FAILED -> {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Retry download",
                        tint = colors.danger,
                        modifier = Modifier.size(14.dp)
                    )
                }
                TrackDownloadActionState.NOT_AVAILABLE -> {
                    Icon(
                        Icons.Default.Download,
                        contentDescription = "Not available for download",
                        tint = colors.textTertiary,
                        modifier = Modifier.size(14.dp)
                    )
                }
                TrackDownloadActionState.DOWNLOAD -> {
                    Icon(
                        Icons.Default.Download,
                        contentDescription = "Download",
                        tint = colors.accent,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (downloadState.actionState == TrackDownloadActionState.NOT_AVAILABLE) {
                    colors.textSecondary
                } else {
                    tint
                },
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }

        if (downloadState.actionState == TrackDownloadActionState.DOWNLOADING ||
            downloadState.actionState == TrackDownloadActionState.PAUSED
        ) {
            IconButton(
                onClick = onCancel,
                modifier = Modifier.size(26.dp)
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Cancel download",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun TrackDownloadButtonIcon(downloadState: TrackDownloadUiState) {
    val colors = SonanceTheme.colors
    when (downloadState.actionState) {
        TrackDownloadActionState.DOWNLOADING -> {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(22.dp)) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = colors.accent,
                    strokeWidth = 2.dp
                )
                Icon(
                    Icons.Default.Pause,
                    contentDescription = "Pause download",
                    tint = colors.accent,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
        TrackDownloadActionState.DOWNLOADED -> {
            Icon(
                Icons.Default.DownloadDone,
                contentDescription = "Downloaded",
                tint = colors.success
            )
        }
        TrackDownloadActionState.PAUSED -> {
            Icon(
                Icons.Default.Download,
                contentDescription = "Resume download",
                tint = colors.accent
            )
        }
        TrackDownloadActionState.FAILED -> {
            Icon(
                Icons.Default.ErrorOutline,
                contentDescription = "Download failed, tap to retry",
                tint = colors.danger
            )
        }
        TrackDownloadActionState.NOT_AVAILABLE -> {
            Icon(
                Icons.Default.Download,
                contentDescription = "Download unavailable",
                tint = colors.textTertiary
            )
        }
        TrackDownloadActionState.DOWNLOAD -> {
            Icon(
                Icons.Default.Download,
                contentDescription = "Download track",
                tint = colors.textSecondary
            )
        }
    }
}

@Composable
private fun TrackDownloadProgressBanner(
    downloadState: TrackDownloadUiState,
    onPrimaryAction: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = SonanceTheme.colors
    val pct = (downloadState.progressFraction * 100).toInt().coerceIn(0, 100)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceMuted)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when (downloadState.actionState) {
                    TrackDownloadActionState.DOWNLOADING ->
                        if (pct > 0) "Downloading audio • $pct%" else "Downloading audio..."
                    TrackDownloadActionState.PAUSED ->
                        "Download paused • $pct%"
                    TrackDownloadActionState.FAILED ->
                        downloadState.message ?: "Download failed"
                    else -> ""
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (downloadState.actionState == TrackDownloadActionState.FAILED) {
                    colors.danger
                } else {
                    colors.textSecondary
                },
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onPrimaryAction,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(26.dp)
                ) {
                    Text(
                        text = when (downloadState.actionState) {
                            TrackDownloadActionState.DOWNLOADING -> "Pause"
                            TrackDownloadActionState.PAUSED -> "Resume"
                            TrackDownloadActionState.FAILED -> "Retry"
                            else -> ""
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accent,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                TextButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(26.dp)
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.danger
                    )
                }
            }
        }
        if (downloadState.actionState == TrackDownloadActionState.DOWNLOADING ||
            downloadState.actionState == TrackDownloadActionState.PAUSED
        ) {
            LinearProgressIndicator(
                progress = { downloadState.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = colors.accent,
                trackColor = colors.surfaceBase
            )
        }
    }
}

@Composable
private fun DownloadPolicyExplanationDialog(
    track: MusicTrack,
    downloadState: TrackDownloadUiState,
    onOpenOfflineLibrary: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = SonanceTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = {
            Text("Download Not Available", color = colors.textPrimary, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${track.title} — ${track.artist}",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary
                )
                Text(
                    text = downloadState.message ?: "This track cannot be downloaded as a local file.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.danger
                )
                if (!downloadState.providerNote.isNullOrBlank()) {
                    Text(
                        text = downloadState.providerNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onOpenOfflineLibrary) {
                Text("Browse Open-License Audio", color = colors.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = colors.textSecondary)
            }
        }
    )
}

@Composable
private fun StreamFailureRecoveryCard(
    failure: StreamFailureState,
    onRetry: () -> Unit,
    onFindAlternatives: () -> Unit,
    onShowAlternatives: () -> Unit,
    onSelectAlternative: (MusicTrack) -> Unit
) {
    val colors = SonanceTheme.colors
    FrostedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        tintColor = colors.danger,
        tintStrength = 0.08f,
        selected = true,
        cornerRadius = 16.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = colors.danger,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = failure.userMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
            }

            if (failure.isSearchingAlternatives) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = colors.accent,
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = "Searching catalog for another playable version...",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                }
            } else if (failure.alternatives.isNotEmpty()) {
                val topAlt = failure.alternatives.first()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .frostedGlassSurface(
                                shape = RoundedCornerShape(10.dp),
                                tintColor = colors.accent,
                                tintStrength = 0.08f,
                                elevation = 0.dp
                            )
                            .clickable { onSelectAlternative(topAlt) }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Play: ${topAlt.title}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (failure.alternatives.size > 1) {
                        TextButton(
                            onClick = onShowAlternatives,
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.Default.SwapHoriz, null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("All (${failure.alternatives.size})", color = colors.textPrimary)
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = failure.noAlternativesMessage ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (failure.supportsAlternatives && !failure.alternativesSearched) {
                            TextButton(onClick = onFindAlternatives) {
                                Text("Find Version", color = colors.accent, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        if (failure.isRetryable) {
                            TextButton(onClick = onRetry) {
                                Text("Retry", color = colors.accent, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayableAlternativesDialog(
    alternatives: List<MusicTrack>,
    onSelect: (MusicTrack) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = SonanceTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        title = {
            Text("Choose Playable Version", color = colors.textPrimary, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(alternatives, key = { _, t -> t.videoId }) { _, alt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .frostedGlassSurface(shape = RoundedCornerShape(12.dp), elevation = 0.dp)
                            .clickable { onSelect(alt) }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TrackArtwork(
                            imageUrl = alt.thumbnailUrl,
                            contentDescription = alt.title,
                            fallbackIcon = Icons.Default.MusicNote,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surfaceMuted)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = alt.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOfNotNull(alt.artist, alt.duration.takeIf { it.isNotBlank() }).joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = colors.textSecondary)
            }
        }
    )
}
