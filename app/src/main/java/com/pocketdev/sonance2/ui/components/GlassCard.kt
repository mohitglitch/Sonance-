package com.pocketdev.sonance2.ui.components

import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics

/**
 * Soft, diffused atmospheric backdrop behind Frosted Glass panels.
 * Adapts cleanly to Light Mode, Dark Mode, custom accent color, and animation settings.
 */
@Composable
fun FrostedGlassBackdrop(
    modifier: Modifier = Modifier
) {
    val colors = SonanceTheme.colors
    val drift = if (colors.animationsEnabled) {
        val transition = rememberInfiniteTransition(label = "frostedAmbient")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 26000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "frostedDrift"
        )
        animated
    } else {
        0.35f
    }

    val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(120.dp)
    } else {
        Modifier
    }

    val primaryGlowAlpha = when {
        colors.isAmoled -> 0.0f
        colors.isDark -> 0.055f
        else -> 0.085f
    }
    val secondaryGlowAlpha = when {
        colors.isAmoled -> 0.0f
        colors.isDark -> 0.035f
        else -> 0.055f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                if (colors.isAmoled) {
                    Brush.verticalGradient(listOf(Color.Black, Color.Black))
                } else {
                    Brush.verticalGradient(
                        colors = listOf(
                            colors.backgroundTop,
                            colors.backgroundMid,
                            colors.backgroundBottom
                        )
                    )
                }
            )
    ) {
        if (!colors.isAmoled) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .then(blurModifier)
            ) {
                val w = size.width
                val h = size.height

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.accent.copy(alpha = primaryGlowAlpha),
                            Color.Transparent
                        ),
                        center = Offset(w * (0.20f + 0.06f * drift), h * (0.14f + 0.04f * drift)),
                        radius = w * 0.78f
                    ),
                    radius = w * 0.78f,
                    center = Offset(w * (0.20f + 0.06f * drift), h * (0.14f + 0.04f * drift))
                )

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.accentSoft.copy(alpha = secondaryGlowAlpha),
                            Color.Transparent
                        ),
                        center = Offset(w * (0.84f - 0.06f * drift), h * (0.50f + 0.04f * drift)),
                        radius = w * 0.72f
                    ),
                    radius = w * 0.72f,
                    center = Offset(w * (0.84f - 0.06f * drift), h * (0.50f + 0.04f * drift))
                )

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            colors.accent.copy(alpha = secondaryGlowAlpha * 0.85f),
                            Color.Transparent
                        ),
                        center = Offset(w * (0.35f + 0.05f * drift), h * 0.86f),
                        radius = w * 0.68f
                    ),
                    radius = w * 0.68f,
                    center = Offset(w * (0.35f + 0.05f * drift), h * 0.86f)
                )
            }
        }
    }
}

/**
 * Clean, authentic matte Frosted Glass surface modifier.
 * Uses higher-opacity matte surfaces, soft diffusion, and restrained hairline borders
 * for clear visual hierarchy — with zero glossy gradients, inner highlights, bevels, or edge glow.
 */
fun Modifier.frostedGlassSurface(
    shape: Shape,
    tintColor: Color? = null,
    tintStrength: Float = 0.05f,
    elevated: Boolean = false,
    selected: Boolean = false,
    elevation: Dp = 2.dp
): Modifier = composed {
    val colors = SonanceTheme.colors
    val intensity = colors.frostedIntensity.coerceIn(0.35f, 1.0f)
    val effectiveTint = tintColor ?: colors.accent

    val baseFillAlpha = when {
        colors.isAmoled -> if (elevated) 0.96f else 0.93f
        colors.isDark -> {
            val minA = if (elevated) 0.88f else 0.83f
            val maxA = if (elevated) 0.97f else 0.94f
            minA + (maxA - minA) * intensity
        }
        else -> {
            val minA = if (elevated) 0.84f else 0.79f
            val maxA = if (elevated) 0.96f else 0.93f
            minA + (maxA - minA) * intensity
        }
    }

    val surfaceSource = if (elevated) colors.surfaceElevated else colors.surfaceBase
    val tintedBase = lerp(
        surfaceSource,
        effectiveTint,
        if (selected) (tintStrength * 1.4f).coerceAtMost(0.11f) else tintStrength.coerceAtMost(0.05f)
    )

    val borderColor = when {
        selected -> effectiveTint.copy(alpha = if (colors.isDark) 0.34f else 0.30f)
        colors.isAmoled -> Color.White.copy(alpha = 0.11f)
        colors.isDark -> Color.White.copy(alpha = 0.07f + 0.03f * intensity)
        else -> Color(0xFF0F172A).copy(alpha = 0.08f + 0.03f * intensity)
    }

    val resolvedElevation = if (colors.isDark) 0.dp else elevation.coerceAtMost(2.dp)

    val baseModifier = if (resolvedElevation > 0.dp) {
        this.shadow(
            elevation = resolvedElevation,
            shape = shape,
            ambientColor = colors.shadowColor,
            spotColor = colors.shadowColor
        )
    } else {
        this
    }

    baseModifier
        .clip(shape)
        .background(tintedBase.copy(alpha = baseFillAlpha))
        .border(
            width = if (selected) 1.dp else 0.75.dp,
            color = borderColor,
            shape = shape
        )
}

@Composable
fun FrostedCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    tintColor: Color? = null,
    tintStrength: Float = 0.04f,
    elevated: Boolean = false,
    selected: Boolean = false,
    elevation: Dp = 4.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier.frostedGlassSurface(
            shape = shape,
            tintColor = tintColor,
            tintStrength = tintStrength,
            elevated = elevated,
            selected = selected,
            elevation = elevation
        ),
        content = content
    )
}

@Composable
fun FrostedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    cornerRadius: Dp = 14.dp,
    tintColor: Color? = null,
    content: @Composable RowScope.() -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && colors.animationsEnabled) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
        label = "frostedBtnScale"
    )
    val shape = RoundedCornerShape(cornerRadius)
    val accent = tintColor ?: colors.accent

    val surfaceMod = if (primary) {
        val fill = if (enabled) accent else accent.copy(alpha = 0.4f)
        val btnElevation = if (!colors.isDark && enabled) 1.dp else 0.dp
        val base = if (btnElevation > 0.dp) {
            Modifier.shadow(
                elevation = btnElevation,
                shape = shape,
                ambientColor = colors.shadowColor,
                spotColor = colors.shadowColor
            )
        } else {
            Modifier
        }
        base
            .clip(shape)
            .background(fill)
    } else {
        Modifier.frostedGlassSurface(
            shape = shape,
            tintColor = accent,
            tintStrength = if (enabled) 0.06f else 0.02f,
            elevated = false,
            elevation = 0.dp
        )
    }

    Row(
        modifier = modifier
            .scale(scale)
            .then(surfaceMod)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = {
                    haptics.light()
                    onClick()
                }
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/**
 * Renders track or playlist artwork with a guaranteed fallback icon behind [AsyncImage]
 * so missing local MediaStore album art never displays an empty box.
 */
@Composable
fun TrackArtwork(
    imageUrl: String?,
    contentDescription: String?,
    fallbackIcon: ImageVector,
    modifier: Modifier = Modifier,
    iconTint: Color? = null,
    iconSize: Dp = 22.dp,
    crossfade: Boolean = true
) {
    val colors = SonanceTheme.colors
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = fallbackIcon,
            contentDescription = null,
            tint = iconTint ?: colors.textSecondary,
            modifier = Modifier.size(iconSize)
        )
        if (!imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(imageUrl)
                    .crossfade(crossfade && colors.animationsEnabled)
                    .build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
