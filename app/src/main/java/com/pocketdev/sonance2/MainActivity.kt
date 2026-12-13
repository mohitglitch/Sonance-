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
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.pocketdev.sonance2.player.AiPlaylistViewModel
import com.pocketdev.sonance2.player.OfflineLibraryViewModel
import com.pocketdev.sonance2.player.PlayerViewModel
import com.pocketdev.sonance2.player.PlaylistImportViewModel
import com.pocketdev.sonance2.player.PlaylistViewModel
import com.pocketdev.sonance2.player.SearchViewModel
import com.pocketdev.sonance2.player.SettingsViewModel
import com.pocketdev.sonance2.player.SoundCapsuleViewModel
import com.pocketdev.sonance2.ui.components.AddToPlaylistSheet
import com.pocketdev.sonance2.ui.components.FrostedGlassBackdrop
import com.pocketdev.sonance2.ui.components.MiniPlayer
import com.pocketdev.sonance2.ui.components.PlaylistNameDialog
import com.pocketdev.sonance2.ui.components.UndoToastHost
import com.pocketdev.sonance2.ui.components.frostedGlassSurface
import com.pocketdev.sonance2.ui.components.rememberUndoToastState
import com.pocketdev.sonance2.ui.screens.AiPlaylistScreen
import com.pocketdev.sonance2.ui.screens.DEVICE_LIBRARY_ID
import com.pocketdev.sonance2.ui.screens.HomeScreen
import com.pocketdev.sonance2.ui.screens.ImportPlaylistScreen
import com.pocketdev.sonance2.ui.screens.LibraryScreen
import com.pocketdev.sonance2.ui.screens.NowPlayingScreen
import com.pocketdev.sonance2.ui.screens.OfflineLibraryScreen
import com.pocketdev.sonance2.ui.screens.RingtoneEditorScreen
import com.pocketdev.sonance2.ui.screens.SearchScreen
import com.pocketdev.sonance2.ui.screens.SettingsScreen
import com.pocketdev.sonance2.ui.screens.SoundCapsuleScreen
import com.pocketdev.sonance2.ui.theme.SonanceTheme
import com.pocketdev.sonance2.util.HapticManager
import com.pocketdev.sonance2.util.LocalHaptics
import com.pocketdev.sonance2.util.SonanceNotificationManager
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

            SonanceTheme(settings = settings) {
                val isDark = SonanceTheme.colors.isDark
                SideEffect {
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
    val aiPlaylistViewModel: AiPlaylistViewModel = viewModel()
    val soundCapsuleViewModel: SoundCapsuleViewModel = viewModel()
    val playlistImportViewModel: PlaylistImportViewModel = viewModel()
    val offlineLibraryViewModel: OfflineLibraryViewModel = viewModel()

    val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
    val backendStatus by settingsViewModel.backendStatus.collectAsStateWithLifecycle()
    val playerState by playerViewModel.state.collectAsStateWithLifecycle()
    val searchState by searchViewModel.state.collectAsStateWithLifecycle()
    val aiState by aiPlaylistViewModel.state.collectAsStateWithLifecycle()
    val localAiState by aiPlaylistViewModel.localAiState.collectAsStateWithLifecycle()
    val cloudAiState by aiPlaylistViewModel.cloudAiState.collectAsStateWithLifecycle()
    val credentialState by aiPlaylistViewModel.credentialState.collectAsStateWithLifecycle()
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
        if (currentRoute == route) return
        haptics.selection()
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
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
            "home", "search", "ai_mix" -> navigateToTab(route)
            "settings", "sound_capsule", "import_playlist", "offline_library", "ringtone_editor" -> {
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

    val subRoutes = remember {
        setOf("settings", "sound_capsule", "import_playlist", "offline_library", "ringtone_editor")
    }
    val isSubRoute = currentRoute in subRoutes
    val isSettingsRoute = currentRoute == "settings"

    Box(modifier = Modifier.fillMaxSize()) {
        FrostedGlassBackdrop()

        Box(modifier = Modifier.fillMaxSize()) {
            NavHost(
                navController = navController,
                startDestination = "home",
                modifier = Modifier.fillMaxSize()
            ) {
                composable("home") {
                    HomeScreen(
                        playlists = playlists,
                        recentlyPlayed = recentlyPlayed,
                        deviceTracks = deviceTracks,
                        hasStoragePermission = hasStoragePermission,
                        currentTrackId = playerState.currentTrack?.videoId,
                        favoriteIds = favoriteIds,
                        onNavigateToSearch = { navigateToTab("search") },
                        onNavigateToAiMix = { navigateToTab("ai_mix") },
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
                        onOpenSettings = ::openSettings,
                        onGenreClick = { genre ->
                            searchViewModel.search(genre)
                            navigateToTab("search")
                        },
                        onOpenPlaylist = { playlistId ->
                            selectedPlaylistId = playlistId
                            navigateToTab("library")
                        },
                        onOpenDeviceLibrary = {
                            selectedPlaylistId = DEVICE_LIBRARY_ID
                            navigateToTab("library")
                        },
                        onRequestStoragePermission = ::requestAudioLibraryPermission,
                        onCreatePlaylistClick = { showCreatePlaylistDialog = true },
                        onPlayTrackQueue = { tracks, index, title, shuffle ->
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
                        }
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
                        onBack = { navigateToTab("home") }
                    )
                }

                composable("ai_mix") {
                    AiPlaylistScreen(
                        state = aiState,
                        settings = settings,
                        localAiState = localAiState,
                        cloudAiState = cloudAiState,
                        credentialState = credentialState,
                        currentTrackId = playerState.currentTrack?.videoId,
                        onSelectEngine = aiPlaylistViewModel::selectEngine,
                        onSelectLocalVariant = aiPlaylistViewModel::selectLocalVariant,
                        onDownloadLocalModel = aiPlaylistViewModel::downloadLocalModel,
                        onCancelLocalDownload = aiPlaylistViewModel::cancelLocalModelDownload,
                        onDeleteLocalModel = aiPlaylistViewModel::deleteLocalModel,
                        onUnloadLocalModel = aiPlaylistViewModel::unloadLocalModel,
                        onSaveOpenRouterKey = aiPlaylistViewModel::saveOpenRouterApiKey,
                        onClearOpenRouterKey = aiPlaylistViewModel::clearOpenRouterApiKey,
                        onSelectOpenRouterModel = aiPlaylistViewModel::selectOpenRouterModel,
                        onRefreshOpenRouterModels = aiPlaylistViewModel::refreshOpenRouterFreeModels,
                        onToggleMood = aiPlaylistViewModel::toggleMood,
                        onCustomMoodChanged = aiPlaylistViewModel::setCustomMood,
                        onSelectActivity = aiPlaylistViewModel::selectActivity,
                        onToggleGenre = aiPlaylistViewModel::toggleGenre,
                        onFavoriteArtistsChanged = aiPlaylistViewModel::setFavoriteArtistsInput,
                        onSelectLanguage = aiPlaylistViewModel::setLanguage,
                        onSelectDecade = aiPlaylistViewModel::setDecade,
                        onEnergyChanged = aiPlaylistViewModel::setEnergyLevel,
                        onSelectBpmRange = aiPlaylistViewModel::setBpmRange,
                        onSelectDuration = aiPlaylistViewModel::setDurationMinutes,
                        onExplicitChanged = aiPlaylistViewModel::setExplicitAllowed,
                        onAvoidRecentChanged = aiPlaylistViewModel::setAvoidRecentlyPlayed,
                        onNaturalPromptChanged = aiPlaylistViewModel::setNaturalPrompt,
                        onRefinementPromptChanged = aiPlaylistViewModel::setRefinementPrompt,
                        onApplyNaturalExample = aiPlaylistViewModel::applyNaturalExample,
                        onGenerate = { engineOverride ->
                            aiPlaylistViewModel.generatePlaylist(engineOverride)
                        },
                        onCancelGeneration = aiPlaylistViewModel::cancelGeneration,
                        onRegeneratePlaylist = aiPlaylistViewModel::regenerateCurrentPlaylist,
                        onRefine = aiPlaylistViewModel::refineCurrentPlaylist,
                        onRegenerateTrack = aiPlaylistViewModel::regenerateTrack,
                        onRemoveTrack = aiPlaylistViewModel::removeTrack,
                        onMoveTrack = aiPlaylistViewModel::moveTrack,
                        onRenameGenerated = aiPlaylistViewModel::updatePlaylistTitle,
                        onSavePlaylist = { aiPlaylistViewModel.savePlaylistToLibrary() },
                        onBuildShareText = aiPlaylistViewModel::buildShareText,
                        onPlayTracks = { tracks, index, title, shuffle ->
                            playerViewModel.playQueue(
                                tracks = tracks,
                                startIndex = index,
                                title = title,
                                forceShuffle = if (shuffle) true else null
                            )
                        },
                        onOpenSavedPlaylist = { id ->
                            selectedPlaylistId = id
                            navigateToTab("library")
                        },
                        onOpenSettings = ::openSettings,
                        onDismissError = aiPlaylistViewModel::dismissError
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
                        onNavigateToAiMix = { navigateToTab("ai_mix") },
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
                        backendStatus = backendStatus,
                        localAiState = localAiState,
                        cloudAiState = cloudAiState,
                        credentialState = credentialState,
                        spotifyAuthState = spotifyAuthState,
                        storageSummary = storageSummary,
                        appVersionLabel = settingsViewModel.appVersionLabel,
                        onSetThemeMode = settingsViewModel::setThemeMode,
                        onSetAmoledDark = settingsViewModel::setAmoledDarkEnabled,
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
                        onSetAiEngineMode = aiPlaylistViewModel::selectEngine,
                        onSetOpenRouterDailyLimit = settingsViewModel::setOpenRouterDailyLimit,
                        onSelectLocalVariant = aiPlaylistViewModel::selectLocalVariant,
                        onDownloadLocalModel = aiPlaylistViewModel::downloadLocalModel,
                        onCancelLocalDownload = aiPlaylistViewModel::cancelLocalModelDownload,
                        onDeleteLocalModel = aiPlaylistViewModel::deleteLocalModel,
                        onUnloadLocalModel = aiPlaylistViewModel::unloadLocalModel,
                        onSaveOpenRouterKey = aiPlaylistViewModel::saveOpenRouterApiKey,
                        onClearOpenRouterKey = aiPlaylistViewModel::clearOpenRouterApiKey,
                        onSelectOpenRouterModel = aiPlaylistViewModel::selectOpenRouterModel,
                        onRefreshOpenRouterModels = aiPlaylistViewModel::refreshOpenRouterFreeModels,
                        onSetDefaultDuration = settingsViewModel::setDefaultPlaylistDuration,
                        onTogglePreferredGenre = settingsViewModel::togglePreferredGenre,
                        onTogglePreferredMood = settingsViewModel::togglePreferredMood,
                        onSetAllowExplicit = settingsViewModel::setAllowExplicitContent,
                        onSetAvoidRecentlyPlayed = settingsViewModel::setAvoidRecentlyPlayed,
                        onSetBackendConfig = settingsViewModel::setAiBackendConfig,
                        onClearBackendConfig = settingsViewModel::clearBackendConfig,
                        onTestBackend = settingsViewModel::testBackendConnection,
                        onSetSpotifyClientId = settingsViewModel::setSpotifyClientId,
                        onDisconnectSpotify = SpotifyAuthManager::disconnect,
                        onOpenOfflineLibrary = { openSubScreen("offline_library") },
                        onOpenRingtoneEditor = {
                            trackForRingtoneEditor = null
                            openSubScreen("ringtone_editor")
                        },
                        onClearCache = {
                            settingsViewModel.clearCache()
                            offlineLibraryViewModel.refreshStorage()
                        },
                        onClearSearchHistory = settingsViewModel::clearSearchHistory,
                        onResetAllSettings = settingsViewModel::resetAllSettings,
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
                        backendSpotifyConfigured = backendStatus.spotifyConfigured,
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

            // Floating MiniPlayer + Floating Frosted Bottom Nav Bar
            if (!isSettingsRoute) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 10.dp)
                ) {
                    AnimatedVisibility(
                        visible = playerState.currentTrack != null,
                        enter = slideInVertically(
                            initialOffsetY = { it },
                            animationSpec = spring(dampingRatio = 0.8f, stiffness = 320f)
                        ) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                    ) {
                        val currentId = playerState.currentTrack?.videoId
                        MiniPlayer(
                            playerState = playerState,
                            isFavorite = currentId != null && currentId in favoriteIds,
                            onTap = { showNowPlaying = true },
                            onPlayPause = { playerViewModel.togglePlayPause() },
                            onSkipNext = { playerViewModel.skipNext() },
                            onToggleFavorite = {
                                playerState.currentTrack?.let { playlistViewModel.toggleFavorite(it) }
                            }
                        )
                    }

                    if (!isSubRoute) {
                        FloatingFrostedNavBar(
                            currentRoute = currentRoute,
                            onSelectRoute = ::navigateToTab
                        )
                    }
                }
            }
        }

        // Full-screen Now Playing overlay
        AnimatedVisibility(
            visible = showNowPlaying && playerState.currentTrack != null,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 320f)
            ) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
        ) {
            val currentTrack = playerState.currentTrack
            val trackDownloadState = remember(currentTrack, offlineDownloads) {
                if (currentTrack != null) {
                    OfflineDownloadRepository.resolveTrackDownloadState(currentTrack, offlineDownloads)
                } else {
                    TrackDownloadUiState(actionState = TrackDownloadActionState.NOT_AVAILABLE)
                }
            }
            NowPlayingScreen(
                playerState = playerState,
                exoPlayer = playerViewModel.getPlayerInstance(),
                isFavorite = currentTrack != null && currentTrack.videoId in favoriteIds,
                lyricsAutoScroll = settings.lyricsAutoScroll,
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
                onOpenOfflineLibrary = { openSubScreen("offline_library") },
                onPlayQueueIndex = { idx -> playerViewModel.playQueueIndex(idx) },
                onRemoveQueueIndex = { idx -> playerViewModel.removeFromQueue(idx) },
                onRetryTrack = { playerViewModel.retryCurrentTrack() },
                onSearchAlternatives = { playerViewModel.searchAlternativesForCurrentTrack() },
                onSelectAlternative = { alt -> playerViewModel.selectAlternativeTrack(alt) },
                onRetryLyrics = { playerViewModel.retryLyrics() },
                onBack = { showNowPlaying = false }
            )
        }

        UndoToastHost(
            state = undoToastState,
            modifier = Modifier.padding(
                bottom = if (playerState.currentTrack != null && !showNowPlaying && !isSettingsRoute) 88.dp else 8.dp
            )
        )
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

@Composable
private fun FloatingFrostedNavBar(
    currentRoute: String?,
    onSelectRoute: (String) -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .frostedGlassSurface(
                shape = shape,
                elevated = true,
                elevation = 8.dp
            )
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        FrostedNavTab(
            label = "Home",
            selectedIcon = Icons.Filled.Home,
            unselectedIcon = Icons.Outlined.Home,
            selected = currentRoute == "home",
            onClick = { onSelectRoute("home") },
            modifier = Modifier.weight(1f)
        )
        FrostedNavTab(
            label = "Search",
            selectedIcon = Icons.Filled.Search,
            unselectedIcon = Icons.Outlined.Search,
            selected = currentRoute == "search",
            onClick = { onSelectRoute("search") },
            modifier = Modifier.weight(1f)
        )
        FrostedNavTab(
            label = "AI Mix",
            selectedIcon = Icons.Filled.AutoAwesome,
            unselectedIcon = Icons.Outlined.AutoAwesome,
            selected = currentRoute == "ai_mix",
            onClick = { onSelectRoute("ai_mix") },
            modifier = Modifier.weight(1f)
        )
        FrostedNavTab(
            label = "Library",
            selectedIcon = Icons.Filled.LibraryMusic,
            unselectedIcon = Icons.Outlined.LibraryMusic,
            selected = currentRoute == "library",
            onClick = { onSelectRoute("library") },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun FrostedNavTab(
    label: String,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = SonanceTheme.colors
    val pillShape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .clip(pillShape)
            .then(
                if (selected) {
                    Modifier.background(colors.accent.copy(alpha = if (colors.isDark) 0.22f else 0.14f))
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (selected) selectedIcon else unselectedIcon,
            contentDescription = label,
            tint = if (selected) colors.accent else colors.textSecondary,
            modifier = Modifier.size(19.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) colors.accent else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
