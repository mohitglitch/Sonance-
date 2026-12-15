package com.pocketdev.sonance2.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.ui.theme.SonanceMotion
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics

/**
 * Shared spacing, pill geometry, and inset tokens for consistent responsive alignment across Sonance.
 */
object SonanceLayoutTokens {
    val ScreenHorizontalPadding: Dp = 20.dp
    val CardCornerRadius: Dp = 20.dp
    val PillShape = RoundedCornerShape(999.dp)
    val NavBarHeight: Dp = 54.dp
    val HeaderActionButtonSize: Dp = 40.dp
    val HeaderActionIconSize: Dp = 18.dp
    val SectionSpacing: Dp = 22.dp

    /**
     * Responsive top + bottom padding for scrollable main-tab screens that sit beneath the
     * floating MiniPlayer and floating Bottom Nav Bar.
     */
    @Composable
    fun mainTabContentPadding(
        horizontal: Dp = 0.dp,
        extraTop: Dp = 12.dp,
        extraBottom: Dp = 176.dp
    ): PaddingValues {
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        return PaddingValues(
            start = horizontal,
            end = horizontal,
            top = statusTop + extraTop,
            bottom = navBottom + extraBottom
        )
    }
}

/**
 * Reusable capsule-shaped segmented control whose active indicator physically glides between
 * options using a continuous spring animation.
 *
 * - Handles rapid taps without losing selection sync.
 * - Adapts cleanly to screen resizing and orientation changes via [BoxWithConstraints].
 * - Indicator layer is strictly non-interactive so it never blocks neighboring items.
 */
@Composable
fun <T> GlidingPillSegmentedControl(
    options: List<T>,
    selectedIndex: Int,
    onSelect: (Int, T) -> Unit,
    labelProvider: (T) -> String,
    modifier: Modifier = Modifier,
    iconProvider: ((T) -> ImageVector)? = null,
    accentColor: Color = SonanceTheme.colors.accent,
    height: Dp = 40.dp,
    containerColor: Color? = null
) {
    if (options.isEmpty()) return
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val safeSelectedIndex = selectedIndex.coerceIn(0, options.lastIndex)
    val pillShape = SonanceLayoutTokens.PillShape

    val activeAccent by animateColorAsState(
        targetValue = accentColor,
        animationSpec = tween(durationMillis = if (colors.animationsEnabled) 240 else 0),
        label = "glidingSegAccent"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (containerColor != null) {
                    Modifier
                        .clip(pillShape)
                        .background(containerColor)
                } else {
                    Modifier.frostedGlassSurface(
                        shape = pillShape,
                        elevated = false,
                        elevation = 2.dp
                    )
                }
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .padding(4.dp)
    ) {
        val segmentWidth = maxWidth / options.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * safeSelectedIndex,
            animationSpec = if (colors.animationsEnabled) {
                spring(
                    dampingRatio = 0.76f,
                    stiffness = Spring.StiffnessMedium
                )
            } else {
                snap()
            },
            label = "glidingSegOffset"
        )

        // Continuously gliding Liquid Glass lens pill behind the active segment
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .height(height)
                .liquidGlassLensPill(
                    accent = activeAccent,
                    isDark = colors.isDark,
                    liquidGlassEnabled = colors.liquidGlassEnabled
                )
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, option ->
                val selected = index == safeSelectedIndex
                val contentColor by animateColorAsState(
                    targetValue = if (selected) activeAccent else colors.textSecondary,
                    animationSpec = tween(durationMillis = if (colors.animationsEnabled) 180 else 0),
                    label = "glidingSegColor_$index"
                )
                val scale by animateFloatAsState(
                    targetValue = if (selected) 1.0f else 0.97f,
                    animationSpec = if (colors.animationsEnabled) {
                        spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)
                    } else {
                        snap()
                    },
                    label = "glidingSegScale_$index"
                )
                val interactionSource = remember(index) { MutableInteractionSource() }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(pillShape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) {
                            if (index != safeSelectedIndex) {
                                haptics.selection()
                                onSelect(index, option)
                            }
                        }
                        .scale(scale)
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val icon = iconProvider?.invoke(option)
                    if (icon != null) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        text = labelProvider(option),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
