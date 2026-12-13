package com.pocketdev.sonance2.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.data.AppSettings
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.ui.theme.contrastOnColor
import com.pocketdev.sonance2.util.LocalHaptics
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccentColorWheelSheet(
    initialColorArgb: Int,
    onApplyColor: (Int) -> Unit,
    onResetDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current

    val initialHsv = remember(initialColorArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColorArgb, it) }
    }

    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember { mutableFloatStateOf(initialHsv[1]) }
    var value by remember { mutableFloatStateOf(initialHsv[2].coerceAtLeast(0.15f)) }

    val previewArgb = remember(hue, saturation, value) {
        AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value))
    }
    val previewColor = remember(previewArgb) { Color(previewArgb) }
    val onPreviewColor = remember(previewColor) { contrastOnColor(previewColor) }

    val r = (previewArgb shr 16) and 0xFF
    val g = (previewArgb shr 8) and 0xFF
    val b = previewArgb and 0xFF

    var hexInput by remember(previewArgb) {
        mutableStateOf(String.format("#%06X", previewArgb and 0xFFFFFF))
    }
    var hexError by remember { mutableStateOf(false) }

    fun setFromRgb(newR: Int, newG: Int, newB: Int) {
        val hsv = FloatArray(3)
        AndroidColor.RGBToHSV(
            newR.coerceIn(0, 255),
            newG.coerceIn(0, 255),
            newB.coerceIn(0, 255),
            hsv
        )
        hue = hsv[0]
        saturation = hsv[1]
        value = hsv[2].coerceAtLeast(0.05f)
        hexError = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated.copy(alpha = 0.98f),
        contentColor = colors.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Custom Accent Color",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Pick any color across the full spectrum",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
                TextButton(
                    onClick = {
                        haptics.medium()
                        val defHsv = FloatArray(3).also {
                            AndroidColor.colorToHSV(AppSettings.DEFAULT_ACCENT_COLOR_ARGB, it)
                        }
                        hue = defHsv[0]
                        saturation = defHsv[1]
                        value = defHsv[2]
                        hexError = false
                        onResetDefault()
                    }
                ) {
                    Icon(Icons.Default.RestartAlt, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Default", color = colors.accent)
                }
            }

            // Live UI Preview Card before applying
            FrostedCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                tintColor = previewColor,
                tintStrength = 0.08f,
                selected = true,
                elevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(previewColor.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = previewColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Live Accent Preview",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "${String.format("#%06X", previewArgb and 0xFFFFFF)} • RGB($r, $g, $b)",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { 0.68f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = previewColor,
                            trackColor = colors.surfaceMuted
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(previewColor)
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "Active",
                            style = MaterialTheme.typography.labelLarge,
                            color = onPreviewColor
                        )
                    }
                }
            }

            // Full-Spectrum Interactive Color Wheel
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                ColorWheelCanvas(
                    hue = hue,
                    saturation = saturation,
                    value = value,
                    onHueSaturationChanged = { newHue, newSat ->
                        hue = newHue
                        saturation = newSat
                        hexError = false
                    },
                    modifier = Modifier.size(220.dp)
                )
            }

            // Brightness / Value Slider
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Brightness",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "${(value * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
                Slider(
                    value = value,
                    onValueChange = {
                        value = it
                        hexError = false
                    },
                    valueRange = 0.12f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = previewColor,
                        activeTrackColor = previewColor,
                        inactiveTrackColor = colors.surfaceMuted
                    )
                )
            }

            // HEX Manual Entry + Swatch
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(previewColor)
                        .border(1.5.dp, colors.borderMedium, CircleShape)
                )
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        val cleaned = raw.uppercase().take(7)
                        hexInput = cleaned
                        val normalized = if (cleaned.startsWith("#")) cleaned else "#$cleaned"
                        if (normalized.matches(Regex("^#[0-9A-F]{6}$"))) {
                            try {
                                val parsed = AndroidColor.parseColor(normalized)
                                val hsv = FloatArray(3)
                                AndroidColor.colorToHSV(parsed, hsv)
                                hue = hsv[0]
                                saturation = hsv[1]
                                value = hsv[2].coerceAtLeast(0.05f)
                                hexError = false
                            } catch (_: Exception) {
                                hexError = true
                            }
                        } else {
                            hexError = normalized.length >= 7
                        }
                    },
                    label = { Text("HEX Color") },
                    placeholder = { Text("#5C89D6") },
                    isError = hexError,
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        focusedBorderColor = previewColor,
                        unfocusedBorderColor = colors.borderMedium,
                        focusedLabelColor = previewColor,
                        unfocusedLabelColor = colors.textSecondary,
                        cursorColor = previewColor
                    )
                )
            }

            // RGB Fine-Tuning Sliders
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RgbChannelSlider(
                    label = "R",
                    channelValue = r,
                    trackColor = Color(0xFFE05A67),
                    onValueChange = { setFromRgb(it, g, b) }
                )
                RgbChannelSlider(
                    label = "G",
                    channelValue = g,
                    trackColor = Color(0xFF3FB984),
                    onValueChange = { setFromRgb(r, it, b) }
                )
                RgbChannelSlider(
                    label = "B",
                    channelValue = b,
                    trackColor = Color(0xFF5C89D6),
                    onValueChange = { setFromRgb(r, g, it) }
                )
            }

            // Apply / Cancel Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FrostedButton(
                    onClick = onDismiss,
                    primary = false,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel", color = colors.textPrimary, fontWeight = FontWeight.Medium)
                }
                FrostedButton(
                    onClick = {
                        haptics.medium()
                        onApplyColor(previewColor.toArgb())
                    },
                    primary = true,
                    tintColor = previewColor,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Check, null, tint = onPreviewColor, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Apply Color", color = onPreviewColor, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ColorWheelCanvas(
    hue: Float,
    saturation: Float,
    value: Float,
    onHueSaturationChanged: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val hueStops = remember(value) {
        listOf(
            Color.hsv(0f, 1f, value),
            Color.hsv(60f, 1f, value),
            Color.hsv(120f, 1f, value),
            Color.hsv(180f, 1f, value),
            Color.hsv(240f, 1f, value),
            Color.hsv(300f, 1f, value),
            Color.hsv(360f, 1f, value)
        )
    }
    val centerColor = remember(value) { Color.hsv(0f, 0f, value) }

    fun updateFromOffset(offset: Offset, width: Float, height: Float) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(cx, cy).coerceAtLeast(1f)
        val dx = offset.x - cx
        val dy = offset.y - cy
        val dist = hypot(dx, dy).coerceAtMost(radius)
        val sat = (dist / radius).coerceIn(0f, 1f)
        var angleDeg = (atan2(dy, dx) * (180f / PI.toFloat()))
        if (angleDeg < 0f) angleDeg += 360f
        onHueSaturationChanged(angleDeg, sat)
    }

    Canvas(
        modifier = modifier
            .clip(CircleShape)
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    updateFromOffset(pos, size.width.toFloat(), size.height.toFloat())
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    updateFromOffset(change.position, size.width.toFloat(), size.height.toFloat())
                }
            }
    ) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)

        drawCircle(
            brush = Brush.sweepGradient(colors = hueStops, center = center),
            radius = radius,
            center = center
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(centerColor, centerColor.copy(alpha = 0f)),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )

        val angleRad = (hue * PI / 180.0).toFloat()
        val thumbDist = saturation * radius
        val thumbOffset = Offset(
            x = center.x + cos(angleRad) * thumbDist,
            y = center.y + sin(angleRad) * thumbDist
        )
        val selectedColor = Color.hsv(hue, saturation, value)
        drawCircle(
            color = Color.White,
            radius = 12.dp.toPx(),
            center = thumbOffset
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.45f),
            radius = 12.dp.toPx(),
            center = thumbOffset,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
        )
        drawCircle(
            color = selectedColor,
            radius = 8.5.dp.toPx(),
            center = thumbOffset
        )
    }
}

@Composable
private fun RgbChannelSlider(
    label: String,
    channelValue: Int,
    trackColor: Color,
    onValueChange: (Int) -> Unit
) {
    val colors = SonanceTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textSecondary,
            modifier = Modifier.width(16.dp)
        )
        Slider(
            value = channelValue.toFloat(),
            onValueChange = { onValueChange(it.roundToInt()) },
            valueRange = 0f..255f,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = trackColor,
                activeTrackColor = trackColor,
                inactiveTrackColor = colors.surfaceMuted
            )
        )
        Text(
            text = channelValue.toString().padStart(3, ' '),
            style = MaterialTheme.typography.bodySmall,
            color = colors.textPrimary,
            modifier = Modifier.width(30.dp)
        )
    }
}
