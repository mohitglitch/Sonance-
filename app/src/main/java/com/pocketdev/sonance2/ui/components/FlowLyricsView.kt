package com.pocketdev.sonance2.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pocketdev.sonance2.data.LyricLine
import com.pocketdev.sonance2.data.LyricsDisplayMode
import com.pocketdev.sonance2.data.LyricsProviderCheck
import com.pocketdev.sonance2.data.LyricsProviderPref
import com.pocketdev.sonance2.data.LyricsProviderStatus
import com.pocketdev.sonance2.player.LyricsUiState
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.ui.theme.contrastOnColor
import com.pocketdev.sonance2.util.LocalHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Interactive Flow Lyrics experience with:
 * - True playback-driven auto-scroll (uses [DragInteraction] so programmatic scroll NEVER kills auto-follow!)
 * - Viewport-centered focus positioning & stale-job cancellation on track change
 * - Non-fighting manual scroll with floating "Follow Lyrics" pill
 * - ReChord-inspired smooth rise, lift, scale, opacity, subtle blur, and genuine word-by-word highlighting
 * - Persisted display modes (Flow / Karaoke / Minimal)
 * - Responsive, aligned multi-provider status sheet
 */
@Composable
fun FlowLyricsPanel(
    lyricsState: LyricsUiState,
    currentPositionMs: Long,
    autoScrollEnabled: Boolean,
    displayMode: LyricsDisplayMode,
    dynamicAccent: Color,
    lyricHighlight: Color,
    isFullScreen: Boolean,
    selectedProviderPref: LyricsProviderPref,
    onSelectDisplayMode: (LyricsDisplayMode) -> Unit,
    onToggleFullScreen: () -> Unit,
    onSeekMs: (Long) -> Unit,
    onRetry: () -> Unit,
    onSelectProvider: (LyricsProviderPref) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    val animationsOn = colors.animationsEnabled

    var showProvidersSheet by remember { mutableStateOf(false) }

    val panelBg = if (colors.isDark) {
        Color.Black.copy(alpha = if (isFullScreen) 0.26f else 0.38f)
    } else {
        colors.surfaceBase.copy(alpha = if (isFullScreen) 0.88f else 0.82f)
    }
    val modeTrackBg = if (colors.isDark) {
        Color.White.copy(alpha = 0.08f)
    } else {
        colors.surfaceMuted
    }
    val onPanelPrimary = colors.textPrimary
    val onPanelSecondary = colors.textSecondary

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (isFullScreen) 0.dp else 24.dp))
            .background(panelBg)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Mode switcher (Flow / Karaoke / Minimal) + Provider picker + Fullscreen
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlidingPillSegmentedControl(
                options = LyricsDisplayMode.entries,
                selectedIndex = LyricsDisplayMode.entries.indexOf(displayMode).coerceAtLeast(0),
                onSelect = { _, mode -> onSelectDisplayMode(mode) },
                labelProvider = { it.label },
                accentColor = dynamicAccent,
                height = 32.dp,
                containerColor = modeTrackBg,
                modifier = Modifier.weight(1f)
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                    onClick = {
                        haptics.light()
                        showProvidersSheet = true
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        Icons.Default.Tune,
                        contentDescription = "Lyrics providers",
                        tint = onPanelPrimary.copy(alpha = 0.86f),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = {
                        haptics.light()
                        onToggleFullScreen()
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        if (isFullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        contentDescription = if (isFullScreen) "Exit full-screen lyrics" else "Full-screen lyrics",
                        tint = onPanelPrimary.copy(alpha = 0.86f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Source & honest sync-type status bar
        val data = lyricsState.data
        if (data != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${data.source} · ${data.syncType.label} · ${data.storageOrigin.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = onPanelSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (lyricsState.isLoading) {
                    Spacer(Modifier.width(8.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        color = dynamicAccent,
                        strokeWidth = 1.6.dp
                    )
                }
            }
            if (displayMode == LyricsDisplayMode.KARAOKE && !data.hasWordSync && data.isSynced) {
                Text(
                    text = "Line-synced only (word timestamps not provided by source).",
                    style = MaterialTheme.typography.labelSmall,
                    color = onPanelSecondary.copy(alpha = 0.84f),
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
        }

        // Body
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                lyricsState.isLoading && data == null -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = dynamicAccent,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Finding verified lyrics...",
                            style = MaterialTheme.typography.bodySmall,
                            color = onPanelSecondary
                        )
                    }
                }

                data?.isInstrumental == true -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Instrumental Track",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = onPanelPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Confirmed instrumental by ${data.source}",
                            style = MaterialTheme.typography.bodySmall,
                            color = onPanelSecondary
                        )
                    }
                }

                data != null && data.syncedLines.isNotEmpty() -> {
                    val lines = data.syncedLines
                    val trackKey = lyricsState.trackId ?: ""

                    // Active line index derived purely from playback position
                    val activeIdx = remember(lines, currentPositionMs) {
                        findActiveLyricIndex(lines, currentPositionMs)
                    }

                    // Fresh LazyListState per track so stale scrolls from previous tracks NEVER leak
                    val listState = remember(trackKey) { androidx.compose.foundation.lazy.LazyListState() }
                    var manualScrollHold by remember(trackKey) { mutableStateOf(false) }

                    // ONLY real user finger drags suspend auto-follow (fixes the isScrollInProgress bug!)
                    LaunchedEffect(listState, trackKey) {
                        listState.interactionSource.interactions.collect { interaction ->
                            if (interaction is DragInteraction.Start) {
                                manualScrollHold = true
                            }
                        }
                    }

                    // Auto-resume follow gently after 8 seconds of inactivity if user stopped dragging
                    LaunchedEffect(manualScrollHold, listState.isScrollInProgress, trackKey) {
                        if (manualScrollHold && !listState.isScrollInProgress) {
                            delay(8_000L)
                            manualScrollHold = false
                        }
                    }

                    // Playback-driven auto-scroll: fires ONLY when activeIdx changes (or follow resumes),
                    // NEVER continuously on every 250ms poll!
                    LaunchedEffect(trackKey, activeIdx, autoScrollEnabled, manualScrollHold) {
                        if (autoScrollEnabled && !manualScrollHold && activeIdx in lines.indices) {
                            val viewportH = listState.layoutInfo.viewportSize.height
                            val centerOffset = if (viewportH > 0) {
                                -(viewportH * 0.34f).toInt()
                            } else {
                                -140
                            }
                            if (animationsOn) {
                                listState.animateScrollToItem(
                                    index = activeIdx,
                                    scrollOffset = centerOffset
                                )
                            } else {
                                listState.scrollToItem(
                                    index = activeIdx,
                                    scrollOffset = centerOffset
                                )
                            }
                        }
                    }

                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 64.dp, bottom = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(
                            when (displayMode) {
                                LyricsDisplayMode.FLOW -> 18.dp
                                LyricsDisplayMode.KARAOKE -> 20.dp
                                LyricsDisplayMode.MINIMAL -> 12.dp
                            }
                        )
                    ) {
                        itemsIndexed(lines, key = { idx, line -> "${trackKey}_${line.timeMs}_$idx" }) { index, line ->
                            val isActive = index == activeIdx
                            val distance = if (activeIdx >= 0) kotlin.math.abs(index - activeIdx) else 1
                            FlowLyricLineItem(
                                line = line,
                                isActive = isActive,
                                isPast = activeIdx >= 0 && index < activeIdx,
                                distanceFromActive = distance,
                                currentPositionMs = currentPositionMs,
                                mode = displayMode,
                                highlightColor = lyricHighlight,
                                animationsEnabled = animationsOn,
                                onClick = {
                                    haptics.selection()
                                    manualScrollHold = false
                                    onSeekMs(line.timeMs)
                                }
                            )
                        }
                    }

                    // Floating "Follow Lyrics" pill when user manually explored
                    androidx.compose.animation.AnimatedVisibility(
                        visible = manualScrollHold && activeIdx >= 0,
                        enter = fadeIn() + slideInVertically { it / 2 },
                        exit = fadeOut() + slideOutVertically { it / 2 },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp)
                    ) {
                        val onAccent = remember(dynamicAccent) { contrastOnColor(dynamicAccent) }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = dynamicAccent,
                            shadowElevation = 6.dp,
                            modifier = Modifier.clickable {
                                haptics.light()
                                manualScrollHold = false
                                scope.launch {
                                    if (activeIdx in lines.indices) {
                                        val vh = listState.layoutInfo.viewportSize.height
                                        val offset = if (vh > 0) -(vh * 0.34f).toInt() else -140
                                        listState.animateScrollToItem(activeIdx, offset)
                                    }
                                }
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Default.MyLocation,
                                    contentDescription = null,
                                    tint = onAccent,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Follow Lyrics",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = onAccent
                                )
                            }
                        }
                    }
                }

                data != null && !data.plainLyrics.isNullOrBlank() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 12.dp)
                    ) {
                        Text(
                            text = data.plainLyrics,
                            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 28.sp),
                            color = onPanelPrimary.copy(alpha = 0.92f),
                            textAlign = if (displayMode == LyricsDisplayMode.MINIMAL) TextAlign.Start else TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = lyricsState.error ?: "No lyrics available for this track",
                            style = MaterialTheme.typography.bodyMedium,
                            color = onPanelSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                shape = RoundedCornerShape(999.dp),
                                onClick = {
                                    haptics.light()
                                    onRetry()
                                }
                            ) {
                                Icon(Icons.Default.Refresh, null, tint = onPanelPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry", color = onPanelPrimary)
                            }
                            OutlinedButton(
                                shape = RoundedCornerShape(999.dp),
                                onClick = {
                                    haptics.light()
                                    showProvidersSheet = true
                                }
                            ) {
                                Text("Providers", color = onPanelPrimary)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showProvidersSheet) {
        LyricsProvidersDialog(
            selectedPref = selectedProviderPref,
            checks = lyricsState.providerChecks,
            onSelectPref = { pref ->
                haptics.selection()
                showProvidersSheet = false
                onSelectProvider(pref)
            },
            onDismiss = { showProvidersSheet = false }
        )
    }
}

/**
 * Pure binary/linear lookup returning the active lyric index for [positionMs] (with a slight
 * 120ms visual anticipation offset so transitions feel synchronized with vocals).
 */
internal fun findActiveLyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    val adjusted = positionMs + 120L
    var idx = -1
    for (i in lines.indices) {
        if (adjusted >= lines[i].timeMs) idx = i else break
    }
    return idx
}

@Composable
private fun FlowLyricLineItem(
    line: LyricLine,
    isActive: Boolean,
    isPast: Boolean,
    distanceFromActive: Int,
    currentPositionMs: Long,
    mode: LyricsDisplayMode,
    highlightColor: Color,
    animationsEnabled: Boolean,
    onClick: () -> Unit
) {
    val targetAlpha = when (mode) {
        LyricsDisplayMode.MINIMAL -> if (isActive) 1f else if (isPast) 0.44f else 0.58f
        LyricsDisplayMode.FLOW, LyricsDisplayMode.KARAOKE -> when {
            isActive -> 1f
            distanceFromActive == 1 -> if (isPast) 0.42f else 0.58f
            distanceFromActive == 2 -> 0.28f
            else -> 0.16f
        }
    }
    val targetScale = when {
        mode == LyricsDisplayMode.MINIMAL || !animationsEnabled -> 1f
        isActive -> 1.045f
        else -> 0.96f
    }
    val targetLiftY = when {
        mode == LyricsDisplayMode.MINIMAL || !animationsEnabled -> 0f
        isActive -> -3f
        isPast -> -1f
        else -> 3f
    }
    val targetBlurDp = when {
        mode == LyricsDisplayMode.MINIMAL || !animationsEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> 0.dp
        isActive -> 0.dp
        distanceFromActive == 1 -> 0.5.dp
        else -> 1.6.dp
    }

    val animAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = if (!animationsEnabled || mode == LyricsDisplayMode.MINIMAL) 100 else 300),
        label = "lyricAlpha"
    )
    val animScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "lyricScale"
    )
    val animLiftY by animateFloatAsState(
        targetValue = targetLiftY,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "lyricLift"
    )
    val animBlur by animateDpAsState(
        targetValue = targetBlurDp,
        animationSpec = tween(durationMillis = 240),
        label = "lyricBlur"
    )

    val fontSize = when (mode) {
        LyricsDisplayMode.FLOW -> if (isActive) 24.sp else 19.sp
        LyricsDisplayMode.KARAOKE -> if (isActive) 25.sp else 19.sp
        LyricsDisplayMode.MINIMAL -> 17.sp
    }
    val lineHeight = when (mode) {
        LyricsDisplayMode.FLOW -> if (isActive) 33.sp else 27.sp
        LyricsDisplayMode.KARAOKE -> if (isActive) 34.sp else 27.sp
        LyricsDisplayMode.MINIMAL -> 25.sp
    }

    val themeColors = SonanceTheme.colors
    val baseColor by animateColorAsState(
        targetValue = when {
            isActive && mode == LyricsDisplayMode.MINIMAL -> highlightColor
            isActive -> themeColors.textPrimary
            else -> themeColors.textPrimary.copy(alpha = 0.82f)
        },
        animationSpec = tween(220),
        label = "lyricColor"
    )

    val blurMod = if (animBlur > 0.1.dp) Modifier.blur(animBlur) else Modifier

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(blurMod)
            .graphicsLayer {
                scaleX = animScale
                scaleY = animScale
                translationY = animLiftY
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
            }
            .alpha(animAlpha)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        if (isActive && line.hasWordSync && mode != LyricsDisplayMode.MINIMAL) {
            // Genuine word-synchronized progression (ONLY when genuine word timestamps exist)
            val annotated = buildAnnotatedString {
                line.words.forEach { word ->
                    val isWordActive = currentPositionMs in word.startMs..word.endMs
                    val isWordSung = currentPositionMs > word.endMs
                    val style = when {
                        isWordActive -> SpanStyle(
                            color = highlightColor,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = if (mode == LyricsDisplayMode.KARAOKE) 26.sp else fontSize
                        )
                        isWordSung -> SpanStyle(
                            color = themeColors.textPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        else -> SpanStyle(
                            color = themeColors.textPrimary.copy(alpha = 0.40f),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    withStyle(style) {
                        append(word.text)
                    }
                }
            }
            Text(
                text = annotated,
                fontSize = fontSize,
                lineHeight = lineHeight,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Text(
                text = line.text,
                fontSize = fontSize,
                lineHeight = lineHeight,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                color = baseColor,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Responsive, properly aligned Lyrics Providers dialog (fixes Part 4 column collisions & wrapping).
 */
@Composable
private fun LyricsProvidersDialog(
    selectedPref: LyricsProviderPref,
    checks: List<LyricsProviderCheck>,
    onSelectPref: (LyricsProviderPref) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = SonanceTheme.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .navigationBarsPadding()
                .heightIn(max = 580.dp),
            shape = RoundedCornerShape(26.dp),
            color = colors.surfaceElevated,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Lyrics Providers",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = colors.accent, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(Modifier.height(8.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Selection Mode",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary
                    )

                    LyricsProviderPref.entries.forEach { pref ->
                        val selected = pref == selectedPref
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) colors.accent.copy(alpha = 0.16f)
                                    else colors.surfaceMuted.copy(alpha = 0.48f)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (selected) colors.accent.copy(alpha = 0.45f) else Color.Transparent,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { onSelectPref(pref) }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = pref.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (selected) colors.accent else colors.textPrimary,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.weight(1f)
                            )
                            if (selected) {
                                Text(
                                    text = "Active",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colors.accent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(colors.accent.copy(alpha = 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    if (checks.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = colors.borderSubtle)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Provider Status (Current Track)",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textSecondary
                        )

                        checks.forEach { check ->
                            val (statusFg, statusBg, shortStatus) = when (check.status) {
                                LyricsProviderStatus.FOUND -> Triple(colors.success, colors.success.copy(alpha = 0.14f), "Found")
                                LyricsProviderStatus.LOADING -> Triple(colors.accent, colors.accent.copy(alpha = 0.14f), "Loading")
                                LyricsProviderStatus.RATE_LIMITED -> Triple(colors.danger, colors.danger.copy(alpha = 0.14f), "Rate limited")
                                LyricsProviderStatus.UNAVAILABLE -> Triple(colors.danger, colors.danger.copy(alpha = 0.12f), "Unavailable")
                                LyricsProviderStatus.AUTH_REQUIRED -> Triple(colors.textSecondary, colors.surfaceMuted, "Auth required")
                                LyricsProviderStatus.NOT_FOUND -> Triple(colors.textSecondary, colors.surfaceMuted, "Not found")
                                LyricsProviderStatus.NOT_CHECKED -> Triple(colors.textTertiary, colors.surfaceMuted.copy(alpha = 0.6f), "Not checked")
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surfaceBase.copy(alpha = 0.72f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // LEFT COLUMN: Provider name + wrapped description (never collides with status)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = check.displayName,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val subtitle = check.detail.ifBlank {
                                        when (check.status) {
                                            LyricsProviderStatus.AUTH_REQUIRED -> "Requires account/API token"
                                            LyricsProviderStatus.NOT_CHECKED -> "Skipped or not needed"
                                            LyricsProviderStatus.NOT_FOUND -> "No matching recording"
                                            else -> check.syncType?.label.orEmpty()
                                        }
                                    }
                                    if (subtitle.isNotBlank()) {
                                        Text(
                                            text = subtitle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textTertiary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                // RIGHT COLUMN: Clean right-aligned pill status badge
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = 78.dp, max = 114.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(statusBg)
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = shortStatus,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = statusFg,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
