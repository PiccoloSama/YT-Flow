package pl.ytflow.app.ui.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.Page
import pl.ytflow.app.data.YouTubeComment
import pl.ytflow.app.data.YouTubeCommentsPage
import pl.ytflow.app.data.YouTubePlayableStream
import pl.ytflow.app.data.YouTubePlaybackInfo
import pl.ytflow.app.data.YouTubeSearchResult

class PlayerViewModelTest {

    private class FakePlayerDataGateway(
        private val playbackProvider: suspend (String) -> YouTubePlaybackInfo,
        private val fallbackProvider: suspend (String, YouTubePlaybackInfo?, Boolean, Boolean, Boolean) -> YouTubePlaybackInfo? = { _, _, _, _, _ -> null },
        private val commentsProvider: suspend (String) -> YouTubeCommentsPage = {
            YouTubeCommentsPage(emptyList(), null, 0, false)
        },
        private val moreCommentsProvider: suspend (String, Page) -> YouTubeCommentsPage = { _, _ ->
            YouTubeCommentsPage(emptyList(), null, -1, false)
        }
    ) : PlayerDataGateway {
        val diagnosticEvents = mutableListOf<String>()

        override suspend fun getPlaybackInfo(url: String): YouTubePlaybackInfo = playbackProvider(url)

        override suspend fun getTizenFallbackPlaybackInfo(
            url: String,
            existing: YouTubePlaybackInfo?,
            tryKids: Boolean,
            tryVisionOs: Boolean,
            tryAndroidVr: Boolean
        ): YouTubePlaybackInfo? = fallbackProvider(url, existing, tryKids, tryVisionOs, tryAndroidVr)

        override suspend fun getComments(url: String): YouTubeCommentsPage = commentsProvider(url)
        override suspend fun getMoreComments(url: String, page: Page): YouTubeCommentsPage = moreCommentsProvider(url, page)
        override fun recordDiagnostic(category: String, message: String) { diagnosticEvents += "$category:$message" }
        override fun recordDiagnosticError(category: String, message: String, error: Throwable) { diagnosticEvents += "ERR:$category:$message" }
        override fun videoReference(url: String): String = "FPhOvUOoWwk"
        override fun streamSummary(stream: YouTubePlayableStream): String = stream.label
    }

    private val sampleVideo = YouTubeSearchResult(
        title = "Test Video",
        url = "https://www.youtube.com/watch?v=FPhOvUOoWwk",
        uploader = "Test Channel",
        duration = "10:00",
        views = "1000",
        thumbnailUrl = null
    )

    private fun autoDashStream() = YouTubePlayableStream(
        label = "Auto (DASH)",
        url = "https://rr1.googlevideo.com/dash",
        mimeType = "application/dash+xml",
        maxVideoHeight = null,
        isAdaptive = true,
        videoDashManifest = "<MPD/>"
    )

    private fun stream4kAv1() = YouTubePlayableStream(
        label = "2160p (4K)",
        url = "https://rr1.googlevideo.com/4k-av1",
        mimeType = "video/mp4",
        maxVideoHeight = 2160,
        isAdaptive = false,
        audioUrl = "https://rr1.googlevideo.com/audio",
        audioMimeType = "audio/mp4",
        codecString = "av01.0.12M.08"
    )

    private fun stream4kVp9() = YouTubePlayableStream(
        label = "2160p (4K)",
        url = "https://rr1.googlevideo.com/4k-vp9",
        mimeType = "video/webm",
        maxVideoHeight = 2160,
        isAdaptive = false,
        audioUrl = "https://rr1.googlevideo.com/audio",
        audioMimeType = "audio/webm",
        codecString = "vp09.00.50.08"
    )

    private fun createVm(gateway: FakePlayerDataGateway) = PlayerViewModel(
        gateway = gateway,
        mainDispatcher = Dispatchers.Unconfined,
        ioDispatcher = Dispatchers.Unconfined
    )

    @Test
    fun openVideoSelectsAdaptiveAutoStreamAndPopulatesInfo() {
        val autoStream = autoDashStream()
        val gateway = FakePlayerDataGateway(
            playbackProvider = {
                YouTubePlaybackInfo(
                    title = "Loaded Title",
                    uploader = "Uploader",
                    thumbnailUrl = null,
                    duration = "28:02",
                    streams = listOf(autoStream, stream4kVp9()),
                    source = "NewPipe"
                )
            }
        )
        val vm = createVm(gateway)
        vm.openVideo(sampleVideo, isSameVideoActive = false)

        val state = vm.uiState.value
        assertFalse(state.isLoading)
        assertFalse(state.useYouTubeEmbedFallback)
        assertEquals(autoStream, state.selectedStream)
        assertEquals("Auto", state.selectedQualityLabel)
        assertEquals(1, state.streamAttemptId)
    }

    @Test
    fun manualQualitySwitchFailureTriesAltCodecThenRollsBackInsteadOfWebView() {
        val autoStream = autoDashStream()
        val av1 = stream4kAv1()
        val vp9 = stream4kVp9()
        val gateway = FakePlayerDataGateway(
            playbackProvider = {
                YouTubePlaybackInfo(
                    title = "4K Video",
                    uploader = "Uploader",
                    thumbnailUrl = null,
                    duration = "28:02",
                    streams = listOf(autoStream, av1, vp9),
                    source = "NewPipe"
                )
            }
        )
        val vm = createVm(gateway)
        vm.openVideo(sampleVideo, isSameVideoActive = false)
        vm.onFirstFrameRendered()

        // User manually picks AV1 4K -> fails -> should try VP9 4K at same height first.
        vm.onSelectQualityStream(av1)
        val attemptAv1 = vm.uiState.value.streamAttemptId
        vm.handlePlaybackFailure(
            reason = PlaybackFailureReason.MEDIA3_ERROR,
            errorMessage = "Decoder failed",
            triggerAttemptId = attemptAv1,
            shouldResume = true,
            canResetMedia3Tracks = true
        )
        assertFalse(vm.uiState.value.useYouTubeEmbedFallback)
        assertEquals(vp9, vm.uiState.value.selectedStream)

        // VP9 4K also fails -> should roll back to Auto DASH instead of opening WebView.
        val attemptVp9 = vm.uiState.value.streamAttemptId
        vm.handlePlaybackFailure(
            reason = PlaybackFailureReason.MEDIA3_ERROR,
            errorMessage = "Decoder failed again",
            triggerAttemptId = attemptVp9,
            shouldResume = true,
            canResetMedia3Tracks = true
        )
        assertFalse(vm.uiState.value.useYouTubeEmbedFallback)
        assertEquals(autoStream, vm.uiState.value.selectedStream)
        assertEquals("Auto", vm.uiState.value.selectedQualityLabel)
    }

    @Test
    fun manualMedia3TrackOverrideFailureRevertsToAutoWithoutWebView() {
        val gateway = FakePlayerDataGateway(
            playbackProvider = {
                YouTubePlaybackInfo(
                    title = "4K Video",
                    uploader = "Uploader",
                    thumbnailUrl = null,
                    duration = "28:02",
                    streams = listOf(autoDashStream()),
                    source = "NewPipe"
                )
            }
        )
        val vm = createVm(gateway)
        vm.openVideo(sampleVideo, isSameVideoActive = false)
        vm.onFirstFrameRendered()

        vm.onVideoQualityOverrideSelected("2160p (4K)")
        assertTrue(vm.uiState.value.hasManualVideoTrackOverride)
        assertEquals("2160p (4K)", vm.uiState.value.selectedQualityLabel)

        vm.handlePlaybackFailure(
            reason = PlaybackFailureReason.MEDIA3_ERROR,
            errorMessage = "Unsupported profile",
            triggerAttemptId = vm.uiState.value.streamAttemptId,
            shouldResume = true,
            canResetMedia3Tracks = true
        )

        assertFalse(vm.uiState.value.useYouTubeEmbedFallback)
        assertFalse(vm.uiState.value.hasManualVideoTrackOverride)
        assertEquals("Auto", vm.uiState.value.selectedQualityLabel)
        assertNull(vm.uiState.value.playbackError)
    }

    @Test
    fun initialPlaybackFailureEscalatesToInnerTubeFallbackBeforeEmbed() {
        val fallbackStream = YouTubePlayableStream(
            label = "Auto (DASH)",
            url = "https://rr2.googlevideo.com/kids",
            mimeType = "application/dash+xml",
            isAdaptive = true,
            videoDashManifest = "<MPD/>"
        )
        val gateway = FakePlayerDataGateway(
            playbackProvider = {
                YouTubePlaybackInfo(
                    title = "Kids Video",
                    uploader = "Channel",
                    thumbnailUrl = null,
                    duration = "5:00",
                    streams = listOf(autoDashStream()),
                    source = "NewPipe"
                )
            },
            fallbackProvider = { _, existing, _, _, _ ->
                existing?.copy(streams = listOf(fallbackStream), source = "ANDROID_KIDS")
            }
        )
        val vm = createVm(gateway)
        vm.openVideo(sampleVideo, isSameVideoActive = false)

        vm.handlePlaybackFailure(
            reason = PlaybackFailureReason.MEDIA3_ERROR,
            errorMessage = "HTTP 403",
            triggerAttemptId = vm.uiState.value.streamAttemptId,
            shouldResume = true,
            canResetMedia3Tracks = true
        )

        val state = vm.uiState.value
        assertFalse(state.useYouTubeEmbedFallback)
        assertEquals("ANDROID_KIDS", state.playbackInfo?.source)
        assertEquals(fallbackStream, state.selectedStream)
    }

    @Test
    fun commentsLoadAndPaginateIndependently() {
        val nextPageToken = Page("https://www.youtube.com/watch?v=FPhOvUOoWwk")
        val firstComment = YouTubeComment("c1", "Jan", "Super film!", "1d", "12", false, false, false)
        val secondComment = YouTubeComment("c2", "Anna", "Dzięki!", "2h", "3", false, false, false)
        val gateway = FakePlayerDataGateway(
            playbackProvider = {
                YouTubePlaybackInfo("Title", "Uploader", null, "5:00", listOf(autoDashStream()))
            },
            commentsProvider = {
                YouTubeCommentsPage(listOf(firstComment), nextPageToken, totalCount = 2, commentsDisabled = false)
            },
            moreCommentsProvider = { _, _ ->
                YouTubeCommentsPage(listOf(secondComment), null, totalCount = -1, commentsDisabled = false)
            }
        )
        val vm = createVm(gateway)
        vm.openVideo(sampleVideo, isSameVideoActive = false)

        assertEquals(1, vm.commentsState.value.comments.size)
        assertEquals(2, vm.commentsState.value.totalCount)
        assertNotNull(vm.commentsState.value.nextPage)

        vm.loadMoreComments()
        assertEquals(2, vm.commentsState.value.comments.size)
        assertNull(vm.commentsState.value.nextPage)
    }

    @Test
    fun staleAttemptFailureIsIgnored() {
        val gateway = FakePlayerDataGateway(
            playbackProvider = {
                YouTubePlaybackInfo("Title", "Uploader", null, "5:00", listOf(autoDashStream()))
            }
        )
        val vm = createVm(gateway)
        vm.openVideo(sampleVideo, isSameVideoActive = false)
        val validAttempt = vm.uiState.value.streamAttemptId

        vm.handlePlaybackFailure(
            reason = PlaybackFailureReason.BUFFERING_STALL,
            errorMessage = "Old timer",
            triggerAttemptId = validAttempt - 1,
            shouldResume = true,
            canResetMedia3Tracks = true
        )

        assertFalse(vm.uiState.value.useYouTubeEmbedFallback)
        assertFalse(vm.uiState.value.tizenFallbackAttempted)
        assertEquals(validAttempt, vm.uiState.value.streamAttemptId)
    }

    @Test
    fun manualMedia3TrackOverrideBufferingStallRevertsToAutoWithoutWebView() {
        val gateway = FakePlayerDataGateway(
            playbackProvider = {
                YouTubePlaybackInfo(
                    title = "4K Video",
                    uploader = "Uploader",
                    thumbnailUrl = null,
                    duration = "28:02",
                    streams = listOf(autoDashStream()),
                    source = "NewPipe"
                )
            }
        )
        val vm = createVm(gateway)
        vm.openVideo(sampleVideo, isSameVideoActive = false)
        vm.onFirstFrameRendered()

        vm.onVideoQualityOverrideSelected("2160p (4K)")
        vm.handlePlaybackFailure(
            reason = PlaybackFailureReason.BUFFERING_STALL,
            errorMessage = "Stalled on 4K",
            triggerAttemptId = vm.uiState.value.streamAttemptId,
            shouldResume = true,
            canResetMedia3Tracks = true
        )

        assertFalse(vm.uiState.value.useYouTubeEmbedFallback)
        assertFalse(vm.uiState.value.hasManualVideoTrackOverride)
        assertEquals("Auto", vm.uiState.value.selectedQualityLabel)
        assertNull(vm.uiState.value.playbackError)
    }

    @Test
    fun restoredVideoManualQualitySwitchFailureNeverOpensWebView() {
        val autoStream = autoDashStream()
        val av1 = stream4kAv1()
        val gateway = FakePlayerDataGateway(
            playbackProvider = {
                YouTubePlaybackInfo(
                    title = "4K Video",
                    uploader = "Uploader",
                    thumbnailUrl = null,
                    duration = "28:02",
                    streams = listOf(autoStream, av1),
                    source = "NewPipe"
                )
            }
        )
        val vm = createVm(gateway)
        // Simulate reconnecting to an already-playing video where onFirstFrameRendered won't fire again.
        vm.openVideo(sampleVideo, isSameVideoActive = true)
        assertEquals(autoStream, vm.uiState.value.lastWorkingStream)

        vm.onSelectQualityStream(av1)
        vm.handlePlaybackFailure(
            reason = PlaybackFailureReason.BUFFERING_STALL,
            errorMessage = "4K stalled",
            triggerAttemptId = vm.uiState.value.streamAttemptId,
            shouldResume = true,
            canResetMedia3Tracks = true
        )

        assertFalse(vm.uiState.value.useYouTubeEmbedFallback)
        assertEquals(autoStream, vm.uiState.value.selectedStream)
        assertEquals("Auto", vm.uiState.value.selectedQualityLabel)
    }

    @Test
    fun autoplayAdvancesToFirstUnwatchedRelatedVideoWhenLoopIsOff() = runBlocking {
        val nextRelated = YouTubeSearchResult(
            title = "Next Spider Video",
            url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            uploader = "Venomous Art",
            duration = "12:00",
            views = "5000",
            thumbnailUrl = null
        )
        val gateway = FakePlayerDataGateway(
            playbackProvider = {
                YouTubePlaybackInfo(
                    title = "Current Video",
                    uploader = "Uploader",
                    thumbnailUrl = null,
                    duration = "10:00",
                    streams = listOf(autoDashStream()),
                    relatedVideos = listOf(nextRelated),
                    source = "NewPipe"
                )
            }
        )
        val vm = createVm(gateway)
        val collectedEffects = mutableListOf<PlayerUiEffect>()
        val collectJob = launch(Dispatchers.Unconfined) {
            vm.effects.collect { collectedEffects += it }
        }

        vm.openVideo(sampleVideo, isSameVideoActive = false)
        vm.setAutoplayNextEnabled(true)
        vm.setLoopEnabled(true)
        vm.onPlaybackEnded()
        assertFalse(collectedEffects.any { it is PlayerUiEffect.NavigateToVideo })

        vm.setLoopEnabled(false)
        vm.onPlaybackEnded()
        val nav = collectedEffects.filterIsInstance<PlayerUiEffect.NavigateToVideo>().singleOrNull()
        assertNotNull(nav)
        assertEquals(nextRelated, nav!!.video)

        // Opening next video preserves autoplayNextEnabled while resetting loop to false.
        vm.setLoopEnabled(true)
        vm.openVideo(nextRelated, isSameVideoActive = false)
        assertTrue(vm.uiState.value.autoplayNextEnabled)
        assertFalse(vm.uiState.value.isLoopEnabled)

        collectJob.cancel()
    }
}
