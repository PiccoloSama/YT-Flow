package pl.ytflow.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Process
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ForwardingMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import android.net.Uri
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import pl.ytflow.app.MainActivity
import pl.ytflow.app.data.PlaybackDiagnostics
import pl.ytflow.app.data.SharedHttpClient
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

/** Owns playback separately from the Activity so audio can continue in background. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    companion object {
        const val ACTION_OPEN_PLAYER = "pl.ytflow.app.action.OPEN_PLAYER"
        private const val REQUEST_CODE_OPEN_PLAYER = 6101
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
    }

    override fun onCreate() {
        super.onCreate()

        fun dataSourceFactoryFor(
            userAgent: String?,
            includeWebHeaders: Boolean = false,
        ): DefaultDataSource.Factory {
            val httpFactory = OkHttpDataSource.Factory(SharedHttpClient.mediaClient)
            userAgent?.takeIf { it.isNotBlank() }?.let { httpFactory.setUserAgent(it) }
            if (includeWebHeaders) {
                // Flow's GoogleVideoRequestPolicy sends browser-family headers for TVHTML5
                // URLs. VisionOS and Android-family clients deliberately do not use these.
                httpFactory.setDefaultRequestProperties(
                    mapOf(
                        "Accept" to "*/*",
                        "Accept-Encoding" to "identity",
                        "Origin" to "https://www.youtube.com",
                        "Referer" to "https://www.youtube.com/",
                        "Sec-Fetch-Dest" to "empty",
                        "Sec-Fetch-Mode" to "cors",
                        "Sec-Fetch-Site" to "cross-site",
                    )
                )
            }
            return DefaultDataSource.Factory(this, httpFactory)
        }

        fun sourceFactoryFor(
            userAgent: String?,
            includeWebHeaders: Boolean = false,
        ): DefaultMediaSourceFactory =
            DefaultMediaSourceFactory(dataSourceFactoryFor(userAgent, includeWebHeaders))

        fun dashSourceOrProgressive(
            dataSourceFactory: DefaultDataSource.Factory,
            progressiveFactory: DefaultMediaSourceFactory,
            manifestText: String?,
            originalUrl: String,
            mediaItem: androidx.media3.common.MediaItem
        ): MediaSource {
            if (!manifestText.isNullOrBlank()) {
                try {
                    val manifest = DashManifestParser().parse(
                        Uri.parse(originalUrl),
                        ByteArrayInputStream(manifestText.toByteArray(StandardCharsets.UTF_8))
                    )
                    android.util.Log.i(
                        "YTFlowPlayback",
                        "Using local progressive DASH manifest (${manifestText.length} chars); " +
                            "base=${Uri.parse(originalUrl).host}, mime=${mediaItem.localConfiguration?.mimeType ?: "auto"}"
                    )
                    PlaybackDiagnostics.record(
                        "DASH",
                        "Local DASH manifest parsed; chars=${manifestText.length}; host=${Uri.parse(originalUrl).host}; " +
                            "mime=${mediaItem.localConfiguration?.mimeType ?: "auto"}"
                    )
                    return DashMediaSource.Factory(dataSourceFactory)
                        .createMediaSource(manifest, mediaItem)
                } catch (error: Exception) {
                    PlaybackDiagnostics.recordError("DASH", "Local DASH manifest parse failed for host=${Uri.parse(originalUrl).host}", error)
                    android.util.Log.w("YTFlowPlayback", "Local DASH manifest parse failed; using progressive URL", error)
                }
            }
            return progressiveFactory.createMediaSource(mediaItem)
        }

        val defaultSourceFactory = sourceFactoryFor(DEFAULT_USER_AGENT)
        val mergedSourceFactory = object : ForwardingMediaSourceFactory(defaultSourceFactory) {
            override fun createMediaSource(mediaItem: androidx.media3.common.MediaItem): MediaSource {
                val uri = mediaItem.localConfiguration?.uri
                    ?: return super.createMediaSource(mediaItem)

                if (uri.scheme != PlaybackStreamRegistry.SCHEME) {
                    return super.createMediaSource(mediaItem)
                }

                val entry = PlaybackStreamRegistry.resolve(uri)
                    ?: throw IllegalArgumentException("Nieznany lub wygasły token strumienia YTFlow")
                val streamDataSourceFactory = dataSourceFactoryFor(
                    entry.requestUserAgent,
                    entry.includeWebRequestHeaders
                )
                val streamMediaSourceFactory = DefaultMediaSourceFactory(streamDataSourceFactory)

                val videoUrl = entry.videoUrl
                val audioUrl = entry.audioUrl
                if (audioUrl == null) {
                    PlaybackDiagnostics.record(
                        "MEDIA3",
                        "Creating HTTP source; host=${Uri.parse(videoUrl).host}; mime=${entry.videoMimeType ?: "auto"}; " +
                            "customUA=${!entry.requestUserAgent.isNullOrBlank()}; webHeaders=${entry.includeWebRequestHeaders}"
                    )
                    val sourceItem = mediaItem.buildUpon()
                        .setUri(videoUrl)
                        .apply { entry.videoMimeType?.takeIf { it.isNotBlank() }?.let { setMimeType(it) } }
                        .build()
                    return dashSourceOrProgressive(
                        streamDataSourceFactory,
                        streamMediaSourceFactory,
                        entry.videoDashManifest,
                        videoUrl,
                        sourceItem
                    )
                }

                PlaybackDiagnostics.record(
                    "MEDIA3",
                    "Creating merged native InnerTube source; videoHost=${Uri.parse(videoUrl).host}; audioHost=${Uri.parse(audioUrl).host}; " +
                        "videoDash=${!entry.videoDashManifest.isNullOrBlank()}; audioDash=${!entry.audioDashManifest.isNullOrBlank()}; " +
                        "videoMime=${entry.videoMimeType}; audioMime=${entry.audioMimeType}; webHeaders=${entry.includeWebRequestHeaders}"
                )
                val videoItem = mediaItem.buildUpon()
                    .setUri(videoUrl)
                    .apply { entry.videoMimeType?.takeIf { it.isNotBlank() }?.let { setMimeType(it) } }
                    .build()
                val audioItem = androidx.media3.common.MediaItem.Builder()
                    .setUri(audioUrl)
                    .apply { entry.audioMimeType?.takeIf { it.isNotBlank() }?.let { setMimeType(it) } }
                    .build()

                // Flow uses a local DASH MPD containing the Googlevideo initRange and indexRange
                // for each adaptive format. This avoids passing a whole throttled progressive
                // response to Media3. Fall back to the old progressive source only if an MPD
                // could not be generated or parsed.
                val videoSource = dashSourceOrProgressive(
                    streamDataSourceFactory, streamMediaSourceFactory, entry.videoDashManifest, videoUrl, videoItem
                )
                val audioSource = dashSourceOrProgressive(
                    streamDataSourceFactory, streamMediaSourceFactory, entry.audioDashManifest, audioUrl, audioItem
                )
                android.util.Log.i(
                    "YTFlowPlayback",
                    "Building merged native InnerTube source: videoDash=${!entry.videoDashManifest.isNullOrBlank()}, " +
                        "audioDash=${!entry.audioDashManifest.isNullOrBlank()}, videoMime=${entry.videoMimeType}, audioMime=${entry.audioMimeType}"
                )
                return MergingMediaSource(true, true, videoSource, audioSource)
            }
        }
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mergedSourceFactory)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        player.addListener(object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val name = when (playbackState) {
                    androidx.media3.common.Player.STATE_IDLE -> "IDLE"
                    androidx.media3.common.Player.STATE_BUFFERING -> "BUFFERING"
                    androidx.media3.common.Player.STATE_READY -> "READY"
                    androidx.media3.common.Player.STATE_ENDED -> "ENDED"
                    else -> playbackState.toString()
                }
                android.util.Log.i("YTFlowPlayback", "Media3 state=$name; isPlaying=${player.isPlaying}")
                PlaybackDiagnostics.record("MEDIA3", "Service player state=$name; isPlaying=${player.isPlaying}; playWhenReady=${player.playWhenReady}")
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                PlaybackDiagnostics.recordError(
                    "MEDIA3",
                    "PlaybackService error ${error.errorCodeName} (${error.errorCode}): ${error.message}",
                    error
                )
                android.util.Log.e(
                    "YTFlowPlayback",
                    "Media3 service error ${error.errorCodeName} (${error.errorCode}): ${error.message}",
                    error
                )
            }
        })

        // Tapping the Media3 notification opens the app's in-app Now Playing screen.
        val openPlayerIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_OPEN_PLAYER
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPlayerPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN_PLAYER,
            openPlayerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Allow system media controllers (notifications, Bluetooth, WearOS) to control
        // transport state, while preventing external packages from injecting media items.
        val sessionCallback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val isTrustedController =
                    controller.packageName == packageName || controller.uid == Process.myUid()
                if (isTrustedController) {
                    return super.onConnect(session, controller)
                }
                val restrictedCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
                    .buildUpon()
                    .remove(Player.COMMAND_SET_MEDIA_ITEM)
                    .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailablePlayerCommands(restrictedCommands)
                    .build()
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openPlayerPendingIntent)
            .setCallback(sessionCallback)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
