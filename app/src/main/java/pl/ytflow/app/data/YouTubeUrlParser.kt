package pl.ytflow.app.data

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Pure-JVM YouTube URL and query helpers shared by the playback UI, diagnostics,
 * search feed deduplication, and the InnerTube stream resolver.
 */
internal object YouTubeUrlParser {
    private val VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
    private val PATH_MARKERS = setOf("shorts", "embed", "live", "v")
    private val RAW_N_REGEX = Regex("(?:[?&])n=([^&]+)")
    private val REPLACE_N_REGEX = Regex("([?&])n=[^&]+")
    private val URL_IN_TEXT_REGEX = Regex("""(?:https?://|(?:www\.|m\.)?youtube\.com/|youtu\.be/)[^\s<>"]+""", RegexOption.IGNORE_CASE)

    /** Extracts a standard 11-character YouTube video ID from supported URL forms. */
    fun extractVideoId(url: String): String? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
        val segments = uri.rawPath.orEmpty()
            .split('/')
            .filter { it.isNotBlank() }

        val candidate = when {
            host == "youtu.be" -> segments.firstOrNull()
            host == "youtube.com" || host.endsWith(".youtube.com") -> {
                parseQuery(uri.rawQuery.orEmpty())["v"] ?: run {
                    val markerIndex = segments.indexOfFirst { it in PATH_MARKERS }
                    if (markerIndex >= 0) segments.getOrNull(markerIndex + 1) else null
                }
            }
            else -> null
        }
        return candidate?.takeIf { VIDEO_ID_REGEX.matches(it) }
    }

    fun canonicalWatchUrl(videoId: String): String =
        "https://www.youtube.com/watch?v=$videoId"

    /**
     * Finds the first valid YouTube video URL inside a shared text snippet or raw URL
     * and normalizes it to a canonical watch URL.
     */
    fun extractVideoUrlFromText(text: String?): String? {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return null
        extractVideoId(raw)?.let { return canonicalWatchUrl(it) }
        for (match in URL_IN_TEXT_REGEX.findAll(raw)) {
            val cleaned = match.value.trimEnd('.', ',', ';', ')', ']', '>', '!', '?')
            val normalized = if (cleaned.startsWith("http://", ignoreCase = true) ||
                cleaned.startsWith("https://", ignoreCase = true)
            ) cleaned else "https://$cleaned"
            extractVideoId(normalized)?.let { return canonicalWatchUrl(it) }
        }
        return null
    }

    fun parseQuery(value: String): Map<String, String> = buildMap {
        if (value.isBlank()) return@buildMap
        value.split('&').forEach { pair ->
            val separator = pair.indexOf('=')
            if (separator <= 0) return@forEach
            val key = decode(pair.substring(0, separator))
            val item = decode(pair.substring(separator + 1))
            put(key, item)
        }
    }

    fun appendQueryParameter(url: String, name: String, value: String): String {
        val separator = if (url.contains('?')) '&' else '?'
        return "$url$separator${encode(name)}=${encode(value)}"
    }

    fun extractRawN(url: String): String? {
        val raw = RAW_N_REGEX.find(url)?.groupValues?.getOrNull(1) ?: return null
        return decode(raw)
    }

    fun replaceN(url: String, value: String): String =
        url.replace(REPLACE_N_REGEX) { match -> "${match.groupValues[1]}n=${encode(value)}" }

    fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
    fun decode(value: String): String = URLDecoder.decode(value, Charsets.UTF_8.name())
}
