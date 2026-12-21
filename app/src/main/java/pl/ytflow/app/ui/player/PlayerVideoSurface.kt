package pl.ytflow.app.ui.player

import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import pl.ytflow.app.data.PlaybackDiagnostics
import pl.ytflow.app.data.ProgressiveDashManifest
import pl.ytflow.app.data.YouTubeAudioTrack
import pl.ytflow.app.data.YouTubePlayableStream
import pl.ytflow.app.data.canonicalYouTubeQualityHeight
import pl.ytflow.app.ui.YtFlowCheckIcon
import pl.ytflow.app.ui.YtFlowCloseIcon
import pl.ytflow.app.ui.YtFlowFullscreenIcon
import pl.ytflow.app.ui.YtFlowLoopIcon
import pl.ytflow.app.ui.YtFlowPauseIcon
import pl.ytflow.app.ui.YtFlowPlayIcon
import pl.ytflow.app.ui.YtFlowSeekArrowIcon
import pl.ytflow.app.ui.YtFlowVolumeIcon
import pl.ytflow.app.ui.theme.AccentRed
import pl.ytflow.app.ui.theme.MutedText
import kotlin.math.PI
import kotlin.math.roundToLong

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
            YtFlowSeekArrowIcon(isBackward = isBackward, tint = Color.White, size = 22.dp)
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
internal fun PlayerVideoSurface(
    controller: MediaController,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    playbackSpeed: Float,
    onSelectPlaybackSpeed: (Float) -> Unit,
    isLoopEnabled: Boolean = false,
    onToggleLoop: (Boolean) -> Unit = {},
    autoplayNextEnabled: Boolean = false,
    onToggleAutoplayNext: (Boolean) -> Unit = {},
    media3AudioTracks: List<PlayerAudioTrack>,
    extractedAudioTracks: List<YouTubeAudioTrack>,
    selectedAudioTrackId: String?,
    onSelectMedia3AudioTrack: (PlayerAudioTrack?) -> Unit,
    onSelectExtractedAudioTrack: (YouTubeAudioTrack) -> Unit,
    qualityStreams: List<YouTubePlayableStream>,
    videoQualityTracks: List<PlayerVideoQuality>,
    selectedStream: YouTubePlayableStream?,
    selectedQualityLabel: String,
    activeAutoQualityLabel: String? = null,
    onSelectQualityStream: (YouTubePlayableStream) -> Unit,
    onSelectVideoQuality: (PlayerVideoQuality?) -> Unit,
    onRefreshVideoQualities: () -> Unit,
    onCopyDiagnostics: () -> Unit,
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
    var diagnosticPlayerView by remember(controller) { mutableStateOf<PlayerView?>(null) }
    var doubleTapSeekDeltaSeconds by remember(controller) { mutableStateOf(0) }
    var doubleTapSeekToken by remember(controller) { mutableStateOf(0) }

    LaunchedEffect(doubleTapSeekToken) {
        if (doubleTapSeekToken > 0 && doubleTapSeekDeltaSeconds != 0) {
            delay(850)
            doubleTapSeekDeltaSeconds = 0
        }
    }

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
        .sortedWith(
            compareBy<YouTubePlayableStream>(
                { ProgressiveDashManifest.codecPriorityRank(it.codecString) },
                { if (it.mimeType?.contains("mp4", ignoreCase = true) == true) 0 else 1 },
                { -canonicalYouTubeQualityHeight(it.maxVideoHeight ?: 0) }
            )
        )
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
                    diagnosticPlayerView = this
                    PlaybackDiagnostics.recordSurfaceState(
                        "PlayerView created; surfaceView=${videoSurfaceView?.javaClass?.simpleName ?: "null"}; " +
                            "playerAttached=${player === controller}; view=${width}x$height"
                    )
                }
            },
            update = { playerView ->
                if (playerView.player !== controller) playerView.setPlayer(controller)
                playerView.useController = false
                diagnosticPlayerView = playerView
            },
            modifier = Modifier.fillMaxSize()
        )

        val diagnosticSurfaceView = diagnosticPlayerView?.videoSurfaceView
        DisposableEffect(diagnosticSurfaceView) {
            when (val surfaceView = diagnosticSurfaceView) {
                is SurfaceView -> {
                    fun describe(event: String, holder: SurfaceHolder) {
                        PlaybackDiagnostics.recordSurfaceState(
                            "$event; type=SurfaceView; valid=${runCatching { holder.surface?.isValid == true }.getOrDefault(false)}; " +
                                "view=${surfaceView.width}x${surfaceView.height}; frame=${surfaceView.holder.surfaceFrame}"
                        )
                    }
                    val callback = object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) = describe("surfaceCreated", holder)
                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
                            describe("surfaceChanged format=$format size=${width}x$height", holder)
                        override fun surfaceDestroyed(holder: SurfaceHolder) = describe("surfaceDestroyed", holder)
                    }
                    surfaceView.holder.addCallback(callback)
                    describe("surface callback attached", surfaceView.holder)
                    onDispose {
                        surfaceView.holder.removeCallback(callback)
                        PlaybackDiagnostics.recordSurfaceState("SurfaceView diagnostic callback removed")
                    }
                }
                is TextureView -> {
                    PlaybackDiagnostics.recordSurfaceState(
                        "PlayerView surface=TextureView; available=${surfaceView.isAvailable}; " +
                            "view=${surfaceView.width}x${surfaceView.height}"
                    )
                    onDispose { PlaybackDiagnostics.recordSurfaceState("TextureView detached") }
                }
                null -> {
                    PlaybackDiagnostics.recordSurfaceState("PlayerView has no videoSurfaceView")
                    onDispose { }
                }
                else -> {
                    PlaybackDiagnostics.recordSurfaceState(
                        "PlayerView surface=${surfaceView.javaClass.simpleName}; view=${surfaceView.width}x${surfaceView.height}"
                    )
                    onDispose { }
                }
            }
        }

        // The touch layer is behind all controls: a single tap toggles the overlay,
        // while a double tap on the left/right side seeks ±10s (accumulating rapid taps)
        // and a double tap in the middle toggles Play/Pause.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(controller, settingsDialogVisible) {
                    detectTapGestures(
                        onTap = {
                            if (settingsDialogVisible) {
                                settingsDialogVisible = false
                                revealControls()
                            } else if (controlsVisible) {
                                controlsVisible = false
                            } else {
                                revealControls()
                            }
                        },
                        onDoubleTap = { tapOffset ->
                            if (settingsDialogVisible) {
                                settingsDialogVisible = false
                                return@detectTapGestures
                            }
                            val widthPx = size.width.coerceAtLeast(1)
                            val fraction = tapOffset.x / widthPx.toFloat()
                            when {
                                fraction < 0.40f -> {
                                    val target = (controller.currentPosition - 10_000L).coerceAtLeast(0L)
                                    controller.seekTo(target)
                                    currentPositionMs = target
                                    doubleTapSeekDeltaSeconds = if (doubleTapSeekDeltaSeconds < 0) {
                                        doubleTapSeekDeltaSeconds - 10
                                    } else {
                                        -10
                                    }
                                    doubleTapSeekToken++
                                }
                                fraction > 0.60f -> {
                                    val end = controller.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                                    val target = (controller.currentPosition + 10_000L).coerceAtMost(end)
                                    controller.seekTo(target)
                                    currentPositionMs = target
                                    doubleTapSeekDeltaSeconds = if (doubleTapSeekDeltaSeconds > 0) {
                                        doubleTapSeekDeltaSeconds + 10
                                    } else {
                                        10
                                    }
                                    doubleTapSeekToken++
                                }
                                else -> {
                                    if (controller.isPlaying) controller.pause() else controller.play()
                                    revealControls()
                                }
                            }
                        }
                    )
                }
        )

        if (doubleTapSeekDeltaSeconds != 0) {
            val isRewind = doubleTapSeekDeltaSeconds < 0
            val secondsAbs = kotlin.math.abs(doubleTapSeekDeltaSeconds)
            Surface(
                modifier = Modifier
                    .align(if (isRewind) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = if (isFullscreen) 64.dp else 26.dp),
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(50)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    YtFlowSeekArrowIcon(isBackward = isRewind, tint = Color.White, size = 20.dp)
                    Text(
                        text = if (isRewind) "-$secondsAbs s" else "+$secondsAbs s",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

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
                OutlinedButton(
                    onClick = onCopyDiagnostics,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Raport", fontSize = 11.sp)
                }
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
                    val centerIconSize = if (isFullscreen) 32.dp else 26.dp
                    if (isPlaying) {
                        YtFlowPauseIcon(tint = Color.Black, size = centerIconSize)
                    } else {
                        YtFlowPlayIcon(tint = Color.Black, size = centerIconSize)
                    }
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
                        if (isPlaying) {
                            YtFlowPauseIcon(tint = Color.Black, size = 18.dp)
                        } else {
                            YtFlowPlayIcon(tint = Color.Black, size = 18.dp)
                        }
                    }

                    // Volume slider sits immediately beside Play/Pause, like YouTube.
                    Row(
                        modifier = Modifier.padding(start = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onToggleMute()
                                    revealControls()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            YtFlowVolumeIcon(
                                muted = volume <= 0.001f,
                                tint = Color.White,
                                size = 18.dp
                            )
                        }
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

                    if (isLoopEnabled) {
                        Surface(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .clickable {
                                    onRefreshVideoQualities()
                                    revealControls()
                                    settingsDialogVisible = true
                                },
                            color = AccentRed.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                YtFlowLoopIcon(tint = Color.White, size = 12.dp)
                                Text("1", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (kotlin.math.abs(playbackSpeed - 1.0f) > 0.01f) {
                        Surface(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .clickable {
                                    onRefreshVideoQualities()
                                    revealControls()
                                    settingsDialogVisible = true
                                },
                            color = AccentRed.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = formatPlaybackSpeed(playbackSpeed),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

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
                            })
                            .semantics {
                                contentDescription = if (isFullscreen) "Zamknij pełny ekran" else "Pełny ekran"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        YtFlowFullscreenIcon(isFullscreen = isFullscreen, tint = Color.White, size = 20.dp)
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
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .clickable { settingsDialogVisible = false },
                                contentAlignment = Alignment.Center
                            ) {
                                YtFlowCloseIcon(tint = Color.White, size = 18.dp)
                            }
                        }

                        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF3A3A42)))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Prędkość odtwarzania", color = MutedText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            Text(
                                formatPlaybackSpeed(playbackSpeed),
                                color = AccentRed,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PLAYER_SPEED_OPTIONS.forEach { speedOption ->
                                val isCurrentSpeed = kotlin.math.abs(playbackSpeed - speedOption) < 0.01f
                                Surface(
                                    modifier = Modifier.clickable {
                                        onSelectPlaybackSpeed(speedOption)
                                        revealControls()
                                    },
                                    color = if (isCurrentSpeed) AccentRed else Color(0xFF31313A),
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        text = formatPlaybackSpeed(speedOption),
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = if (isCurrentSpeed) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }

                        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF3A3A42)))
                        Text("Odtwarzanie", color = MutedText, fontSize = 12.sp)
                        PlayerSettingRow(
                            label = if (isLoopEnabled) "Pętla filmu: Włączona" else "Pętla filmu: Wyłączona",
                            selected = isLoopEnabled,
                            onClick = {
                                onToggleLoop(!isLoopEnabled)
                                revealControls()
                            }
                        )
                        PlayerSettingRow(
                            label = if (autoplayNextEnabled) "Autoodtwarzanie następnego: Włączone" else "Autoodtwarzanie następnego: Wyłączone",
                            selected = autoplayNextEnabled,
                            onClick = {
                                onToggleAutoplayNext(!autoplayNextEnabled)
                                revealControls()
                            }
                        )

                        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF3A3A42)))
                        Text("Ścieżka dźwiękowa", color = MutedText, fontSize = 12.sp)

                        val useMedia3AudioMenu = media3AudioTracks.size > 1 ||
                            (extractedAudioTracks.isEmpty() && media3AudioTracks.isNotEmpty())
                        if (useMedia3AudioMenu) {
                            val hasSelectedTrack = media3AudioTracks.any { it.isSelected }
                            PlayerSettingRow(
                                label = "Domyślna (Auto)",
                                selected = !hasSelectedTrack,
                                onClick = {
                                    onSelectMedia3AudioTrack(null)
                                    settingsDialogVisible = false
                                }
                            )
                            media3AudioTracks.forEach { audioTrack ->
                                PlayerSettingRow(
                                    label = audioTrack.label,
                                    selected = audioTrack.isSelected,
                                    onClick = {
                                        onSelectMedia3AudioTrack(audioTrack)
                                        settingsDialogVisible = false
                                    }
                                )
                            }
                        } else if (extractedAudioTracks.isNotEmpty()) {
                            extractedAudioTracks.forEach { audioTrack ->
                                val isSelectedAudio = selectedAudioTrackId != null &&
                                    selectedAudioTrackId.equals(audioTrack.id, ignoreCase = true)
                                PlayerSettingRow(
                                    label = audioTrack.label,
                                    selected = isSelectedAudio,
                                    onClick = {
                                        onSelectExtractedAudioTrack(audioTrack)
                                        settingsDialogVisible = false
                                    }
                                )
                            }
                            if (extractedAudioTracks.size == 1) {
                                Text(
                                    "YouTube udostępnia dla tego filmu jedną ścieżkę dźwiękową.",
                                    color = MutedText,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                        } else {
                            Text(
                                "Brak dodatkowych ścieżek dźwiękowych dla tego strumienia.",
                                color = MutedText,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }

                        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF3A3A42)))
                        Text("Jakość obrazu", color = MutedText, fontSize = 12.sp)

                        // When Media3 exposes multiple real tracks (multi-representation DASH/HLS),
                        // show ONE clean unified list so switching Auto <-> 4K happens seamlessly
                        // via TrackSelection without recreating the MediaItem.
                        val useUnifiedMedia3QualityMenu = videoQualityTracks.size > 1
                        if (useUnifiedMedia3QualityMenu) {
                            val autoRowLabel = if (!activeAutoQualityLabel.isNullOrBlank()) {
                                "Automatycznie ($activeAutoQualityLabel)"
                            } else {
                                "Automatycznie"
                            }
                            PlayerSettingRow(
                                label = autoRowLabel,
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
                        } else {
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

                            val shownPresetLabels = mutableSetOf<String>()
                            if (adaptivePresetStreams.isNotEmpty()) {
                                adaptivePresetStreams.forEach { stream ->
                                    shownPresetLabels += stream.label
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
                                directStreams
                                    .filterNot { it.label in shownPresetLabels }
                                    .forEach { stream ->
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
                        } else if (!useUnifiedMedia3QualityMenu && adaptiveStreams.isEmpty() &&
                            adaptivePresetStreams.isEmpty() && directStreams.size <= 1 && videoQualityTracks.size <= 1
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
            YtFlowCheckIcon(tint = AccentRed, size = 16.dp)
        }
    }
}
