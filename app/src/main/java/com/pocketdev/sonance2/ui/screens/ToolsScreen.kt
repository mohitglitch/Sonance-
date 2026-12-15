package com.pocketdev.sonance2.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.R
import com.pocketdev.sonance2.ui.components.FrostedCard
import com.pocketdev.sonance2.ui.components.SonanceLayoutTokens
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.LocalHaptics

/**
 * Dedicated Tools tab housing Sonance's non-core utilities moved cleanly off Home.
 */
@Composable
fun ToolsScreen(
    offlineTrackCount: Int,
    onOpenSoundCapsule: () -> Unit,
    onOpenImportPlaylist: () -> Unit,
    onOpenOfflineLibrary: () -> Unit,
    onOpenRingtoneEditor: () -> Unit,
    onOpenLocalVideoPicker: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent),
        contentPadding = SonanceLayoutTokens.mainTabContentPadding(
            horizontal = 20.dp,
            extraTop = 12.dp,
            extraBottom = 182.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.logo),
                        contentDescription = "Sonance",
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp)),
                        contentScale = ContentScale.Crop
                    )
                    Column {
                        Text(
                            text = "Tools",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Stats, imports, offline audio & utilities",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceElevated)
                        .border(1.dp, colors.borderSubtle, CircleShape)
                        .clickable {
                            haptics.light()
                            onOpenSettings()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = colors.textPrimary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        item {
            Text(
                text = "Library, Stats & Migration",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textSecondary
            )
        }

        item {
            ToolFeatureRow(
                title = "Sound Capsule",
                subtitle = "Real local listening stats, top artists, tracks & trends",
                icon = Icons.Default.GraphicEq,
                accentColor = colors.success,
                onClick = {
                    haptics.light()
                    onOpenSoundCapsule()
                }
            )
        }

        item {
            ToolFeatureRow(
                title = "Spotify / YouTube Import",
                subtitle = "Migrate Spotify playlists with deterministic track matching",
                icon = Icons.Default.Link,
                accentColor = Color(0xFF1DB954),
                onClick = {
                    haptics.light()
                    onOpenImportPlaylist()
                }
            )
        }

        item {
            ToolFeatureRow(
                title = "Offline / Saved Audio",
                subtitle = if (offlineTrackCount > 0) {
                    "$offlineTrackCount saved offline tracks • Open-license downloads & local imports"
                } else {
                    "Download open-license audio & manage offline files and lyrics"
                },
                icon = Icons.Default.Download,
                accentColor = colors.accent,
                onClick = {
                    haptics.light()
                    onOpenOfflineLibrary()
                }
            )
        }

        item {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Audio & Video Utilities",
                style = MaterialTheme.typography.labelLarge,
                color = colors.textSecondary
            )
        }

        item {
            ToolFeatureRow(
                title = "Ringtone Editor",
                subtitle = "Trim eligible local audio with waveform, preview & set as ringtone",
                icon = Icons.Default.ContentCut,
                accentColor = Color(0xFFE57839),
                onClick = {
                    haptics.light()
                    onOpenRingtoneEditor()
                }
            )
        }

        item {
            ToolFeatureRow(
                title = "Play Local Video",
                subtitle = "Open a local video file directly in Sonance Video Mode",
                icon = Icons.Default.Videocam,
                accentColor = Color(0xFF7B61FF),
                onClick = {
                    haptics.light()
                    onOpenLocalVideoPicker()
                }
            )
        }

        item {
            ToolFeatureRow(
                title = "App Settings",
                subtitle = "Themes, AMOLED dark, lyrics providers, audio quality & storage",
                icon = Icons.Default.Settings,
                accentColor = colors.textSecondary,
                onClick = {
                    haptics.light()
                    onOpenSettings()
                }
            )
        }
    }
}

@Composable
private fun ToolFeatureRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    onClick: () -> Unit
) {
    val colors = SonanceTheme.colors
    FrostedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        cornerRadius = 20.dp,
        elevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
