package pl.ytflow.app.ui

import android.content.ComponentName
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.delay
import pl.ytflow.app.data.LocalLibraryStore
import pl.ytflow.app.data.YouTubeSearchResult
import pl.ytflow.app.playback.PlaybackService
import pl.ytflow.app.ui.home.HomeScreen
import pl.ytflow.app.ui.library.LibraryScreen
import pl.ytflow.app.ui.player.MiniPlayerWindow
import pl.ytflow.app.ui.player.PipVideoSurface
import pl.ytflow.app.ui.player.PlayerScreen
import pl.ytflow.app.ui.search.SearchScreen
import pl.ytflow.app.ui.search.SearchUiState
import pl.ytflow.app.ui.settings.SettingsScreen
import pl.ytflow.app.ui.theme.Background
import pl.ytflow.app.ui.theme.MutedText
import pl.ytflow.app.ui.theme.SurfaceDark
import pl.ytflow.app.ui.theme.YtFlowTheme

@Composable
internal fun YtFlowApp(
    openPlayerRequest: Int,
    incomingVideoUrl: String?,
    incomingVideoRequest: Int,
    isInPictureInPictureMode: Boolean,
    onMediaControllerChanged: (MediaController?) -> Unit,
    onPipPlaybackStateChanged: (Boolean, androidx.media3.common.VideoSize?) -> Unit
) {
    val context = LocalContext.current
    val sessionToken = remember(context) {
        SessionToken(context, ComponentName(context, PlaybackService::class.java))
    }
    // Keep one controller attached at the app level. This lets the UI reconnect to
    // the service-owned player after the Activity is resumed or recreated.
    val controllerFuture = remember(sessionToken) {
        MediaController.Builder(context, sessionToken).buildAsync()
    }
    var controller by remember(controllerFuture) { mutableStateOf<MediaController?>(null) }
    var controllerError by remember(controllerFuture) { mutableStateOf<String?>(null) }

    DisposableEffect(controllerFuture) {
        controllerFuture.addListener(
            {
                try {
                    controller = controllerFuture.get()
                } catch (error: Exception) {
                    controllerError = error.cause?.message ?: error.message
                        ?: "Nie udało się połączyć z usługą odtwarzacza."
                }
            },
            ContextCompat.getMainExecutor(context)
        )
        onDispose { MediaController.releaseFuture(controllerFuture) }
    }

    var selectedTab by rememberSaveable { mutableStateOf("Start") }
    var selectedHomeCategory by rememberSaveable { mutableStateOf("Dla Ciebie") }
    val searchState = remember { SearchUiState() }
    var playerReturnTab by rememberSaveable { mutableStateOf("Szukaj") }
    var selectedVideo by remember { mutableStateOf<YouTubeSearchResult?>(null) }
    // The WebView embed is not owned by Media3. Keep its PlayerScreen composed when
    // minimized so Back does not dispose the WebView and terminate YouTube playback.
    var isPlayerMinimized by remember { mutableStateOf(false) }
    var isEmbedFallbackActive by remember { mutableStateOf(false) }
    var nowPlayingVideo by remember { mutableStateOf<YouTubeSearchResult?>(null) }
    var isNowPlaying by remember { mutableStateOf(false) }
    var playbackPositionMs by remember { mutableStateOf(0L) }
    var playbackDurationMs by remember { mutableStateOf(0L) }
    var libraryRefreshKey by remember { mutableStateOf(0) }

    DisposableEffect(controller) {
        val activeController = controller
        onMediaControllerChanged(activeController)
        fun syncNowPlaying() {
            isNowPlaying = activeController?.isPlaying == true
            val item = activeController?.currentMediaItem
            // Media3 reports the decoded dimensions (including sample pixel ratio and rotation).
            // Pass them to the Activity so the Android PiP surface uses the video's real shape.
            onPipPlaybackStateChanged(isNowPlaying && item != null, activeController?.videoSize)
            if (item == null) {
                nowPlayingVideo = null
                return
            }
            val mediaUrl = item.mediaId.takeIf {
                it.startsWith("https://") || it.startsWith("http://")
            }
            if (mediaUrl == null) {
                nowPlayingVideo = null
                return
            }
            val metadata = item.mediaMetadata
            nowPlayingVideo = YouTubeSearchResult(
                title = metadata.title?.toString()?.takeIf { it.isNotBlank() } ?: "Odtwarzany film",
                url = mediaUrl,
                uploader = metadata.artist?.toString()?.takeIf { it.isNotBlank() } ?: "YouTube",
                duration = "",
                views = "",
                thumbnailUrl = metadata.artworkUri?.toString()
            )
        }
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = syncNowPlaying()
            override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) = syncNowPlaying()
            override fun onPlaybackStateChanged(playbackState: Int) = syncNowPlaying()
            override fun onIsPlayingChanged(isPlaying: Boolean) = syncNowPlaying()
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) = syncNowPlaying()
        }
        activeController?.addListener(listener)
        syncNowPlaying()
        onDispose {
            activeController?.removeListener(listener)
            onMediaControllerChanged(null)
            onPipPlaybackStateChanged(false, null)
        }
    }

    // Keep the floating mini-player progress in sync with the service-owned player.
    LaunchedEffect(controller, nowPlayingVideo?.url) {
        val activeController = controller ?: return@LaunchedEffect
        val currentUrl = nowPlayingVideo?.url ?: return@LaunchedEffect
        while (true) {
            if (activeController.currentMediaItem?.mediaId == currentUrl) {
                playbackPositionMs = activeController.currentPosition.coerceAtLeast(0L)
                playbackDurationMs = activeController.duration
                    .takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
            } else {
                playbackPositionMs = 0L
                playbackDurationMs = 0L
            }
            delay(400)
        }
    }

    // Keep a local history record and periodically persist the service-owned
    // playback position, even while the app is in the background or the player
    // screen is temporarily hidden.
    LaunchedEffect(controller, nowPlayingVideo?.url) {
        val activeController = controller ?: return@LaunchedEffect
        val currentVideo = nowPlayingVideo ?: return@LaunchedEffect
        LocalLibraryStore.addToHistory(context, currentVideo)
        libraryRefreshKey++
        while (true) {
            delay(5_000)
            if (activeController.currentMediaItem?.mediaId == currentVideo.url) {
                LocalLibraryStore.savePosition(
                    context,
                    currentVideo,
                    activeController.currentPosition.coerceAtLeast(0L)
                )
            }
        }
    }

    DisposableEffect(controller, nowPlayingVideo?.url) {
        val activeController = controller
        val currentVideo = nowPlayingVideo
        onDispose {
            if (activeController != null && currentVideo != null &&
                activeController.currentMediaItem?.mediaId == currentVideo.url
            ) {
                LocalLibraryStore.savePosition(
                    context,
                    currentVideo,
                    activeController.currentPosition.coerceAtLeast(0L)
                )
            }
        }
    }

    // The media notification sends this request when the user taps it. Wait until
    // the controller has restored the current item, then open its in-app player view.
    var handledOpenPlayerRequest by remember { mutableStateOf(0) }
    LaunchedEffect(openPlayerRequest, nowPlayingVideo) {
        if (openPlayerRequest > handledOpenPlayerRequest && nowPlayingVideo != null) {
            playerReturnTab = selectedTab
            selectedVideo = nowPlayingVideo
            isPlayerMinimized = false
            isEmbedFallbackActive = false
            handledOpenPlayerRequest = openPlayerRequest
        }
    }

    var handledIncomingVideoRequest by remember { mutableStateOf(0) }
    LaunchedEffect(incomingVideoRequest, incomingVideoUrl) {
        val externalUrl = incomingVideoUrl?.takeIf { it.isNotBlank() }
        if (incomingVideoRequest > handledIncomingVideoRequest && externalUrl != null) {
            handledIncomingVideoRequest = incomingVideoRequest
            playerReturnTab = selectedTab
            isPlayerMinimized = false
            isEmbedFallbackActive = false
            selectedVideo = YouTubeSearchResult(
                title = "Ładowanie filmu…",
                url = externalUrl,
                uploader = "YouTube",
                duration = "",
                views = "",
                thumbnailUrl = null
            )
        }
    }

    YtFlowTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
            if (isInPictureInPictureMode) {
                // PiP captures the whole Activity window. Rendering the normal Scaffold
                // here would shrink its small in-app video card into the system PiP window.
                // Use a dedicated full-window PlayerView attached to the existing service player.
                PipVideoSurface(
                    controller = controller,
                    modifier = Modifier.fillMaxSize()
                )
            } else Scaffold(
                containerColor = Background,
                bottomBar = {
                    if (selectedVideo == null || isPlayerMinimized) {
                        NavigationBar(containerColor = SurfaceDark) {
                            val tabs = listOf("Start", "Szukaj", "Biblioteka", "Ustawienia")
                            tabs.forEach { label ->
                                val isSelected = selectedTab == label
                                val iconTint = if (isSelected) Color.White else MutedText
                                NavigationBarItem(
                                    selected = isSelected,
                                    onClick = { selectedTab = label },
                                    icon = {
                                        when (label) {
                                            "Start" -> YtFlowHomeIcon(tint = iconTint, size = 22.dp)
                                            "Szukaj" -> YtFlowSearchIcon(tint = iconTint, size = 22.dp)
                                            "Biblioteka" -> YtFlowLibraryIcon(tint = iconTint, size = 22.dp)
                                            else -> YtFlowSettingsIcon(
                                                tint = iconTint,
                                                holeColor = SurfaceDark,
                                                size = 22.dp
                                            )
                                        }
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                BackHandler(enabled = selectedVideo != null && !isPlayerMinimized) {
                    if (isEmbedFallbackActive) {
                        // Keep the same PlayerScreen/WebView instance; only shrink it into the mini window.
                        isPlayerMinimized = true
                    } else {
                        selectedVideo = null
                        isPlayerMinimized = false
                        selectedTab = playerReturnTab
                        libraryRefreshKey++
                    }
                }
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    // Each tab owns its own LazyColumn for smooth recycling, while hoisted
                    // searchState preserves results and pagination across tab switches.
                    when (selectedTab) {
                        "Szukaj" -> SearchScreen(
                            state = searchState,
                            onVideoClick = {
                                playerReturnTab = "Szukaj"
                                isPlayerMinimized = false
                                isEmbedFallbackActive = false
                                selectedVideo = it
                            }
                        )
                        "Biblioteka" -> LibraryScreen(
                            refreshKey = libraryRefreshKey,
                            onVideoClick = {
                                playerReturnTab = "Biblioteka"
                                isPlayerMinimized = false
                                isEmbedFallbackActive = false
                                selectedVideo = it
                            },
                            onLibraryChanged = { libraryRefreshKey++ }
                        )
                        "Ustawienia" -> SettingsScreen()
                        else -> HomeScreen(
                            selectedCategory = selectedHomeCategory,
                            onCategorySelected = { selectedHomeCategory = it },
                            onVideoClick = { video ->
                                playerReturnTab = "Start"
                                isPlayerMinimized = false
                                isEmbedFallbackActive = false
                                selectedVideo = video
                            }
                        )
                    }
                    selectedVideo?.let { video ->
                        val fallbackMiniMode = isPlayerMinimized && isEmbedFallbackActive
                        PlayerScreen(
                            video = video,
                            controller = controller,
                            controllerError = controllerError,
                            isMiniMode = fallbackMiniMode,
                            modifier = if (fallbackMiniMode) {
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(12.dp)
                                    .width(260.dp)
                                    .height(212.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF202027))
                            } else {
                                Modifier.fillMaxSize().background(Background)
                            },
                            onBack = {
                                if (isEmbedFallbackActive) {
                                    isPlayerMinimized = true
                                } else {
                                    selectedVideo = null
                                    isPlayerMinimized = false
                                    selectedTab = playerReturnTab
                                    libraryRefreshKey++
                                }
                            },
                            onEmbedFallbackChanged = { active -> isEmbedFallbackActive = active },
                            onExpandMiniPlayer = { isPlayerMinimized = false },
                            onCloseMiniPlayer = {
                                selectedVideo = null
                                isPlayerMinimized = false
                                isEmbedFallbackActive = false
                                selectedTab = playerReturnTab
                                libraryRefreshKey++
                            },
                            onLibraryChanged = { libraryRefreshKey++ },
                            onSelectVideo = { nextVideo ->
                                isPlayerMinimized = false
                                isEmbedFallbackActive = false
                                selectedVideo = nextVideo
                            }
                        )
                    }
                    val miniVideo = nowPlayingVideo
                    val miniController = controller
                    if (selectedVideo == null && miniVideo != null && miniController != null) {
                        MiniPlayerWindow(
                            video = miniVideo,
                            controller = miniController,
                            isPlaying = isNowPlaying,
                            positionMs = playbackPositionMs,
                            durationMs = playbackDurationMs,
                            onExpand = {
                                playerReturnTab = selectedTab
                                selectedVideo = miniVideo
                            },
                            onTogglePlayback = {
                                if (miniController.isPlaying) miniController.pause() else miniController.play()
                            },
                            onClose = {
                                LocalLibraryStore.savePosition(
                                    context,
                                    miniVideo,
                                    miniController.currentPosition.coerceAtLeast(0L)
                                )
                                miniController.stop()
                                miniController.clearMediaItems()
                            }
                        )
                    }
                }
            }
        }
    }
}
