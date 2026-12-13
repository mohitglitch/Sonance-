package com.pocketdev.sonance2.ui.screens

import android.media.MediaPlayer
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.data.AudioWaveformData
import com.pocketdev.sonance2.data.ExportedRingtoneResult
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.RingtoneAudioEngine
import com.pocketdev.sonance2.ui.components.FrostedButton
import com.pocketdev.sonance2.ui.components.FrostedCard
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun RingtoneEditorScreen(
    eligibleLocalTracks: List<MusicTrack>,
    initialTrack: MusicTrack?,
    onBack: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTrack by remember(initialTrack?.videoId) {
        mutableStateOf(initialTrack?.takeIf(RingtoneAudioEngine::isEligibleLocalTrack))
    }
    var waveform by remember { mutableStateOf<AudioWaveformData?>(null) }
    var isDecoding by remember { mutableStateOf(false) }
    var decodeError by remember { mutableStateOf<String?>(null) }

    var startFraction by remember { mutableFloatStateOf(0f) }
    var endFraction by remember { mutableFloatStateOf(1f) }
    var ringtoneTitle by remember { mutableStateOf("") }

    var isPreviewPlaying by remember { mutableStateOf(false) }
    var previewPosMs by remember { mutableLongStateOf(0L) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    var isExporting by remember { mutableStateOf(false) }
    var exportProgress by remember { mutableFloatStateOf(0f) }
    var exportedResult by remember { mutableStateOf<ExportedRingtoneResult?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }

    fun stopPreview() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        isPreviewPlaying = false
    }

    DisposableEffect(Unit) {
        onDispose { stopPreview() }
    }

    BackHandler {
        stopPreview()
        onBack()
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            stopPreview()
            selectedTrack = MusicTrack(
                videoId = "picked_${uri.hashCode()}",
                title = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Selected Audio",
                artist = "Local File",
                thumbnailUrl = "",
                streamPageUrl = "",
                localUri = uri.toString()
            )
        }
    }

    // Decode waveform whenever selectedTrack changes
    LaunchedEffect(selectedTrack?.localUri) {
        stopPreview()
        exportedResult = null
        exportError = null
        decodeError = null
        waveform = null

        val track = selectedTrack ?: return@LaunchedEffect
        ringtoneTitle = "${track.title} (Ringtone)"
        val uri = track.localUri ?: return@LaunchedEffect
        isDecoding = true
        val res = RingtoneAudioEngine.extractWaveform(context, uri)
        isDecoding = false
        res.onSuccess { data ->
            waveform = data
            startFraction = 0f
            // Default to first 30 seconds or full clip if shorter
            val defaultEnd = if (data.durationMs > 30_000L) {
                (30_000f / data.durationMs.toFloat()).coerceIn(0.1f, 1f)
            } else 1f
            endFraction = defaultEnd
            previewPosMs = 0L
        }.onFailure { err ->
            decodeError = err.message ?: "Could not decode local audio file."
        }
    }

    val durationMs = waveform?.durationMs ?: 0L
    val startMs = (startFraction * durationMs).toLong().coerceIn(0L, durationMs)
    val endMs = (endFraction * durationMs).toLong().coerceIn((startMs + 1_000L).coerceAtMost(durationMs), durationMs)
    val selectedDurationMs = (endMs - startMs).coerceAtLeast(0L)

    // Preview loop watchdog
    LaunchedEffect(isPreviewPlaying, startMs, endMs) {
        while (isPreviewPlaying) {
            val mp = mediaPlayer
            if (mp == null || !mp.isPlaying) {
                isPreviewPlaying = false
                break
            }
            val pos = mp.currentPosition.toLong()
            previewPosMs = pos
            if (pos >= endMs) {
                mp.seekTo(startMs.toInt())
                previewPosMs = startMs
            }
            delay(80)
        }
    }

    fun togglePreview() {
        val track = selectedTrack ?: return
        val uriStr = track.localUri ?: return
        if (isPreviewPlaying) {
            stopPreview()
            return
        }
        try {
            stopPreview()
            val mp = MediaPlayer()
            val uri = Uri.parse(uriStr)
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                mp.setDataSource(uri.path)
            } else {
                mp.setDataSource(context, uri)
            }
            mp.prepare()
            mp.seekTo(startMs.toInt())
            mp.start()
            mediaPlayer = mp
            previewPosMs = startMs
            isPreviewPlaying = true
        } catch (e: Exception) {
            Toast.makeText(context, "Preview failed: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
            stopPreview()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                haptics.light()
                stopPreview()
                onBack()
            }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Ringtone Editor", style = MaterialTheme.typography.headlineMedium, color = colors.textPrimary)
                Text(
                    text = "Trim eligible local audio files & export as Android ringtones",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            IconButton(onClick = { filePicker.launch(arrayOf("audio/*")) }) {
                Icon(Icons.Default.FolderOpen, contentDescription = "Pick audio file", tint = colors.accent)
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Policy Clarity Banner
            item {
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 16.dp) {
                    Text(
                        text = "Only local audio files on your device or permitted offline downloads can be trimmed. Protected YouTube/Spotify streams cannot be edited. Your original file is always preserved.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Editor Workspace when a track is chosen
            if (selectedTrack != null) {
                item {
                    FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, elevated = true) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = selectedTrack!!.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = selectedTrack!!.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }
                                TextButton(onClick = {
                                    stopPreview()
                                    selectedTrack = null
                                }) {
                                    Text("Change", color = colors.accent)
                                }
                            }

                            when {
                                isDecoding -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(vertical = 20.dp)
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = colors.accent)
                                        Text("Decoding audio waveform...", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                                    }
                                }
                                decodeError != null -> {
                                    Text(decodeError!!, style = MaterialTheme.typography.bodySmall, color = colors.danger)
                                }
                                waveform != null -> {
                                    // Visual Interactive Waveform + Draggable Start/End Handles
                                    WaveformTrimmerCanvas(
                                        peaks = waveform!!.peaks,
                                        startFraction = startFraction,
                                        endFraction = endFraction,
                                        playheadFraction = if (durationMs > 0L) (previewPosMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                                        isPlaying = isPreviewPlaying,
                                        onStartChanged = { next ->
                                            val minGap = if (durationMs > 0L) (1_000f / durationMs).coerceAtMost(0.2f) else 0.05f
                                            startFraction = next.coerceIn(0f, (endFraction - minGap).coerceAtLeast(0f))
                                        },
                                        onEndChanged = { next ->
                                            val minGap = if (durationMs > 0L) (1_000f / durationMs).coerceAtMost(0.2f) else 0.05f
                                            endFraction = next.coerceIn((startFraction + minGap).coerceAtMost(1f), 1f)
                                        }
                                    )

                                    // Time Readouts
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Start: ${formatRingtoneMs(startMs)}", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                                        Text(
                                            text = "Selected: ${formatRingtoneMs(selectedDurationMs)}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.accent,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text("End: ${formatRingtoneMs(endMs)}", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                                    }

                                    // Fine Trim Nudge Controls (±0.5s)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            OutlinedButton(
                                                onClick = {
                                                    if (durationMs > 0L) {
                                                        startFraction = ((startMs - 500L).coerceAtLeast(0L)).toFloat() / durationMs
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                            ) { Text("Start -0.5s", style = MaterialTheme.typography.labelSmall) }
                                            OutlinedButton(
                                                onClick = {
                                                    if (durationMs > 0L) {
                                                        startFraction = ((startMs + 500L).coerceAtMost(endMs - 1_000L)).toFloat() / durationMs
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                            ) { Text("+0.5s", style = MaterialTheme.typography.labelSmall) }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            OutlinedButton(
                                                onClick = {
                                                    if (durationMs > 0L) {
                                                        endFraction = ((endMs - 500L).coerceAtLeast(startMs + 1_000L)).toFloat() / durationMs
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                            ) { Text("End -0.5s", style = MaterialTheme.typography.labelSmall) }
                                            OutlinedButton(
                                                onClick = {
                                                    if (durationMs > 0L) {
                                                        endFraction = ((endMs + 500L).coerceAtMost(durationMs)).toFloat() / durationMs
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                            ) { Text("+0.5s", style = MaterialTheme.typography.labelSmall) }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = ringtoneTitle,
                                        onValueChange = { ringtoneTitle = it },
                                        label = { Text("Exported ringtone name") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        FrostedButton(
                                            onClick = ::togglePreview,
                                            primary = false,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = if (isPreviewPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                tint = colors.accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (isPreviewPlaying) "Stop Preview" else "Preview", color = colors.textPrimary)
                                        }

                                        FrostedButton(
                                            onClick = {
                                                stopPreview()
                                                exportError = null
                                                exportedResult = null
                                                isExporting = true
                                                exportProgress = 0f
                                                scope.launch {
                                                    val res = RingtoneAudioEngine.exportTrimmedRingtone(
                                                        context = context,
                                                        localUriString = selectedTrack!!.localUri!!,
                                                        outputTitle = ringtoneTitle,
                                                        startMs = startMs,
                                                        endMs = endMs,
                                                        onProgress = { p -> exportProgress = p }
                                                    )
                                                    isExporting = false
                                                    res.onSuccess { exp ->
                                                        exportedResult = exp
                                                        haptics.success()
                                                        Toast.makeText(context, "Exported \"${exp.displayName}\" to Ringtones", Toast.LENGTH_LONG).show()
                                                    }.onFailure { err ->
                                                        exportError = err.message ?: "Export failed"
                                                        haptics.error()
                                                    }
                                                }
                                            },
                                            enabled = !isExporting && selectedDurationMs >= 1_000L,
                                            primary = true,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.SaveAlt, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (isExporting) "Exporting..." else "Export", color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                                        }
                                    }

                                    if (isExporting) {
                                        LinearProgressIndicator(
                                            progress = { exportProgress },
                                            modifier = Modifier.fillMaxWidth(),
                                            color = colors.accent
                                        )
                                    }

                                    exportError?.let { err ->
                                        Text(err, style = MaterialTheme.typography.bodySmall, color = colors.danger)
                                    }

                                    exportedResult?.let { result ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(colors.success.copy(alpha = 0.12f))
                                                .padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Icon(Icons.Default.CheckCircle, null, tint = colors.success, modifier = Modifier.size(18.dp))
                                                Text(
                                                    text = "Verified playable: \"${result.displayName}\" (${formatRingtoneMs(result.durationMs)}, ${result.fileSizeBytes / 1024} KB)",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = colors.success
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    try {
                                                        stopPreview()
                                                        val mp = MediaPlayer()
                                                        mp.setDataSource(context, result.mediaStoreUri)
                                                        mp.prepare()
                                                        mp.start()
                                                        mediaPlayer = mp
                                                        isPreviewPlaying = true
                                                    } catch (e: Exception) {
                                                        Toast.makeText(context, "Could not play exported file: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Play Exported Ringtone")
                                            }
                                            val canWrite = RingtoneAudioEngine.canWriteSystemSettings(context)
                                            if (!canWrite) {
                                                Text(
                                                    text = "To set this file as your default ringtone directly, Android requires the \"Modify System Settings\" permission.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = colors.textSecondary
                                                )
                                            }
                                            FrostedButton(
                                                onClick = {
                                                    if (!RingtoneAudioEngine.canWriteSystemSettings(context)) {
                                                        context.startActivity(RingtoneAudioEngine.buildWriteSettingsPermissionIntent(context))
                                                    } else {
                                                        RingtoneAudioEngine.setAsDefaultRingtone(context, result.mediaStoreUri)
                                                            .onSuccess {
                                                                haptics.success()
                                                                Toast.makeText(context, "Set as default ringtone!", Toast.LENGTH_LONG).show()
                                                            }
                                                            .onFailure { err ->
                                                                haptics.error()
                                                                Toast.makeText(context, err.localizedMessage ?: "Failed to set ringtone", Toast.LENGTH_LONG).show()
                                                            }
                                                    }
                                                },
                                                primary = true,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Icon(Icons.Default.NotificationsActive, null, tint = colors.onAccent, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = if (canWrite) "Set as Default Ringtone" else "Grant Permission to Set Ringtone",
                                                    color = colors.onAccent,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Track Selector when no track chosen yet
                item {
                    FrostedButton(
                        onClick = { filePicker.launch(arrayOf("audio/*")) },
                        primary = true,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.FolderOpen, null, tint = colors.onAccent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Pick Audio File from Device", color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (eligibleLocalTracks.isNotEmpty()) {
                    item {
                        Text(
                            text = "Eligible Local Audio Tracks (${eligibleLocalTracks.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary
                        )
                    }
                    items(eligibleLocalTracks.take(40), key = { it.videoId }) { track ->
                        FrostedCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    haptics.selection()
                                    selectedTrack = track
                                },
                            cornerRadius = 14.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.MusicNote, null, tint = colors.accent, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.title, style = MaterialTheme.typography.titleSmall, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${track.artist} • ${track.duration}", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(Icons.Default.ContentCut, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WaveformTrimmerCanvas(
    peaks: List<Float>,
    startFraction: Float,
    endFraction: Float,
    playheadFraction: Float,
    isPlaying: Boolean,
    onStartChanged: (Float) -> Unit,
    onEndChanged: (Float) -> Unit
) {
    val colors = SonanceTheme.colors
    var draggingHandle by remember { mutableStateOf<Int?>(null) } // 0 = start, 1 = end

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(116.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceMuted)
            .pointerInput(startFraction, endFraction) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        val distStart = kotlin.math.abs(frac - startFraction)
                        val distEnd = kotlin.math.abs(frac - endFraction)
                        draggingHandle = if (distStart <= distEnd) 0 else 1
                    },
                    onDragEnd = { draggingHandle = null },
                    onDragCancel = { draggingHandle = null },
                    onHorizontalDrag = { change, _ ->
                        val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        when (draggingHandle) {
                            0 -> onStartChanged(frac)
                            1 -> onEndChanged(frac)
                        }
                    }
                )
            }
            .padding(horizontal = 8.dp, vertical = 10.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val startX = startFraction * w
            val endX = endFraction * w

            // Selected region tint
            drawRect(
                color = colors.accent.copy(alpha = 0.14f),
                topLeft = Offset(startX, 0f),
                size = Size((endX - startX).coerceAtLeast(0f), h)
            )

            // Waveform bars
            if (peaks.isNotEmpty()) {
                val step = w / peaks.size.toFloat()
                val barW = (step * 0.62f).coerceAtLeast(2f)
                peaks.forEachIndexed { idx, amp ->
                    val x = idx * step + (step - barW) / 2f
                    val frac = idx.toFloat() / peaks.size.toFloat()
                    val inRange = frac in startFraction..endFraction
                    val barH = (amp * h * 0.86f).coerceAtLeast(6f)
                    val top = (h - barH) / 2f
                    drawRoundRect(
                        color = if (inRange) colors.accent else colors.textTertiary.copy(alpha = 0.35f),
                        topLeft = Offset(x, top),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }

            // Playhead line
            if (isPlaying) {
                val px = playheadFraction * w
                drawLine(
                    color = colors.textPrimary,
                    start = Offset(px, 0f),
                    end = Offset(px, h),
                    strokeWidth = 3f
                )
            }

            // Start handle bar + knob
            drawLine(colors.accent, Offset(startX, 0f), Offset(startX, h), strokeWidth = 6f)
            drawCircle(colors.accent, radius = 12f, center = Offset(startX, 14f))

            // End handle bar + knob
            drawLine(colors.accent, Offset(endX, 0f), Offset(endX, h), strokeWidth = 6f)
            drawCircle(colors.accent, radius = 12f, center = Offset(endX, h - 14f))
        }
    }
}

private fun formatRingtoneMs(ms: Long): String {
    val totalTenths = (ms / 100L).coerceAtLeast(0L)
    val mins = totalTenths / 600L
    val secs = (totalTenths % 600L) / 10L
    val tenths = totalTenths % 10L
    return "$mins:${secs.toString().padStart(2, '0')}.$tenths"
}
