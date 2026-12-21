package pl.ytflow.app.ui.player

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.session.MediaController
import kotlinx.coroutines.delay
import pl.ytflow.app.data.LocalLibraryStore
import pl.ytflow.app.data.PlaybackDiagnostics
import pl.ytflow.app.data.YouTubeSearchResult
import pl.ytflow.app.data.formatYouTubeQualityLabel
import pl.ytflow.app.ui.YtFlowBackIcon
import pl.ytflow.app.ui.components.findActivity
import pl.ytflow.app.ui.theme.AccentRed
import pl.ytflow.app.ui.theme.MutedText

@Composable
internal fun PlayerScreen(
    video: YouTubeSearchResult,
    controller: MediaController?,
    controllerError: String?,
    isMiniMode: Boolean = false,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onEmbedFallbackChanged: (Boolean) -> Unit,
    onExpandMiniPlayer: () -> Unit,
    onCloseMiniPlayer: () -> Unit,
    onLibraryChanged: () -> Unit,
    onSelectVideo: (YouTubeSearchResult) -> Unit
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val viewModel = remember(activity) {
        val owner = activity as? ViewModelStoreOwner
        if (owner != null) {
            ViewModelProvider(owner)[PlayerViewModel::class.java]
        } else {
            PlayerViewModel()
        }
    }

    val rawUiState by viewModel.uiState.collectAsState()
    val rawCommentsState by viewModel.commentsState.collectAsState()
    // Guard against one-frame stale state from a previously opened video in the Activity-scoped ViewModel.
    val isCurrentVideoState = rawUiState.videoUrl == video.url
    val uiState = if (isCurrentVideoState) rawUiState else PlayerUiState(videoUrl = video.url, isLoading = true)
    val commentsState = if (rawCommentsState.videoUrl == video.url) {
        rawCommentsState
    } else {
        PlayerCommentsState(videoUrl = video.url, isLoading = true)
    }

    var isFavorite by remember(video.url) {
        mutableStateOf(LocalLibraryStore.isFavorite(context, video.url))
    }
    val savedPositionAtOpen = remember(video.url) {
        LocalLibraryStore.getSavedPosition(context, video.url)
    }
    var availableVideoQualities by remember(controller, video.url) {
        mutableStateOf<List<PlayerVideoQuality>>(emptyList())
    }
    var availableAudioTracks by remember(controller, video.url) {
        mutableStateOf<List<PlayerAudioTrack>>(emptyList())
    }
    var isFullscreen by rememberSaveable(video.url) { mutableStateOf(false) }
    var descriptionExpanded by remember(video.url) { mutableStateOf(false) }
    var relatedExpanded by remember(video.url) { mutableStateOf(false) }
    var volume by remember(controller) { mutableStateOf(controller?.volume ?: 1f) }
    var previousVolume by remember(controller) { mutableStateOf(1f) }
    var playbackSpeed by remember(controller) { mutableStateOf(controller?.playbackParameters?.speed ?: 1.0f) }

    LaunchedEffect(uiState.useYouTubeEmbedFallback) {
        onEmbedFallbackChanged(uiState.useYouTubeEmbedFallback)
    }

    DisposableEffect(video.url) {
        onDispose {
            viewModel.cancelActiveRecovery()
        }
    }

    // Collect one-shot side effects emitted by PlayerViewModel (Toasts & MediaController actions).
    LaunchedEffect(viewModel, controller) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is PlayerUiEffect.ShowToast -> {
                    Toast.makeText(context, effect.message, Toast.LENGTH_SHORT).show()
                }
                PlayerUiEffect.PauseController -> {
                    controller?.pause()
                }
                is PlayerUiEffect.ResetMedia3VideoOverride -> {
                    val player = controller ?: return@collect
                    if (player.availableCommands.contains(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)) {
                        val resetParams = player.trackSelectionParameters.buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                            .clearVideoSizeConstraints()
                            .build()
                        player.setTrackSelectionParameters(resetParams)
                        player.prepare()
                        if (effect.resumePlayback) player.play()
                    }
                }
                is PlayerUiEffect.SetRepeatMode -> {
                    val player = controller ?: return@collect
                    if (player.availableCommands.contains(Player.COMMAND_SET_REPEAT_MODE)) {
                        player.repeatMode = if (effect.loopEnabled) {
                            Player.REPEAT_MODE_ONE
                        } else {
                            Player.REPEAT_MODE_OFF
                        }
                    }
                }
                is PlayerUiEffect.NavigateToVideo -> {
                    onSelectVideo(effect.video)
                }
            }
        }
    }

    val copyPlaybackDiagnostics: () -> Unit = {
        val snapshotState = viewModel.uiState.value
        PlaybackDiagnostics.capturePlayerSnapshot(
            player = controller,
            videoUrl = video.url,
            source = snapshotState.playbackInfo?.source,
            selectedStream = snapshotState.selectedStream,
            selectedQuality = snapshotState.selectedQualityLabel,
            hasRenderedFirstFrame = snapshotState.hasRenderedFirstFrame,
            isLoading = snapshotState.isLoading,
            isRestoring = snapshotState.isRestoringCurrentItem,
            usingYouTubeEmbed = snapshotState.useYouTubeEmbedFallback,
            playbackError = snapshotState.playbackError,
            extractionError = snapshotState.extractionError
        )
        val report = PlaybackDiagnostics.createReport(context)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("YT Flow – raport diagnostyczny", report))
            Toast.makeText(context, "Skopiowano raport diagnostyczny", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Nie udało się otworzyć schowka", Toast.LENGTH_SHORT).show()
        }
    }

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

    // Fetch stream metadata when opening a video or reconnecting to an active playback session.
    LaunchedEffect(video.url, controller) {
        val activeController = controller ?: return@LaunchedEffect
        val currentItem = activeController.currentMediaItem
        val currentIsSameVideo = currentItem?.mediaId == video.url &&
            activeController.playbackState != Player.STATE_IDLE &&
            activeController.playbackState != Player.STATE_ENDED
        viewModel.openVideo(video = video, isSameVideoActive = currentIsSameVideo)
        if (currentIsSameVideo) {
            availableVideoQualities = collectVideoQualityChoices(activeController.currentTracks)
            availableAudioTracks = collectAudioTrackChoices(activeController.currentTracks)
        }
    }

    // Prepare the selected stream in Media3 whenever selectedStream or streamAttemptId changes.
    LaunchedEffect(video.url, uiState.videoUrl, uiState.selectedStream, uiState.streamAttemptId, controller, uiState.isRestoringCurrentItem) {
        if (!isCurrentVideoState || uiState.isRestoringCurrentItem) return@LaunchedEffect
        val stream = uiState.selectedStream ?: return@LaunchedEffect
        val activeController = controller ?: return@LaunchedEffect
        val info = uiState.playbackInfo

        viewModel.onStreamPreparationStarted(stream)
        if (activeController.availableCommands.contains(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)) {
            val parameters = activeController.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .clearVideoSizeConstraints()
            if (stream.isAdaptive && stream.maxVideoHeight != null) {
                parameters.setMaxVideoSize(Int.MAX_VALUE, stream.maxVideoHeight)
            }
            activeController.setTrackSelectionParameters(parameters.build())
        }
        PlaybackDiagnostics.record(
            "PLAYER",
            "Preparing selected stream; attempt=${uiState.streamAttemptId}; source=${info?.source ?: "?"}; ${PlaybackDiagnostics.streamSummary(stream)}"
        )
        val metadata = MediaMetadata.Builder()
            .setTitle(info?.title ?: video.title)
            .setArtist(info?.uploader ?: video.uploader)
            .apply {
                info?.thumbnailUrl?.let { setArtworkUri(Uri.parse(it)) }
            }
            .build()
        val playbackUri = buildPlaybackUri(stream)
        val mediaItem = MediaItem.Builder()
            .setMediaId(video.url)
            .setUri(playbackUri)
            .setMediaMetadata(metadata)
            .apply {
                if (stream.audioUrl == null) stream.mimeType?.let { setMimeType(it) }
            }
            .build()
        val libraryVideo = video.copy(
            title = info?.title ?: video.title,
            uploader = info?.uploader ?: video.uploader,
            duration = info?.duration ?: video.duration,
            views = info?.viewCount?.takeIf { it.isNotBlank() } ?: video.views,
            thumbnailUrl = info?.thumbnailUrl ?: video.thumbnailUrl
        )
        LocalLibraryStore.addToHistory(context, libraryVideo)
        val isSwitchingCurrentVideo = activeController.currentMediaItem?.mediaId == video.url &&
            activeController.playbackState != Player.STATE_IDLE &&
            activeController.playbackState != Player.STATE_ENDED
        val forceResume = viewModel.consumeForceResumeAfterSwitch()
        val shouldResumePlayback = when {
            forceResume -> true
            isSwitchingCurrentVideo -> activeController.playWhenReady
            else -> true
        }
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
            "MediaItem submitted to Media3; resume=$shouldResumePlayback; resumePositionMs=$resumePositionMs; uriScheme=${playbackUri.scheme}"
        )
        activeController.prepare()
        if (shouldResumePlayback) activeController.play() else activeController.pause()

        // Track groups can arrive after the initial media item is prepared (especially HLS/DASH).
        repeat(24) {
            delay(250)
            val discovered = collectVideoQualityChoices(activeController.currentTracks)
            if (discovered.isNotEmpty() && discovered != availableVideoQualities) {
                availableVideoQualities = discovered
            }
            val discoveredAudio = collectAudioTrackChoices(activeController.currentTracks)
            if (discoveredAudio.isNotEmpty() && discoveredAudio != availableAudioTracks) {
                availableAudioTracks = discoveredAudio
            }
        }
    }

    // Watchdog 1: Detect audio-only playback where no video frame renders within 9 seconds.
    LaunchedEffect(
        video.url,
        uiState.streamAttemptId,
        uiState.selectedStream,
        controller,
        uiState.hasRenderedFirstFrame,
        uiState.useYouTubeEmbedFallback,
        uiState.isRestoringCurrentItem,
        uiState.recoveryInFlight
    ) {
        val player = controller ?: return@LaunchedEffect
        if (!isCurrentVideoState || uiState.selectedStream == null || uiState.hasRenderedFirstFrame ||
            uiState.useYouTubeEmbedFallback || uiState.isRestoringCurrentItem || uiState.recoveryInFlight
        ) {
            return@LaunchedEffect
        }
        val attemptAtStart = uiState.streamAttemptId
        delay(9_000L)
        val sameMedia = player.currentMediaItem?.mediaId == video.url
        val liveState = viewModel.uiState.value
        val audioPlayingWithoutFrame = sameMedia && player.playWhenReady && player.isPlaying &&
            player.currentPosition >= 1_500L && !liveState.hasRenderedFirstFrame
        if (audioPlayingWithoutFrame) {
            viewModel.handlePlaybackFailure(
                reason = PlaybackFailureReason.NO_FIRST_FRAME,
                errorMessage = "YouTube udostępnił dźwięk, ale Media3 nie wyrenderował obrazu z tego strumienia. Otwórz film bezpośrednio w aplikacji YouTube.",
                triggerAttemptId = attemptAtStart,
                shouldResume = player.playWhenReady,
                canResetMedia3Tracks = player.availableCommands.contains(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)
            )
        }
    }

    // Watchdog 2: Detect streams (or manual quality overrides) stuck in BUFFERING/IDLE without raising onPlayerError.
    LaunchedEffect(
        video.url,
        uiState.streamAttemptId,
        uiState.selectedStream,
        uiState.selectedQualityLabel,
        uiState.hasManualVideoTrackOverride,
        uiState.playbackInfo,
        controller,
        uiState.useYouTubeEmbedFallback,
        uiState.isRestoringCurrentItem,
        uiState.recoveryInFlight
    ) {
        val info = uiState.playbackInfo ?: return@LaunchedEffect
        val player = controller ?: return@LaunchedEffect
        if (!isCurrentVideoState || uiState.selectedStream == null || uiState.useYouTubeEmbedFallback ||
            uiState.recoveryInFlight || (uiState.isRestoringCurrentItem && !uiState.hasManualVideoTrackOverride)
        ) {
            return@LaunchedEffect
        }
        val attemptAtStart = uiState.streamAttemptId
        val waitMs = when {
            uiState.hasManualVideoTrackOverride -> 15_000L
            info.source in INNER_TUBE_SOURCES -> 25_000L
            else -> 12_000L
        }
        delay(waitMs)
        val stillSameVideo = player.currentMediaItem?.mediaId == video.url
        val stalled = stillSameVideo && player.playWhenReady && !player.isPlaying &&
            (player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_IDLE)
        if (stalled) {
            PlaybackDiagnostics.record(
                "PLAYER",
                "Playback stalled after startup wait; attempt=$attemptAtStart; state=${player.playbackState}; source=${info.source}"
            )
            viewModel.handlePlaybackFailure(
                reason = PlaybackFailureReason.BUFFERING_STALL,
                errorMessage = "Żaden z alternatywnych strumieni YouTube nie rozpoczął odtwarzania.",
                triggerAttemptId = attemptAtStart,
                shouldResume = player.playWhenReady,
                canResetMedia3Tracks = player.availableCommands.contains(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)
            )
        }
    }

    DisposableEffect(controller, video.url) {
        val activeController = controller
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                viewModel.onFirstFrameRendered()
                val snapshot = viewModel.uiState.value
                PlaybackDiagnostics.record(
                    "MEDIA3",
                    "First video frame rendered; source=${snapshot.playbackInfo?.source ?: "?"}; quality=${snapshot.selectedStream?.label ?: "?"}"
                )
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                PlaybackDiagnostics.record(
                    "VIDEO",
                    "Video decoder output size=${videoSize.width}x${videoSize.height}; " +
                        "pixelRatio=${videoSize.pixelWidthHeightRatio}; source=${viewModel.uiState.value.playbackInfo?.source ?: "?"}"
                )
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val stateName = when (playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> playbackState.toString()
                }
                val snapshot = viewModel.uiState.value
                PlaybackDiagnostics.record(
                    "MEDIA3",
                    "UI controller state=$stateName; playWhenReady=${activeController?.playWhenReady}; " +
                        "isPlaying=${activeController?.isPlaying}; source=${snapshot.playbackInfo?.source ?: "?"}; " +
                        "quality=${snapshot.selectedStream?.label ?: "?"}"
                )
                if (playbackState == Player.STATE_ENDED &&
                    activeController?.currentMediaItem?.mediaId == video.url
                ) {
                    viewModel.onPlaybackEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val snapshot = viewModel.uiState.value
                if (snapshot.videoUrl != video.url) return
                PlaybackDiagnostics.recordError(
                    "MEDIA3",
                    "Player error ${error.errorCodeName} (${error.errorCode}); " +
                        "source=${snapshot.playbackInfo?.source ?: "unknown"}; " +
                        "quality=${snapshot.selectedStream?.label ?: "unknown"}",
                    error
                )
                Log.e(
                    "YTFlowPlayback",
                    "Media3 error ${error.errorCodeName} (${error.errorCode}); " +
                        "source=${snapshot.playbackInfo?.source ?: "unknown"}; " +
                        "quality=${snapshot.selectedStream?.label ?: "unknown"}",
                    error
                )
                val message = error.message?.takeIf { it.isNotBlank() }
                    ?: "Odtwarzacz nie mógł otworzyć tego strumienia."
                viewModel.handlePlaybackFailure(
                    reason = PlaybackFailureReason.MEDIA3_ERROR,
                    errorMessage = message,
                    triggerAttemptId = snapshot.streamAttemptId,
                    shouldResume = activeController?.playWhenReady ?: true,
                    canResetMedia3Tracks = activeController?.availableCommands
                        ?.contains(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS) == true
                )
            }

            override fun onVolumeChanged(newVolume: Float) {
                volume = newVolume
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                playbackSpeed = playbackParameters.speed
            }

            override fun onTracksChanged(tracks: Tracks) {
                val choices = collectVideoQualityChoices(tracks)
                val audioChoices = collectAudioTrackChoices(tracks)
                val trackSummary = tracks.groups.joinToString(" | ") { group ->
                    val kind = when (group.type) {
                        C.TRACK_TYPE_VIDEO -> "VIDEO"
                        C.TRACK_TYPE_AUDIO -> "AUDIO"
                        C.TRACK_TYPE_TEXT -> "TEXT"
                        else -> "TYPE-${group.type}"
                    }
                    val formats = (0 until group.length).joinToString(",") { index ->
                        val format = group.getTrackFormat(index)
                        "${format.sampleMimeType ?: "?"}/${format.codecs ?: "?"}/" +
                            "${format.width}x${format.height}/supported=${group.isTrackSupported(index)}/" +
                            "selected=${group.isTrackSelected(index)}"
                    }
                    "$kind[$formats]"
                }.ifBlank { "no track groups" }.take(2200)
                PlaybackDiagnostics.record(
                    "TRACKS",
                    "Media3 track groups; source=${viewModel.uiState.value.playbackInfo?.source ?: "?"}; " +
                        "videoQualities=${choices.joinToString { it.label }}; $trackSummary"
                )
                availableVideoQualities = choices
                availableAudioTracks = audioChoices
                val activeFormat = tracks.groups
                    .filter { it.type == C.TRACK_TYPE_VIDEO }
                    .flatMap { group ->
                        (0 until group.length)
                            .filter { group.isTrackSelected(it) }
                            .map { group.getTrackFormat(it) }
                    }
                    .firstOrNull { it.height > 0 }
                val activeAutoLabel = activeFormat?.let { fmt ->
                    formatYouTubeQualityLabel(fmt.height, fmt.frameRate.takeIf { it > 0 }?.toInt())
                }
                viewModel.onTracksDiscovered(choices.size, activeAutoLabel)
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
    val onSelectPlaybackSpeed: (Float) -> Unit = { speed ->
        val safeSpeed = speed.coerceIn(0.25f, 3.0f)
        playbackSpeed = safeSpeed
        activeController?.setPlaybackSpeed(safeSpeed)
    }
    val onSelectVideoQuality: (PlayerVideoQuality?) -> Unit = { quality ->
        val player = activeController
        if (player != null && player.availableCommands.contains(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)) {
            val builder = player.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                .clearVideoSizeConstraints()
            if (quality != null) {
                builder.addOverride(TrackSelectionOverride(quality.trackGroup, quality.trackIndex))
            }
            // Record manual override in ViewModel BEFORE notifying Media3 so any
            // synchronous onTracksChanged or onPlayerError sees the active override guard.
            viewModel.onVideoQualityOverrideSelected(quality?.label)
            player.setTrackSelectionParameters(builder.build())
        } else {
            viewModel.reportPlaybackError("Ten odtwarzacz nie udostępnia ręcznego wyboru ścieżek jakości.")
        }
    }
    val onSelectMedia3AudioTrack: (PlayerAudioTrack?) -> Unit = { audioTrack ->
        val player = activeController
        if (player != null && player.availableCommands.contains(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)) {
            val builder = player.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            if (audioTrack != null) {
                builder.addOverride(TrackSelectionOverride(audioTrack.trackGroup, audioTrack.trackIndex))
            }
            player.setTrackSelectionParameters(builder.build())
            PlaybackDiagnostics.record("PLAYER", "Selected Media3 audio track: ${audioTrack?.label ?: "Auto"}")
        } else {
            viewModel.reportPlaybackError("Ten odtwarzacz nie udostępnia ręcznego wyboru ścieżki dźwiękowej.")
        }
    }

    val readyController = if (!uiState.useYouTubeEmbedFallback &&
        (uiState.selectedStream != null || uiState.isRestoringCurrentItem)
    ) activeController else null
    val availableQualityStreams = uiState.playbackInfo?.streams.orEmpty()
    val extractedAudioTracks = uiState.playbackInfo?.audioTracks.orEmpty()

    if (isFullscreen) {
        Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
            if (uiState.useYouTubeEmbedFallback) {
                YouTubeEmbedFallback(
                    videoUrl = video.url,
                    modifier = Modifier.fillMaxSize(),
                    miniMode = false,
                    fullScreen = true,
                    title = video.title,
                    onExpand = onExpandMiniPlayer,
                    onClose = onCloseMiniPlayer
                )
            } else if (readyController != null) {
                PlayerVideoSurface(
                    controller = readyController,
                    isFullscreen = true,
                    onToggleFullscreen = { isFullscreen = false },
                    volume = volume,
                    onVolumeChange = { newVolume ->
                        volume = newVolume
                        if (newVolume > 0f) previousVolume = newVolume
                        readyController.volume = newVolume
                    },
                    onToggleMute = toggleMute,
                    playbackSpeed = playbackSpeed,
                    onSelectPlaybackSpeed = onSelectPlaybackSpeed,
                    isLoopEnabled = uiState.isLoopEnabled,
                    onToggleLoop = viewModel::setLoopEnabled,
                    autoplayNextEnabled = uiState.autoplayNextEnabled,
                    onToggleAutoplayNext = viewModel::setAutoplayNextEnabled,
                    media3AudioTracks = availableAudioTracks,
                    extractedAudioTracks = extractedAudioTracks,
                    selectedAudioTrackId = uiState.selectedStream?.audioTrackId ?: uiState.preferredAudioTrack?.id,
                    onSelectMedia3AudioTrack = onSelectMedia3AudioTrack,
                    onSelectExtractedAudioTrack = viewModel::onSelectExtractedAudioTrack,
                    qualityStreams = availableQualityStreams,
                    videoQualityTracks = availableVideoQualities,
                    selectedStream = uiState.selectedStream,
                    selectedQualityLabel = uiState.selectedQualityLabel,
                    activeAutoQualityLabel = uiState.activeAutoQualityLabel,
                    onSelectQualityStream = viewModel::onSelectQualityStream,
                    onSelectVideoQuality = onSelectVideoQuality,
                    onRefreshVideoQualities = {
                        availableVideoQualities = collectVideoQualityChoices(readyController.currentTracks)
                        availableAudioTracks = collectAudioTrackChoices(readyController.currentTracks)
                    },
                    onCopyDiagnostics = copyPlaybackDiagnostics,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AccentRed)
                }
            }
        }
    } else {
        val playerContentModifier = if (isMiniMode) {
            modifier.background(Color(0xFF202027)).padding(8.dp)
        } else {
            modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)
        }
        Column(
            modifier = playerContentModifier,
            verticalArrangement = Arrangement.spacedBy(if (isMiniMode) 4.dp else 12.dp)
        ) {
            if (!isMiniMode) {
                OutlinedButton(onClick = onBack) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        YtFlowBackIcon(tint = Color.White, size = 15.dp)
                        Text("Wróć")
                    }
                }
            }

            if (uiState.useYouTubeEmbedFallback) {
                YouTubeEmbedFallback(
                    videoUrl = video.url,
                    modifier = Modifier.fillMaxWidth(),
                    miniMode = isMiniMode,
                    fullScreen = false,
                    title = video.title,
                    onExpand = onExpandMiniPlayer,
                    onClose = onCloseMiniPlayer
                )
            } else if (readyController != null) {
                PlayerVideoSurface(
                    controller = readyController,
                    isFullscreen = false,
                    onToggleFullscreen = { isFullscreen = true },
                    volume = volume,
                    onVolumeChange = { newVolume ->
                        volume = newVolume
                        if (newVolume > 0f) previousVolume = newVolume
                        readyController.volume = newVolume
                    },
                    onToggleMute = toggleMute,
                    playbackSpeed = playbackSpeed,
                    onSelectPlaybackSpeed = onSelectPlaybackSpeed,
                    isLoopEnabled = uiState.isLoopEnabled,
                    onToggleLoop = viewModel::setLoopEnabled,
                    autoplayNextEnabled = uiState.autoplayNextEnabled,
                    onToggleAutoplayNext = viewModel::setAutoplayNextEnabled,
                    media3AudioTracks = availableAudioTracks,
                    extractedAudioTracks = extractedAudioTracks,
                    selectedAudioTrackId = uiState.selectedStream?.audioTrackId ?: uiState.preferredAudioTrack?.id,
                    onSelectMedia3AudioTrack = onSelectMedia3AudioTrack,
                    onSelectExtractedAudioTrack = viewModel::onSelectExtractedAudioTrack,
                    qualityStreams = availableQualityStreams,
                    videoQualityTracks = availableVideoQualities,
                    selectedStream = uiState.selectedStream,
                    selectedQualityLabel = uiState.selectedQualityLabel,
                    activeAutoQualityLabel = uiState.activeAutoQualityLabel,
                    onSelectQualityStream = viewModel::onSelectQualityStream,
                    onSelectVideoQuality = onSelectVideoQuality,
                    onRefreshVideoQualities = {
                        availableVideoQualities = collectVideoQualityChoices(readyController.currentTracks)
                        availableAudioTracks = collectAudioTrackChoices(readyController.currentTracks)
                    },
                    onCopyDiagnostics = copyPlaybackDiagnostics,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(14.dp))
                )
            } else if (uiState.isLoading || (controller == null && controllerError == null && uiState.extractionError == null)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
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

            if (isMiniMode) {
                Spacer(Modifier.height(1.dp))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "player_status_and_meta") {
                        PlayerVideoMetadataHeader(
                            video = video,
                            uiState = uiState,
                            controllerError = controllerError,
                            hasController = activeController != null,
                            isFavorite = isFavorite,
                            savedPositionAtOpen = savedPositionAtOpen,
                            descriptionExpanded = descriptionExpanded,
                            onToggleDescription = { descriptionExpanded = !descriptionExpanded },
                            onToggleFavorite = {
                                val playbackInfo = uiState.playbackInfo
                                val libraryVideo = video.copy(
                                    title = playbackInfo?.title ?: video.title,
                                    uploader = playbackInfo?.uploader ?: video.uploader,
                                    duration = playbackInfo?.duration ?: video.duration,
                                    views = playbackInfo?.viewCount?.takeIf { it.isNotBlank() } ?: video.views,
                                    thumbnailUrl = playbackInfo?.thumbnailUrl ?: video.thumbnailUrl
                                )
                                isFavorite = LocalLibraryStore.toggleFavorite(context, libraryVideo)
                                onLibraryChanged()
                            },
                            onCopyDiagnostics = copyPlaybackDiagnostics
                        )
                    }

                    playerRelatedVideosSection(
                        relatedVideos = uiState.playbackInfo?.relatedVideos.orEmpty(),
                        expanded = relatedExpanded,
                        autoplayNextEnabled = uiState.autoplayNextEnabled,
                        onToggleExpanded = { relatedExpanded = !relatedExpanded },
                        onToggleAutoplay = viewModel::setAutoplayNextEnabled,
                        onVideoClick = onSelectVideo
                    )

                    playerCommentsSection(
                        commentsState = commentsState,
                        onRetryComments = viewModel::retryComments,
                        onLoadMoreComments = viewModel::loadMoreComments
                    )

                    item(key = "player_hint") {
                        Text(
                            "Dwukrotne stuknięcie w lewą lub prawą część obrazu przewija o 10 s. Ustawienia prędkości, pętli, autoodtwarzania, ścieżki dźwiękowej i jakości znajdziesz pod ikoną koła zębatego.",
                            color = MutedText,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }
        }
    }
}
