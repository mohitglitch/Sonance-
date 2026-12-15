package com.pocketdev.sonance2

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.pocketdev.sonance2.data.LocalAudioRepository
import com.pocketdev.sonance2.data.MusicTrack
import com.pocketdev.sonance2.data.OfflineDownloadRepository
import com.pocketdev.sonance2.data.Playlist
import com.pocketdev.sonance2.data.RingtoneAudioEngine
import com.pocketdev.sonance2.data.SpotifyAuthManager
import com.pocketdev.sonance2.data.TrackDownloadActionState
import com.pocketdev.sonance2.data.TrackDownloadUiState
import com.pocketdev.sonance2.player.HomeDiscoveryViewModel
import com.pocketdev.sonance2.player.OfflineLibraryViewModel
import com.pocketdev.sonance2.player.PlaybackController
import com.pocketdev.sonance2.player.PlayerViewModel
import com.pocketdev.sonance2.player.PlaylistImportViewModel
import com.pocketdev.sonance2.player.PlaylistViewModel
import com.pocketdev.sonance2.player.SearchViewModel
import com.pocketdev.sonance2.player.SettingsViewModel
import com.pocketdev.sonance2.player.SoundCapsuleViewModel
import com.pocketdev.sonance2.ui.components.AddToPlaylistSheet
import com.pocketdev.sonance2.ui.components.FrostedGlassBackdrop
import com.pocketdev.sonance2.ui.components.LiquidGlassBackdropState
import com.pocketdev.sonance2.ui.components.LocalAmbientBackdropState
import com.pocketdev.sonance2.ui.components.LocalOverlayBackdropState
import com.pocketdev.sonance2.ui.components.MiniPlayer
import com.pocketdev.sonance2.ui.components.PlaylistNameDialog
import com.pocketdev.sonance2.ui.components.SonanceLayoutTokens
import com.pocketdev.sonance2.ui.components.UndoToastHost
import com.pocketdev.sonance2.ui.components.frostedGlassSurface
import com.pocketdev.sonance2.ui.components.liquidGlassBackdropSource
import com.pocketdev.sonance2.ui.components.liquidGlassLensPill
import com.pocketdev.sonance2.ui.components.liquidGlassSurface
import com.pocketdev.sonance2.ui.components.rememberLiquidGlassBackdropState
import com.pocketdev.sonance2.ui.components.rememberUndoToastState
import com.pocketdev.sonance2.ui.screens.AboutScreen
import com.pocketdev.sonance2.ui.screens.DEVICE_LIBRARY_ID
import com.pocketdev.sonance2.ui.screens.HomeScreen
import com.pocketdev.sonance2.ui.screens.ImportPlaylistScreen
import com.pocketdev.sonance2.ui.screens.LibraryScreen
import com.pocketdev.sonance2.ui.screens.NowPlayingScreen
import com.pocketdev.sonance2.ui.screens.OfflineLibraryScreen
import com.pocketdev.sonance2.ui.screens.RadioScreen
import com.pocketdev.sonance2.ui.screens.RingtoneEditorScreen
import com.pocketdev.sonance2.ui.screens.SearchScreen
import com.pocketdev.sonance2.ui.screens.SettingsScreen
import com.pocketdev.sonance2.ui.screens.SoundCapsuleScreen
import com.pocketdev.sonance2.ui.screens.ToolsScreen
import com.pocketdev.sonance2.ui.theme.SonanceMotion
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.HapticManager
import com.pocketdev.sonance2.util.LocalHaptics
import com.pocketdev.sonance2.util.SonanceNotificationManager
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_OPEN_NOW_PLAYING = "open_now_playing"
    }

    private val openNowPlayingSignal = mutableStateOf(false)
    private val pendingNavSignal = mutableStateOf<Pair<String, String?>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleLaunchIntent(intent)
        setContent {
            val settingsViewModel: SettingsViewModel = viewModel()
            val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
            val rootPlayerState by PlaybackController.state.collectAsStateWithLifecycle()

            SonanceTheme(
                settings = settings,
                currentArtworkUrl = rootPlayerState.currentTrack?.thumbnailUrl
            ) {
                val isDark = SonanceTheme.colors.isDark
                LaunchedEffect(isDark) {
                    val barStyle = if (isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                    enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                }

                SonanceApp(
                    settingsViewModel = settingsViewModel,
                    openNowPlayingTrigger = openNowPlayingSignal.value,
                    onConsumeOpenNowPlaying = { openNowPlayingSignal.value = false },
                    pendingNavRequest = pendingNavSignal.value,
                    onConsumePendingNav = { pendingNavSignal.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_OPEN_NOW_PLAYING, false)) {
            openNowPlayingSignal.value = true
        }
        val navRoute = intent.getStringExtra(SonanceNotificationManager.EXTRA_NAV_ROUTE)
        if (!navRoute.isNullOrBlank()) {
            val playlistId = intent.getStringExtra(SonanceNotificationManager.EXTRA_PLAYLIST_ID)
            pendingNavSignal.value = navRoute to playlistId
            intent.removeExtra(SonanceNotificationManager.EXTRA_NAV_ROUTE)
            intent.removeExtra(SonanceNotificationManager.EXTRA_PLAYLIST_ID)
        }
        val dataUri = intent.data
        if (SpotifyAuthManager.isCallbackUri(dataUri) && dataUri != null) {
            intent.data = null
            lifecycleScope.launch {
                val res = SpotifyAuthManager.handleCallbackUri(dataUri)
                res.onSuccess { displayName ->
                    HapticManager.success()
                    Toast.makeText(
                        this@MainActivity,
                        "Connected Spotify as $displayName",
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure { err ->
                    HapticManager.error()
                    Toast.makeText(
                        this@MainActivity,
                        err.localizedMessage ?: "Spotify sign-in failed",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }
}

@Composable
fun SonanceApp(
    settingsViewModel: SettingsViewModel,
    openNowPlayingTrigger: Boolean = false,
    onConsumeOpenNowPlaying: () -> Unit = {},
    pendingNavRequest: Pair<String, String?>? = null,
    onConsumePendingNav: () -> Unit = {}
) {
    val context = LocalContext.current
    val haptics = LocalHaptics.current
    val navController = rememberNavController()
    val playerViewModel: PlayerViewModel = viewModel()
    val searchViewModel: SearchViewModel = viewModel()
    val playlistViewModel: PlaylistViewModel = viewModel()
    val soundCapsuleViewModel: SoundCapsuleViewModel = viewModel()
    val playlistImportViewModel: PlaylistImportViewModel = viewModel()
    val offlineLibraryViewModel: OfflineLibraryViewModel = viewModel()
    val homeDiscoveryViewModel: HomeDiscoveryViewModel = viewModel()

    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val playerState by playerViewModel.state.collectAsStateWithLifecycle()
    val discoveryState by homeDiscoveryViewModel.state.collectAsStateWithLifecycle()
    val searchState by searchViewModel.state.collectAsStateWithLifecycle()
    val soundCapsuleState by soundCapsuleViewModel.state.collectAsStateWithLifecycle()
    val spotifyAuthState by SpotifyAuthManager.authState.collectAsStateWithLifecycle()
    val importState by playlistImportViewModel.state.collectAsStateWithLifecycle()
    val offlineDownloads by offlineLibraryViewModel.downloads.collectAsStateWithLifecycle()
    val storageSummary by offlineLibraryViewModel.storageSummary.collectAsStateWithLifecycle()
    val openCatalogState by offlineLibraryViewModel.catalogState.collectAsStateWithLifecycle()
    val playlists by playlistViewModel.playlists.collectAsStateWithLifecycle()
    val recentlyPlayed by playlistViewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val deviceTracks by playlistViewModel.deviceTracks.collectAsStateWithLifecycle()
    val isScanningDevice by playlistViewModel.isScanningDevice.collectAsStateWithLifecycle()
    val hasStoragePermission by playlistViewModel.hasStoragePermission.collectAsStateWithLifecycle()
    val deviceErrorMessage by playlistViewModel.deviceErrorMessage.collectAsStateWithLifecycle()

    val favoriteIds = remember(playlists) {
        playlists.firstOrNull { it.isSystemFavorites }
            ?.tracks
            ?.map { it.videoId }
            ?.toSet()
            ?: emptySet()
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    var showNowPlaying by remember { mutableStateOf(false) }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var trackForPlaylistSheet by remember { mutableStateOf<MusicTrack?>(null) }
    var trackForRingtoneEditor by remember { mutableStateOf<MusicTrack?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }

    val localVideoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val title = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
                ?.ifBlank { "Local Video" } ?: "Local Video"
            val videoTrack = MusicTrack(
                videoId = "local_video_${uri.hashCode()}",
                title = title,
                artist = "Local Video",
                thumbnailUrl = uri.toString(),
                streamPageUrl = "",
                localUri = uri.toString(),
                isVideoFile = true
            )
            playerViewModel.playTrack(videoTrack, queueTitle = "Local Video")
            showNowPlaying = true
        }
    }

    val undoToastState = rememberUndoToastState()

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {}
    )
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                playlistViewModel.refreshDeviceLibrary()
            }
        }
    )

    var askedNotificationPermission by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                playlistViewModel.refreshDeviceLibrary()
                offlineLibraryViewModel.refreshStorage()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(playerState.currentTrack != null) {
        if (playerState.currentTrack != null &&
            !askedNotificationPermission &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            askedNotificationPermission = true
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(openNowPlayingTrigger) {
        if (openNowPlayingTrigger) {
            if (playerState.currentTrack != null) {
                showNowPlaying = true
            }
            onConsumeOpenNowPlaying()
        }
    }

    LaunchedEffect(playerState.error) {
        val err = playerState.error
        if (!err.isNullOrBlank()) {
            haptics.error()
            Toast.makeText(context, err, Toast.LENGTH_LONG).show()
        }
    }

    fun navigateToTab(route: String) {
        if (!SonanceNavPolicy.isTopLevelRoute(route)) return
        val liveRoute = navController.currentDestination?.route ?: currentRoute
        if (showNowPlaying) {
            showNowPlaying = false
        }
        if (liveRoute == route) {
            if (SonanceNavPolicy.shouldResetLibrarySelection(route, liveRoute, selectedPlaylistId)) {
                haptics.selection()
                selectedPlaylistId = null
            }
            return
        }
        haptics.selection()
        if (route == "home") {
            val popped = navController.popBackStack("home", inclusive = false)
            if (!popped) {
                navController.navigate("home") {
                    popUpTo(0) { inclusive = true }
                    launchSingleTop = true
                }
            }
        } else {
            navController.navigate(route) {
                popUpTo("home") {
                    inclusive = false
                    saveState = false
                }
                launchSingleTop = true
                restoreState = false
            }
        }
    }

    fun openSubScreen(route: String) {
        haptics.light()
        navController.navigate(route) {
            launchSingleTop = true
        }
    }

    fun openSettings() = openSubScreen("settings")

    LaunchedEffect(pendingNavRequest) {
        val req = pendingNavRequest ?: return@LaunchedEffect
        val (route, playlistId) = req
        showNowPlaying = false
        when (route) {
            "library" -> {
                if (!playlistId.isNullOrBlank()) {
                    selectedPlaylistId = playlistId
                }
                navigateToTab("library")
            }
            "home", "radio", "search", "tools" -> navigateToTab(route)
            "settings", "about", "sound_capsule", "import_playlist", "offline_library", "ringtone_editor" -> {
                navController.navigate(route) { launchSingleTop = true }
            }
        }
        onConsumePendingNav()
    }

    fun requestAudioLibraryPermission() {
        if (LocalAudioRepository.checkPermission(context)) {
            playlistViewModel.refreshDeviceLibrary()
        } else {
            storagePermissionLauncher.launch(LocalAudioRepository.requiredPermission())
        }
    }

    val isSubRoute = SonanceNavPolicy.isSubRoute(currentRoute)
    val isSettingsRoute = currentRoute == "settings" || currentRoute == "about"
    val motionEnabled = SonanceMotion.effectiveAnimationsEnabled()
    val themeColors = SonanceTheme.colors
    val dynamicBarAccent = if (themeColors.dynamicColorsActive && playerState.currentTrack != null) {
        themeColors.accent
    } else null

    // Reusable GPU RenderNode backdrop states (zero overhead when liquidGlassEnabled == false)
    val ambientBackdropState = rememberLiquidGlassBackdropState("SonanceAmbient")
    val overlayBackdropState = rememberLiquidGlassBackdropState("SonanceMainContent")

    // Single continuous transformation progress (0f = docked MiniPlayer, 1f = expanded Now Playing)
    val expandProgress = remember { Animatable(0f) }
    val playerAnimScope = rememberCoroutineScope()
    val hasActiveTrack = playerState.currentTrack != null

    LaunchedEffect(showNowPlaying, hasActiveTrack, motionEnabled) {
        val target = if (showNowPlaying && hasActiveTrack) 1f else 0f
        if (motionEnabled) {
            expandProgress.animateTo(
                targetValue = target,
                animationSpec = SonanceMotion.expressiveSpring(true)
            )
        } else {
            expandProgress.snapTo(target)
        }
    }

    CompositionLocalProvider(
        LocalAmbientBackdropState provides ambientBackdropState,
        LocalOverlayBackdropState provides overlayBackdropState
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val screenHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val exp = expandProgress.value.coerceIn(0f, 1f)

            // Live GPU Backdrop Source: captures FrostedGlassBackdrop + NavHost in ONE hardware
            // display-list pass so floating Liquid Glass surfaces visibly refract scrolling content!
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .liquidGlassBackdropSource(
                        state = overlayBackdropState,
                        enabled = themeColors.liquidGlassEnabled && exp < 0.96f
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .liquidGlassBackdropSource(
                            state = ambientBackdropState,
                            enabled = themeColors.liquidGlassEnabled && exp < 0.96f
                        )
                ) {
                    FrostedGlassBackdrop()
                }

                NavHost(
                    navController = navController,
                    startDestination = "home",
                    modifier = Modifier.fillMaxSize(),
                    enterTransition = {
                        val from = initialState.destination.route
                        val to = targetState.destination.route
                        if (SonanceNavPolicy.isTopLevelRoute(from) && SonanceNavPolicy.isTopLevelRoute(to)) {
                            val dir = (SonanceNavPolicy.resolveTabIndex(to) - SonanceNavPolicy.resolveTabIndex(from))
                                .coerceIn(-1, 1)
                            SonanceMotion.mainTabEnter(dir, motionEnabled)
                        } else {
                            SonanceMotion.subScreenEnter(motionEnabled)
                        }
                    },
                    exitTransition = {
                        val from = initialState.destination.route
                        val to = targetState.destination.route
                        if (SonanceNavPolicy.isTopLevelRoute(from) && SonanceNavPolicy.isTopLevelRoute(to)) {
                            val dir = (SonanceNavPolicy.resolveTabIndex(to) - SonanceNavPolicy.resolveTabIndex(from))
                                .coerceIn(-1, 1)
                            SonanceMotion.mainTabExit(dir, motionEnabled)
                        } else {
                            SonanceMotion.mainTabExit(0, motionEnabled)
                        }
                    },
                    popEnterTransition = {
                        val from = initialState.destination.route
                        val to = targetState.destination.route
                        if (SonanceNavPolicy.isTopLevelRoute(from) && SonanceNavPolicy.isTopLevelRoute(to)) {
                            val dir = (SonanceNavPolicy.resolveTabIndex(to) - SonanceNavPolicy.resolveTabIndex(from))
                                .coerceIn(-1, 1)
                            SonanceMotion.mainTabEnter(dir, motionEnabled)
                        } else {
                            SonanceMotion.mainTabEnter(0, motionEnabled)
                        }
                    },
                    popExitTransition = {
                        val from = initialState.destination.route
                        val to = targetState.destination.route
                        if (SonanceNavPolicy.isTopLevelRoute(from) && SonanceNavPolicy.isTopLevelRoute(to)) {
                            val dir = (SonanceNavPolicy.resolveTabIndex(to) - SonanceNavPolicy.resolveTabIndex(from))
                                .coerceIn(-1, 1)
                            SonanceMotion.mainTabExit(dir, motionEnabled)
                        } else {
                            SonanceMotion.subScreenExit(motionEnabled)
                        }
                    }
                ) {
                composable("home") {
                    HomeScreen(
                        discoveryState = discoveryState,
                        playlists = playlists,
                        recentlyPlayed = recentlyPlayed,
                        deviceTracks = deviceTracks,
                        currentTrack = playerState.currentTrack,
                        isPlaying = playerState.isPlaying,
                        onOpenSettings = ::openSettings,
                        onRefreshDiscovery = { homeDiscoveryViewModel.refreshHome(force = true) },
                        onOpenRadioTab = { navigateToTab("radio") },
                        onOpenPlaylist = { playlistId ->
                            selectedPlaylistId = playlistId
                            navigateToTab("library")
                        },
                        onOpenDeviceLibrary = {
                            selectedPlaylistId = DEVICE_LIBRARY_ID
                            navigateToTab("library")
                        },
                        onResumeContinueListening = { track ->
                            if (playerState.currentTrack?.videoId == track.videoId) {
                                if (!playerState.isPlaying) playerViewModel.togglePlayPause()
                                showNowPlaying = true
                            } else {
                                playerViewModel.playTrack(track, queueContext = recentlyPlayed.ifEmpty { listOf(track) }, queueTitle = "Continue Listening")
                                showNowPlaying = true
                            }
                        },
                        onPlayTrackQueue = { tracks, index, title, shuffle ->
                            playerViewModel.playQueue(
                                tracks = tracks,
                                startIndex = index,
                                title = title,
                                forceShuffle = if (shuffle) true else null
                            )
                        },
                        onStartPersonalizedRadio = {
                            homeDiscoveryViewModel.startPersonalizedRadio { station, tracks ->
                                playerViewModel.startRadioQueue(station = station, initialTracks = tracks)
                            }
                        },
                        onStartMoodRadio = { mood ->
                            homeDiscoveryViewModel.startMoodRadio(mood) { station, tracks ->
                                playerViewModel.startRadioQueue(station = station, initialTracks = tracks)
                            }
                        },
                        onStartArtistRadio = { artistName, art ->
                            homeDiscoveryViewModel.startArtistRadio(artistName, art) { station, tracks ->
                                playerViewModel.startRadioQueue(station = station, initialTracks = tracks)
                            }
                        },
                        onStartSongRadio = { track ->
                            homeDiscoveryViewModel.startSongRadio(track) { station, tracks ->
                                playerViewModel.startRadioQueue(station = station, initialTracks = tracks)
                            }
                        },
                        onStartStation = { station ->
                            homeDiscoveryViewModel.startRadioStation(station) { resolvedStation, tracks ->
                                playerViewModel.startRadioQueue(station = resolvedStation, initialTracks = tracks)
                            }
                        }
                    )
                }

                composable("radio") {
                    RadioScreen(
                        discoveryState = discoveryState,
                        currentTrack = playerState.currentTrack,
                        recentlyPlayed = recentlyPlayed,
                        onStartPersonalizedRadio = {
                            homeDiscoveryViewModel.startPersonalizedRadio { station, tracks ->
                                playerViewModel.startRadioQueue(station = station, initialTracks = tracks)
                            }
                        },
                        onStartStation = { station ->
                            homeDiscoveryViewModel.startRadioStation(station) { resolvedStation, tracks ->
                                playerViewModel.startRadioQueue(station = resolvedStation, initialTracks = tracks)
                            }
                        },
                        onStartMoodRadio = { mood ->
                            homeDiscoveryViewModel.startMoodRadio(mood) { station, tracks ->
                                playerViewModel.startRadioQueue(station = station, initialTracks = tracks)
                            }
                        },
                        onStartArtistRadio = { artistName, art ->
                            homeDiscoveryViewModel.startArtistRadio(artistName, art) { station, tracks ->
                                playerViewModel.startRadioQueue(station = station, initialTracks = tracks)
                            }
                        },
                        onStartSongRadio = { track ->
                            homeDiscoveryViewModel.startSongRadio(track) { station, tracks ->
                                playerViewModel.startRadioQueue(station = station, initialTracks = tracks)
                            }
                        },
                        onDismissError = homeDiscoveryViewModel::dismissRadioError
                    )
                }

                composable("tools") {
                    ToolsScreen(
                        offlineTrackCount = storageSummary.appManagedTrackCount,
                        onOpenSoundCapsule = { openSubScreen("sound_capsule") },
                        onOpenImportPlaylist = { openSubScreen("import_playlist") },
                        onOpenOfflineLibrary = { openSubScreen("offline_library") },
                        onOpenRingtoneEditor = {
                            trackForRingtoneEditor = null
                            openSubScreen("ringtone_editor")
                        },
                        onOpenLocalVideoPicker = {
                            localVideoPicker.launch(arrayOf("video/*"))
                        },
                        onOpenSettings = ::openSettings
                    )
                }

                composable("search") {
                    SearchScreen(
                        searchState = searchState,
                        currentTrackId = playerState.currentTrack?.videoId,
                        favoriteIds = favoriteIds,
                        onQueryChanged = { searchViewModel.onQueryChanged(it) },
                        onSearch = { searchViewModel.search() },
                        onSelectFilter = { searchViewModel.setSourceFilter(it) },
                        onClearQuery = { searchViewModel.clearQuery() },
                        onDismissError = { searchViewModel.dismissError() },
                        onRecentSearchClick = { query -> searchViewModel.search(query) },
                        onRemoveRecentSearch = { query -> searchViewModel.removeRecentSearch(query) },
                        onClearRecentSearches = { searchViewModel.clearRecentSearches() },
                        onTrackClick = { results, index ->
                            playerViewModel.playQueue(
                                tracks = results,
                                startIndex = index,
                                title = searchState.query.ifBlank { "Search Results" }
                            )
                        },
                        onToggleFavorite = { track ->
                            playlistViewModel.toggleFavorite(track)
                        },
                        onAddToPlaylist = { track ->
                            trackForPlaylistSheet = track
                        },
                        onPlayNext = { track ->
                            playerViewModel.playNext(track)
                        },
                        onAddToQueue = { track ->
                            playerViewModel.addToQueue(track)
                        },
                        onOpenRingtoneEditor = { track ->
                            trackForRingtoneEditor = track
                            openSubScreen("ringtone_editor")
                        },
                        onOneTapDownload = { track ->
                            val result = offlineLibraryViewModel.requestTrackDownload(track)
                            result.onSuccess {
                                Toast.makeText(
                                    context,
                                    "Downloading \"${track.title}\"...",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    err.localizedMessage ?: "Download unavailable for this source.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        onNotInterested = { track ->
                            playerViewModel.markTrackNotInterested(track)
                            Toast.makeText(
                                context,
                                "Marked \"${track.title}\" as not interested",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onBack = { navigateToTab("home") }
                    )
                }

                composable("library") {
                    LibraryScreen(
                        playlists = playlists,
                        deviceTracks = deviceTracks,
                        isScanningDevice = isScanningDevice,
                        hasStoragePermission = hasStoragePermission,
                        deviceErrorMessage = deviceErrorMessage,
                        selectedPlaylistId = selectedPlaylistId,
                        currentTrackId = playerState.currentTrack?.videoId,
                        favoriteIds = favoriteIds,
                        onSelectPlaylist = { selectedPlaylistId = it },
                        onRequestStoragePermission = ::requestAudioLibraryPermission,
                        onRefreshDeviceLibrary = { playlistViewModel.refreshDeviceLibrary() },
                        onCreatePlaylist = { name ->
                            val created = playlistViewModel.createPlaylist(name)
                            if (created != null) {
                                selectedPlaylistId = created.id
                            }
                        },
                        onRenamePlaylist = { id, newName ->
                            playlistViewModel.renamePlaylist(id, newName)
                        },
                        onDeletePlaylist = { playlist ->
                            val removed = playlistViewModel.deletePlaylist(playlist.id)
                            if (removed != null) {
                                undoToastState.show(
                                    message = "Deleted \"${playlist.name}\"",
                                    onUndo = {
                                        playlistViewModel.restorePlaylist(removed.first, removed.second)
                                    }
                                )
                            }
                        },
                        onPlayTracks = { tracks, index, title, shuffle ->
                            playerViewModel.playQueue(
                                tracks = tracks,
                                startIndex = index,
                                title = title,
                                forceShuffle = if (shuffle) true else null
                            )
                        },
                        onToggleFavorite = { track ->
                            playlistViewModel.toggleFavorite(track)
                        },
                        onAddToPlaylist = { track ->
                            trackForPlaylistSheet = track
                        },
                        onPlayNext = { track ->
                            playerViewModel.playNext(track)
                        },
                        onAddToQueue = { track ->
                            playerViewModel.addToQueue(track)
                        },
                        onRemoveTrackFromPlaylist = { playlist, track ->
                            val removed = playlistViewModel.removeTrackFromPlaylist(playlist.id, track.videoId)
                            if (removed != null) {
                                undoToastState.show(
                                    message = "Removed \"${track.title}\"",
                                    onUndo = {
                                        playlistViewModel.insertTrackInPlaylist(
                                            playlist.id,
                                            removed.first,
                                            removed.second
                                        )
                                    }
                                )
                            }
                        },
                        onNavigateToSearch = { navigateToTab("search") },
                        onOpenImportPlaylist = { openSubScreen("import_playlist") },
                        onOpenOfflineLibrary = { openSubScreen("offline_library") },
                        onOpenSoundCapsule = { openSubScreen("sound_capsule") },
                        onDownloadPermittedPlaylist = { playlist ->
                            val (started, restricted) = offlineLibraryViewModel.downloadPermittedPlaylistTracks(playlist)
                            val msg = when {
                                started > 0 && restricted > 0 ->
                                    "Downloading $started permitted tracks ($restricted DRM/streaming tracks skipped)"
                                started > 0 ->
                                    "Downloading $started permitted tracks to Offline Music"
                                else ->
                                    "No open-license tracks to download ($restricted YouTube/Spotify tracks cannot be downloaded)"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        },
                        onOpenSettings = ::openSettings
                    )
                }

                composable("settings") {
                    SettingsScreen(
                        settings = settings,
                        spotifyAuthState = spotifyAuthState,
                        storageSummary = storageSummary,
                        appVersionLabel = settingsViewModel.appVersionLabel,
                        onSetThemeMode = settingsViewModel::setThemeMode,
                        onSetAmoledDark = settingsViewModel::setAmoledDarkEnabled,
                        onSetDynamicColors = settingsViewModel::setDynamicColorsEnabled,
                        onSetLiquidGlass = settingsViewModel::setLiquidGlassEnabled,
                        onSetAccentColor = settingsViewModel::setAccentColor,
                        onResetAccentColor = settingsViewModel::resetAccentColor,
                        onSetFrostedIntensity = settingsViewModel::setFrostedIntensity,
                        onSetAnimationsEnabled = settingsViewModel::setAnimationsEnabled,
                        onResetAppearance = settingsViewModel::resetAppearanceToDefault,
                        onSetHapticsEnabled = settingsViewModel::setHapticsEnabled,
                        onSetHapticIntensity = settingsViewModel::setHapticIntensity,
                        onSetNotificationsEnabled = settingsViewModel::setNotificationsEnabled,
                        onSetWifiQuality = settingsViewModel::setWifiStreamingQuality,
                        onSetMobileQuality = settingsViewModel::setMobileStreamingQuality,
                        onSetDownloadQuality = settingsViewModel::setDownloadQuality,
                        onSetVideoQuality = settingsViewModel::setVideoDefaultQuality,
                        onSetVideoCaptions = settingsViewModel::setVideoCaptionsEnabled,
                        onSetLyricsAutoScroll = settingsViewModel::setLyricsAutoScroll,
                        onSetLyricsProviderPref = settingsViewModel::setLyricsProviderPref,
                        onTogglePreferredGenre = settingsViewModel::togglePreferredGenre,
                        onTogglePreferredMood = settingsViewModel::togglePreferredMood,
                        onSetAllowExplicit = settingsViewModel::setAllowExplicitContent,
                        onSetAvoidRecentlyPlayed = settingsViewModel::setAvoidRecentlyPlayed,
                        onSetSpotifyClientId = settingsViewModel::setSpotifyClientId,
                        onDisconnectSpotify = SpotifyAuthManager::disconnect,
                        onOpenOfflineLibrary = { openSubScreen("offline_library") },
                        onOpenRingtoneEditor = {
                            trackForRingtoneEditor = null
                            openSubScreen("ringtone_editor")
                        },
                        onOpenAbout = { openSubScreen("about") },
                        onClearCache = {
                            settingsViewModel.clearCache()
                            offlineLibraryViewModel.refreshStorage()
                        },
                        onClearSearchHistory = settingsViewModel::clearSearchHistory,
                        onResetAllSettings = settingsViewModel::resetAllSettings,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable("about") {
                    AboutScreen(
                        appVersionLabel = settingsViewModel.appVersionLabel,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable("sound_capsule") {
                    SoundCapsuleScreen(
                        state = soundCapsuleState,
                        spotifyAuthState = spotifyAuthState,
                        onSelectFilter = soundCapsuleViewModel::selectFilter,
                        onToggleIncludeSpotify = soundCapsuleViewModel::setIncludeSpotifySynced,
                        onSyncSpotifyHistory = soundCapsuleViewModel::syncSpotifyHistory,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable("import_playlist") {
                    ImportPlaylistScreen(
                        state = importState,
                        spotifyAuthState = spotifyAuthState,
                        spotifyClientId = settings.spotifyClientId,
                        backendSpotifyConfigured = false,
                        onUrlChanged = playlistImportViewModel::onUrlChanged,
                        onFetchPlaylist = playlistImportViewModel::fetchPlaylist,
                        onSetMatchFilter = playlistImportViewModel::setMatchFilter,
                        onSelectAllMatched = playlistImportViewModel::selectAllMatchedTracks,
                        onClearAllSelected = playlistImportViewModel::clearAllSelectedTracks,
                        onToggleTrackIncluded = playlistImportViewModel::toggleTrackIncluded,
                        onSelectCandidate = playlistImportViewModel::selectMatchCandidate,
                        onSearchReplacement = playlistImportViewModel::searchReplacement,
                        onClearReplacementSearch = playlistImportViewModel::clearReplacementSearch,
                        onImportToLibrary = playlistImportViewModel::importToLibrary,
                        onOpenImportedPlaylist = { id ->
                            selectedPlaylistId = id
                            navController.popBackStack()
                            navigateToTab("library")
                        },
                        onSaveSpotifyClientId = settingsViewModel::setSpotifyClientId,
                        onDisconnectSpotify = playlistImportViewModel::disconnectSpotify,
                        onReset = playlistImportViewModel::resetImport,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable("offline_library") {
                    OfflineLibraryScreen(
                        downloads = offlineDownloads,
                        storageSummary = storageSummary,
                        catalogState = openCatalogState,
                        currentTrackId = playerState.currentTrack?.videoId,
                        onSearchOpenCatalog = offlineLibraryViewModel::searchOpenCatalog,
                        onDownloadCatalogTrack = { track, formatOption ->
                            offlineLibraryViewModel.downloadCatalogTrack(track, formatOption)
                        },
                        onDownloadDirectUrl = offlineLibraryViewModel::downloadDirectAudioUrl,
                        onImportLocalUri = offlineLibraryViewModel::importLocalDocumentUri,
                        onPauseDownload = offlineLibraryViewModel::pauseDownload,
                        onResumeDownload = offlineLibraryViewModel::resumeDownload,
                        onCancelDownload = offlineLibraryViewModel::cancelDownload,
                        onRemoveDownload = offlineLibraryViewModel::removeDownload,
                        onClearStreamCache = offlineLibraryViewModel::clearStreamCache,
                        onPlayTracks = { tracks, index, title ->
                            playerViewModel.playQueue(
                                tracks = tracks,
                                startIndex = index,
                                title = title
                            )
                        },
                        onOpenRingtoneEditor = { track ->
                            trackForRingtoneEditor = track
                            openSubScreen("ringtone_editor")
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable("ringtone_editor") {
                    val offlineCompletedTracks = remember(offlineDownloads) {
                        offlineDownloads
                            .filter { it.status == com.pocketdev.sonance2.data.DownloadStatus.COMPLETED }
                            .map { it.toMusicTrack() }
                    }
                    val eligibleTracks = remember(deviceTracks, offlineCompletedTracks) {
                        (offlineCompletedTracks + deviceTracks)
                            .filter(RingtoneAudioEngine::isEligibleLocalTrack)
                            .distinctBy { it.localUri }
                    }
                    RingtoneEditorScreen(
                        eligibleLocalTracks = eligibleTracks,
                        initialTrack = trackForRingtoneEditor,
                        onBack = { navController.popBackStack() }
                    )
                }
            }

            } // End Live GPU Backdrop Source Box

            // Floating MiniPlayer + Floating Liquid Glass Bottom Nav Bar (sibling AFTER backdrop source!)
            // All controls remain 100% interactive during collapse/expansion transitions.
            if (!isSettingsRoute && exp < 0.99f) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(10f)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 10.dp)
                ) {
                    AnimatedVisibility(
                        visible = playerState.currentTrack != null,
                        enter = SonanceMotion.miniPlayerEnter(motionEnabled),
                        exit = SonanceMotion.miniPlayerExit(motionEnabled)
                    ) {
                        val currentId = playerState.currentTrack?.videoId
                        MiniPlayer(
                            playerState = playerState,
                            isFavorite = currentId != null && currentId in favoriteIds,
                            dynamicAccent = dynamicBarAccent,
                            backdropState = overlayBackdropState,
                            onTap = { showNowPlaying = true },
                            onPlayPause = { playerViewModel.togglePlayPause() },
                            onSkipNext = { playerViewModel.skipNext() },
                            onToggleFavorite = {
                                playerState.currentTrack?.let { playlistViewModel.toggleFavorite(it) }
                            },
                            modifier = Modifier.graphicsLayer {
                                translationY = -exp * 42.dp.toPx()
                                val s = 1f + 0.03f * exp
                                scaleX = s
                                scaleY = s
                                alpha = (1f - exp * 1.55f).coerceIn(0f, 1f)
                            }
                        )
                    }

                    if (!isSubRoute) {
                        FloatingFrostedNavBar(
                            currentRoute = currentRoute,
                            dynamicAccent = dynamicBarAccent,
                            backdropState = overlayBackdropState,
                            onSelectRoute = ::navigateToTab,
                            modifier = Modifier.graphicsLayer {
                                translationY = exp * 36.dp.toPx()
                                alpha = (1f - exp * 1.7f).coerceIn(0f, 1f)
                            }
                        )
                    }
                }
            }

            // Continuous morphing Expanded Now Playing layer (grows seamlessly from MiniPlayer geometry!)
            if (exp > 0.005f && playerState.currentTrack != null) {
                val currentTrack = playerState.currentTrack!!
                val trackDownloadState = remember(currentTrack, offlineDownloads) {
                    OfflineDownloadRepository.resolveTrackDownloadState(currentTrack, offlineDownloads)
                }
                val morphCorner = RoundedCornerShape((28f * (1f - exp)).dp)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(20f)
                        .graphicsLayer {
                            translationY = screenHeightPx * (1f - exp) * 0.50f
                            val scale = 0.94f + 0.06f * exp
                            scaleX = scale
                            scaleY = scale
                            alpha = (exp * 2.1f).coerceIn(0f, 1f)
                            shape = morphCorner
                            clip = exp < 0.99f
                        }
                ) {
                    NowPlayingScreen(
                        playerState = playerState,
                        exoPlayer = playerViewModel.getPlayerInstance(),
                        isFavorite = currentTrack.videoId in favoriteIds,
                        lyricsAutoScroll = settings.lyricsAutoScroll,
                        lyricsDisplayMode = settings.lyricsDisplayMode,
                        selectedLyricsProvider = settings.lyricsProviderPref,
                        trackDownloadState = trackDownloadState,
                        onPlayPause = { playerViewModel.togglePlayPause() },
                        onSeek = { playerViewModel.seekTo(it) },
                        onSeekMs = { playerViewModel.seekToPositionMs(it) },
                        onSkipNext = { playerViewModel.skipNext() },
                        onSkipPrevious = { playerViewModel.skipPrevious() },
                        onToggleShuffle = { playerViewModel.toggleShuffle() },
                        onCycleRepeat = { playerViewModel.cycleRepeatMode() },
                        onToggleFavorite = { track -> playlistViewModel.toggleFavorite(track) },
                        onAddToPlaylist = { track -> trackForPlaylistSheet = track },
                        onSetVideoMode = { enabled -> playerViewModel.setVideoMode(enabled) },
                        onSelectVideoQuality = { opt -> playerViewModel.selectVideoQuality(opt) },
                        onSelectSubtitle = { sub -> playerViewModel.selectSubtitle(sub) },
                        onOpenRingtoneEditor = { track ->
                            showNowPlaying = false
                            trackForRingtoneEditor = track
                            openSubScreen("ringtone_editor")
                        },
                        onRequestDownload = { track -> offlineLibraryViewModel.requestTrackDownload(track) },
                        onPauseDownload = { id -> offlineLibraryViewModel.pauseDownload(id) },
                        onResumeDownload = { id -> offlineLibraryViewModel.resumeDownload(id) },
                        onCancelDownload = { id -> offlineLibraryViewModel.cancelDownload(id) },
                        onOpenOfflineLibrary = {
                            showNowPlaying = false
                            openSubScreen("offline_library")
                        },
                        onPlayQueueIndex = { idx -> playerViewModel.playQueueIndex(idx) },
                        onRemoveQueueIndex = { idx -> playerViewModel.removeFromQueue(idx) },
                        onRetryTrack = { playerViewModel.retryCurrentTrack() },
                        onSearchAlternatives = { playerViewModel.searchAlternativesForCurrentTrack() },
                        onSelectAlternative = { alt -> playerViewModel.selectAlternativeTrack(alt) },
                        onRetryLyrics = { playerViewModel.retryLyrics() },
                        onSelectLyricsProvider = { pref -> playerViewModel.selectLyricsProvider(pref) },
                        onSelectLyricsDisplayMode = { mode -> settingsViewModel.setLyricsDisplayMode(mode) },
                        onSelectStreamQuality = { pref -> playerViewModel.setStreamQualityPreference(pref) },
                        onUpgradeStreamQuality = { playerViewModel.upgradeToHighestAvailableQuality() },
                        onStartSleepTimerMinutes = { mins, fade -> playerViewModel.startSleepTimerMinutes(mins, fade) },
                        onStartSleepTimerEndOfTrack = { fade -> playerViewModel.startSleepTimerEndOfTrack(fade) },
                        onStartSleepTimerEndOfPlaylist = { fade -> playerViewModel.startSleepTimerEndOfPlaylist(fade) },
                        onPauseSleepTimer = { playerViewModel.pauseSleepTimer() },
                        onResumeSleepTimer = { playerViewModel.resumeSleepTimer() },
                        onCancelSleepTimer = { playerViewModel.cancelSleepTimer() },
                        onSetSleepFadeOut = { sec -> playerViewModel.setSleepTimerFadeOut(sec) },
                        onCollapseDragDelta = { dragDyPx ->
                            playerAnimScope.launch {
                                val next = (expandProgress.value - dragDyPx / (screenHeightPx * 0.65f))
                                    .coerceIn(0f, 1f)
                                expandProgress.snapTo(next)
                            }
                        },
                        onCollapseDragEnd = {
                            val shouldClose = expandProgress.value < 0.78f
                            if (shouldClose) {
                                showNowPlaying = false
                            } else {
                                playerAnimScope.launch {
                                    expandProgress.animateTo(1f, SonanceMotion.expressiveSpring(motionEnabled))
                                }
                            }
                        },
                        onBack = { showNowPlaying = false }
                    )
                }
            }

            UndoToastHost(
                state = undoToastState,
                modifier = Modifier
                    .zIndex(30f)
                    .padding(
                        bottom = if (playerState.currentTrack != null && !showNowPlaying && !isSettingsRoute) 88.dp else 8.dp
                    )
            )
        }
    }

    trackForPlaylistSheet?.let { track ->
        AddToPlaylistSheet(
            track = track,
            playlists = playlists,
            onSelectPlaylist = { playlist: Playlist ->
                val added = playlistViewModel.addTrackToPlaylist(playlist.id, track)
                if (added) {
                    undoToastState.show(
                        message = "Added to \"${playlist.name}\"",
                        onUndo = {
                            playlistViewModel.removeTrackFromPlaylist(playlist.id, track.videoId)
                        }
                    )
                }
            },
            onCreateNewPlaylist = { name ->
                val created = playlistViewModel.createPlaylist(name, initialTrack = track)
                if (created != null) {
                    undoToastState.show(
                        message = "Created \"${created.name}\" & added track",
                        onUndo = { playlistViewModel.deletePlaylist(created.id) }
                    )
                }
            },
            onDismiss = { trackForPlaylistSheet = null }
        )
    }

    if (showCreatePlaylistDialog) {
        PlaylistNameDialog(
            title = "Create playlist",
            confirmLabel = "Create",
            onDismiss = { showCreatePlaylistDialog = false },
            onConfirm = { name ->
                showCreatePlaylistDialog = false
                val created = playlistViewModel.createPlaylist(name)
                if (created != null) {
                    selectedPlaylistId = created.id
                    navigateToTab("library")
                }
            }
        )
    }
}

/**
 * Deterministic navigation routing policy for Sonance's 5 top-level tabs and sub-screens.
 * Extracted as pure logic so tab switching, deduplication, and sub-route detection are unit-testable.
 */
object SonanceNavPolicy {
    val TOP_LEVEL_ROUTES: List<String> = listOf("home", "radio", "search", "library", "tools")
    val SUB_ROUTES: Set<String> = setOf(
        "settings",
        "about",
        "sound_capsule",
        "import_playlist",
        "offline_library",
        "ringtone_editor"
    )

    fun isTopLevelRoute(route: String?): Boolean = route != null && route in TOP_LEVEL_ROUTES

    fun isSubRoute(route: String?): Boolean = route != null && route in SUB_ROUTES

    fun resolveTabIndex(route: String?): Int =
        TOP_LEVEL_ROUTES.indexOf(route).takeIf { it >= 0 } ?: 0

    fun shouldResetLibrarySelection(
        targetRoute: String,
        currentRoute: String?,
        selectedPlaylistId: String?
    ): Boolean = targetRoute == "library" && currentRoute == "library" && selectedPlaylistId != null
}

private data class NavTabSpec(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

@Composable
private fun FloatingFrostedNavBar(
    currentRoute: String?,
    dynamicAccent: Color? = null,
    backdropState: LiquidGlassBackdropState? = null,
    onSelectRoute: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = SonanceTheme.colors
    val haptics = LocalHaptics.current
    val motionEnabled = SonanceMotion.effectiveAnimationsEnabled()
    val coroutineScope = rememberCoroutineScope()
    val tabs = remember {
        listOf(
            NavTabSpec("home", "Home", Icons.Filled.Home, Icons.Outlined.Home),
            NavTabSpec("radio", "Radio", Icons.Filled.Radio, Icons.Outlined.Radio),
            NavTabSpec("search", "Search", Icons.Filled.Search, Icons.Outlined.Search),
            NavTabSpec("library", "Library", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic),
            NavTabSpec("tools", "Tools", Icons.Filled.Build, Icons.Outlined.Build)
        )
    }
    val selectedIdx = remember(currentRoute) {
        SonanceNavPolicy.resolveTabIndex(currentRoute)
    }
    val activeAccent by animateColorAsState(
        targetValue = dynamicAccent ?: colors.accent,
        animationSpec = SonanceMotion.paletteColorSpec(motionEnabled),
        label = "navAccent"
    )
    val capsuleShape = SonanceLayoutTokens.PillShape

    // Physics-driven continuous fractional index + velocity-reactive droplet stretch
    val pillIndex = remember { Animatable(selectedIdx.toFloat()) }
    var isDraggingPill by remember { mutableStateOf(false) }
    var lastHapticTabIdx by remember { mutableIntStateOf(selectedIdx) }

    LaunchedEffect(selectedIdx, isDraggingPill, motionEnabled) {
        if (!isDraggingPill) {
            if (motionEnabled) {
                pillIndex.animateTo(
                    targetValue = selectedIdx.toFloat(),
                    animationSpec = SonanceMotion.pillGlideSpring(true)
                )
            } else {
                pillIndex.snapTo(selectedIdx.toFloat())
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .fillMaxWidth()
            .liquidGlassSurface(
                shape = capsuleShape,
                tintColor = activeAccent,
                tintStrength = 0.08f,
                elevated = true,
                elevation = 10.dp,
                backdropState = backdropState,
                refractionStrengthDp = 15.dp,
                bezelWidthDp = 26.dp,
                microBlurDp = 3.0.dp,
                dispersion = 0.08f
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .padding(horizontal = 5.dp, vertical = 5.dp)
    ) {
        val tabWidth = maxWidth / tabs.size
        val tabCount = tabs.size
        val currentFraction = pillIndex.value.coerceIn(0f, (tabCount - 1).toFloat())

        // Fluid elastic lens stretch proportional to in-flight velocity / travel distance
        val travelDelta = abs(currentFraction - selectedIdx.toFloat()).coerceIn(0f, 1.5f)
        val stretchFactor = if (motionEnabled) {
            (travelDelta * 0.16f + if (isDraggingPill) 0.08f else 0f).coerceIn(0f, 0.22f)
        } else 0f
        val lensWidth = tabWidth * (1f + stretchFactor)
        val rawOffset = tabWidth * currentFraction - (lensWidth - tabWidth) * 0.5f
        val maxOffset = (maxWidth - lensWidth).coerceAtLeast(0.dp)
        val clampedOffset = rawOffset.coerceIn(0.dp, maxOffset)

        // Interactive horizontal scrub overlay on the bar row: activates ONLY after drag slop,
        // so normal taps hit tabs directly with zero interference!
        val dragModifier = Modifier.pointerInput(tabCount, maxWidth) {
            val slotPx = (size.width.toFloat() / tabCount).coerceAtLeast(1f)
            detectHorizontalDragGestures(
                onDragStart = { startOffset ->
                    isDraggingPill = true
                    val startFrac = ((startOffset.x / slotPx) - 0.5f).coerceIn(0f, (tabCount - 1).toFloat())
                    lastHapticTabIdx = startFrac.roundToInt().coerceIn(0, tabCount - 1)
                    coroutineScope.launch { pillIndex.snapTo(startFrac) }
                },
                onHorizontalDrag = { change, dragAmount ->
                    change.consume()
                    val nextFrac = (pillIndex.value + dragAmount / slotPx).coerceIn(0f, (tabCount - 1).toFloat())
                    val hoveredIdx = nextFrac.roundToInt().coerceIn(0, tabCount - 1)
                    if (hoveredIdx != lastHapticTabIdx) {
                        lastHapticTabIdx = hoveredIdx
                        haptics.selection()
                    }
                    coroutineScope.launch { pillIndex.snapTo(nextFrac) }
                },
                onDragEnd = {
                    val targetIdx = pillIndex.value.roundToInt().coerceIn(0, tabCount - 1)
                    isDraggingPill = false
                    val targetRoute = tabs[targetIdx].route
                    onSelectRoute(targetRoute)
                    coroutineScope.launch {
                        pillIndex.animateTo(
                            targetValue = targetIdx.toFloat(),
                            animationSpec = SonanceMotion.pillGlideSpring(motionEnabled)
                        )
                    }
                },
                onDragCancel = {
                    isDraggingPill = false
                    coroutineScope.launch {
                        pillIndex.animateTo(
                            targetValue = selectedIdx.toFloat(),
                            animationSpec = SonanceMotion.pillGlideSpring(motionEnabled)
                        )
                    }
                }
            )
        }

        // Continuously gliding Liquid Glass curved lens pill (optically refracts live scrolling screen!)
        Box(
            modifier = Modifier
                .offset(x = clampedOffset)
                .width(lensWidth)
                .height(SonanceLayoutTokens.NavBarHeight)
                .padding(horizontal = 2.dp)
                .liquidGlassLensPill(
                    accent = activeAccent,
                    isDark = colors.isDark,
                    liquidGlassEnabled = colors.liquidGlassEnabled,
                    backdropState = backdropState
                )
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(SonanceLayoutTokens.NavBarHeight)
                .then(dragModifier),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { idx, tab ->
                // Continuous proximity illumination as the glass lens glides over each icon
                val proximity = (1f - abs(currentFraction - idx.toFloat())).coerceIn(0f, 1f)
                val selected = idx == selectedIdx && !isDraggingPill
                val itemColor = androidx.compose.ui.graphics.lerp(
                    colors.textSecondary,
                    activeAccent,
                    proximity
                )
                val iconScale = 0.94f + 0.14f * proximity
                val interactionSource = remember(tab.route) { MutableInteractionSource() }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(capsuleShape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) { onSelectRoute(tab.route) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (proximity > 0.5f || selected) tab.selectedIcon else tab.unselectedIcon,
                        contentDescription = tab.label,
                        tint = itemColor,
                        modifier = Modifier
                            .size(21.dp)
                            .scale(iconScale)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        fontSize = 10.sp,
                        fontWeight = if (proximity > 0.5f || selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = itemColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
