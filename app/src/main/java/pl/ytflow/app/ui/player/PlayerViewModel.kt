package pl.ytflow.app.ui.player

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.ytflow.app.data.ProgressiveDashManifest
import pl.ytflow.app.data.YouTubeAudioTrack
import pl.ytflow.app.data.YouTubePlayableStream
import pl.ytflow.app.data.YouTubeRelatedVideosFilter
import pl.ytflow.app.data.YouTubeSearchResult
import pl.ytflow.app.data.canonicalYouTubeQualityHeight
import pl.ytflow.app.data.runSuspendCatching

/**
 * Owns playback metadata extraction, serialized error/stall recovery, quality & audio
 * track selection state, and independent comment pagination outside of Compose UI.
 */
internal class PlayerViewModel(
    private val gateway: PlayerDataGateway,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    constructor() : this(
        gateway = DefaultPlayerDataGateway,
        mainDispatcher = Dispatchers.Main.immediate,
        ioDispatcher = Dispatchers.IO
    )

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _commentsState = MutableStateFlow(PlayerCommentsState())
    val commentsState: StateFlow<PlayerCommentsState> = _commentsState.asStateFlow()

    private val _effects = MutableSharedFlow<PlayerUiEffect>(extraBufferCapacity = 16)
    val effects: SharedFlow<PlayerUiEffect> = _effects.asSharedFlow()

    private var metadataJob: Job? = null
    private var recoveryJob: Job? = null
    private var commentsJob: Job? = null
    private val recentlyPlayedKeys = LinkedHashSet<String>()
    private var autoplayTriggeredForVideoUrl: String? = null

    fun openVideo(video: YouTubeSearchResult, isSameVideoActive: Boolean) {
        val current = _uiState.value
        // Re-expanding the same active video from mini-player / notification reuses cached metadata cleanly.
        if (isSameVideoActive && current.videoUrl == video.url && current.playbackInfo != null) {
            _uiState.update {
                it.copy(
                    isRestoringCurrentItem = true,
                    isLoading = false,
                    extractionError = null,
                    hasRenderedFirstFrame = true,
                    lastWorkingStream = it.lastWorkingStream ?: it.selectedStream
                )
            }
            if (_commentsState.value.videoUrl != video.url) {
                loadComments(video.url)
            }
            return
        }

        metadataJob?.cancel()
        recoveryJob?.cancel()
        recoveryJob = null

        val preserveAutoplay = current.autoplayNextEnabled
        val videoKey = YouTubeRelatedVideosFilter.videoKey(video.url)
        if (videoKey.isNotBlank()) {
            recentlyPlayedKeys.add(videoKey)
            if (recentlyPlayedKeys.size > 30) {
                recentlyPlayedKeys.iterator().let { iterator ->
                    if (iterator.hasNext()) {
                        iterator.next()
                        iterator.remove()
                    }
                }
            }
        }
        autoplayTriggeredForVideoUrl = null

        _uiState.value = PlayerUiState(
            videoUrl = video.url,
            isRestoringCurrentItem = isSameVideoActive,
            isLoading = true,
            isLoopEnabled = false,
            autoplayNextEnabled = preserveAutoplay
        )
        _effects.tryEmit(PlayerUiEffect.SetRepeatMode(loopEnabled = false))

        gateway.recordDiagnostic(
            "PLAYER",
            "Opening video id=${gateway.videoReference(video.url)}; title=${video.title.take(100)}; restoring=$isSameVideoActive"
        )

        loadComments(video.url)

        metadataJob = scope.launch {
            try {
                val info = withContext(ioDispatcher) {
                    gateway.getPlaybackInfo(video.url)
                }
                if (_uiState.value.videoUrl != video.url) return@launch

                gateway.recordDiagnostic(
                    "PLAYER",
                    "Playback metadata ready; source=${info.source}; streams=${info.streams.size}; " +
                        "first=${info.streams.take(8).joinToString { gateway.streamSummary(it) }}"
                )

                val kidsProgressive = if (info.source == "ANDROID_KIDS") {
                    info.streams.firstOrNull { !it.isAdaptive && it.audioUrl == null }
                } else {
                    null
                }
                val initialStream = kidsProgressive
                    ?: info.streams.firstOrNull { it.isAdaptive && it.maxVideoHeight == null }
                    ?: info.streams.firstOrNull { !it.isAdaptive && it.audioUrl == null }
                    ?: info.streams.firstOrNull()

                _uiState.update { state ->
                    val nextAttempt = if (!isSameVideoActive) state.streamAttemptId + 1 else state.streamAttemptId
                    val nextStream = if (!isSameVideoActive) initialStream else state.selectedStream
                    val nextLabel = if (!isSameVideoActive) {
                        if (initialStream?.isAdaptive == true && initialStream.maxVideoHeight == null) {
                            "Auto"
                        } else {
                            initialStream?.label ?: "Auto"
                        }
                    } else {
                        state.selectedQualityLabel
                    }
                    state.copy(
                        playbackInfo = info,
                        tizenFallbackAttempted = info.source in INNER_TUBE_SOURCES,
                        tvTizenFallbackAttempted = info.source == "TV_TIZEN",
                        selectedStream = nextStream,
                        selectedQualityLabel = nextLabel,
                        lastWorkingStream = if (isSameVideoActive) {
                            state.lastWorkingStream ?: state.selectedStream ?: initialStream
                        } else {
                            state.lastWorkingStream
                        },
                        streamAttemptId = nextAttempt,
                        isLoading = false
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (_uiState.value.videoUrl != video.url) return@launch
                gateway.recordDiagnosticError("PLAYER", "Could not get playback metadata", error)
                val message = error.message?.takeIf { it.isNotBlank() }
                    ?: "Nie udało się przygotować filmu do odtwarzania."
                _effects.tryEmit(PlayerUiEffect.PauseController)
                _uiState.update {
                    it.copy(
                        extractionError = message,
                        useYouTubeEmbedFallback = true,
                        isLoading = false
                    )
                }
            }
        }
    }

    fun loadComments(videoUrl: String) {
        commentsJob?.cancel()
        _commentsState.value = PlayerCommentsState(
            videoUrl = videoUrl,
            isLoading = true
        )
        commentsJob = scope.launch {
            try {
                val firstPage = withContext(ioDispatcher) {
                    gateway.getComments(videoUrl)
                }
                if (_commentsState.value.videoUrl != videoUrl) return@launch
                _commentsState.value = PlayerCommentsState(
                    videoUrl = videoUrl,
                    comments = firstPage.comments,
                    nextPage = firstPage.nextPage,
                    totalCount = firstPage.totalCount,
                    commentsDisabled = firstPage.commentsDisabled,
                    isLoading = false
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (_commentsState.value.videoUrl != videoUrl) return@launch
                _commentsState.update {
                    it.copy(
                        isLoading = false,
                        error = error.message?.takeIf { msg -> msg.isNotBlank() }
                            ?: "Nie udało się pobrać komentarzy."
                    )
                }
            }
        }
    }

    fun retryComments() {
        val url = _uiState.value.videoUrl.takeIf { it.isNotBlank() } ?: return
        loadComments(url)
    }

    fun loadMoreComments() {
        val current = _commentsState.value
        val next = current.nextPage ?: return
        val url = current.videoUrl.takeIf { it.isNotBlank() } ?: return
        if (current.isLoadingMore) return

        _commentsState.update { it.copy(isLoadingMore = true) }
        scope.launch {
            try {
                val nextResult = withContext(ioDispatcher) {
                    gateway.getMoreComments(url, next)
                }
                if (_commentsState.value.videoUrl != url) return@launch
                _commentsState.update {
                    it.copy(
                        comments = it.comments + nextResult.comments,
                        nextPage = nextResult.nextPage,
                        isLoadingMore = false
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (_commentsState.value.videoUrl != url) return@launch
                _commentsState.update {
                    it.copy(
                        isLoadingMore = false,
                        error = error.message?.takeIf { msg -> msg.isNotBlank() }
                            ?: "Nie udało się pobrać kolejnych komentarzy."
                    )
                }
            }
        }
    }

    fun onStreamPreparationStarted(stream: YouTubePlayableStream) {
        _uiState.update {
            it.copy(
                hasRenderedFirstFrame = false,
                playbackError = null,
                hasManualVideoTrackOverride = false,
                selectedQualityLabel = if (stream.isAdaptive && stream.maxVideoHeight == null) "Auto" else stream.label
            )
        }
    }

    fun consumeForceResumeAfterSwitch(): Boolean {
        val current = _uiState.value.forceResumeAfterStreamSwitch
        if (current) {
            _uiState.update { it.copy(forceResumeAfterStreamSwitch = false) }
        }
        return current
    }

    fun onFirstFrameRendered() {
        _uiState.update { state ->
            state.copy(
                hasRenderedFirstFrame = true,
                lastWorkingStream = state.selectedStream ?: state.lastWorkingStream,
                isManualQualitySwitch = false
            )
        }
    }

    fun onTracksDiscovered(videoChoiceCount: Int, activeAutoLabel: String?) {
        _uiState.update { state ->
            val updatedLabel = if (!state.hasManualVideoTrackOverride) {
                val activeStream = state.selectedStream
                when {
                    videoChoiceCount > 1 -> "Auto"
                    activeStream?.isAdaptive == true && activeStream.maxVideoHeight == null -> "Auto"
                    activeAutoLabel != null -> activeAutoLabel
                    activeStream != null -> activeStream.label
                    else -> "Auto"
                }
            } else {
                state.selectedQualityLabel
            }
            state.copy(
                activeAutoQualityLabel = activeAutoLabel,
                selectedQualityLabel = updatedLabel
            )
        }
    }

    fun onSelectQualityStream(stream: YouTubePlayableStream) {
        recoveryJob?.cancel()
        recoveryJob = null
        _uiState.update { state ->
            val chosenAudio = state.preferredAudioTrack
            val effectiveStream = if (chosenAudio != null && stream.audioUrl != null) {
                stream.copy(
                    audioUrl = chosenAudio.url,
                    audioMimeType = chosenAudio.mimeType,
                    audioDashManifest = chosenAudio.dashManifest,
                    audioTrackId = chosenAudio.id,
                    audioTrackLabel = chosenAudio.label
                )
            } else {
                stream
            }
            state.copy(
                recoveryInFlight = false,
                isRestoringCurrentItem = false,
                isManualQualitySwitch = true,
                hasManualVideoTrackOverride = false,
                streamAttemptId = state.streamAttemptId + 1,
                selectedStream = effectiveStream,
                selectedQualityLabel = if (effectiveStream.isAdaptive && effectiveStream.maxVideoHeight == null) {
                    "Auto"
                } else {
                    effectiveStream.label
                }
            )
        }
    }

    fun onVideoQualityOverrideSelected(qualityLabel: String?) {
        _uiState.update {
            it.copy(
                hasManualVideoTrackOverride = qualityLabel != null,
                selectedQualityLabel = qualityLabel ?: "Auto"
            )
        }
        gateway.recordDiagnostic("PLAYER", "Selected Media3 video quality: ${qualityLabel ?: "Auto"}")
    }

    fun onSelectExtractedAudioTrack(audioTrack: YouTubeAudioTrack) {
        val state = _uiState.value
        val availableQualityStreams = state.playbackInfo?.streams.orEmpty()
        val current = state.selectedStream
        val baseVideoStream = when {
            current != null && current.audioUrl != null -> current
            else -> {
                val targetHeight = current?.maxVideoHeight ?: 1080
                availableQualityStreams
                    .filter { it.audioUrl != null }
                    .minByOrNull { kotlin.math.abs((it.maxVideoHeight ?: 0) - targetHeight) }
                    ?: availableQualityStreams.firstOrNull { it.audioUrl != null }
            }
        }
        if (baseVideoStream != null) {
            recoveryJob?.cancel()
            recoveryJob = null
            val updatedStream = baseVideoStream.copy(
                audioUrl = audioTrack.url,
                audioMimeType = audioTrack.mimeType,
                audioDashManifest = audioTrack.dashManifest,
                audioTrackId = audioTrack.id,
                audioTrackLabel = audioTrack.label
            )
            gateway.recordDiagnostic(
                "PLAYER",
                "Switching merged audio track to: ${audioTrack.label} (${audioTrack.id})"
            )
            _uiState.update {
                it.copy(
                    preferredAudioTrack = audioTrack,
                    recoveryInFlight = false,
                    isRestoringCurrentItem = false,
                    streamAttemptId = it.streamAttemptId + 1,
                    selectedStream = updatedStream,
                    selectedQualityLabel = updatedStream.label
                )
            }
        } else {
            _uiState.update { it.copy(preferredAudioTrack = audioTrack) }
        }
    }

    fun setLoopEnabled(enabled: Boolean) {
        _uiState.update { it.copy(isLoopEnabled = enabled) }
        _effects.tryEmit(PlayerUiEffect.SetRepeatMode(loopEnabled = enabled))
        gateway.recordDiagnostic("PLAYER", "Loop mode set to $enabled")
    }

    fun setAutoplayNextEnabled(enabled: Boolean) {
        _uiState.update { it.copy(autoplayNextEnabled = enabled) }
        gateway.recordDiagnostic("PLAYER", "Autoplay next set to $enabled")
    }

    fun onPlaybackEnded() {
        val state = _uiState.value
        if (state.isLoopEnabled || !state.autoplayNextEnabled) return
        if (state.useYouTubeEmbedFallback || state.recoveryInFlight) return
        if (state.videoUrl.isBlank() || autoplayTriggeredForVideoUrl == state.videoUrl) return

        val nextVideo = YouTubeRelatedVideosFilter.selectNextAutoplayVideo(
            currentVideoUrl = state.videoUrl,
            relatedVideos = state.playbackInfo?.relatedVideos.orEmpty(),
            recentlyPlayedKeys = recentlyPlayedKeys
        ) ?: return

        autoplayTriggeredForVideoUrl = state.videoUrl
        gateway.recordDiagnostic(
            "PLAYER",
            "Autoplay advancing to next video id=${gateway.videoReference(nextVideo.url)}"
        )
        _effects.tryEmit(PlayerUiEffect.ShowToast("Następny film: ${nextVideo.title}"))
        _effects.tryEmit(PlayerUiEffect.NavigateToVideo(nextVideo))
    }

    fun reportPlaybackError(message: String) {
        _uiState.update { it.copy(playbackError = message) }
    }

    fun handlePlaybackFailure(
        reason: PlaybackFailureReason,
        errorMessage: String?,
        triggerAttemptId: Int,
        shouldResume: Boolean,
        canResetMedia3Tracks: Boolean
    ) {
        val state = _uiState.value
        if (triggerAttemptId != state.streamAttemptId) return
        if (state.recoveryInFlight || state.useYouTubeEmbedFallback) return
        if (reason == PlaybackFailureReason.NO_FIRST_FRAME && state.hasRenderedFirstFrame) return

        val currentInfo = state.playbackInfo
        val currentStream = state.selectedStream

        // 0A. If a manual Media3 TrackSelectionOverride (e.g. forcing 4K on an unsupported
        //     decoder or slow 4K buffering) failed or stalled, clear the override back to Auto
        //     without pausing-into-WebView or escalating to YouTubeEmbedFallback.
        if (state.hasManualVideoTrackOverride && canResetMedia3Tracks) {
            gateway.recordDiagnostic(
                "PLAYER",
                "Manual Media3 video track override failed ($reason: $errorMessage); reverting cleanly to Auto"
            )
            _uiState.update {
                it.copy(
                    isRestoringCurrentItem = false,
                    hasManualVideoTrackOverride = false,
                    selectedQualityLabel = "Auto",
                    playbackError = null
                )
            }
            _effects.tryEmit(PlayerUiEffect.ResetMedia3VideoOverride(resumePlayback = shouldResume))
            _effects.tryEmit(
                PlayerUiEffect.ShowToast("Wybrana jakość nie jest obsługiwana — przywrócono Automatycznie")
            )
            return
        }

        _effects.tryEmit(PlayerUiEffect.PauseController)
        _uiState.update { it.copy(isRestoringCurrentItem = false) }

        // 0B. If the user manually switched to another stream (e.g. 4K direct stream) and it failed,
        //     first try an alternative codec at the same resolution, otherwise roll back to the
        //     last working native stream (or best adaptive/muxed stream) instead of kicking into WebView.
        if (state.isManualQualitySwitch) {
            val failedKey = currentStream?.let { "${it.url}|${it.audioUrl.orEmpty()}" }
            val failedNow = state.failedTizenStreamKeys + listOfNotNull(failedKey)
            val targetCanonicalHeight = currentStream?.maxVideoHeight?.let(::canonicalYouTubeQualityHeight)
            val altSameHeight = if (currentInfo != null && targetCanonicalHeight != null && targetCanonicalHeight > 0) {
                currentInfo.streams
                    .filter {
                        !it.isAdaptive &&
                            canonicalYouTubeQualityHeight(it.maxVideoHeight ?: 0) == targetCanonicalHeight &&
                            "${it.url}|${it.audioUrl.orEmpty()}" !in failedNow
                    }
                    .minByOrNull { ProgressiveDashManifest.codecPriorityRank(it.codecString) }
            } else {
                null
            }

            if (altSameHeight != null) {
                gateway.recordDiagnostic(
                    "PLAYER",
                    "Manual quality stream failed ($reason); trying alternative codec for ${targetCanonicalHeight}p: ${altSameHeight.codecString ?: "?"}"
                )
                _uiState.update {
                    it.copy(
                        failedTizenStreamKeys = failedNow,
                        forceResumeAfterStreamSwitch = true,
                        playbackError = null,
                        streamAttemptId = it.streamAttemptId + 1,
                        selectedStream = altSameHeight,
                        selectedQualityLabel = altSameHeight.label
                    )
                }
                return
            }

            val fallbackWorking = state.lastWorkingStream
                ?.takeIf { it != currentStream && "${it.url}|${it.audioUrl.orEmpty()}" !in failedNow }
                ?: currentInfo?.streams?.firstOrNull {
                    it.isAdaptive && it.maxVideoHeight == null &&
                        it != currentStream && "${it.url}|${it.audioUrl.orEmpty()}" !in failedNow
                }
                ?: currentInfo?.streams?.firstOrNull {
                    !it.isAdaptive && it.audioUrl == null &&
                        it != currentStream && "${it.url}|${it.audioUrl.orEmpty()}" !in failedNow
                }

            if (fallbackWorking != null) {
                gateway.recordDiagnostic(
                    "PLAYER",
                    "Manual quality switch to ${currentStream?.label ?: "?"} failed ($reason); reverting to native stream ${fallbackWorking.label}"
                )
                val restoredLabel = if (fallbackWorking.isAdaptive && fallbackWorking.maxVideoHeight == null) {
                    "Auto"
                } else {
                    fallbackWorking.label
                }
                _uiState.update {
                    it.copy(
                        failedTizenStreamKeys = failedNow,
                        isManualQualitySwitch = false,
                        hasManualVideoTrackOverride = false,
                        forceResumeAfterStreamSwitch = true,
                        playbackError = null,
                        streamAttemptId = it.streamAttemptId + 1,
                        selectedStream = fallbackWorking,
                        selectedQualityLabel = restoredLabel
                    )
                }
                _effects.tryEmit(
                    PlayerUiEffect.ShowToast(
                        "Nie udało się uruchomić ${currentStream?.label ?: "wybranej jakości"} — przywrócono poprzednią jakość"
                    )
                )
                return
            }
            _uiState.update { it.copy(failedTizenStreamKeys = failedNow, isManualQualitySwitch = false) }
        }

        // 1. For missing video frames, test up to two alternative renditions from the
        //    same client (preferring H.264/MP4) before spending another InnerTube request.
        if (reason == PlaybackFailureReason.NO_FIRST_FRAME && currentInfo != null && currentStream != null) {
            val failedNoFrameNow = state.failedNoFrameStreamKeys + currentStream.url
            val nextRendition = if (state.noFrameRetries < 2) {
                currentInfo.streams
                    .filter { it.url !in failedNoFrameNow }
                    .sortedWith(
                        compareBy<YouTubePlayableStream> {
                            if (it.codecString?.startsWith("avc1", ignoreCase = true) == true) 0 else 1
                        }.thenBy { if (it.mimeType?.contains("mp4", ignoreCase = true) == true) 0 else 1 }
                            .thenByDescending { it.maxVideoHeight ?: 0 }
                    )
                    .firstOrNull()
            } else {
                null
            }

            if (nextRendition != null) {
                val nextRetries = state.noFrameRetries + 1
                gateway.recordDiagnostic(
                    "PLAYER",
                    "No first video frame from ${currentInfo.source}/${currentStream.label}; trying another rendition " +
                        "$nextRetries/2: ${gateway.streamSummary(nextRendition)}"
                )
                _uiState.update {
                    it.copy(
                        failedNoFrameStreamKeys = failedNoFrameNow,
                        noFrameRetries = nextRetries,
                        forceResumeAfterStreamSwitch = true,
                        playbackError = null,
                        streamAttemptId = it.streamAttemptId + 1,
                        selectedStream = nextRendition,
                        selectedQualityLabel = nextRendition.label
                    )
                }
                return
            }
            _uiState.update { it.copy(failedNoFrameStreamKeys = failedNoFrameNow) }
        }

        // 2. For InnerTube errors or stalls, rotate remaining local streams of the active client first.
        if (reason != PlaybackFailureReason.NO_FIRST_FRAME &&
            currentInfo != null &&
            currentInfo.source in INNER_TUBE_SOURCES
        ) {
            val failedKey = currentStream?.let { "${it.url}|${it.audioUrl.orEmpty()}" }
            val failed = _uiState.value.failedTizenStreamKeys + listOfNotNull(failedKey)
            val next = currentInfo.streams.firstOrNull {
                "${it.url}|${it.audioUrl.orEmpty()}" !in failed
            }
            if (next != null) {
                gateway.recordDiagnostic(
                    "PLAYER",
                    "Stream failed ($reason); switching to next ${currentInfo.source} stream ${next.label}"
                )
                _uiState.update {
                    it.copy(
                        failedTizenStreamKeys = failed,
                        forceResumeAfterStreamSwitch = shouldResume,
                        playbackError = null,
                        streamAttemptId = it.streamAttemptId + 1,
                        selectedStream = next,
                        selectedQualityLabel = next.label
                    )
                }
                return
            }
            _uiState.update { it.copy(failedTizenStreamKeys = failed) }
        }

        // 3. Escalate sequentially to the next native InnerTube client tier if available.
        val latest = _uiState.value
        val canEscalateNative = when {
            currentInfo == null -> !latest.tizenFallbackAttempted
            currentInfo.source == "TV_TIZEN" -> false
            currentInfo.source in INNER_TUBE_SOURCES -> !latest.tvTizenFallbackAttempted
            else -> !latest.tizenFallbackAttempted
        }

        if (canEscalateNative) {
            val source = currentInfo?.source
            val tryKids = source !in INNER_TUBE_SOURCES
            val tryVisionOs = source !in setOf("VISIONOS", "ANDROID_VR", "TV_TIZEN")
            val tryAndroidVr = source !in setOf("ANDROID_VR", "TV_TIZEN")
            val targetVideoUrl = latest.videoUrl

            _uiState.update {
                it.copy(
                    tizenFallbackAttempted = true,
                    tvTizenFallbackAttempted = it.tvTizenFallbackAttempted || !tryAndroidVr,
                    recoveryInFlight = true,
                    isLoading = true
                )
            }

            gateway.recordDiagnostic(
                "PLAYER",
                "Escalating native resolver after $reason; currentSource=${source ?: "none"}; attempt=$triggerAttemptId"
            )

            recoveryJob?.cancel()
            recoveryJob = scope.launch {
                try {
                    val fallback = withContext(ioDispatcher) {
                        runSuspendCatching {
                            gateway.getTizenFallbackPlaybackInfo(
                                url = targetVideoUrl,
                                existing = currentInfo,
                                tryKids = tryKids,
                                tryVisionOs = tryVisionOs,
                                tryAndroidVr = tryAndroidVr
                            )
                        }.onFailure {
                            gateway.recordDiagnosticError("PLAYER", "Native fallback after $reason threw", it)
                        }.getOrNull()
                    }

                    val currentState = _uiState.value
                    if (triggerAttemptId != currentState.streamAttemptId || targetVideoUrl != currentState.videoUrl) {
                        return@launch
                    }

                    if (fallback != null && fallback.streams.isNotEmpty()) {
                        gateway.recordDiagnostic(
                            "PLAYER",
                            "Native resolver supplied ${fallback.streams.size} streams via ${fallback.source} after $reason"
                        )
                        val preferredKidsProgressive = if (fallback.source == "ANDROID_KIDS") {
                            fallback.streams.firstOrNull { !it.isAdaptive && it.audioUrl == null }
                        } else {
                            null
                        }
                        val nextStream = preferredKidsProgressive ?: fallback.streams.firstOrNull()
                        val nextLabel = if (nextStream?.isAdaptive == true && nextStream.maxVideoHeight == null) {
                            "Auto"
                        } else {
                            nextStream?.label ?: "Auto"
                        }
                        _uiState.update {
                            it.copy(
                                tvTizenFallbackAttempted = it.tvTizenFallbackAttempted || fallback.source == "TV_TIZEN",
                                failedTizenStreamKeys = emptySet(),
                                failedNoFrameStreamKeys = emptySet(),
                                noFrameRetries = 0,
                                forceResumeAfterStreamSwitch = shouldResume,
                                playbackError = null,
                                playbackInfo = fallback,
                                streamAttemptId = it.streamAttemptId + 1,
                                selectedStream = nextStream,
                                selectedQualityLabel = nextLabel,
                                useYouTubeEmbedFallback = false
                            )
                        }
                    } else {
                        gateway.recordDiagnostic(
                            "PLAYER",
                            "No further native stream after $reason; switching to YouTube embed"
                        )
                        _uiState.update {
                            it.copy(
                                tvTizenFallbackAttempted = true,
                                playbackError = errorMessage
                                    ?: "Nie udało się uruchomić strumienia filmu przez dostępne metody.",
                                useYouTubeEmbedFallback = true
                            )
                        }
                    }
                } finally {
                    _uiState.update {
                        it.copy(recoveryInFlight = false, isLoading = false)
                    }
                }
            }
            return
        }

        // 4. All native tiers exhausted -> switch to official YouTube IFrame fallback.
        gateway.recordDiagnostic(
            "PLAYER",
            "All native fallback tiers exhausted after $reason; showing YouTube embed"
        )
        _uiState.update {
            it.copy(
                tvTizenFallbackAttempted = true,
                tizenFallbackAttempted = true,
                playbackError = errorMessage
                    ?: "Nie udało się uzyskać obrazu z tego strumienia. Spróbuj ponownie lub otwórz film w YouTube.",
                useYouTubeEmbedFallback = true
            )
        }
    }

    fun cancelActiveRecovery() {
        recoveryJob?.cancel()
        recoveryJob = null
        _uiState.update { it.copy(recoveryInFlight = false) }
    }

    override fun onCleared() {
        scope.cancel()
        super.onCleared()
    }
}
