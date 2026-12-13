package com.pocketdev.sonance2.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.ui.theme.SonanceTheme

@Composable
fun SkeletonBox(
    modifier: Modifier = Modifier,
    width: Dp = 100.dp,
    height: Dp = 20.dp,
    cornerRadius: Dp = 8.dp,
    brush: Brush? = null
) {
    val activeBrush = brush ?: rememberShimmerBrush()
    val sizeModifier = if (width > 0.dp) {
        modifier.width(width).height(height)
    } else {
        modifier.height(height)
    }

    Box(
        modifier = sizeModifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(activeBrush)
    )
}

@Composable
private fun rememberShimmerBrush(): Brush {
    val colors = SonanceTheme.colors
    if (!colors.animationsEnabled) {
        return Brush.linearGradient(listOf(colors.shimmerBase, colors.shimmerBase))
    }
    val infiniteTransition = rememberInfiniteTransition(label = "shimmer")
    val shimmerTranslate by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerTranslate"
    )
    return Brush.linearGradient(
        colors = listOf(colors.shimmerBase, colors.shimmerHighlight, colors.shimmerBase),
        start = Offset(shimmerTranslate - 300f, 0f),
        end = Offset(shimmerTranslate, 0f)
    )
}

@Composable
fun SkeletonTrackCard(
    modifier: Modifier = Modifier,
    brush: Brush? = null
) {
    val activeBrush = brush ?: rememberShimmerBrush()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .frostedGlassSurface(
                shape = RoundedCornerShape(16.dp),
                elevation = 2.dp
            )
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SkeletonBox(width = 52.dp, height = 52.dp, cornerRadius = 12.dp, brush = activeBrush)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            SkeletonBox(modifier = Modifier.fillMaxWidth(0.72f), width = 0.dp, height = 14.dp, cornerRadius = 6.dp, brush = activeBrush)
            Spacer(modifier = Modifier.height(8.dp))
            SkeletonBox(modifier = Modifier.fillMaxWidth(0.42f), width = 0.dp, height = 12.dp, cornerRadius = 6.dp, brush = activeBrush)
        }
        Spacer(modifier = Modifier.width(12.dp))
        SkeletonBox(width = 36.dp, height = 12.dp, cornerRadius = 6.dp, brush = activeBrush)
    }
}

@Composable
fun SkeletonTrackList(
    count: Int,
    modifier: Modifier = Modifier
) {
    val sharedBrush = rememberShimmerBrush()
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat(count) {
            SkeletonTrackCard(brush = sharedBrush)
        }
    }
}
