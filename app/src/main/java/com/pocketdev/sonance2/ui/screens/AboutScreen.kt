package com.pocketdev.sonance2.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketdev.sonance2.R
import com.pocketdev.sonance2.data.SonanceExternalLinks
import com.pocketdev.sonance2.ui.components.LocalAmbientBackdropState
import com.pocketdev.sonance2.ui.components.liquidGlassSurface
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.ui.theme.sonancePressScale
import com.pocketdev.sonance2.util.LocalHaptics

/**
 * Minimal, understated About screen for Sonance.
 *
 * Uses Sonance's shared typography, Dynamic Colors, Light/Dark/AMOLED theme system, and
 * restrained Liquid Glass surfaces. External links open exclusively via Android's system
 * browser intent (never in a WebView).
 */
@Composable
fun AboutScreen(
    appVersionLabel: String,
    onBack: () -> Unit,
    githubUrl: String = SonanceExternalLinks.GITHUB_REPOSITORY_URL,
    supportUrl: String = SonanceExternalLinks.CREATOR_SUPPORT_URL,
    onOpenExternalUrl: ((String) -> Boolean)? = null
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current
    val backdropState = LocalAmbientBackdropState.current

    BackHandler(onBack = onBack)

    fun launchExternal(url: String) {
        haptics.selection()
        val opened = onOpenExternalUrl?.invoke(url) ?: SonanceExternalLinks.openExternalUrl(context, url)
        if (!opened) {
            Toast.makeText(context, "No browser available to open link", Toast.LENGTH_SHORT).show()
        }
    }

    val supportConfigured = remember(supportUrl) {
        SonanceExternalLinks.isCreatorSupportConfigured(supportUrl)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        // Minimal top navigation bar matching Settings
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                haptics.light()
                onBack()
            }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.textPrimary
                )
            }
            Text(
                text = "About",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.textPrimary
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 12.dp,
                bottom = 48.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 1. Minimal Identity Header
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.logo),
                        contentDescription = "Sonance icon",
                        modifier = Modifier
                            .size(74.dp)
                            .shadow(
                                elevation = if (colors.isDark) 10.dp else 6.dp,
                                shape = RoundedCornerShape(20.dp),
                                ambientColor = colors.accent.copy(alpha = 0.25f),
                                spotColor = Color.Black.copy(alpha = 0.28f)
                            )
                            .clip(RoundedCornerShape(20.dp)),
                        contentScale = ContentScale.Crop
                    )

                    Spacer(Modifier.height(16.dp))

                    Text(
                        text = "Sonance",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )

                    Spacer(Modifier.height(4.dp))

                    Text(
                        text = "A music player, made with care.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )

                    if (appVersionLabel.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = appVersionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textTertiary
                        )
                    }
                }
            }

            // 2. Project & Attribution Details (single calm glass surface, hairline dividers)
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlassSurface(
                            shape = RoundedCornerShape(22.dp),
                            tintColor = colors.accent,
                            tintStrength = 0.04f,
                            elevated = false,
                            elevation = 3.dp,
                            backdropState = backdropState,
                            refractionStrengthDp = 10.dp,
                            bezelWidthDp = 22.dp,
                            microBlurDp = 3.5.dp
                        )
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    AboutEditorialBlock(
                        label = "About the project",
                        body = "Sonance is an independent music player built around a clean interface, thoughtful interactions and a more personal listening experience."
                    )

                    HorizontalDivider(color = colors.borderSubtle, thickness = 0.6.dp)

                    AboutEditorialBlock(
                        label = "Made by",
                        body = "Mohit Wadhwani",
                        emphasizeBody = true
                    )

                    HorizontalDivider(color = colors.borderSubtle, thickness = 0.6.dp)

                    AboutEditorialBlock(
                        label = "Development",
                        body = "Vibe-coded with help from Gemini Hydrogen. Designed, guided and refined through hands-on iteration."
                    )
                }
            }

            // 3. GitHub Section
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlassSurface(
                            shape = RoundedCornerShape(22.dp),
                            tintColor = colors.accent,
                            tintStrength = 0.04f,
                            elevated = false,
                            elevation = 3.dp,
                            backdropState = backdropState,
                            refractionStrengthDp = 10.dp,
                            bezelWidthDp = 22.dp,
                            microBlurDp = 3.5.dp
                        )
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Header row: GitHub mark + subtle "View on GitHub" action
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = GitHubMarkIcon,
                                contentDescription = "GitHub",
                                tint = colors.textPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "GitHub",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                        }

                        val viewInteraction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .sonancePressScale(viewInteraction, pressedScale = 0.96f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(
                                    interactionSource = viewInteraction,
                                    indication = null,
                                    role = Role.Button
                                ) { launchExternal(githubUrl) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = "View on GitHub",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.accent,
                                fontWeight = FontWeight.Medium
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Text(
                        text = "Enjoying Sonance? Consider leaving the project a star.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        lineHeight = 21.sp
                    )

                    // Separate "Star the project" action
                    val starInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .sonancePressScale(starInteraction, pressedScale = 0.98f)
                            .liquidGlassSurface(
                                shape = RoundedCornerShape(14.dp),
                                tintColor = colors.accent,
                                tintStrength = 0.08f,
                                elevated = true,
                                elevation = 1.dp,
                                backdropState = backdropState,
                                refractionStrengthDp = 8.dp,
                                bezelWidthDp = 16.dp,
                                microBlurDp = 2.5.dp
                            )
                            .clickable(
                                interactionSource = starInteraction,
                                indication = null,
                                role = Role.Button
                            ) { launchExternal(githubUrl) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.StarBorder,
                            contentDescription = null,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Star the project",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                    }
                }
            }

            // 4. Optional External Creator Support ("Buy me a chai") — only shown when URL is valid
            if (supportConfigured) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlassSurface(
                                shape = RoundedCornerShape(22.dp),
                                tintColor = colors.accent,
                                tintStrength = 0.05f,
                                elevated = false,
                                elevation = 3.dp,
                                backdropState = backdropState,
                                refractionStrengthDp = 10.dp,
                                bezelWidthDp = 22.dp,
                                microBlurDp = 3.5.dp
                            )
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "Enjoying Sonance? You can support its continued development. Completely optional.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            lineHeight = 21.sp
                        )

                        val chaiInteraction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .sonancePressScale(chaiInteraction, pressedScale = 0.98f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.accent.copy(alpha = if (colors.isDark) 0.20f else 0.14f))
                                .clickable(
                                    interactionSource = chaiInteraction,
                                    indication = null,
                                    role = Role.Button
                                ) { launchExternal(supportUrl) }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocalCafe,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Buy me a chai",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.accent
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                tint = colors.accent.copy(alpha = 0.78f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutEditorialBlock(
    label: String,
    body: String,
    emphasizeBody: Boolean = false
) {
    val colors = SonanceTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textTertiary,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.3.sp
        )
        Text(
            text = body,
            style = if (emphasizeBody) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (emphasizeBody) FontWeight.SemiBold else FontWeight.Normal,
            color = if (emphasizeBody) colors.textPrimary else colors.textSecondary,
            lineHeight = 22.sp
        )
    }
}

/**
 * Clean, self-contained vector GitHub Octocat mark (24x24 viewport) — zero extra dependencies.
 */
private val GitHubMarkIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "GitHubMark",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.White),
            pathFillType = PathFillType.EvenOdd
        ) {
            moveTo(12f, 2f)
            curveTo(6.475f, 2f, 2f, 6.475f, 2f, 12f)
            curveTo(2f, 16.425f, 4.8625f, 20.1625f, 8.8375f, 21.4875f)
            curveTo(9.3375f, 21.575f, 9.525f, 21.275f, 9.525f, 21.0125f)
            curveTo(9.525f, 20.775f, 9.5125f, 19.9875f, 9.5125f, 19.15f)
            curveTo(7f, 19.6125f, 6.35f, 18.5375f, 6.15f, 17.975f)
            curveTo(6.0375f, 17.6875f, 5.55f, 16.8f, 5.125f, 16.5625f)
            curveTo(4.775f, 16.375f, 4.275f, 15.9125f, 5.1125f, 15.9f)
            curveTo(5.9f, 15.8875f, 6.4625f, 16.625f, 6.65f, 16.925f)
            curveTo(7.55f, 18.4375f, 8.9875f, 18.0125f, 9.5625f, 17.75f)
            curveTo(9.65f, 17.1f, 9.9125f, 16.6625f, 10.2f, 16.4125f)
            curveTo(7.975f, 16.1625f, 5.65f, 15.3f, 5.65f, 11.475f)
            curveTo(5.65f, 10.3875f, 6.0375f, 9.4875f, 6.675f, 8.7875f)
            curveTo(6.575f, 8.5375f, 6.225f, 7.5125f, 6.775f, 6.1375f)
            curveTo(6.775f, 6.1375f, 7.6125f, 5.875f, 9.525f, 7.1625f)
            curveTo(10.325f, 6.9375f, 11.175f, 6.825f, 12.025f, 6.825f)
            curveTo(12.875f, 6.825f, 13.725f, 6.9375f, 14.525f, 7.1625f)
            curveTo(16.4375f, 5.8625f, 17.275f, 6.1375f, 17.275f, 6.1375f)
            curveTo(17.825f, 7.5125f, 17.475f, 8.5375f, 17.375f, 8.7875f)
            curveTo(18.0125f, 9.4875f, 18.4f, 10.375f, 18.4f, 11.475f)
            curveTo(18.4f, 15.3125f, 16.0625f, 16.1625f, 13.8375f, 16.4125f)
            curveTo(14.2f, 16.725f, 14.5125f, 17.325f, 14.5125f, 18.2625f)
            curveTo(14.5125f, 19.6f, 14.5f, 20.675f, 14.5f, 21.0125f)
            curveTo(14.5f, 21.275f, 14.6875f, 21.5875f, 15.1875f, 21.4875f)
            curveTo(19.1375f, 20.1625f, 22f, 16.4125f, 22f, 12f)
            curveTo(22f, 6.475f, 17.525f, 2f, 12f, 2f)
            close()
        }
    }.build()
}
