package pl.ytflow.app

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.webkit.WebView
import android.widget.Toast
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToLong
import kotlin.math.roundToInt
import kotlin.math.PI
import pl.ytflow.app.playback.PlaybackService
import pl.ytflow.app.data.YouTubePlaybackInfo
import pl.ytflow.app.data.YouTubePlayableStream
import pl.ytflow.app.data.YouTubeSearchRepository
import pl.ytflow.app.data.PlaybackDiagnostics
import pl.ytflow.app.data.canonicalYouTubeQualityHeight
import pl.ytflow.app.data.formatYouTubeQualityLabel
import pl.ytflow.app.data.YouTubeSearchResult
import pl.ytflow.app.data.LocalLibraryStore
import pl.ytflow.app.data.YouTubeComment

class MainActivity : ComponentActivity() {
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val openPlayerRequest = androidx.compose.runtime.mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == PlaybackService.ACTION_OPEN_PLAYER) {
            openPlayerRequest.intValue++
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { YtFlowApp(openPlayerRequest = openPlayerRequest.intValue) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == PlaybackService.ACTION_OPEN_PLAYER) {
            openPlayerRequest.intValue++
        }
    }
}

private val Background = Color(0xFF0B0B0D)
private val SurfaceDark = Color(0xFF18181D)
private val AccentRed = Color(0xFFFF3434)
private val MutedText = Color(0xFFAAAAB3)

/** A concrete video rendition discovered from the prepared DASH/HLS media item. */
private data class PlayerVideoQuality(
    val label: String,
    val height: Int,
    val trackGroup: TrackGroup,
    val trackIndex: Int
)

private fun collectVideoQualityChoices(tracks: Tracks): List<PlayerVideoQuality> {
    return tracks.groups
        .filter { it.type == C.TRACK_TYPE_VIDEO && it.isSupported }
        .flatMap { group ->
            (0 until group.length).mapNotNull { trackIndex ->
                if (!group.isTrackSupported(trackIndex)) return@mapNotNull null
                val format = group.getTrackFormat(trackIndex)
                if (format.height <= 0) return@mapNotNull null
                PlayerVideoQuality(
                    label = formatYouTubeQualityLabel(
                        format.height,
                        format.frameRate.takeIf { it > 0 }?.toInt()
                    ),
                    height = format.height,
                    trackGroup = group.mediaTrackGroup,
                    trackIndex = trackIndex
                )
            }
        }
        // Collapse non-standard dimensions which map to the same YouTube tier.
        // Prefer the rendition whose real height is closest to the canonical tier.
        .sortedBy { kotlin.math.abs(it.height - canonicalYouTubeQualityHeight(it.height)) }
        .distinctBy { "${canonicalYouTubeQualityHeight(it.height)}|${it.label.substringAfter(" · ", "")}" }
        .sortedByDescending { canonicalYouTubeQualityHeight(it.height) }
}

private fun buildPlaybackUri(stream: YouTubePlayableStream): Uri {
    val userAgent = stream.requestUserAgent
    val audioUrl = stream.audioUrl
    if (audioUrl == null && userAgent.isNullOrBlank()) return Uri.parse(stream.url)

    return Uri.Builder()
        .scheme(if (audioUrl != null) "ytflow-merge" else "ytflow-http")
        .authority("source")
        .apply {
            if (audioUrl != null) {
                appendQueryParameter("video", stream.url)
                appendQueryParameter("audio", audioUrl)
                appendQueryParameter("videoMime", stream.mimeType.orEmpty())
                appendQueryParameter("audioMime", stream.audioMimeType.orEmpty())
                stream.videoDashManifest?.takeIf { it.isNotBlank() }?.let {
                    appendQueryParameter("videoMpd", it)
                }
                stream.audioDashManifest?.takeIf { it.isNotBlank() }?.let {
                    appendQueryParameter("audioMpd", it)
                }
            } else {
                appendQueryParameter("url", stream.url)
                appendQueryParameter("mime", stream.mimeType.orEmpty())
            }
            if (!userAgent.isNullOrBlank()) appendQueryParameter("ua", userAgent)
        }
        .build()
}

/** Extracts a standard 11-character YouTube video ID from supported URL forms. */
private fun extractYouTubeVideoId(videoUrl: String): String? {
    val uri = Uri.parse(videoUrl)
    val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
    val id = when {
        host == "youtu.be" -> uri.lastPathSegment
        host == "youtube.com" || host.endsWith(".youtube.com") -> {
            uri.getQueryParameter("v") ?: run {
                val segments = uri.pathSegments
                val markerIndex = segments.indexOfFirst { it in setOf("shorts", "embed", "live", "v") }
                if (markerIndex >= 0) segments.getOrNull(markerIndex + 1) else null
            }
        }
        else -> null
    }
    return id?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
}

/**
 * Official YouTube iframe player fallback. This is used only when direct stream
 * extraction/playback is rejected; it deliberately keeps YouTube's own controls
 * and playback behavior intact.
 */
@Composable
private fun YouTubeEmbedFallback(
    videoUrl: String,
    modifier: Modifier = Modifier
) {
    val videoId = remember(videoUrl) { extractYouTubeVideoId(videoUrl) }
    if (videoId == null) {
        Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
            Text("Nie można rozpoznać adresu filmu YouTube.", color = Color.White)
        }
        return
    }

    val webViewState = remember(videoId) { mutableStateOf<WebView?>(null) }
    val embedHtml = remember(videoId) {
        """<!doctype html>
<html><head><meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
<style>html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden} .frame{width:100%;height:100%;}</style>
</head><body><iframe class="frame" width="100%" height="100%"
 src="https://www.youtube.com/embed/$videoId?playsinline=1&rel=0&hl=pl"
 title="YouTube video player" frameborder="0"
 allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
 referrerpolicy="strict-origin-when-cross-origin" allowfullscreen></iframe></body></html>""".trimIndent()
    }

    AndroidView(
        factory = { viewContext ->
            WebView(viewContext).apply {
                webViewState.value = this
                setBackgroundColor(android.graphics.Color.BLACK)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = true
                settings.loadsImagesAutomatically = true
                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = WebViewClient()
                loadDataWithBaseURL(
                    "https://www.youtube.com/",
                    embedHtml,
                    "text/html",
                    "UTF-8",
                    null
                )
            }
        },
        modifier = modifier,
        update = { webView ->
            if (webViewState.value !== webView) webViewState.value = webView
        }
    )

    DisposableEffect(videoId) {
        onDispose {
            webViewState.value?.let { webView ->
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.removeAllViews()
                webView.destroy()
            }
            webViewState.value = null
        }
    }
}

private fun formatPlayerTime(positionMs: Long): String {
    val totalSeconds = (positionMs.coerceAtLeast(0L) / 1000L).toInt()
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%d:%02d", minutes, seconds)
    }
}

@Composable
private fun YtFlowApp(openPlayerRequest: Int) {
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
    var playerReturnTab by rememberSaveable { mutableStateOf("Szukaj") }
    var selectedVideo by remember { mutableStateOf<YouTubeSearchResult?>(null) }
    var nowPlayingVideo by remember { mutableStateOf<YouTubeSearchResult?>(null) }
    var isNowPlaying by remember { mutableStateOf(false) }
    var playbackPositionMs by remember { mutableStateOf(0L) }
    var playbackDurationMs by remember { mutableStateOf(0L) }
    var libraryRefreshKey by remember { mutableStateOf(0) }

    DisposableEffect(controller) {
        val activeController = controller
        fun syncNowPlaying() {
            isNowPlaying = activeController?.isPlaying == true
            val item = activeController?.currentMediaItem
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
        }
        activeController?.addListener(listener)
        syncNowPlaying()
        onDispose { activeController?.removeListener(listener) }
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
            handledOpenPlayerRequest = openPlayerRequest
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AccentRed,
            onPrimary = Color.White,
            background = Background,
            surface = SurfaceDark,
            onBackground = Color.White,
            onSurface = Color.White
        )
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Background) {
            Scaffold(
                containerColor = Background,
                bottomBar = {
                    if (selectedVideo == null) {
                        NavigationBar(containerColor = SurfaceDark) {
                            val tabs = listOf(
                                "Start" to "⌂",
                                "Szukaj" to "⌕",
                                "Biblioteka" to "▤",
                                "Ustawienia" to "⚙"
                            )
                            tabs.forEach { (label, symbol) ->
                                NavigationBarItem(
                                    selected = selectedTab == label,
                                    onClick = { selectedTab = label },
                                    icon = { Text(symbol, fontSize = 20.sp) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                BackHandler(enabled = selectedVideo != null) {
                    selectedVideo = null
                    selectedTab = playerReturnTab
                    libraryRefreshKey++
                }
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    // Keep the search screen composed underneath the player so its results
                    // remain available when the user returns from a video.
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 22.dp)
                    ) {
                        Header()
                        Spacer(Modifier.height(24.dp))
                        when (selectedTab) {
                            "Szukaj" -> SearchScreen(onVideoClick = {
                                playerReturnTab = "Szukaj"
                                selectedVideo = it
                            })
                            "Biblioteka" -> LibraryScreen(
                                refreshKey = libraryRefreshKey,
                                onVideoClick = {
                                    playerReturnTab = "Biblioteka"
                                    selectedVideo = it
                                },
                                onLibraryChanged = { libraryRefreshKey++ }
                            )
                            "Ustawienia" -> SettingsScreen()
                            else -> HomeScreen(onVideoClick = { video ->
                                playerReturnTab = "Start"
                                selectedVideo = video
                            })
                        }
                    }
                    selectedVideo?.let { video ->
                        PlayerScreen(
                            video = video,
                            controller = controller,
                            controllerError = controllerError,
                            modifier = Modifier.fillMaxSize().background(Background),
                            onBack = {
                                selectedVideo = null
                                selectedTab = playerReturnTab
                                libraryRefreshKey++
                            },
                            onLibraryChanged = { libraryRefreshKey++ }
                        )
                    }
                    if (selectedVideo == null && nowPlayingVideo != null && controller != null) {
                        MiniPlayerWindow(
                            video = nowPlayingVideo!!,
                            controller = controller!!,
                            isPlaying = isNowPlaying,
                            positionMs = playbackPositionMs,
                            durationMs = playbackDurationMs,
                            onExpand = {
                                playerReturnTab = selectedTab
                                selectedVideo = nowPlayingVideo
                            },
                            onTogglePlayback = {
                                if (controller!!.isPlaying) controller!!.pause() else controller!!.play()
                            },
                            onClose = {
                                nowPlayingVideo?.let { current ->
                                    LocalLibraryStore.savePosition(
                                        context, current,
                                        controller!!.currentPosition.coerceAtLeast(0L)
                                    )
                                }
                                controller!!.stop()
                                controller!!.clearMediaItems()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("YT", color = AccentRed, fontSize = 27.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.width(6.dp))
        Text("FLOW", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.weight(1f))
        Text("0.9.7", color = MutedText, fontSize = 12.sp)
    }
}

@Composable
private fun MiniPlayerWindow(
    video: YouTubeSearchResult,
    controller: MediaController,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onExpand: () -> Unit,
    onTogglePlayback: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val miniPlayerView = remember(video.url) { mutableStateOf<PlayerView?>(null) }

    DisposableEffect(controller, video.url) {
        onDispose {
            miniPlayerView.value?.player = null
            miniPlayerView.value = null
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val cardWidth = minOf(232.dp, (maxWidth - 24.dp).coerceAtLeast(150.dp))
        val videoHeight = cardWidth * (9f / 16f)
        val cardHeight = videoHeight + 48.dp + 3.dp
        val maxLeftPx = with(density) { (maxWidth - cardWidth - 24.dp).coerceAtLeast(0.dp).toPx() }
        val maxUpPx = with(density) { (maxHeight - cardHeight - 24.dp).coerceAtLeast(0.dp).toPx() }
        var dragX by remember(video.url) { mutableStateOf(0f) }
        var dragY by remember(video.url) { mutableStateOf(0f) }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp)
                .offset { IntOffset(dragX.roundToInt(), dragY.roundToInt()) }
                .width(cardWidth)
                .pointerInput(maxLeftPx, maxUpPx) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        dragX = (dragX + dragAmount.x).coerceIn(-maxLeftPx, 0f)
                        dragY = (dragY + dragAmount.y).coerceIn(-maxUpPx, 0f)
                    }
                },
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF202027),
            shadowElevation = 18.dp,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))
        ) {
            Column {
                // The mini window keeps showing the actual playing frame, not just a static
                // thumbnail. The thumbnail remains underneath as the PlayerView artwork.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(Color.Black)
                        .clickable(onClick = onExpand)
                ) {
                    if (!video.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = video.thumbnailUrl,
                            contentDescription = "Miniatura filmu ${video.title}",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    AndroidView(
                        factory = { viewContext ->
                            PlayerView(viewContext).apply {
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                                setKeepContentOnPlayerReset(true)
                                setUseArtwork(true)
                                setPlayer(controller)
                                miniPlayerView.value = this
                            }
                        },
                        update = { playerView ->
                            if (playerView.player !== controller) playerView.setPlayer(controller)
                            playerView.useController = false
                            miniPlayerView.value = playerView
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.62f))
                            .clickable(onClick = onExpand),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("↗", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                ) {
                    drawRect(Color(0xFF45454E))
                    val fraction = if (durationMs > 0L) {
                        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    if (fraction > 0f) {
                        drawRect(AccentRed, size = androidx.compose.ui.geometry.Size(size.width * fraction, size.height))
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(start = 9.dp, end = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            video.title,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(onClick = onExpand)
                        )
                        Text(
                            video.uploader,
                            color = MutedText,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF35353D))
                            .clickable(onClick = onTogglePlayback),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (isPlaying) "Ⅱ" else "▶",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onClose),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("×", color = MutedText, fontSize = 21.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(onVideoClick: (YouTubeSearchResult) -> Unit) {
    val categories = listOf("Dla Ciebie", "Technologia", "Rozrywka", "Muzyka", "Motoryzacja", "Sport", "Nauka")
    var selectedCategory by rememberSaveable { mutableStateOf(categories.first()) }
    var videos by remember { mutableStateOf<List<YouTubeSearchResult>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var refreshToken by remember { mutableStateOf(0) }

    LaunchedEffect(selectedCategory, refreshToken) {
        isLoading = true
        errorMessage = null
        videos = emptyList()
        try {
            videos = withContext(Dispatchers.IO) {
                YouTubeSearchRepository.getHomeFeed(selectedCategory)
            }
        } catch (error: Exception) {
            errorMessage = error.message?.takeIf { it.isNotBlank() }
                ?: "Nie udało się pobrać filmów. Sprawdź połączenie internetowe i spróbuj ponownie."
            videos = emptyList()
        } finally {
            isLoading = false
        }
    }

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Start", fontSize = 27.sp, fontWeight = FontWeight.Bold)
                Text("Filmy, które warto zobaczyć", color = MutedText, fontSize = 13.sp)
            }
            Text(
                "ODŚWIEŻ  ↻",
                color = AccentRed,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable {
                    YouTubeSearchRepository.clearHomeFeedCache(selectedCategory)
                    refreshToken++
                }.padding(8.dp)
            )
        }
        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categories.forEach { category ->
                val selected = selectedCategory == category
                Surface(
                    modifier = Modifier.clickable {
                        if (selectedCategory != category) selectedCategory = category
                    },
                    color = if (selected) AccentRed else SurfaceDark,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        category,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))

        Text(
            if (selectedCategory == "Dla Ciebie") "Polecane filmy" else selectedCategory,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Wybierz film, aby rozpocząć odtwarzanie.",
            color = MutedText,
            fontSize = 12.sp
        )
        Spacer(Modifier.height(13.dp))

        if (isLoading) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 34.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(color = AccentRed)
                Spacer(Modifier.width(12.dp))
                Text("Pobieranie filmów z YouTube…", color = MutedText, fontSize = 13.sp)
            }
        }

        errorMessage?.let { message ->
            InfoCard(title = "Nie udało się załadować strony głównej", body = message)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    YouTubeSearchRepository.clearHomeFeedCache(selectedCategory)
                    refreshToken++
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Spróbuj ponownie") }
        }

        videos.forEachIndexed { index, video ->
            HomeFeedVideoCard(video = video, onClick = { onVideoClick(video) })
            if (index < videos.lastIndex) Spacer(Modifier.height(18.dp))
        }

        if (!isLoading && errorMessage == null && videos.isEmpty()) {
            Text("Nie znaleziono teraz filmów w tej kategorii.", color = MutedText, fontSize = 13.sp)
        }
    }
}

@Composable
private fun HomeFeedVideoCard(
    video: YouTubeSearchResult,
    onClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF292930))
        ) {
            if (!video.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = video.thumbnailUrl,
                    contentDescription = "Miniatura filmu: ${video.title}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("YT", color = AccentRed, fontWeight = FontWeight.Black, fontSize = 30.sp)
                }
            }
            if (video.duration.isNotBlank() && video.duration != "Czas nieznany") {
                Surface(
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                    color = Color.Black.copy(alpha = 0.82f),
                    shape = RoundedCornerShape(5.dp)
                ) {
                    Text(
                        video.duration,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF303039)),
                contentAlignment = Alignment.Center
            ) {
                if (!video.uploaderThumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = video.uploaderThumbnailUrl,
                        contentDescription = "Avatar kanału ${video.uploader}",
                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Text(
                        video.uploader.trim().firstOrNull()?.uppercase() ?: "Y",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    video.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 19.sp
                )
                if (video.shortDescription.isNotBlank()) {
                    Text(
                        video.shortDescription,
                        color = MutedText,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 16.sp
                    )
                }
                Text(
                    video.uploader,
                    color = MutedText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val viewText = video.views.removePrefix("Wyświetlenia: ")
                    .takeIf { it.isNotBlank() && it != "—" }
                val publishedText = video.publishedText.takeIf { it.isNotBlank() }
                val metadata = listOfNotNull(viewText, publishedText).joinToString("  •  ")
                if (metadata.isNotBlank()) {
                    Text(
                        metadata,
                        color = MutedText,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchScreen(onVideoClick: (YouTubeSearchResult) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<YouTubeSearchResult>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var hasSearched by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(query, hasSearched) {
        val currentQuery = query.trim()
        if (hasSearched || currentQuery.length < 2) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        try {
            val found = withContext(Dispatchers.IO) {
                YouTubeSearchRepository.getSearchSuggestions(currentQuery)
            }
            if (query.trim() == currentQuery && !hasSearched) suggestions = found
        } catch (_: Exception) {
            suggestions = emptyList()
        }
    }

    fun search(searchText: String = query) {
        val searchQuery = searchText.trim()
        if (searchQuery.isEmpty() || isLoading) return

        query = searchQuery
        suggestions = emptyList()
        isLoading = true
        hasSearched = true
        errorMessage = null
        results = emptyList()
        scope.launch {
            try {
                val found = withContext(Dispatchers.IO) {
                    YouTubeSearchRepository.searchVideos(searchQuery)
                }
                results = found
            } catch (error: Exception) {
                errorMessage = error.message?.takeIf { it.isNotBlank() }
                    ?: "Nie udało się pobrać wyników. Sprawdź połączenie internetowe i spróbuj ponownie."
            } finally {
                isLoading = false
            }
        }
    }

    Text("Szukaj", fontSize = 28.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Text("Wpisz tytuł, wykonawcę lub temat filmu.", color = MutedText)
    Spacer(Modifier.height(16.dp))

    OutlinedTextField(
        value = query,
        onValueChange = {
            query = it
            hasSearched = false
            errorMessage = null
        },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = !isLoading,
        label = { Text("Czego szukamy?") },
        placeholder = { Text("Np. test aparatu Nikon D3500") },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { search() })
    )
    if (suggestions.isNotEmpty() && !isLoading) {
        Spacer(Modifier.height(5.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = SurfaceDark,
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                suggestions.forEach { suggestion ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { search(suggestion) }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("⌕", color = MutedText, fontSize = 17.sp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            suggestion,
                            color = Color.White,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(10.dp))
    Button(
        onClick = { search() },
        enabled = query.isNotBlank() && !isLoading,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = AccentRed)
    ) {
        Text(if (isLoading) "Szukam…" else "Szukaj na YouTube")
    }

    Spacer(Modifier.height(18.dp))
    if (isLoading) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(color = AccentRed)
            Spacer(Modifier.width(12.dp))
            Text("Pobieranie wyników…", color = MutedText)
        }
    }

    errorMessage?.let { message ->
        InfoCard(title = "Nie udało się wyszukać", body = message)
    }

    if (!isLoading && hasSearched && errorMessage == null && results.isEmpty()) {
        Text("Brak wyników dla tej frazy.", color = MutedText)
    }

    if (results.isNotEmpty()) {
        Text("Wyniki: ${results.size}", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Spacer(Modifier.height(10.dp))
        results.forEach { result ->
            SearchResultCard(result = result, onClick = { onVideoClick(result) })
            Spacer(Modifier.height(10.dp))
        }
        Text(
            "Dotknij wybranego filmu, aby pobrać strumień i rozpocząć odtwarzanie.",
            color = MutedText,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun SearchResultCard(result: YouTubeSearchResult, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        color = SurfaceDark,
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.padding(11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (result.thumbnailUrl != null) {
                AsyncImage(
                    model = result.thumbnailUrl,
                    contentDescription = "Miniatura filmu: ${result.title}",
                    modifier = Modifier
                        .width(132.dp)
                        .height(76.dp)
                        .clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(
                    modifier = Modifier
                        .width(132.dp)
                        .height(76.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF303038)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("YT", color = AccentRed, fontWeight = FontWeight.Black, fontSize = 22.sp)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    result.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 18.sp
                )
                Text(
                    result.uploader,
                    color = MutedText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${result.duration}  •  ${result.views}",
                    color = MutedText,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PlayerScreen(
    video: YouTubeSearchResult,
    controller: MediaController?,
    controllerError: String?,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onLibraryChanged: () -> Unit
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    var isFavorite by remember(video.url) {
        mutableStateOf(LocalLibraryStore.isFavorite(context, video.url))
    }
    val savedPositionAtOpen = remember(video.url) {
        LocalLibraryStore.getSavedPosition(context, video.url)
    }
    var playbackInfo by remember(video.url) { mutableStateOf<YouTubePlaybackInfo?>(null) }
    var selectedStream by remember(video.url) { mutableStateOf<YouTubePlayableStream?>(null) }
    var isRestoringCurrentItem by remember(video.url) { mutableStateOf(false) }
    var isLoading by remember(video.url) { mutableStateOf(true) }
    var extractionError by remember(video.url) { mutableStateOf<String?>(null) }
    var playbackError by remember(video.url) { mutableStateOf<String?>(null) }
    var useYouTubeEmbedFallback by remember(video.url) { mutableStateOf(false) }
    var tizenFallbackAttempted by remember(video.url) { mutableStateOf(false) }
    var forceResumeAfterStreamSwitch by remember(video.url) { mutableStateOf(false) }
    var failedTizenStreamKeys by remember(video.url) { mutableStateOf(emptySet<String>()) }
    // DisposableEffect is keyed by controller/video, not by each Compose state value.
    // Keep listener callbacks pointed at the newest values instead of stale initial state.
    val latestPlaybackInfo by rememberUpdatedState(playbackInfo)
    val latestSelectedStream by rememberUpdatedState(selectedStream)
    val latestTizenFallbackAttempted by rememberUpdatedState(tizenFallbackAttempted)
    val latestFailedTizenStreamKeys by rememberUpdatedState(failedTizenStreamKeys)
    var availableVideoQualities by remember(controller) { mutableStateOf<List<PlayerVideoQuality>>(emptyList()) }
    var selectedQualityLabel by remember(video.url) { mutableStateOf("Auto") }
    var isFullscreen by rememberSaveable(video.url) { mutableStateOf(false) }
    var volume by remember(controller) { mutableStateOf(controller?.volume ?: 1f) }
    var previousVolume by remember(controller) { mutableStateOf(1f) }

    // Request landscape and immersive system UI only while the full-screen player is open.
    val previousOrientation = remember(activity) {
        activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    DisposableEffect(isFullscreen, activity) {
        val window = activity?.window
        if (isFullscreen && activity != null) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            window?.let {
                val insets = WindowCompat.getInsetsController(it, it.decorView)
                insets.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                insets.hide(WindowInsetsCompat.Type.systemBars())
            }
        } else {
            activity?.requestedOrientation = previousOrientation
            window?.let {
                WindowCompat.getInsetsController(it, it.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (activity != null) {
                activity.requestedOrientation = previousOrientation
                activity.window?.let {
                    WindowCompat.getInsetsController(it, it.decorView)
                        .show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }
    BackHandler(enabled = isFullscreen) { isFullscreen = false }

    // Fetch stream metadata even when reconnecting to a video already playing in the service.
    LaunchedEffect(video.url, controller) {
        val activeController = controller ?: return@LaunchedEffect
        isLoading = true
        extractionError = null
        playbackError = null
        useYouTubeEmbedFallback = false
        tizenFallbackAttempted = false
        forceResumeAfterStreamSwitch = false
        failedTizenStreamKeys = emptySet()
        val currentItem = activeController.currentMediaItem
        val currentIsSameVideo = currentItem?.mediaId == video.url &&
            activeController.playbackState != Player.STATE_IDLE &&
            activeController.playbackState != Player.STATE_ENDED
        isRestoringCurrentItem = currentIsSameVideo
        PlaybackDiagnostics.record(
            "PLAYER",
            "Opening video id=${PlaybackDiagnostics.videoReference(video.url)}; title=${video.title.take(100)}; restoring=$currentIsSameVideo"
        )
        try {
            val info = withContext(Dispatchers.IO) {
                YouTubeSearchRepository.getPlaybackInfo(video.url)
            }
            PlaybackDiagnostics.record(
                "PLAYER",
                "Playback metadata ready; source=${info.source}; streams=${info.streams.size}; " +
                    "first=${info.streams.take(8).joinToString { PlaybackDiagnostics.streamSummary(it) }}"
            )
            playbackInfo = info
            tizenFallbackAttempted = info.source == "TV_TIZEN" || info.source == "ANDROID_KIDS"
            if (!currentIsSameVideo) {
                selectedStream = info.streams.firstOrNull { it.isAdaptive && it.maxVideoHeight == null }
                    ?: info.streams.firstOrNull { !it.isAdaptive && it.audioUrl == null }
                    ?: info.streams.firstOrNull()
                selectedQualityLabel = selectedStream?.label ?: "Auto"
            }
            availableVideoQualities = collectVideoQualityChoices(activeController.currentTracks)
        } catch (error: Exception) {
            PlaybackDiagnostics.recordError("PLAYER", "Could not get playback metadata", error)
            extractionError = error.message?.takeIf { it.isNotBlank() }
                ?: "Nie udało się przygotować filmu do odtwarzania."
            // Some YouTube videos (notably Made for Kids content) cannot currently
            // be resolved by the third-party extractor. Switch to YouTube's own player.
            activeController.pause()
            useYouTubeEmbedFallback = true
        } finally {
            isLoading = false
        }
    }

    // Load public comments independently so that a slow comments endpoint never delays playback.
    var comments by remember(video.url) { mutableStateOf<List<YouTubeComment>>(emptyList()) }
    var commentsNextPage by remember(video.url) {
        mutableStateOf<org.schabi.newpipe.extractor.Page?>(null)
    }
    var commentsCount by remember(video.url) { mutableStateOf(-1) }
    var commentsDisabled by remember(video.url) { mutableStateOf(false) }
    var commentsLoading by remember(video.url) { mutableStateOf(true) }
    var commentsLoadingMore by remember(video.url) { mutableStateOf(false) }
    var commentsError by remember(video.url) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(video.url) {
        commentsLoading = true
        commentsError = null
        try {
            val firstPage = withContext(Dispatchers.IO) {
                YouTubeSearchRepository.getComments(video.url)
            }
            comments = firstPage.comments
            commentsNextPage = firstPage.nextPage
            commentsCount = firstPage.totalCount
            commentsDisabled = firstPage.commentsDisabled
        } catch (error: Exception) {
            commentsError = error.message?.takeIf { it.isNotBlank() }
                ?: "Nie udało się pobrać komentarzy."
        } finally {
            commentsLoading = false
        }
    }

    LaunchedEffect(selectedStream, controller, isRestoringCurrentItem) {
        if (isRestoringCurrentItem) return@LaunchedEffect
        val stream = selectedStream ?: return@LaunchedEffect
        val activeController = controller ?: return@LaunchedEffect
        playbackError = null
        // Reset any previous manual rendition choice whenever the media URL changes.
        // Adaptive manifests can then expose their real video tracks to the settings menu.
        if (activeController.availableCommands.contains(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)) {
            val parameters = activeController.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .clearVideoSizeConstraints()
            if (stream.isAdaptive && stream.maxVideoHeight != null) {
                parameters.setMaxVideoSize(Int.MAX_VALUE, stream.maxVideoHeight)
            }
            activeController.setTrackSelectionParameters(parameters.build())
        }
        selectedQualityLabel = stream.label
        PlaybackDiagnostics.record(
            "PLAYER",
            "Preparing selected stream; source=${playbackInfo?.source ?: "?"}; ${PlaybackDiagnostics.streamSummary(stream)}"
        )
        val metadata = MediaMetadata.Builder()
            .setTitle(playbackInfo?.title ?: video.title)
            .setArtist(playbackInfo?.uploader ?: video.uploader)
            .apply {
                playbackInfo?.thumbnailUrl?.let { setArtworkUri(Uri.parse(it)) }
            }
            .build()
        val mediaItem = MediaItem.Builder()
            .setMediaId(video.url)
            .setUri(buildPlaybackUri(stream))
            .setMediaMetadata(metadata)
            .apply {
                if (stream.audioUrl == null) stream.mimeType?.let { setMimeType(it) }
            }
            .build()
        val libraryVideo = video.copy(
            title = playbackInfo?.title ?: video.title,
            uploader = playbackInfo?.uploader ?: video.uploader,
            duration = playbackInfo?.duration ?: video.duration,
            views = playbackInfo?.viewCount?.takeIf { it.isNotBlank() } ?: video.views,
            thumbnailUrl = playbackInfo?.thumbnailUrl ?: video.thumbnailUrl
        )
        LocalLibraryStore.addToHistory(context, libraryVideo)
        val isSwitchingCurrentVideo = activeController.currentMediaItem?.mediaId == video.url &&
            activeController.playbackState != Player.STATE_IDLE &&
            activeController.playbackState != Player.STATE_ENDED
        val shouldResumePlayback = if (forceResumeAfterStreamSwitch) {
            true
        } else if (isSwitchingCurrentVideo) {
            activeController.playWhenReady
        } else {
            true
        }
        forceResumeAfterStreamSwitch = false
        val resumePositionMs = (if (isSwitchingCurrentVideo) {
            activeController.currentPosition.coerceAtLeast(0L)
        } else {
            LocalLibraryStore.getSavedPosition(context, video.url)
        }).takeIf { it >= 10_000L } ?: 0L
        if (resumePositionMs > 0L) {
            activeController.setMediaItem(mediaItem, resumePositionMs)
        } else {
            activeController.setMediaItem(mediaItem)
        }
        PlaybackDiagnostics.record(
            "PLAYER",
            "MediaItem submitted to Media3; resume=$shouldResumePlayback; resumePositionMs=$resumePositionMs; uriScheme=${buildPlaybackUri(stream).scheme}"
        )
        activeController.prepare()
        if (shouldResumePlayback) activeController.play() else activeController.pause()

        // Track groups can arrive after the initial media item is prepared (especially HLS).
        // Refresh them for a short window so the quality menu is populated even when the
        // session was already playing before the screen was opened.
        repeat(24) {
            delay(250)
            val discovered = collectVideoQualityChoices(activeController.currentTracks)
            if (discovered.isNotEmpty() && discovered != availableVideoQualities) {
                availableVideoQualities = discovered
            }
        }
    }

    // Some rejected YouTube URLs stall in BUFFERING without raising onPlayerError.
    // Retry an ordinary stream through the InnerTube fallback ladder
    // (ANDROID_KIDS, then TV_TIZEN), then rotate adaptive DASH representations.
    LaunchedEffect(video.url, selectedStream, playbackInfo, controller) {
        val info = playbackInfo ?: return@LaunchedEffect
        val stream = selectedStream ?: return@LaunchedEffect
        val player = controller ?: return@LaunchedEffect
        // The generated DASH MPDs need several byte-range requests (MPD init + sidx + media).
        // Give InnerTube DASH streams more startup time than a normal extractor URL before rotating formats.
        delay(if (info.source == "TV_TIZEN" || info.source == "ANDROID_KIDS") 25_000L else 12_000L)
        val stillSameVideo = player.currentMediaItem?.mediaId == video.url
        val stalled = stillSameVideo && player.playWhenReady && !player.isPlaying &&
            (player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_IDLE)
        if (!stalled) return@LaunchedEffect
        PlaybackDiagnostics.record(
            "PLAYER",
            "Playback stalled after startup wait; state=${player.playbackState}; source=${info.source}; stream=${stream.label}"
        )

        if (info.source == "TV_TIZEN" || info.source == "ANDROID_KIDS") {
            val failedKey = "${stream.url}|${stream.audioUrl.orEmpty()}"
            val failed = failedTizenStreamKeys + failedKey
            failedTizenStreamKeys = failed
            val next = info.streams.firstOrNull {
                "${it.url}|${it.audioUrl.orEmpty()}" !in failed
            }
            if (next != null) {
                PlaybackDiagnostics.record("PLAYER", "InnerTube stream stalled; switching to next stream ${next.label}")
                forceResumeAfterStreamSwitch = true
                playbackError = null
                selectedStream = next
                selectedQualityLabel = next.label
            } else {
                PlaybackDiagnostics.record("PLAYER", "All InnerTube stream variants stalled; showing YouTube embed fallback")
                playbackError = "Żaden z alternatywnych strumieni YouTube nie rozpoczął odtwarzania."
                useYouTubeEmbedFallback = true
            }
            return@LaunchedEffect
        }

        if (!tizenFallbackAttempted) {
            PlaybackDiagnostics.record("PLAYER", "NewPipe stream stalled; retrying with InnerTube fallback")
            tizenFallbackAttempted = true
            isLoading = true
            val fallback = withContext(Dispatchers.IO) {
                runCatching {
                    YouTubeSearchRepository.getTizenFallbackPlaybackInfo(video.url, info)
                }.onFailure { PlaybackDiagnostics.recordError("TIZEN", "TV_TIZEN retry after startup stall threw", it) }
                    .getOrNull()
            }
            isLoading = false
            if (fallback != null && fallback.streams.isNotEmpty()) {
                PlaybackDiagnostics.record("PLAYER", "InnerTube fallback returned ${fallback.streams.size} streams after stall")
                failedTizenStreamKeys = emptySet()
                forceResumeAfterStreamSwitch = true
                playbackError = null
                playbackInfo = fallback
                selectedStream = fallback.streams.firstOrNull()
                selectedQualityLabel = selectedStream?.label ?: "Auto"
                useYouTubeEmbedFallback = false
            } else {
                PlaybackDiagnostics.record("PLAYER", "InnerTube fallback returned no streams after stall")
                playbackError = "Nie udało się uzyskać alternatywnego strumienia YouTube."
                useYouTubeEmbedFallback = true
            }
        }
    }

    DisposableEffect(controller, video.url) {
        val activeController = controller
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val stateName = when (playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> playbackState.toString()
                }
                PlaybackDiagnostics.record(
                    "MEDIA3",
                    "UI controller state=$stateName; playWhenReady=${activeController?.playWhenReady}; " +
                        "isPlaying=${activeController?.isPlaying}; source=${latestPlaybackInfo?.source ?: "?"}; " +
                        "quality=${latestSelectedStream?.label ?: "?"}"
                )
            }
            override fun onPlayerError(error: PlaybackException) {
                PlaybackDiagnostics.recordError(
                    "MEDIA3",
                    "Player error ${error.errorCodeName} (${error.errorCode}); " +
                        "source=${latestPlaybackInfo?.source ?: "unknown"}; " +
                        "quality=${latestSelectedStream?.label ?: "unknown"}",
                    error
                )
                Log.e(
                    "YTFlowPlayback",
                    "Media3 error ${error.errorCodeName} (${error.errorCode}); " +
                        "source=${latestPlaybackInfo?.source ?: "unknown"}; " +
                        "quality=${latestSelectedStream?.label ?: "unknown"}",
                    error
                )
                val message = error.message?.takeIf { it.isNotBlank() }
                    ?: "Odtwarzacz nie mógł otworzyć tego strumienia."
                val shouldResumeAfterFallback = activeController?.playWhenReady ?: true
                activeController?.pause()

                // A NewPipe URL can be extracted successfully and still be refused by GVS.
                // Before falling back to the embedded player, retry once through the same
                // The InnerTube fallback is already active; rotate its adaptive formats first.
                val currentInfo = latestPlaybackInfo
                if (currentInfo?.source == "TV_TIZEN" || currentInfo?.source == "ANDROID_KIDS") {
                    val current = latestSelectedStream
                    val failedKey = current?.let { "${it.url}|${it.audioUrl.orEmpty()}" }
                    val failed = latestFailedTizenStreamKeys + listOfNotNull(failedKey)
                    failedTizenStreamKeys = failed
                    val next = currentInfo.streams.firstOrNull {
                        "${it.url}|${it.audioUrl.orEmpty()}" !in failed
                    }
                    if (next != null) {
                        PlaybackDiagnostics.record("PLAYER", "Media3 rejected InnerTube format; trying next ${next.label}")
                        forceResumeAfterStreamSwitch = shouldResumeAfterFallback
                        playbackError = null
                        selectedStream = next
                        selectedQualityLabel = next.label
                    } else {
                        PlaybackDiagnostics.record("PLAYER", "No more InnerTube formats; fallback to official YouTube player")
                        playbackError = message
                        useYouTubeEmbedFallback = true
                    }
                } else if (!latestTizenFallbackAttempted) {
                    PlaybackDiagnostics.record("PLAYER", "Media3 error on NewPipe stream; requesting InnerTube fallback")
                    tizenFallbackAttempted = true
                    isLoading = true
                    scope.launch {
                        val fallback = withContext(Dispatchers.IO) {
                            runCatching {
                                YouTubeSearchRepository.getTizenFallbackPlaybackInfo(video.url, currentInfo)
                            }.onFailure { PlaybackDiagnostics.recordError("TIZEN", "TV_TIZEN retry after Media3 error threw", it) }
                                .getOrNull()
                        }
                        isLoading = false
                        if (fallback != null && fallback.streams.isNotEmpty()) {
                            PlaybackDiagnostics.record("PLAYER", "InnerTube fallback returned ${fallback.streams.size} streams after Media3 error")
                            failedTizenStreamKeys = emptySet()
                            forceResumeAfterStreamSwitch = shouldResumeAfterFallback
                            playbackError = null
                            playbackInfo = fallback
                            selectedStream = fallback.streams.firstOrNull()
                            selectedQualityLabel = selectedStream?.label ?: "Auto"
                            useYouTubeEmbedFallback = false
                        } else {
                            PlaybackDiagnostics.record("PLAYER", "InnerTube fallback returned no stream after Media3 error; showing embed fallback")
                            playbackError = message
                            useYouTubeEmbedFallback = true
                        }
                    }
                } else {
                    PlaybackDiagnostics.record("PLAYER", "Already tried InnerTube fallback; showing embed fallback")
                    playbackError = message
                    useYouTubeEmbedFallback = true
                }
            }
            override fun onVolumeChanged(newVolume: Float) {
                volume = newVolume
            }
            override fun onTracksChanged(tracks: Tracks) {
                val choices = collectVideoQualityChoices(tracks)
                PlaybackDiagnostics.record(
                    "MEDIA3",
                    "Tracks changed; groups=${tracks.groups.size}; videoQualities=${choices.joinToString { it.label }}"
                )
                availableVideoQualities = choices
                val selectedHeights = tracks.groups
                    .filter { it.type == C.TRACK_TYPE_VIDEO }
                    .flatMap { group ->
                        (0 until group.length)
                            .filter { group.isTrackSelected(it) }
                            .map { group.getTrackFormat(it).height }
                    }
                    .filter { it > 0 }
                    .distinct()
                selectedQualityLabel = when {
                    selectedHeights.size > 1 -> "Auto"
                    selectedHeights.size == 1 -> "${selectedHeights.first()}p"
                    selectedStream != null -> selectedStream?.label ?: "Auto"
                    else -> "Auto"
                }
            }
        }
        activeController?.addListener(listener)
        onDispose { activeController?.removeListener(listener) }
    }

    val activeController = controller
    val toggleMute: () -> Unit = {
        if (volume > 0.001f) {
            previousVolume = volume
            volume = 0f
        } else {
            volume = previousVolume.coerceIn(0.05f, 1f)
        }
        activeController?.volume = volume
    }
    val hasPlayer = !useYouTubeEmbedFallback &&
        (selectedStream != null || isRestoringCurrentItem) && activeController != null

    val availableQualityStreams = playbackInfo?.streams.orEmpty()
    val onSelectQualityStream: (YouTubePlayableStream) -> Unit = { stream ->
        isRestoringCurrentItem = false
        selectedStream = stream
        selectedQualityLabel = stream.label
    }
    val onSelectVideoQuality: (PlayerVideoQuality?) -> Unit = { quality ->
        val player = activeController
        if (player != null && player.availableCommands.contains(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)) {
            val builder = player.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .clearVideoSizeConstraints()
            if (quality != null) {
                builder.addOverride(TrackSelectionOverride(quality.trackGroup, quality.trackIndex))
                selectedQualityLabel = quality.label
            } else {
                selectedQualityLabel = "Auto"
            }
            player.setTrackSelectionParameters(builder.build())
        } else {
            playbackError = "Ten odtwarzacz nie udostępnia ręcznego wyboru ścieżek jakości."
        }
    }

    if (isFullscreen) {
        Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
            if (useYouTubeEmbedFallback) {
                YouTubeEmbedFallback(
                    videoUrl = video.url,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (hasPlayer) {
                PlayerVideoSurface(
                    controller = activeController!!,
                    isFullscreen = true,
                    onToggleFullscreen = { isFullscreen = false },
                    volume = volume,
                    onVolumeChange = { newVolume ->
                        volume = newVolume
                        if (newVolume > 0f) previousVolume = newVolume
                        activeController?.volume = newVolume
                    },
                    onToggleMute = toggleMute,
                    qualityStreams = availableQualityStreams,
                    videoQualityTracks = availableVideoQualities,
                    selectedStream = selectedStream,
                    selectedQualityLabel = selectedQualityLabel,
                    onSelectQualityStream = onSelectQualityStream,
                    onSelectVideoQuality = onSelectVideoQuality,
                    onRefreshVideoQualities = {
                        availableVideoQualities = collectVideoQualityChoices(activeController!!.currentTracks)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentRed)
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(onClick = onBack) {
                Text("←  Wróć")
            }

            if (useYouTubeEmbedFallback) {
                YouTubeEmbedFallback(
                    videoUrl = video.url,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(224.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            } else if (hasPlayer) {
                PlayerVideoSurface(
                    controller = activeController!!,
                    isFullscreen = false,
                    onToggleFullscreen = { isFullscreen = true },
                    volume = volume,
                    onVolumeChange = { newVolume ->
                        volume = newVolume
                        if (newVolume > 0f) previousVolume = newVolume
                        activeController?.volume = newVolume
                    },
                    onToggleMute = toggleMute,
                    qualityStreams = availableQualityStreams,
                    videoQualityTracks = availableVideoQualities,
                    selectedStream = selectedStream,
                    selectedQualityLabel = selectedQualityLabel,
                    onSelectQualityStream = onSelectQualityStream,
                    onSelectVideoQuality = onSelectVideoQuality,
                    onRefreshVideoQualities = {
                        availableVideoQualities = collectVideoQualityChoices(activeController!!.currentTracks)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(224.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            } else if (isLoading || (controller == null && controllerError == null && extractionError == null)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(224.dp)
                        .background(Color.Black, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = AccentRed)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (controller == null && controllerError == null) "Łączę z odtwarzaczem…" else "Przygotowuję strumień filmu…",
                            color = Color.White
                        )
                    }
                }
            }

            controllerError?.let { InfoCard(title = "Nie udało się uruchomić odtwarzacza", body = it) }
            if (useYouTubeEmbedFallback) {
                InfoCard(
                    title = "Oficjalny odtwarzacz YouTube",
                    body = "YT Flow przełączył ten film na osadzony odtwarzacz YouTube, ponieważ nie udało się pobrać lub uruchomić bezpośredniego strumienia. To rozwiązanie może być potrzebne m.in. dla części filmów oznaczonych jako treści dla dzieci. W tym trybie obowiązują funkcje i ograniczenia YouTube; własny wybór jakości i odtwarzanie w tle YT Flow nie są dostępne."
                )
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(video.url)))
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Otwórz film w aplikacji YouTube")
                }
            } else {
                extractionError?.let { InfoCard(title = "Nie udało się otworzyć filmu", body = it) }
                playbackError?.let {
                    InfoCard(
                        title = "Problem z odtwarzaniem",
                        body = "$it\n\nSpróbuj wybrać inną jakość lub otworzyć film ponownie."
                    )
                }
            }

            Text(
                playbackInfo?.title ?: video.title,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 24.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(playbackInfo?.uploader ?: video.uploader, color = MutedText, fontSize = 13.sp)
            val metaParts = listOfNotNull(
                playbackInfo?.viewCount?.takeIf { it.isNotBlank() },
                playbackInfo?.likeCount?.takeIf { it.isNotBlank() },
                playbackInfo?.uploadDate?.takeIf { it.isNotBlank() }
            )
            if (metaParts.isNotEmpty()) {
                Text(metaParts.joinToString("   •   "), color = MutedText, fontSize = 12.sp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        val libraryVideo = video.copy(
                            title = playbackInfo?.title ?: video.title,
                            uploader = playbackInfo?.uploader ?: video.uploader,
                            duration = playbackInfo?.duration ?: video.duration,
                            views = playbackInfo?.viewCount?.takeIf { it.isNotBlank() } ?: video.views,
                            thumbnailUrl = playbackInfo?.thumbnailUrl ?: video.thumbnailUrl
                        )
                        isFavorite = LocalLibraryStore.toggleFavorite(context, libraryVideo)
                        onLibraryChanged()
                    }
                ) {
                    Text(if (isFavorite) "★  Usuń z ulubionych" else "☆  Dodaj do ulubionych")
                }
                playbackInfo?.uploaderUrl?.takeIf { it.isNotBlank() }?.let { channelUrl ->
                    OutlinedButton(onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(channelUrl)))
                        }
                    }) {
                        Text("Otwórz kanał ↗")
                    }
                }
            }

            if (savedPositionAtOpen >= 10_000L && !isRestoringCurrentItem) {
                Text(
                    "Zapisano poprzednią pozycję: ${formatPlaybackTime(savedPositionAtOpen)}. Film zostanie wznowiony od tego miejsca.",
                    color = MutedText,
                    fontSize = 12.sp
                )
            }

            var descriptionExpanded by remember(video.url) { mutableStateOf(false) }
            val description = playbackInfo?.description.orEmpty()
            if (description.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceDark, RoundedCornerShape(16.dp))
                        .padding(15.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Opis filmu", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(
                        text = if (descriptionExpanded || description.length <= 420) description
                        else description.take(420).trimEnd() + "…",
                        color = MutedText,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                    if (description.length > 420) {
                        Text(
                            if (descriptionExpanded) "Zwiń opis" else "Pokaż cały opis",
                            color = AccentRed,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { descriptionExpanded = !descriptionExpanded }
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark, RoundedCornerShape(16.dp))
                    .padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Komentarze", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    if (commentsCount >= 0) {
                        Text(commentsCount.toString(), color = MutedText, fontSize = 12.sp)
                    }
                }
                when {
                    commentsLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = AccentRed, modifier = Modifier.width(20.dp).height(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Pobieranie komentarzy…", color = MutedText, fontSize = 13.sp)
                    }
                    commentsDisabled -> Text("Komentarze są wyłączone dla tego filmu.", color = MutedText, fontSize = 13.sp)
                    commentsError != null -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Nie udało się pobrać komentarzy: $commentsError", color = MutedText, fontSize = 13.sp)
                        OutlinedButton(onClick = {
                            scope.launch {
                                commentsLoading = true
                                commentsError = null
                                try {
                                    val firstPage = withContext(Dispatchers.IO) {
                                        YouTubeSearchRepository.getComments(video.url)
                                    }
                                    comments = firstPage.comments
                                    commentsNextPage = firstPage.nextPage
                                    commentsCount = firstPage.totalCount
                                    commentsDisabled = firstPage.commentsDisabled
                                } catch (error: Exception) {
                                    commentsError = error.message ?: "Błąd połączenia"
                                } finally {
                                    commentsLoading = false
                                }
                            }
                        }) { Text("Spróbuj ponownie") }
                    }
                    comments.isEmpty() -> Text("Nie znaleziono publicznych komentarzy.", color = MutedText, fontSize = 13.sp)
                    else -> comments.forEach { comment -> CommentCard(comment) }
                }
                if (commentsNextPage != null && !commentsDisabled && commentsError == null) {
                    OutlinedButton(
                        onClick = {
                            val next = commentsNextPage ?: return@OutlinedButton
                            scope.launch {
                                commentsLoadingMore = true
                                try {
                                    val nextResult = withContext(Dispatchers.IO) {
                                        YouTubeSearchRepository.getMoreComments(video.url, next)
                                    }
                                    comments = comments + nextResult.comments
                                    commentsNextPage = nextResult.nextPage
                                } catch (error: Exception) {
                                    commentsError = error.message ?: "Nie udało się pobrać kolejnych komentarzy."
                                } finally {
                                    commentsLoadingMore = false
                                }
                            }
                        },
                        enabled = !commentsLoadingMore
                    ) {
                        Text(if (commentsLoadingMore) "Pobieranie…" else "Pokaż więcej komentarzy")
                    }
                }
            }

            Text(
                "Ustawienia odtwarzania (głośność, szybkość i jakość) znajdziesz pod ikoną ⚙ w oknie filmu. Ręczne rozdzielczości są pokazywane tylko wtedy, gdy udostępnia je strumień.",
                color = MutedText,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun SlimVolumeSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeValue = value.coerceIn(0f, 1f)
    val latestOnValueChange by rememberUpdatedState(onValueChange)

    Canvas(
        modifier = modifier
            .height(24.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val sliderWidth = size.width.toFloat()
                    if (sliderWidth > 0f) {
                        latestOnValueChange((down.position.x / sliderWidth).coerceIn(0f, 1f))
                    }
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) {
                            if (sliderWidth > 0f) {
                                latestOnValueChange((change.position.x / sliderWidth).coerceIn(0f, 1f))
                            }
                            change.consume()
                        }
                    } while (event.changes.any { it.id == down.id && it.pressed })
                }
            }
            .semantics {
                contentDescription = "Głośność"
                progressBarRangeInfo = ProgressBarRangeInfo(safeValue, 0f..1f)
            }
    ) {
        val centerY = size.height / 2f
        val thumbX = size.width * safeValue
        drawLine(
            color = Color(0xFF55555F),
            start = Offset(0f, centerY),
            end = Offset(size.width, centerY),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )
        if (thumbX > 0f) {
            drawLine(
                color = AccentRed,
                start = Offset(0f, centerY),
                end = Offset(thumbX, centerY),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        drawCircle(
            color = Color.White,
            radius = 4.5.dp.toPx(),
            center = Offset(thumbX.coerceIn(0f, size.width), centerY)
        )
    }
}

private enum class PlayerSeekDirection { Backward, Forward }

@Composable
private fun PlayerSeekControl(
    direction: PlayerSeekDirection,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val isBackward = direction == PlayerSeekDirection.Backward
    Box(
        modifier = modifier
            .size(54.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = if (isBackward) "Cofnij o 10 sekund" else "Przewiń o 10 sekund"
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (isBackward) "↶" else "↷",
                color = Color.White,
                fontSize = 26.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "10",
                color = Color.White,
                fontSize = 10.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun PlayerVideoSurface(
    controller: MediaController,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    qualityStreams: List<YouTubePlayableStream>,
    videoQualityTracks: List<PlayerVideoQuality>,
    selectedStream: YouTubePlayableStream?,
    selectedQualityLabel: String,
    onSelectQualityStream: (YouTubePlayableStream) -> Unit,
    onSelectVideoQuality: (PlayerVideoQuality?) -> Unit,
    onRefreshVideoQualities: () -> Unit,
    modifier: Modifier = Modifier
) {
    var controlsVisible by remember(controller) { mutableStateOf(true) }
    var settingsDialogVisible by remember(controller) { mutableStateOf(false) }
    var isPlaying by remember(controller) { mutableStateOf(controller.isPlaying) }
    // Incremented after every interaction so the four-second auto-hide timer starts
    // again after the user's latest tap, seek, volume change, or settings action.
    var controlsInteraction by remember(controller) { mutableStateOf(0) }
    fun revealControls() {
        controlsVisible = true
        controlsInteraction++
    }
    var currentPositionMs by remember(controller) {
        mutableStateOf(controller.currentPosition.coerceAtLeast(0L))
    }
    var isSeeking by remember(controller) { mutableStateOf(false) }

    DisposableEffect(controller) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) controlsVisible = true
            }
        }
        controller.addListener(listener)
        onDispose { controller.removeListener(listener) }
    }

    val durationMs = controller.duration.takeIf { it > 0L } ?: 0L

    LaunchedEffect(controller, isSeeking) {
        while (true) {
            if (!isSeeking) currentPositionMs = controller.currentPosition.coerceAtLeast(0L)
            delay(300)
        }
    }

    LaunchedEffect(controlsVisible, settingsDialogVisible, isPlaying, controlsInteraction) {
        if (controlsVisible && isPlaying && !settingsDialogVisible) {
            delay(4_000)
            controlsVisible = false
        }
    }

    val directStreams = qualityStreams
        .filter { !it.isAdaptive }
        .distinctBy { it.label }
        .sortedByDescending { canonicalYouTubeQualityHeight(it.maxVideoHeight ?: 0) }
    val adaptiveStreams = qualityStreams
        .filter { it.isAdaptive && it.maxVideoHeight == null }
        .distinctBy { "${it.label}|${it.url}" }
    val adaptivePresetStreams = qualityStreams
        .filter { it.isAdaptive && it.maxVideoHeight != null }
        .distinctBy { canonicalYouTubeQualityHeight(it.maxVideoHeight ?: 0) }
        .sortedByDescending { canonicalYouTubeQualityHeight(it.maxVideoHeight ?: 0) }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                    setPlayer(controller)
                }
            },
            update = { playerView ->
                if (playerView.player !== controller) playerView.setPlayer(controller)
                playerView.useController = false
            },
            modifier = Modifier.fillMaxSize()
        )

        // The touch layer is behind all controls: a tap on the video reveals the overlay,
        // while buttons and sliders above it keep their own click/drag handling.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(settingsDialogVisible) {
                    detectTapGestures(onTap = {
                        if (settingsDialogVisible) {
                            settingsDialogVisible = false
                            revealControls()
                        } else if (controlsVisible) {
                            controlsVisible = false
                        } else {
                            revealControls()
                        }
                    })
                }
        )

        if (controlsVisible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.06f))
            )

            // Center transport controls: rewind 10s, play/pause, and forward 10s.
            // These sit over the video, like YouTube/Flow, and disappear with the rest
            // of the overlay after four seconds without interaction during playback.
            Box(modifier = Modifier.fillMaxSize()) {
                PlayerSeekControl(
                    direction = PlayerSeekDirection.Backward,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = if (isFullscreen) 48.dp else 22.dp),
                    onClick = {
                        val target = (controller.currentPosition - 10_000L).coerceAtLeast(0L)
                        controller.seekTo(target)
                        currentPositionMs = target
                        revealControls()
                    }
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(if (isFullscreen) 76.dp else 64.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.94f))
                        .clickable {
                            if (isPlaying) controller.pause() else controller.play()
                            revealControls()
                        }
                        .semantics {
                            contentDescription = if (isPlaying) "Wstrzymaj odtwarzanie" else "Wznów odtwarzanie"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (isPlaying) "Ⅱ" else "▶",
                        color = Color.Black,
                        fontSize = if (isFullscreen) 31.sp else 26.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                PlayerSeekControl(
                    direction = PlayerSeekDirection.Forward,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = if (isFullscreen) 48.dp else 22.dp),
                    onClick = {
                        val end = controller.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                        val target = (controller.currentPosition + 10_000L).coerceAtMost(end)
                        controller.seekTo(target)
                        currentPositionMs = target
                        revealControls()
                    }
                )
            }

            // YouTube-like bottom dock: play and volume on the left, settings on the right.
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xD9000000))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        formatPlayerTime(currentPositionMs),
                        color = Color.White,
                        fontSize = 10.sp
                    )
                    Slider(
                        value = if (durationMs > 0L) {
                            currentPositionMs.toFloat().coerceIn(0f, durationMs.toFloat())
                        } else 0f,
                        onValueChange = { value ->
                            isSeeking = true
                            currentPositionMs = value.roundToLong()
                            revealControls()
                        },
                        onValueChangeFinished = {
                            if (durationMs > 0L) {
                                controller.seekTo(currentPositionMs.coerceIn(0L, durationMs))
                            }
                            isSeeking = false
                        },
                        valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                        enabled = durationMs > 0L,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        formatPlayerTime(durationMs),
                        color = Color.White,
                        fontSize = 10.sp
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Play/Pause is deliberately at the lower-left corner.
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.96f))
                            .clickable {
                                if (isPlaying) controller.pause() else controller.play()
                                revealControls()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (isPlaying) "Ⅱ" else "▶",
                            color = Color.Black,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Volume slider sits immediately beside Play/Pause, like YouTube.
                    Row(
                        modifier = Modifier.padding(start = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            if (volume <= 0.001f) "🔇" else "🔊",
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    onToggleMute()
                                    revealControls()
                                }
                                .padding(2.dp),
                            color = Color.White,
                            fontSize = 13.sp
                        )
                        SlimVolumeSlider(
                            value = volume,
                            onValueChange = { newVolume ->
                                onVolumeChange(newVolume)
                                revealControls()
                            },
                            modifier = Modifier.width(if (isFullscreen) 104.dp else 72.dp)
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    Spacer(Modifier.weight(1f))

                    // A visible settings control with a drawn gear glyph (not a font emoji).
                    // The click opens a modal settings panel, avoiding dropdown clipping/anchoring issues.
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable {
                                onRefreshVideoQualities()
                                revealControls()
                                settingsDialogVisible = true
                            }
                            .semantics { contentDescription = "Ustawienia odtwarzania" },
                        contentAlignment = Alignment.Center
                    ) {
                        PlayerGearGlyph()
                    }

                    Spacer(Modifier.width(6.dp))

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable(onClick = {
                                settingsDialogVisible = false
                                onToggleFullscreen()
                            }),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("⛶", color = Color.White, fontSize = 20.sp)
                    }
                }
            }
        }

        if (settingsDialogVisible) {
            Dialog(onDismissRequest = { settingsDialogVisible = false }) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                        .heightIn(max = 620.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF202027),
                    contentColor = Color.White
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 620.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Ustawienia odtwarzania",
                                modifier = Modifier.weight(1f),
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            )
                            Text(
                                "✕",
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { settingsDialogVisible = false }
                                    .padding(8.dp),
                                color = Color.White,
                                fontSize = 18.sp
                            )
                        }

                        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF3A3A42)))
                        Text("Jakość obrazu", color = MutedText, fontSize = 12.sp)

                        if (adaptiveStreams.isNotEmpty()) {
                            adaptiveStreams.forEach { stream ->
                                PlayerSettingRow(
                                    label = stream.label,
                                    selected = selectedStream?.url == stream.url && selectedStream?.label == stream.label,
                                    onClick = {
                                        onSelectQualityStream(stream)
                                        settingsDialogVisible = false
                                    }
                                )
                            }
                        }

                        if (adaptivePresetStreams.isNotEmpty()) {
                            adaptivePresetStreams.forEach { stream ->
                                PlayerSettingRow(
                                    label = stream.label,
                                    selected = selectedStream?.url == stream.url && selectedStream?.maxVideoHeight == stream.maxVideoHeight,
                                    onClick = {
                                        onSelectQualityStream(stream)
                                        settingsDialogVisible = false
                                    }
                                )
                            }
                        }

                        if (directStreams.isNotEmpty()) {
                            directStreams.forEach { stream ->
                                PlayerSettingRow(
                                    label = stream.label,
                                    selected = selectedStream?.url == stream.url && selectedStream?.label == stream.label,
                                    onClick = {
                                        onSelectQualityStream(stream)
                                        settingsDialogVisible = false
                                    }
                                )
                            }
                        }

                        if (videoQualityTracks.isNotEmpty()) {
                            PlayerSettingRow(
                                label = "Automatycznie",
                                selected = selectedQualityLabel == "Auto",
                                onClick = {
                                    onSelectVideoQuality(null)
                                    settingsDialogVisible = false
                                }
                            )
                            videoQualityTracks.forEach { quality ->
                                PlayerSettingRow(
                                    label = quality.label,
                                    selected = selectedQualityLabel == quality.label,
                                    onClick = {
                                        onSelectVideoQuality(quality)
                                        settingsDialogVisible = false
                                    }
                                )
                            }
                        }

                        if (videoQualityTracks.isEmpty()) {
                            Text(
                                "Dodatkowe warianty są odczytywane z manifestu po przygotowaniu filmu.",
                                color = MutedText,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                            OutlinedButton(
                                onClick = onRefreshVideoQualities,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Odśwież dostępne jakości")
                            }
                        }

                        val hasAnyQuality = adaptiveStreams.isNotEmpty() ||
                            adaptivePresetStreams.isNotEmpty() || directStreams.isNotEmpty() ||
                            videoQualityTracks.isNotEmpty()
                        if (!hasAnyQuality) {
                            Text(
                                "Brak wariantów jakości zgłoszonych przez źródło filmu.",
                                color = MutedText,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        } else if (adaptiveStreams.isEmpty() && adaptivePresetStreams.isEmpty() &&
                            directStreams.size <= 1 && videoQualityTracks.size <= 1
                        ) {
                            Text(
                                "Źródło udostępnia tylko jeden rozpoznany wariant. Pozostałe jakości mogą nie być dostępne dla tego filmu.",
                                color = MutedText,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerGearGlyph() {
    Canvas(modifier = Modifier.size(23.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension * 0.27f
        val spokeInner = size.minDimension * 0.32f
        val spokeOuter = size.minDimension * 0.46f
        for (index in 0 until 8) {
            val angle = index * (PI / 4.0)
            val start = Offset(
                center.x + (kotlin.math.cos(angle) * spokeInner).toFloat(),
                center.y + (kotlin.math.sin(angle) * spokeInner).toFloat()
            )
            val end = Offset(
                center.x + (kotlin.math.cos(angle) * spokeOuter).toFloat(),
                center.y + (kotlin.math.sin(angle) * spokeOuter).toFloat()
            )
            drawLine(
                color = Color.White,
                start = start,
                end = end,
                strokeWidth = size.minDimension * 0.15f,
                cap = StrokeCap.Round
            )
        }
        drawCircle(Color.White, radius = radius, center = center)
        drawCircle(Color(0xFF202027), radius = radius * 0.48f, center = center)
    }
}

@Composable
private fun PlayerSettingRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
        if (selected) {
            Text("✓", color = AccentRed, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Composable
private fun CommentCard(comment: YouTubeComment) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(comment.author, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            if (comment.isVerified) Text(" ✓", color = AccentRed, fontSize = 12.sp)
            if (comment.isChannelOwner) {
                Text("  Autor kanału", color = AccentRed, fontSize = 10.sp)
            }
            Spacer(Modifier.weight(1f))
            if (comment.isPinned) Text("Przypięty", color = AccentRed, fontSize = 10.sp)
        }
        if (comment.publishedText.isNotBlank()) {
            Text(comment.publishedText, color = MutedText, fontSize = 10.sp)
        }
        Text(comment.text, color = Color(0xFFE5E5E8), fontSize = 13.sp, lineHeight = 18.sp)
        if (comment.likeText.isNotBlank()) {
            Text("♡ ${comment.likeText}", color = MutedText, fontSize = 11.sp)
        }
    }
}

@Composable
private fun LibraryScreen(
    refreshKey: Int,
    onVideoClick: (YouTubeSearchResult) -> Unit,
    onLibraryChanged: () -> Unit
) {
    val context = LocalContext.current
    var selectedCollection by rememberSaveable { mutableStateOf("Historia") }
    val savedVideos = remember(refreshKey, selectedCollection) {
        if (selectedCollection == "Historia") {
            LocalLibraryStore.getHistory(context)
        } else {
            LocalLibraryStore.getFavorites(context)
        }
    }

    Text("Biblioteka", fontSize = 28.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { selectedCollection = "Historia" }) {
            Text(if (selectedCollection == "Historia") "● Historia" else "Historia")
        }
        OutlinedButton(onClick = { selectedCollection = "Ulubione" }) {
            Text(if (selectedCollection == "Ulubione") "★ Ulubione" else "Ulubione")
        }
    }
    Spacer(Modifier.height(12.dp))

    if (savedVideos.isEmpty()) {
        InfoCard(
            title = if (selectedCollection == "Historia") "Historia jest pusta" else "Brak ulubionych",
            body = if (selectedCollection == "Historia")
                "Odtworzone filmy pojawią się tutaj automatycznie. YT Flow zapisuje też ostatnią pozycję odtwarzania."
            else
                "Na ekranie odtwarzacza użyj przycisku „Dodaj do ulubionych”, aby zachować film w tej zakładce."
        )
    } else {
        if (selectedCollection == "Historia") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                OutlinedButton(onClick = {
                    LocalLibraryStore.clearHistory(context)
                    onLibraryChanged()
                }) { Text("Wyczyść historię") }
            }
        }
        savedVideos.forEach { saved ->
            Column {
                SearchResultCard(result = saved.video, onClick = { onVideoClick(saved.video) })
                if (saved.positionMs >= 10_000L) {
                    Text(
                        "Wznów od ${formatPlaybackTime(saved.positionMs)}",
                        color = AccentRed,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 8.dp, top = 5.dp)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun SettingsScreen() {
    val context = LocalContext.current
    var showDiagnostics by remember { mutableStateOf(false) }
    var diagnosticReport by remember { mutableStateOf(PlaybackDiagnostics.createReport(context)) }
    Text("Ustawienia", fontSize = 28.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(10.dp))
    InfoCard(
        title = "Wersja aplikacji 0.9.7",
        body = "Strona główna pokazuje teraz filmy z miniaturami, tytułami i informacjami z YouTube. Zachowano odtwarzanie w tle i diagnostykę."
    )
    Spacer(Modifier.height(12.dp))
    InfoCard(
        title = "Diagnostyka odtwarzania",
        body = "Najpierw wybierz Wyczyść raport. Potem otwórz problematyczny film, odczekaj 20–30 sekund i wróć tutaj. Wybierz Pokaż raport lub Kopiuj raport. Nie trzeba podłączać telefonu do komputera."
    )
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            diagnosticReport = PlaybackDiagnostics.createReport(context)
            showDiagnostics = true
        }) { Text("Pokaż raport") }
        OutlinedButton(onClick = {
            val report = PlaybackDiagnostics.createReport(context)
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("YT Flow raport diagnostyczny", report))
            Toast.makeText(context, "Raport skopiowany. Wklej go w rozmowie.", Toast.LENGTH_LONG).show()
        }) { Text("Kopiuj raport") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            PlaybackDiagnostics.clear()
            diagnosticReport = PlaybackDiagnostics.createReport(context)
            Toast.makeText(context, "Raport wyczyszczony.", Toast.LENGTH_SHORT).show()
        }) { Text("Wyczyść raport") }
    }
    if (showDiagnostics) {
        Dialog(onDismissRequest = { showDiagnostics = false }) {
            Surface(
                modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp),
                color = SurfaceDark,
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Raport diagnostyczny", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(
                        diagnosticReport,
                        modifier = Modifier.weight(1f, fill = false).heightIn(max = 430.dp).verticalScroll(rememberScrollState()),
                        color = MutedText,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("YT Flow raport diagnostyczny", diagnosticReport))
                            Toast.makeText(context, "Skopiowano raport. Wklej go tutaj.", Toast.LENGTH_LONG).show()
                        }, modifier = Modifier.weight(1f)) { Text("Kopiuj") }
                        OutlinedButton(onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "YT Flow – raport diagnostyczny")
                                putExtra(Intent.EXTRA_TEXT, diagnosticReport)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Udostępnij raport"))
                        }, modifier = Modifier.weight(1f)) { Text("Udostępnij") }
                    }
                    OutlinedButton(
                        onClick = { diagnosticReport = PlaybackDiagnostics.createReport(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Odśwież raport") }
                    OutlinedButton(
                        onClick = { showDiagnostics = false },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Zamknij") }
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    InfoCard(
        title = "Twoje dane",
        body = "Historia, ulubione i ostatnia pozycja odtwarzania są przechowywane lokalnie na urządzeniu. Nie są wysyłane do żadnego zewnętrznego serwera."
    )
    Spacer(Modifier.height(12.dp))
    InfoCard(
        title = "Informacja o źródle danych",
        body = "To nieoficjalna integracja z publicznymi danymi YouTube. Zmiany po stronie YouTube mogą czasowo zakłócić wyszukiwanie lub odtwarzanie."
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun formatPlaybackTime(positionMs: Long): String {
    val totalSeconds = (positionMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark, RoundedCornerShape(18.dp))
            .padding(17.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(body, color = MutedText, fontSize = 14.sp, lineHeight = 20.sp)
    }
}
