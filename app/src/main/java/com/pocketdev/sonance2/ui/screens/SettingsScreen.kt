package com.pocketdev.sonance2.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SettingsBrightness
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketdev.sonance2.R
import com.pocketdev.sonance2.data.AppSettings
import com.pocketdev.sonance2.data.HapticIntensity
import com.pocketdev.sonance2.data.LyricsProviderPref
import com.pocketdev.sonance2.data.SpotifyAuthManager
import com.pocketdev.sonance2.data.SpotifyAuthState
import com.pocketdev.sonance2.data.StorageUsageSummary
import com.pocketdev.sonance2.data.StreamingQualityPref
import com.pocketdev.sonance2.data.ThemeMode
import com.pocketdev.sonance2.data.VideoQualityPref
import com.pocketdev.sonance2.ui.components.AccentColorWheelSheet
import com.pocketdev.sonance2.ui.components.FrostedButton
import com.pocketdev.sonance2.ui.components.FrostedCard
import com.pocketdev.sonance2.ui.components.GlidingPillSegmentedControl
import com.pocketdev.sonance2.ui.components.LiquidGlassEngine
import com.pocketdev.sonance2.ui.components.frostedGlassSurface
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.HapticManager
import com.pocketdev.sonance2.util.LocalHaptics
import kotlin.math.roundToInt

private val SETTINGS_GENRES = listOf(
    "Lo-Fi", "Pop", "Hip-Hop", "Rock", "Electronic",
    "Jazz", "R&B", "Indie", "Ambient", "Classical", "Synthwave", "Acoustic"
)

private val SETTINGS_MOODS = listOf(
    "Happy", "Sad", "Melancholic", "Energetic", "Relaxed",
    "Romantic", "Nostalgic", "Focus", "Late Night"
)

private val DURATION_OPTIONS = listOf(15, 30, 45, 60, 90)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    spotifyAuthState: SpotifyAuthState,
    storageSummary: StorageUsageSummary,
    appVersionLabel: String,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAmoledDark: (Boolean) -> Unit,
    onSetDynamicColors: (Boolean) -> Unit,
    onSetLiquidGlass: (Boolean) -> Unit,
    onSetAccentColor: (Int) -> Unit,
    onResetAccentColor: () -> Unit,
    onSetFrostedIntensity: (Float) -> Unit,
    onSetAnimationsEnabled: (Boolean) -> Unit,
    onResetAppearance: () -> Unit,
    onSetHapticsEnabled: (Boolean) -> Unit,
    onSetHapticIntensity: (HapticIntensity) -> Unit,
    onSetNotificationsEnabled: (Boolean) -> Unit,
    onSetWifiQuality: (StreamingQualityPref) -> Unit,
    onSetMobileQuality: (StreamingQualityPref) -> Unit,
    onSetDownloadQuality: (StreamingQualityPref) -> Unit,
    onSetVideoQuality: (VideoQualityPref) -> Unit,
    onSetVideoCaptions: (Boolean) -> Unit,
    onSetLyricsAutoScroll: (Boolean) -> Unit,
    onSetLyricsProviderPref: (LyricsProviderPref) -> Unit,
    onTogglePreferredGenre: (String) -> Unit,
    onTogglePreferredMood: (String) -> Unit,
    onSetAllowExplicit: (Boolean) -> Unit,
    onSetAvoidRecentlyPlayed: (Boolean) -> Unit,
    onSetSpotifyClientId: (String) -> Unit,
    onDisconnectSpotify: () -> Unit,
    onOpenOfflineLibrary: () -> Unit,
    onOpenRingtoneEditor: () -> Unit,
    onOpenAbout: () -> Unit,
    onClearCache: () -> Unit,
    onClearSearchHistory: () -> Unit,
    onResetAllSettings: () -> Unit,
    onBack: () -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val context = LocalContext.current

    var showColorWheel by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var spotifyClientIdInput by remember(settings.spotifyClientId) { mutableStateOf(settings.spotifyClientId) }

    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        // Top Header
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
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.textPrimary
                )
            }
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.textPrimary
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 6.dp,
                bottom = 140.dp
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. APPEARANCE
            item {
                SettingsSectionHeader(
                    icon = Icons.Default.Palette,
                    title = "Appearance"
                )
                Spacer(Modifier.height(8.dp))
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Theme Mode Selector (gliding pill)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Theme",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                            GlidingPillSegmentedControl(
                                options = ThemeMode.entries,
                                selectedIndex = ThemeMode.entries.indexOf(settings.themeMode).coerceAtLeast(0),
                                onSelect = { _, mode -> onSetThemeMode(mode) },
                                labelProvider = { it.label },
                                iconProvider = { mode ->
                                    when (mode) {
                                        ThemeMode.SYSTEM -> Icons.Default.SettingsBrightness
                                        ThemeMode.DARK -> Icons.Default.DarkMode
                                        ThemeMode.LIGHT -> Icons.Default.LightMode
                                    }
                                },
                                height = 40.dp
                            )
                        }

                        HorizontalDivider(color = colors.borderSubtle)

                        // True AMOLED Pure Black Mode Toggle (opt-in, never forced)
                        SettingsSwitchRow(
                            title = "AMOLED Pure Black Mode",
                            subtitle = "Use true #000000 OLED black backgrounds with crisp high-contrast surfaces when Dark theme is active",
                            checked = settings.amoledDarkEnabled,
                            onCheckedChange = {
                                haptics.selection()
                                onSetAmoledDark(it)
                            }
                        )

                        HorizontalDivider(color = colors.borderSubtle)

                        // Dynamic Colors Toggle (app-wide artwork palette vs manual user accent)
                        SettingsSwitchRow(
                            title = "Dynamic Colors",
                            subtitle = if (settings.dynamicColorsEnabled) {
                                "Active — extracting tasteful app-wide colors from the currently playing track's artwork"
                            } else {
                                "Off — preserving your manually selected accent color and theme palette"
                            },
                            checked = settings.dynamicColorsEnabled,
                            onCheckedChange = {
                                haptics.selection()
                                onSetDynamicColors(it)
                            }
                        )

                        HorizontalDivider(color = colors.borderSubtle)

                        // Liquid Glass Performance Toggle (honest capability tier + lightweight fallback)
                        val glassTier = remember { LiquidGlassEngine.hardwareTier }
                        SettingsSwitchRow(
                            title = "Liquid Glass Effects",
                            subtitle = if (settings.liquidGlassEnabled) {
                                "${glassTier.label} — ${glassTier.detail}"
                            } else {
                                "Lightweight fallback active — GPU blur & refraction disabled for maximum battery & low-end smoothness"
                            },
                            checked = settings.liquidGlassEnabled,
                            onCheckedChange = {
                                haptics.selection()
                                onSetLiquidGlass(it)
                            }
                        )

                        HorizontalDivider(color = colors.borderSubtle)

                        // Custom Accent Color Wheel Trigger
                        val accentHex = String.format("#%06X", settings.accentColorArgb and 0xFFFFFF)
                        val ar = (settings.accentColorArgb shr 16) and 0xFF
                        val ag = (settings.accentColorArgb shr 8) and 0xFF
                        val ab = settings.accentColorArgb and 0xFF

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    haptics.light()
                                    showColorWheel = true
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(settings.accentColorArgb))
                                    .border(1.5.dp, colors.borderMedium, CircleShape)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Manual Accent Color",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = if (settings.dynamicColorsEnabled) {
                                        "$accentHex • Saved & restored immediately when Dynamic Colors is OFF"
                                    } else {
                                        "$accentHex • RGB($ar, $ag, $ab)"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                            }
                            Icon(
                                Icons.Default.ColorLens,
                                contentDescription = "Open color wheel",
                                tint = colors.accent
                            )
                        }

                        HorizontalDivider(color = colors.borderSubtle)

                        // Frosted Glass Intensity Slider
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Frosted Glass Intensity",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "${(settings.frostedIntensity * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.accent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = when {
                                    settings.frostedIntensity < 0.20f -> "Clear optical glass — minimal frost & strong background visibility"
                                    settings.frostedIntensity < 0.65f -> "Balanced frost density and matte translucency"
                                    else -> "Dense frosted diffusion with stronger matte opacity"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                            Slider(
                                value = settings.frostedIntensity.coerceIn(0f, 1f),
                                onValueChange = { onSetFrostedIntensity(it) },
                                valueRange = 0.0f..1.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.accent,
                                    activeTrackColor = colors.accent,
                                    inactiveTrackColor = colors.surfaceMuted
                                )
                            )
                        }

                        HorizontalDivider(color = colors.borderSubtle)

                        // Smooth Animations Toggle
                        SettingsSwitchRow(
                            title = "Smooth Animations",
                            subtitle = "Enable ambient backdrop drift, transitions, and press scaling",
                            checked = settings.animationsEnabled,
                            onCheckedChange = {
                                haptics.selection()
                                onSetAnimationsEnabled(it)
                            }
                        )
                    }
                }
            }

            // 2. PERSONALIZATION & LIVE PREVIEW
            item {
                SettingsSectionHeader(
                    icon = Icons.Default.ColorLens,
                    title = "Personalization"
                )
                Spacer(Modifier.height(8.dp))
                FrostedCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    tintColor = colors.accent,
                    tintStrength = 0.06f
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Theme & Glass Preview",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "${settings.themeMode.label} mode • ${(settings.frostedIntensity * 100).roundToInt()}% frost",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.accent.copy(alpha = 0.16f))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "Accent",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { 0.62f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = colors.accent,
                            trackColor = colors.surfaceMuted
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FrostedButton(
                                onClick = { showColorWheel = true },
                                primary = true,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Customize Color", color = colors.onAccent, fontWeight = FontWeight.SemiBold)
                            }
                            FrostedButton(
                                onClick = {
                                    haptics.medium()
                                    onResetAppearance()
                                    Toast.makeText(context, "Appearance reset to default", Toast.LENGTH_SHORT).show()
                                },
                                primary = false,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.RestartAlt, null, tint = colors.textPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Reset Style", color = colors.textPrimary)
                            }
                        }
                    }
                }
            }

            // 3. HAPTIC FEEDBACK
            item {
                SettingsSectionHeader(
                    icon = Icons.Default.Vibration,
                    title = "Haptic Feedback"
                )
                Spacer(Modifier.height(8.dp))
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val hwSupported = HapticManager.isHardwareSupported()
                        val sysEnabled = HapticManager.isSystemHapticsEnabled()
                        if (!hwSupported || !sysEnabled) {
                            Text(
                                text = if (!hwSupported) {
                                    "This device does not report a vibration motor. Haptic calls are safely bypassed."
                                } else {
                                    "System touch vibration is currently turned off in Android Settings."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.danger
                            )
                        }

                        SettingsSwitchRow(
                            title = "Enable Haptic Feedback",
                            subtitle = "Tactile response for controls, tabs, and playlist alerts",
                            checked = settings.hapticsEnabled,
                            onCheckedChange = {
                                onSetHapticsEnabled(it)
                                if (it) haptics.selection()
                            }
                        )

                        if (settings.hapticsEnabled && hwSupported) {
                            HorizontalDivider(color = colors.borderSubtle)

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Haptic Intensity",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    HapticIntensity.entries.forEach { level ->
                                        val selected = settings.hapticIntensity == level
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .frostedGlassSurface(
                                                    shape = RoundedCornerShape(12.dp),
                                                    tintColor = if (selected) colors.accent else colors.accentSoft,
                                                    tintStrength = if (selected) 0.14f else 0.02f,
                                                    selected = selected,
                                                    elevation = 0.dp
                                                )
                                                .clickable {
                                                    onSetHapticIntensity(level)
                                                    haptics.medium()
                                                }
                                                .padding(vertical = 10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = level.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = if (selected) colors.accent else colors.textSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = colors.borderSubtle)

                        SettingsSwitchRow(
                            title = "Native Notifications",
                            subtitle = "Notify when AI playlists, imports, or offline downloads finish",
                            checked = settings.notificationsEnabled,
                            onCheckedChange = {
                                haptics.selection()
                                onSetNotificationsEnabled(it)
                            }
                        )
                    }
                }
            }

            // 3c. VIDEO & LYRICS PREFERENCES
            item {
                SettingsSectionHeader(
                    icon = Icons.Default.Videocam,
                    title = "Video & Lyrics Preferences"
                )
                Spacer(Modifier.height(8.dp))
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Default Video Quality", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                VideoQualityPref.entries.forEach { pref ->
                                    SelectableFrostChip(
                                        label = pref.label,
                                        selected = settings.videoDefaultQuality == pref,
                                        onClick = {
                                            haptics.selection()
                                            onSetVideoQuality(pref)
                                        }
                                    )
                                }
                            }
                        }

                        SettingsSwitchRow(
                            title = "Enable Video Subtitles / Captions",
                            subtitle = "Automatically load available captions when switching to Video Mode",
                            checked = settings.videoCaptionsEnabled,
                            onCheckedChange = {
                                haptics.selection()
                                onSetVideoCaptions(it)
                            }
                        )

                        HorizontalDivider(color = colors.borderSubtle)

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Lyrics Source Strategy", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LyricsProviderPref.entries.forEach { pref ->
                                    SelectableFrostChip(
                                        label = pref.label,
                                        selected = settings.lyricsProviderPref == pref,
                                        onClick = {
                                            haptics.selection()
                                            onSetLyricsProviderPref(pref)
                                        }
                                    )
                                }
                            }
                        }

                        SettingsSwitchRow(
                            title = "Auto-Scroll Synced Lyrics",
                            subtitle = "Automatically follow the highlighted lyric line during playback",
                            checked = settings.lyricsAutoScroll,
                            onCheckedChange = {
                                haptics.selection()
                                onSetLyricsAutoScroll(it)
                            }
                        )
                    }
                }
            }

            // 3b. STREAMING & DOWNLOAD QUALITY
            item {
                SettingsSectionHeader(
                    icon = Icons.Default.GraphicEq,
                    title = "Audio & Streaming Quality"
                )
                Spacer(Modifier.height(8.dp))
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        QualityPreferenceSelector(
                            title = "Wi-Fi Streaming Quality",
                            selected = settings.wifiStreamingQuality,
                            onSelect = onSetWifiQuality
                        )
                        HorizontalDivider(color = colors.borderSubtle)
                        QualityPreferenceSelector(
                            title = "Mobile Data Streaming Quality",
                            selected = settings.mobileStreamingQuality,
                            onSelect = onSetMobileQuality
                        )
                        HorizontalDivider(color = colors.borderSubtle)
                        QualityPreferenceSelector(
                            title = "Offline Download Quality",
                            selected = settings.downloadQuality,
                            onSelect = onSetDownloadQuality
                        )
                        Text(
                            text = "Lossless streams are used only when the source actually provides lossless audio; standard lossy streams never report fake lossless quality.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textTertiary
                        )
                    }
                }
            }

            // 4. DISCOVERY, RADIO & SPOTIFY PREFERENCES
            item {
                SettingsSectionHeader(
                    icon = Icons.Default.GraphicEq,
                    title = "Discovery, Radio & Spotify"
                )
                Spacer(Modifier.height(8.dp))
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Preferred Genres",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SETTINGS_GENRES.forEach { genre ->
                                    val selected = genre in settings.preferredGenres
                                    SelectableFrostChip(
                                        label = genre,
                                        selected = selected,
                                        onClick = {
                                            haptics.selection()
                                            onTogglePreferredGenre(genre)
                                        }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = colors.borderSubtle)

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Preferred Moods",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SETTINGS_MOODS.forEach { mood ->
                                    val selected = mood in settings.preferredMoods
                                    SelectableFrostChip(
                                        label = mood,
                                        selected = selected,
                                        onClick = {
                                            haptics.selection()
                                            onTogglePreferredMood(mood)
                                        }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = colors.borderSubtle)

                        SettingsSwitchRow(
                            title = "Allow Explicit Content",
                            subtitle = "When off, recommendations filter out explicit tracks where labeled",
                            checked = settings.allowExplicitContent,
                            onCheckedChange = {
                                haptics.selection()
                                onSetAllowExplicit(it)
                            }
                        )

                        SettingsSwitchRow(
                            title = "Avoid Recently Played in Radio",
                            subtitle = "Prioritize fresh songs over tracks you played recently",
                            checked = settings.avoidRecentlyPlayed,
                            onCheckedChange = {
                                haptics.selection()
                                onSetAvoidRecentlyPlayed(it)
                            }
                        )

                        HorizontalDivider(color = colors.borderSubtle)

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Spotify OAuth (Playlist Import & History Sync)", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            OutlinedTextField(
                                value = spotifyClientIdInput,
                                onValueChange = { spotifyClientIdInput = it },
                                singleLine = true,
                                label = { Text("Spotify App Client ID") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FrostedButton(
                                    onClick = {
                                        onSetSpotifyClientId(spotifyClientIdInput)
                                        val intent = SpotifyAuthManager.buildAuthorizeIntent(spotifyClientIdInput)
                                        if (intent != null) {
                                            context.startActivity(intent)
                                        } else {
                                            Toast.makeText(context, "Enter your Spotify App Client ID first", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    primary = false,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = if (spotifyAuthState.isConnected) "Reconnect (${spotifyAuthState.displayName})" else "Connect Spotify",
                                        color = colors.accent
                                    )
                                }
                                if (spotifyAuthState.isConnected) {
                                    FrostedButton(
                                        onClick = onDisconnectSpotify,
                                        primary = false,
                                        tintColor = colors.danger
                                    ) {
                                        Text("Disconnect", color = colors.danger)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. STORAGE, OFFLINE & GENERAL
            item {
                SettingsSectionHeader(
                    icon = Icons.Default.Storage,
                    title = "Storage & General"
                )
                Spacer(Modifier.height(8.dp))
                FrostedCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp) {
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
                                Text("Ringtone Editor", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                                Text(
                                    text = "Trim eligible local audio files & export ringtones",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                            }
                            FrostedButton(onClick = onOpenRingtoneEditor, primary = false, cornerRadius = 12.dp) {
                                Icon(Icons.Default.ContentCut, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Open", color = colors.textPrimary)
                            }
                        }

                        HorizontalDivider(color = colors.borderSubtle)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Offline Audio Library", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                                Text(
                                    text = "${storageSummary.appManagedTrackCount} tracks (${formatBytes(storageSummary.appManagedBytes)}) • Stream cache ${formatBytes(storageSummary.streamCacheBytes)} • ${formatBytes(storageSummary.availableDeviceBytes)} free",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary
                                )
                            }
                            FrostedButton(onClick = onOpenOfflineLibrary, primary = false, cornerRadius = 12.dp) {
                                Icon(Icons.Default.Download, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Manage", color = colors.textPrimary)
                            }
                        }

                        HorizontalDivider(color = colors.borderSubtle)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    haptics.light()
                                    onOpenAbout()
                                }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.logo),
                                    contentDescription = "Sonance logo",
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(11.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Column {
                                    Text(
                                        text = "About Sonance",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Made with care • GitHub • Support",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = appVersionLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.accent
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = "Open About",
                                    tint = colors.textTertiary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = colors.borderSubtle)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            FrostedButton(
                                onClick = {
                                    onClearCache()
                                    haptics.medium()
                                    Toast.makeText(context, "Local stream & lyrics cache cleared", Toast.LENGTH_SHORT).show()
                                },
                                primary = false,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.CleaningServices, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Clear Cache", color = colors.textPrimary)
                            }
                            FrostedButton(
                                onClick = {
                                    onClearSearchHistory()
                                    haptics.medium()
                                    Toast.makeText(context, "Recent search history cleared", Toast.LENGTH_SHORT).show()
                                },
                                primary = false,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.History, null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Clear History", color = colors.textPrimary)
                            }
                        }

                        FrostedButton(
                            onClick = { showResetConfirm = true },
                            primary = false,
                            tintColor = colors.danger,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.RestartAlt, null, tint = colors.danger, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reset All Settings", color = colors.danger, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    if (showColorWheel) {
        AccentColorWheelSheet(
            initialColorArgb = settings.accentColorArgb,
            onApplyColor = { argb ->
                onSetAccentColor(argb)
                showColorWheel = false
            },
            onResetDefault = {
                onResetAccentColor()
            },
            onDismiss = { showColorWheel = false }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = colors.surfaceElevated,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text("Reset all settings?") },
            text = {
                Text("This restores theme, accent color, frosted glass intensity, haptic settings, and discovery preferences. Your saved playlists are kept.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showResetConfirm = false
                    onResetAllSettings()
                    haptics.medium()
                    Toast.makeText(context, "All settings reset to default", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Reset", color = colors.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionHeader(
    icon: ImageVector,
    title: String
) {
    val colors = SonanceTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = SonanceTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.surfaceMuted,
                uncheckedBorderColor = colors.borderMedium
            )
        )
    }
}

@Composable
private fun SelectableFrostChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = SonanceTheme.colors
    Box(
        modifier = Modifier
            .frostedGlassSurface(
                shape = RoundedCornerShape(12.dp),
                tintColor = if (selected) colors.accent else colors.accentSoft,
                tintStrength = if (selected) 0.14f else 0.02f,
                selected = selected,
                elevation = 0.dp
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.accent else colors.textSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QualityPreferenceSelector(
    title: String,
    selected: StreamingQualityPref,
    onSelect: (StreamingQualityPref) -> Unit
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StreamingQualityPref.entries.forEach { pref ->
                SelectableFrostChip(
                    label = pref.label,
                    selected = selected == pref,
                    onClick = {
                        haptics.selection()
                        onSelect(pref)
                    }
                )
            }
        }
    }
}
