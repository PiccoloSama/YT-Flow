package pl.ytflow.app.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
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
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

/** Owns playback separately from the Activity so audio can continue in background. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    companion object {
        const val ACTION_OPEN_PLAYER = "pl.ytflow.app.action.OPEN_PLAYER"
        private const val REQUEST_CODE_OPEN_PLAYER = 6101
        private const val MERGED_STREAM_SCHEME = "ytflow-merge"
        private const val CLIENT_STREAM_SCHEME = "ytflow-http"
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
    }

    override fun onCreate() {
        super.onCreate()

        fun dataSourceFactoryFor(userAgent: String?): DefaultDataSource.Factory {
            val httpFactory = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
            // Flow's Media3 path uses DefaultDataSource for Googlevideo URLs; it does not
            // replay the TV_TIZEN API User-Agent on the media request. Only set an explicit
            // UA when a stream explicitly requires one.
            userAgent?.takeIf { it.isNotBlank() }?.let { httpFactory.setUserAgent(it) }
            return DefaultDataSource.Factory(this, httpFactory)
        }

        fun sourceFactoryFor(userAgent: String?): DefaultMediaSourceFactory =
            DefaultMediaSourceFactory(dataSourceFactoryFor(userAgent))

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

                if (uri.scheme == CLIENT_STREAM_SCHEME) {
                    val originalUrl = uri.getQueryParameter("url")
                        ?: return super.createMediaSource(mediaItem)
                    val userAgent = uri.getQueryParameter("ua")
                    val mime = uri.getQueryParameter("mime")
                    PlaybackDiagnostics.record("MEDIA3", "Creating HTTP source; host=${Uri.parse(originalUrl).host}; mime=${mime ?: "auto"}; customUA=${!userAgent.isNullOrBlank()}")
                    val sourceItem = mediaItem.buildUpon()
                        .setUri(originalUrl)
                        .apply { mime?.takeIf { it.isNotBlank() }?.let { setMimeType(it) } }
                        .build()
                    return sourceFactoryFor(userAgent).createMediaSource(sourceItem)
                }

                if (uri.scheme != MERGED_STREAM_SCHEME) {
                    return super.createMediaSource(mediaItem)
                }

                val videoUrl = uri.getQueryParameter("video")
                    ?: return super.createMediaSource(mediaItem)
                val audioUrl = uri.getQueryParameter("audio")
                    ?: return super.createMediaSource(mediaItem)
                val videoMime = uri.getQueryParameter("videoMime")
                val audioMime = uri.getQueryParameter("audioMime")
                val videoMpd = uri.getQueryParameter("videoMpd")
                val audioMpd = uri.getQueryParameter("audioMpd")
                val userAgent = uri.getQueryParameter("ua")
                PlaybackDiagnostics.record(
                    "MEDIA3",
                    "Creating merged TV_TIZEN source; videoHost=${Uri.parse(videoUrl).host}; audioHost=${Uri.parse(audioUrl).host}; " +
                        "videoDash=${!videoMpd.isNullOrBlank()}; audioDash=${!audioMpd.isNullOrBlank()}; " +
                        "videoMime=$videoMime; audioMime=$audioMime"
                )
                val streamDataSourceFactory = dataSourceFactoryFor(userAgent)
                val streamMediaSourceFactory = DefaultMediaSourceFactory(streamDataSourceFactory)

                val videoItem = mediaItem.buildUpon()
                    .setUri(videoUrl)
                    .apply { videoMime?.takeIf { it.isNotBlank() }?.let { setMimeType(it) } }
                    .build()
                val audioItem = androidx.media3.common.MediaItem.Builder()
                    .setUri(audioUrl)
                    .apply { audioMime?.takeIf { it.isNotBlank() }?.let { setMimeType(it) } }
                    .build()

                // Flow uses a local DASH MPD containing the Googlevideo initRange and indexRange
                // for each adaptive format. This avoids passing a whole throttled progressive
                // response to Media3. Fall back to the old progressive source only if an MPD
                // could not be generated or parsed.
                val videoSource = dashSourceOrProgressive(
                    streamDataSourceFactory, streamMediaSourceFactory, videoMpd, videoUrl, videoItem
                )
                val audioSource = dashSourceOrProgressive(
                    streamDataSourceFactory, streamMediaSourceFactory, audioMpd, audioUrl, audioItem
                )
                android.util.Log.i(
                    "YTFlowPlayback",
                    "Building merged TV_TIZEN source: videoDash=${!videoMpd.isNullOrBlank()}, " +
                        "audioDash=${!audioMpd.isNullOrBlank()}, videoMime=$videoMime, audioMime=$audioMime"
                )
                return MergingMediaSource(true, true, videoSource, audioSource)
            }
        }
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mergedSourceFactory)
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

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openPlayerPendingIntent)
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
