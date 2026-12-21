package pl.ytflow.app.playback

import android.net.Uri
import pl.ytflow.app.data.YouTubePlayableStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe in-process registry holding resolved stream descriptors and generated
 * local DASH manifests. Passing a short opaque token via [SCHEME] avoids stuffing
 * multi-kilobyte XML manifests and signed URLs into Binder/MediaItem URIs and
 * prevents external callers from feeding arbitrary URLs to [PlaybackService].
 */
internal object PlaybackStreamRegistry {
    const val SCHEME = "ytflow-stream"
    private const val AUTHORITY = "resolve"
    private const val MAX_ENTRIES = 32
    private const val ENTRY_TTL_MS = 6L * 60L * 60L * 1000L

    data class Entry(
        val videoUrl: String,
        val audioUrl: String?,
        val videoMimeType: String?,
        val audioMimeType: String?,
        val videoDashManifest: String?,
        val audioDashManifest: String?,
        val requestUserAgent: String?,
        val includeWebRequestHeaders: Boolean,
        val createdAtMs: Long = System.currentTimeMillis()
    )

    private val entries = ConcurrentHashMap<String, Entry>()

    fun register(stream: YouTubePlayableStream): Uri {
        pruneExpired()
        val token = UUID.randomUUID().toString()
        entries[token] = Entry(
            videoUrl = stream.url,
            audioUrl = stream.audioUrl,
            videoMimeType = stream.mimeType,
            audioMimeType = stream.audioMimeType,
            videoDashManifest = stream.videoDashManifest,
            audioDashManifest = stream.audioDashManifest,
            requestUserAgent = stream.requestUserAgent,
            includeWebRequestHeaders = stream.includeWebRequestHeaders
        )
        return Uri.Builder()
            .scheme(SCHEME)
            .authority(AUTHORITY)
            .appendPath(token)
            .build()
    }

    fun resolve(uri: Uri): Entry? {
        if (uri.scheme != SCHEME || uri.authority != AUTHORITY) return null
        val token = uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: return null
        val entry = entries[token] ?: return null
        if (System.currentTimeMillis() - entry.createdAtMs > ENTRY_TTL_MS) {
            entries.remove(token)
            return null
        }
        return entry
    }

    private fun pruneExpired() {
        val now = System.currentTimeMillis()
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            if (now - iterator.next().value.createdAtMs > ENTRY_TTL_MS) {
                iterator.remove()
            }
        }
        if (entries.size >= MAX_ENTRIES) {
            val oldestKeys = entries.entries
                .sortedBy { it.value.createdAtMs }
                .take(entries.size - MAX_ENTRIES + 1)
                .map { it.key }
            oldestKeys.forEach { entries.remove(it) }
        }
    }
}
