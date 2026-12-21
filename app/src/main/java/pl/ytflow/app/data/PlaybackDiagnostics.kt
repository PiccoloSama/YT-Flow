package pl.ytflow.app.data

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Player
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Small in-app diagnostic recorder for playback troubleshooting.
 * It keeps only recent, non-secret event summaries in memory; signed media URLs,
 * cookies and request headers are deliberately never written to the report.
 */
object PlaybackDiagnostics {
    private const val TAG = "YTFlowDiag"
    private const val MAX_EVENTS = 500
    private val lock = Any()
    private val events = ArrayDeque<String>()
    @Volatile private var latestSurfaceState: String = "Nie zarejestrowano jeszcze widoku obrazu."
    @Volatile private var latestWebViewState: String = "Nie zarejestrowano jeszcze odtwarzacza WebView."
    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    private fun sanitize(message: String, limit: Int): String = message
        .replace(Regex("https?://[^\\s]+"), "<URL>")
        .replace(Regex("""(?i)(cookie|authorization|signature|sig|pot|token|key)[=:]\s*['"]?([^&,\s'"]+)"""), "$1=<REDACTED>")
        .take(limit)

    fun record(stage: String, message: String) {
        val safeMessage = sanitize(message, 900)
        val line = "${timeFormat.get()?.format(Date()) ?: "--:--:--"} | $stage | $safeMessage"
        synchronized(lock) {
            events.addLast(line)
            while (events.size > MAX_EVENTS) events.removeFirst()
        }
        Log.i(TAG, "$stage: $safeMessage")
    }

    fun recordError(stage: String, message: String, error: Throwable) {
        val chain = generateSequence(error) { it.cause }
            .take(4)
            .joinToString(" <- ") { cause ->
                "${cause.javaClass.simpleName}: ${cause.message.orEmpty()}"
            }
        val frames = error.stackTrace.take(4).joinToString("; ") { it.toString() }
        record(stage, "$message; $chain; at=$frames")
    }


    /** Records the real PlayerView surface lifecycle without retaining Android views or surfaces. */
    fun recordSurfaceState(message: String) {
        latestSurfaceState = message.take(500)
        record("SURFACE", message)
    }

    /** Latest sanitized state from the official YouTube iframe player embedded in WebView. */
    fun recordWebViewState(message: String) {
        val safeMessage = sanitize(message, 700)
        latestWebViewState = safeMessage
        record("WEBVIEW", safeMessage)
    }

    /** Player API events deliberately contain state/quality/progress only, never media URLs. */
    fun recordWebViewPlayerEvent(videoId: String, event: String, payload: String) {
        val allowedEvents = setOf(
            "API_READY", "READY", "STATE", "ERROR", "QUALITY", "RATE", "AUTOPLAY_BLOCKED",
            "API_CHANGE", "POLL", "PLAYER_CONSTRUCTED", "API_INIT_ERROR", "IFRAME_API_SCRIPT_ERROR",
            "RESIZE", "RESIZE_ERROR"
        )
        if (event !in allowedEvents) return
        val safeEvent = event
        val safePayload = sanitize(payload, 900)
        recordWebViewState("video=$videoId; event=$safeEvent; $safePayload")
    }

    /** Captures a point-in-time player/track snapshot when the user requests a report. */
    fun capturePlayerSnapshot(
        player: Player?,
        videoUrl: String,
        source: String?,
        selectedStream: YouTubePlayableStream?,
        selectedQuality: String?,
        hasRenderedFirstFrame: Boolean,
        isLoading: Boolean,
        isRestoring: Boolean,
        usingYouTubeEmbed: Boolean,
        playbackError: String?,
        extractionError: String?,
    ) {
        record(
            "SNAPSHOT",
            "manual report requested; videoId=${videoReference(videoUrl)}; source=${source ?: "?"}; " +
                "selectedQuality=${selectedQuality ?: "?"}; selectedStream=${selectedStream?.let(::streamSummary) ?: "?"}; " +
                "firstFrame=$hasRenderedFirstFrame; loading=$isLoading; restoring=$isRestoring; " +
                "youtubeEmbed=$usingYouTubeEmbed; playbackError=${playbackError ?: "none"}; " +
                "extractionError=${extractionError ?: "none"}"
        )
        record("SURFACE", "latest surface state: $latestSurfaceState")
        if (player == null) {
            record("SNAPSHOT", "MediaController/player is null")
            return
        }

        val state = when (player.playbackState) {
            Player.STATE_IDLE -> "IDLE"
            Player.STATE_BUFFERING -> "BUFFERING"
            Player.STATE_READY -> "READY"
            Player.STATE_ENDED -> "ENDED"
            else -> player.playbackState.toString()
        }
        val commands = player.availableCommands
        val error = player.playerError?.let {
            "${it.errorCodeName}(${it.errorCode}): ${it.message.orEmpty()}"
        } ?: "none"
        val size = player.videoSize
        record(
            "SNAPSHOT",
            "playerState=$state; isPlaying=${player.isPlaying}; playWhenReady=${player.playWhenReady}; " +
                "positionMs=${player.currentPosition}; durationMs=${player.duration}; " +
                "videoSize=${size.width}x${size.height}; pixelRatio=${size.pixelWidthHeightRatio}; " +
                "setVideoSurfaceCommand=${commands.contains(Player.COMMAND_SET_VIDEO_SURFACE)}; " +
                "trackSelectionCommand=${commands.contains(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)}; " +
                "playerError=$error"
        )

        val trackSummary = player.currentTracks.groups.joinToString(" | ") { group ->
            val kind = when (group.type) {
                C.TRACK_TYPE_VIDEO -> "VIDEO"
                C.TRACK_TYPE_AUDIO -> "AUDIO"
                C.TRACK_TYPE_TEXT -> "TEXT"
                else -> "TYPE-${group.type}"
            }
            val formats = (0 until group.length).joinToString(",") { index ->
                val format = group.getTrackFormat(index)
                "${format.sampleMimeType ?: "?"}/${format.codecs ?: "?"}/" +
                    "${format.width}x${format.height}@${format.frameRate}/" +
                    "supported=${group.isTrackSupported(index)}/selected=${group.isTrackSelected(index)}"
            }
            "$kind[groupSupported=${group.isSupported}; groupSelected=${group.isSelected}; $formats]"
        }.ifBlank { "no track groups" }.take(5000)
        record("SNAPSHOT_TRACKS", trackSummary)
    }

    fun clear() {
        synchronized(lock) { events.clear() }
        record("DIAG", "Raport wyczyszczony; kolejne zdarzenia będą zbierane.")
    }

    fun createReport(context: Context): String {
        val copiedEvents = synchronized(lock) { events.toList() }
        val version = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            @Suppress("DEPRECATION")
            val versionCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
            "${info.versionName ?: "?"} ($versionCode)"
        }.getOrDefault("nieznana")
        return buildString {
            appendLine("YT Flow – raport diagnostyczny odtwarzania")
            appendLine("Wersja: $version")
            appendLine("Urządzenie: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Ostatni stan powierzchni obrazu: $latestSurfaceState")
            appendLine("Ostatni stan YouTube WebView: $latestWebViewState")
            appendLine("Zdarzenia: ${copiedEvents.size}")
            appendLine("--- POCZĄTEK RAPORTU ---")
            if (copiedEvents.isEmpty()) appendLine("Brak zdarzeń. Otwórz problematyczny film, odczekaj 20 sekund i odśwież raport.")
            else copiedEvents.forEach { appendLine(it) }
            appendLine("--- KONIEC RAPORTU ---")
            appendLine("Raport nie zawiera podpisanych adresów strumieni ani ciasteczek logowania.")
        }
    }

    fun videoReference(url: String): String =
        YouTubeUrlParser.extractVideoId(url) ?: "nieznany-id"

    fun streamSummary(stream: YouTubePlayableStream): String = buildString {
        append(stream.label)
        append("; mime=${stream.mimeType ?: "?"}")
        append("; audio=${stream.audioMimeType ?: if (stream.audioUrl == null) "brak-osobnego" else "?"}")
        append("; dashVideo=${!stream.videoDashManifest.isNullOrBlank()}")
        append("; dashAudio=${!stream.audioDashManifest.isNullOrBlank()}")
        append("; codec=${stream.codecString ?: "?"}")
        append("; adaptive=${stream.isAdaptive}")
        append("; ua=${!stream.requestUserAgent.isNullOrBlank()}")
    }
}
