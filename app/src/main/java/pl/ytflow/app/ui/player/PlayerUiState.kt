package pl.ytflow.app.ui.player

import org.schabi.newpipe.extractor.Page
import pl.ytflow.app.data.PlaybackDiagnostics
import pl.ytflow.app.data.YouTubeAudioTrack
import pl.ytflow.app.data.YouTubeComment
import pl.ytflow.app.data.YouTubeCommentsPage
import pl.ytflow.app.data.YouTubePlayableStream
import pl.ytflow.app.data.YouTubePlaybackInfo
import pl.ytflow.app.data.YouTubeSearchRepository
import pl.ytflow.app.data.YouTubeSearchResult

/** Immutable UI state for playback preparation, quality/audio selection, and recovery. */
internal data class PlayerUiState(
    val videoUrl: String = "",
    val playbackInfo: YouTubePlaybackInfo? = null,
    val selectedStream: YouTubePlayableStream? = null,
    val isRestoringCurrentItem: Boolean = false,
    val isLoading: Boolean = true,
    val extractionError: String? = null,
    val playbackError: String? = null,
    val useYouTubeEmbedFallback: Boolean = false,
    val hasRenderedFirstFrame: Boolean = false,
    val streamAttemptId: Int = 0,
    val recoveryInFlight: Boolean = false,
    val forceResumeAfterStreamSwitch: Boolean = false,
    val tizenFallbackAttempted: Boolean = false,
    val tvTizenFallbackAttempted: Boolean = false,
    val failedTizenStreamKeys: Set<String> = emptySet(),
    val failedNoFrameStreamKeys: Set<String> = emptySet(),
    val noFrameRetries: Int = 0,
    val lastWorkingStream: YouTubePlayableStream? = null,
    val isManualQualitySwitch: Boolean = false,
    val hasManualVideoTrackOverride: Boolean = false,
    val selectedQualityLabel: String = "Auto",
    val activeAutoQualityLabel: String? = null,
    val preferredAudioTrack: YouTubeAudioTrack? = null,
    val isLoopEnabled: Boolean = false,
    val autoplayNextEnabled: Boolean = false
)

/** Immutable UI state for independently loaded public comments and pagination. */
internal data class PlayerCommentsState(
    val videoUrl: String = "",
    val comments: List<YouTubeComment> = emptyList(),
    val nextPage: Page? = null,
    val totalCount: Int = -1,
    val commentsDisabled: Boolean = false,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val error: String? = null
)

/** One-shot side effects emitted by [PlayerViewModel] for the Activity/MediaController layer. */
internal sealed interface PlayerUiEffect {
    data class ShowToast(val message: String) : PlayerUiEffect
    data object PauseController : PlayerUiEffect
    data class ResetMedia3VideoOverride(val resumePlayback: Boolean) : PlayerUiEffect
    data class SetRepeatMode(val loopEnabled: Boolean) : PlayerUiEffect
    data class NavigateToVideo(val video: YouTubeSearchResult) : PlayerUiEffect
}

/**
 * Pure-JVM boundary over repository & diagnostics calls so [PlayerViewModel]
 * can be unit-tested without Android framework dependencies.
 */
internal interface PlayerDataGateway {
    suspend fun getPlaybackInfo(url: String): YouTubePlaybackInfo
    suspend fun getTizenFallbackPlaybackInfo(
        url: String,
        existing: YouTubePlaybackInfo?,
        tryKids: Boolean,
        tryVisionOs: Boolean,
        tryAndroidVr: Boolean
    ): YouTubePlaybackInfo?
    suspend fun getComments(url: String): YouTubeCommentsPage
    suspend fun getMoreComments(url: String, page: Page): YouTubeCommentsPage
    fun recordDiagnostic(category: String, message: String)
    fun recordDiagnosticError(category: String, message: String, error: Throwable)
    fun videoReference(url: String): String
    fun streamSummary(stream: YouTubePlayableStream): String
}

internal object DefaultPlayerDataGateway : PlayerDataGateway {
    override suspend fun getPlaybackInfo(url: String): YouTubePlaybackInfo =
        YouTubeSearchRepository.getPlaybackInfo(url)

    override suspend fun getTizenFallbackPlaybackInfo(
        url: String,
        existing: YouTubePlaybackInfo?,
        tryKids: Boolean,
        tryVisionOs: Boolean,
        tryAndroidVr: Boolean
    ): YouTubePlaybackInfo? = YouTubeSearchRepository.getTizenFallbackPlaybackInfo(
        url = url,
        existing = existing,
        tryKids = tryKids,
        tryVisionOs = tryVisionOs,
        tryAndroidVr = tryAndroidVr
    )

    override suspend fun getComments(url: String): YouTubeCommentsPage =
        YouTubeSearchRepository.getComments(url)

    override suspend fun getMoreComments(url: String, page: Page): YouTubeCommentsPage =
        YouTubeSearchRepository.getMoreComments(url, page)

    override fun recordDiagnostic(category: String, message: String) =
        PlaybackDiagnostics.record(category, message)

    override fun recordDiagnosticError(category: String, message: String, error: Throwable) =
        PlaybackDiagnostics.recordError(category, message, error)

    override fun videoReference(url: String): String =
        PlaybackDiagnostics.videoReference(url)

    override fun streamSummary(stream: YouTubePlayableStream): String =
        PlaybackDiagnostics.streamSummary(stream)
}
