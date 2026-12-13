package pl.ytflow.app.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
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
    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    fun record(stage: String, message: String) {
        val safeMessage = message
            .replace(Regex("https?://[^\\s]+"), "<URL>")
            .take(900)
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
            appendLine("Zdarzenia: ${copiedEvents.size}")
            appendLine("--- POCZĄTEK RAPORTU ---")
            if (copiedEvents.isEmpty()) appendLine("Brak zdarzeń. Otwórz problematyczny film, odczekaj 20 sekund i odśwież raport.")
            else copiedEvents.forEach { appendLine(it) }
            appendLine("--- KONIEC RAPORTU ---")
            appendLine("Raport nie zawiera podpisanych adresów strumieni ani ciasteczek logowania.")
        }
    }

    fun videoReference(url: String): String {
        val uri = runCatching { Uri.parse(url) }.getOrNull()
        val id = uri?.getQueryParameter("v")
            ?: uri?.lastPathSegment?.takeIf { it.length == 11 }
        return id?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) } ?: "nieznany-id"
    }

    fun streamSummary(stream: YouTubePlayableStream): String = buildString {
        append(stream.label)
        append("; mime=${stream.mimeType ?: "?"}")
        append("; audio=${stream.audioMimeType ?: if (stream.audioUrl == null) "brak-osobnego" else "?"}")
        append("; dashVideo=${!stream.videoDashManifest.isNullOrBlank()}")
        append("; dashAudio=${!stream.audioDashManifest.isNullOrBlank()}")
        append("; adaptive=${stream.isAdaptive}")
        append("; ua=${!stream.requestUserAgent.isNullOrBlank()}")
    }
}
