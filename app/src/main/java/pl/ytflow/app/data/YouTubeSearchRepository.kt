package pl.ytflow.app.data

import android.text.Html
import org.schabi.newpipe.extractor.NewPipe
import org.json.JSONArray
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as ExtractorRequest
import org.schabi.newpipe.extractor.downloader.Response as ExtractorResponse
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import okhttp3.OkHttpClient
import okhttp3.Request as OkHttpRequest
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap

/** A small UI-friendly representation of a YouTube search result. */
data class YouTubeSearchResult(
    val title: String,
    val url: String,
    val uploader: String,
    val duration: String,
    val views: String,
    val thumbnailUrl: String?,
    val publishedText: String = "",
    val shortDescription: String = "",
    val uploaderThumbnailUrl: String? = null
)

/** A stream that contains both audio and video, or an adaptive manifest. */
data class YouTubePlayableStream(
    val label: String,
    val url: String,
    val mimeType: String? = null,
    /** Maximum video height for adaptive DASH playback; null means Auto. */
    val maxVideoHeight: Int? = null,
    /** True when the URL is an adaptive manifest rather than a single progressive file. */
    val isAdaptive: Boolean = false,
    /** When set, video and audio are loaded separately and merged by Media3. */
    val audioUrl: String? = null,
    val audioMimeType: String? = null,
    /** Optional client User-Agent for stream URLs that explicitly require one. */
    val requestUserAgent: String? = null,
    /** Flow-compatible local DASH MPD for the selected video-only Googlevideo format. */
    val videoDashManifest: String? = null,
    /** Flow-compatible local DASH MPD for the matching audio-only Googlevideo format. */
    val audioDashManifest: String? = null,
    /** Codec parsed from the InnerTube MIME type, e.g. avc1.640028 or vp09.00.51.08. */
    val codecString: String? = null
)

data class YouTubePlaybackInfo(
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val duration: String,
    val streams: List<YouTubePlayableStream>,
    val viewCount: String = "",
    val likeCount: String = "",
    val uploadDate: String = "",
    val description: String = "",
    val uploaderUrl: String? = null,
    /** Extraction route that produced the active stream list. */
    val source: String = "NewPipe"
)

data class YouTubeComment(
    val id: String,
    val author: String,
    val text: String,
    val publishedText: String,
    val likeText: String,
    val isPinned: Boolean,
    val isChannelOwner: Boolean,
    val isVerified: Boolean
)

data class YouTubeCommentsPage(
    val comments: List<YouTubeComment>,
    val nextPage: Page?,
    val totalCount: Int,
    val commentsDisabled: Boolean
)

/**
 * NewPipe Extractor requires the application to provide its own HTTP Downloader.
 * All calls to this repository must run on a background dispatcher.
 */
object YouTubeSearchRepository {
    private val suggestionsClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var initialized = false

    /** Fetches YouTube's public type-ahead suggestions. Call from Dispatchers.IO. */
    fun getSearchSuggestions(query: String): List<String> {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2) return emptyList()
        val encoded = java.net.URLEncoder.encode(cleanQuery, Charsets.UTF_8.name())
        val request = OkHttpRequest.Builder()
            .url("https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=pl&q=$encoded")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
            .header("Referer", "https://www.youtube.com/")
            .build()

        suggestionsClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val payload = response.body?.string().orEmpty()
            val root = JSONArray(payload)
            val values = root.optJSONArray(1) ?: return emptyList()
            return buildList {
                for (index in 0 until values.length()) {
                    val suggestion = values.optString(index).trim()
                    if (suggestion.isNotEmpty() && !contains(suggestion)) add(suggestion)
                }
            }.take(8)
        }
    }

    @Synchronized
    private fun ensureInitialized() {
        if (initialized) return
        NewPipe.init(OkHttpExtractorDownloader(), Localization("pl", "PL"))
        initialized = true
    }

    fun searchVideos(query: String): List<YouTubeSearchResult> {
        val cleanQuery = query.trim()
        require(cleanQuery.isNotEmpty()) { "Wpisz frazę do wyszukania." }

        ensureInitialized()

        val service = ServiceList.YouTube
        val queryHandler = service.getSearchQHFactory().fromQuery(
            cleanQuery,
            listOf(YoutubeSearchQueryHandlerFactory.VIDEOS),
            ""
        )
        val searchInfo = SearchInfo.getInfo(service, queryHandler)

        return searchInfo.getRelatedItems()
            .filterIsInstance<StreamInfoItem>()
            .map { item ->
                val thumbnail = item.getThumbnails().firstOrNull()?.getUrl()
                YouTubeSearchResult(
                    title = item.getName(),
                    url = item.getUrl(),
                    uploader = item.getUploaderName().orEmpty().ifBlank { "Nieznany kanał" },
                    duration = formatDuration(item.getDuration()),
                    views = formatViews(item.getViewCount()),
                    thumbnailUrl = thumbnail,
                    publishedText = runCatching { item.getTextualUploadDate().orEmpty() }.getOrDefault(""),
                    shortDescription = runCatching { item.getShortDescription().orEmpty() }.getOrDefault(""),
                    uploaderThumbnailUrl = runCatching {
                        item.getUploaderAvatars().firstOrNull()?.getUrl()
                    }.getOrNull()
                )
            }
    }

    private data class CachedHomeFeed(
        val loadedAtMs: Long,
        val videos: List<YouTubeSearchResult>
    )

    private val homeFeedCache = ConcurrentHashMap<String, CachedHomeFeed>()
    private const val HOME_FEED_CACHE_TTL_MS = 10 * 60 * 1000L

    /**
     * Loads real YouTube results for the Start tab. The first page mixes a few broad
     * discovery searches; category chips use focused searches. This is a lightweight
     * discovery feed, not a copy of FlowNeuro's personalized recommendation engine.
     * Call from Dispatchers.IO.
     */
    fun getHomeFeed(category: String): List<YouTubeSearchResult> {
        val key = category.trim().ifBlank { "Dla Ciebie" }
        val now = System.currentTimeMillis()
        homeFeedCache[key]?.let { cached ->
            if (now - cached.loadedAtMs < HOME_FEED_CACHE_TTL_MS && cached.videos.isNotEmpty()) {
                return cached.videos
            }
        }

        val queries = when (key) {
            "Technologia" -> listOf("nowości technologiczne recenzje sprzętu")
            "Rozrywka" -> listOf("rozrywka polska ciekawe filmy")
            "Muzyka" -> listOf("najnowsza muzyka polska teledyski")
            "Motoryzacja" -> listOf("motoryzacja testy samochodów")
            "Sport" -> listOf("sport Polska skróty i najważniejsze wydarzenia")
            "Nauka" -> listOf("nauka ciekawostki popularnonaukowe")
            else -> listOf(
                "popularne filmy Polska",
                "nowe ciekawe filmy YouTube Polska",
                "technologia rozrywka motoryzacja Polska"
            )
        }

        val collected = mutableListOf<YouTubeSearchResult>()
        val failures = mutableListOf<Exception>()
        queries.forEach { query ->
            try {
                val found = searchVideos(query)
                collected += found.take(if (queries.size == 1) 24 else 8)
            } catch (error: Exception) {
                failures += error
            }
        }

        val uniqueVideos = collected
            .distinctBy { extractVideoIdForFeed(it.url) ?: it.url.substringBefore('&') }
            .take(30)

        if (uniqueVideos.isEmpty()) {
            throw failures.firstOrNull()
                ?: IllegalStateException("YouTube nie zwrócił filmów dla tej kategorii.")
        }

        homeFeedCache[key] = CachedHomeFeed(System.currentTimeMillis(), uniqueVideos)
        return uniqueVideos
    }

    fun clearHomeFeedCache(category: String) {
        homeFeedCache.remove(category.trim().ifBlank { "Dla Ciebie" })
    }

    private fun extractVideoIdForFeed(url: String): String? {
        val match = Regex("(?:[?&]v=|youtu\\.be/|/shorts/)([A-Za-z0-9_-]{11})").find(url)
        return match?.groupValues?.getOrNull(1)
    }

    /** Extract playback URLs and video details. Call from Dispatchers.IO. */
    fun getPlaybackInfo(url: String): YouTubePlaybackInfo {
        require(url.isNotBlank()) { "Brak adresu filmu." }
        ensureInitialized()
        val videoRef = PlaybackDiagnostics.videoReference(url)
        PlaybackDiagnostics.record("EXTRACT", "Start NewPipe extraction; video=$videoRef")

        val info = try {
            StreamInfo.getInfo(ServiceList.YouTube, url)
        } catch (error: Exception) {
            PlaybackDiagnostics.recordError("EXTRACT", "NewPipe extraction failed; video=$videoRef", error)
            // Try the InnerTube client ladder: ANDROID_KIDS first for Made-for-Kids
            // videos, then TV_TIZEN if the Kids client cannot return adaptive streams.
            getTizenFallbackPlaybackInfo(url)?.let { return it }
            throw error
        }
        PlaybackDiagnostics.record(
            "EXTRACT",
            "NewPipe metadata OK; video=$videoRef; videoStreams=${info.getVideoStreams().size}; " +
                "videoOnly=${info.getVideoOnlyStreams().size}; audio=${info.getAudioStreams().size}; " +
                "dash=${!info.getDashMpdUrl().isNullOrBlank()}; hls=${!info.getHlsUrl().isNullOrBlank()}"
        )
        val muxedStreams = info.getVideoStreams()
            .filter { stream ->
                stream.isUrl() && !stream.isVideoOnly() &&
                    stream.getContent().startsWith("http", ignoreCase = true)
            }
            .sortedByDescending { it.getHeight() }
            .map { stream ->
                val actualHeight = stream.getHeight()
                val resolution = if (actualHeight > 0) {
                    formatYouTubeQualityLabel(actualHeight, stream.getFps().takeIf { it > 0 })
                } else {
                    stream.getResolution().takeIf { it.isNotBlank() }
                        ?.let(::formatYouTubeResolutionText) ?: "Nieznana jakość"
                }
                YouTubePlayableStream(
                    label = resolution,
                    url = stream.getContent(),
                    mimeType = stream.getFormat()?.getMimeType(),
                    maxVideoHeight = stream.getHeight().takeIf { it > 0 }
                )
            }

        // YouTube often serves high resolutions as video-only DASH files. Pair each
        // available video rendition with the best compatible audio rendition so the
        // app can expose real 1080p/1440p/2160p choices instead of only Auto HLS.
        val audioCandidates = info.getAudioStreams()
            .filter { audio ->
                audio.isUrl() && audio.getContent().startsWith("http", ignoreCase = true)
            }
        val separateVideoStreams = info.getVideoOnlyStreams()
            .filter { stream ->
                stream.isUrl() && stream.getHeight() > 0 &&
                    stream.getContent().startsWith("http", ignoreCase = true)
            }
            .mapNotNull { stream ->
                val videoMime = stream.getFormat()?.getMimeType()?.takeIf { it.startsWith("video/") }
                    ?: if (stream.getCodec().orEmpty().contains("vp", ignoreCase = true)) "video/webm" else "video/mp4"
                val wantsWebm = videoMime.contains("webm", ignoreCase = true)
                val audio = audioCandidates
                    .filter { candidate ->
                        val mime = candidate.getFormat()?.getMimeType().orEmpty()
                        if (wantsWebm) mime.contains("webm", ignoreCase = true)
                        else mime.contains("mp4", ignoreCase = true)
                    }
                    .maxByOrNull { it.getAverageBitrate().coerceAtLeast(it.getBitrate()) }
                    ?: audioCandidates.maxByOrNull { it.getAverageBitrate().coerceAtLeast(it.getBitrate()) }
                    ?: return@mapNotNull null
                val audioMime = audio.getFormat()?.getMimeType()?.takeIf { it.startsWith("audio/") }
                    ?: if (audio.getCodec().orEmpty().contains("opus", ignoreCase = true)) "audio/webm" else "audio/mp4"
                YouTubePlayableStream(
                    label = formatYouTubeQualityLabel(
                        stream.getHeight(),
                        stream.getFps().takeIf { it > 0 }
                    ),
                    url = stream.getContent(),
                    mimeType = videoMime,
                    maxVideoHeight = stream.getHeight(),
                    audioUrl = audio.getContent(),
                    audioMimeType = audioMime
                )
            }
            .distinctBy {
                "${canonicalYouTubeQualityHeight(it.maxVideoHeight ?: 0)}|${it.mimeType}|${it.label.substringAfter(" · ", "")}" 
            }
            .sortedByDescending { canonicalYouTubeQualityHeight(it.maxVideoHeight ?: 0) }

        // DASH is a real adaptive presentation: Media3 reads its video representations
        // and can limit the maximum height while keeping audio in the same manifest.
        val dashUrl = info.getDashMpdUrl()?.takeIf { it.isNotBlank() }
        val dashHeights = if (dashUrl != null) {
            info.getVideoOnlyStreams()
                .filter { it.getHeight() > 0 }
                .map { it.getHeight() }
                .distinct()
                .sortedBy { kotlin.math.abs(it - canonicalYouTubeQualityHeight(it)) }
                .distinctBy { canonicalYouTubeQualityHeight(it) }
                .sortedByDescending { canonicalYouTubeQualityHeight(it) }
        } else {
            emptyList()
        }
        val adaptiveStreams = if (dashUrl != null) {
            buildList {
                add(
                    YouTubePlayableStream(
                        label = "Auto (DASH)",
                        url = dashUrl,
                        mimeType = "application/dash+xml",
                        isAdaptive = true
                    )
                )
                dashHeights.forEach { height ->
                    add(
                        YouTubePlayableStream(
                            label = formatYouTubeQualityLabel(height),
                            url = dashUrl,
                            mimeType = "application/dash+xml",
                            maxVideoHeight = height,
                            isAdaptive = true
                        )
                    )
                }
            }
        } else {
            emptyList()
        }

        // Keep known-working progressive streams, but always expose adaptive manifests
        // too. The UI can then switch to DASH/HLS and enumerate the real renditions that
        // Media3 discovers after preparing the manifest.
        val hlsUrl = info.getHlsUrl()?.takeIf { it.isNotBlank() }
        val hlsStreams = if (hlsUrl != null) {
            listOf(
                YouTubePlayableStream(
                    label = "Auto (HLS)",
                    url = hlsUrl,
                    mimeType = "application/x-mpegURL",
                    isAdaptive = true
                )
            )
        } else {
            emptyList()
        }
        val fallbackStreams = (muxedStreams + separateVideoStreams + adaptiveStreams + hlsStreams)
            .distinctBy { "${it.label}|${it.url}|${it.maxVideoHeight}|${it.audioUrl}" }
            .sortedWith(compareBy<YouTubePlayableStream>({ it.isAdaptive.not() }, { -(it.maxVideoHeight ?: 0) }))

        if (fallbackStreams.isEmpty()) {
            PlaybackDiagnostics.record("EXTRACT", "NewPipe returned no usable formats; trying InnerTube ANDROID_KIDS/TV_TIZEN; video=$videoRef")
            getTizenFallbackPlaybackInfo(url)?.let { return it }
            throw IllegalStateException(
                "YouTube nie udostępnił odtwarzalnego strumienia dla tego filmu. Spróbuj innego filmu."
            )
        }

        val thumbnail = info.getThumbnails().firstOrNull()?.getUrl()
        val description = info.getDescription().content().orEmpty()
            .let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
        PlaybackDiagnostics.record(
            "EXTRACT",
            "NewPipe playback info ready; video=$videoRef; streams=${fallbackStreams.size}; " +
                fallbackStreams.take(10).joinToString { it.label + "/" + (it.mimeType ?: "?") }
        )
        return YouTubePlaybackInfo(
            title = info.getName(),
            uploader = info.getUploaderName().orEmpty().ifBlank { "Nieznany kanał" },
            thumbnailUrl = thumbnail,
            duration = formatDuration(info.getDuration()),
            streams = fallbackStreams,
            viewCount = formatViews(info.getViewCount()),
            likeCount = formatLikes(info.getLikeCount()),
            uploadDate = info.getTextualUploadDate().orEmpty(),
            description = description,
            uploaderUrl = info.getUploaderUrl()
        )
    }

    /**
     * Retries stream extraction using the InnerTube fallback ladder.
     * ANDROID_KIDS is tried first for Made-for-Kids videos, then TV_TIZEN.
     * Call from Dispatchers.IO. Returns null when all clients refuse the video.
     */
    fun getTizenFallbackPlaybackInfo(
        url: String,
        existing: YouTubePlaybackInfo? = null
    ): YouTubePlaybackInfo? {
        val videoRef = PlaybackDiagnostics.videoReference(url)
        PlaybackDiagnostics.record("KIDS", "Starting InnerTube fallback (ANDROID_KIDS -> TV_TIZEN); video=$videoRef")
        val resolved = TizenFallbackStreamResolver.resolve(url)
        if (resolved == null) {
            PlaybackDiagnostics.record("TIZEN", "ANDROID_KIDS and TV_TIZEN returned no playable streams; video=$videoRef")
            return null
        }
        PlaybackDiagnostics.record(
            resolved.sourceClient,
            "${resolved.sourceClient} resolved; video=$videoRef; streams=${resolved.streams.size}; " +
                resolved.streams.take(12).joinToString { PlaybackDiagnostics.streamSummary(it) }
        )
        return YouTubePlaybackInfo(
            title = existing?.title?.takeIf { it.isNotBlank() } ?: resolved.title,
            uploader = existing?.uploader?.takeIf { it.isNotBlank() } ?: resolved.uploader,
            thumbnailUrl = existing?.thumbnailUrl ?: resolved.thumbnailUrl,
            duration = existing?.duration?.takeIf { it.isNotBlank() && it != "Czas nieznany" } ?: resolved.duration,
            streams = resolved.streams,
            viewCount = existing?.viewCount?.takeIf { it.isNotBlank() && it != "Wyświetlenia: —" } ?: resolved.viewCount,
            likeCount = existing?.likeCount ?: "Polubienia: —",
            uploadDate = existing?.uploadDate.orEmpty(),
            description = existing?.description?.takeIf { it.isNotBlank() } ?: resolved.description,
            uploaderUrl = existing?.uploaderUrl ?: resolved.uploaderUrl,
            source = resolved.sourceClient
        )
    }

    /** Fetches the first page of public comments for a video. Call from Dispatchers.IO. */
    fun getComments(url: String): YouTubeCommentsPage {
        ensureInitialized()
        val info = CommentsInfo.getInfo(ServiceList.YouTube, url)
        return YouTubeCommentsPage(
            comments = info.getRelatedItems().mapNotNull { item -> mapComment(item) },
            nextPage = info.getNextPage(),
            totalCount = info.getCommentsCount(),
            commentsDisabled = info.isCommentsDisabled()
        )
    }

    /** Fetches another public comments page. Call from Dispatchers.IO. */
    fun getMoreComments(url: String, page: Page): YouTubeCommentsPage {
        ensureInitialized()
        val result = CommentsInfo.getMoreItems(ServiceList.YouTube, url, page)
        return YouTubeCommentsPage(
            comments = result.getItems().mapNotNull { item -> mapComment(item) },
            nextPage = result.getNextPage(),
            totalCount = -1,
            commentsDisabled = false
        )
    }

    private fun mapComment(item: CommentsInfoItem): YouTubeComment? {
        val text = item.getCommentText().content().orEmpty()
            .let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
        if (text.isBlank()) return null
        val id = item.getCommentId().orEmpty().ifBlank {
            "${item.getUploaderName()}-${item.getTextualUploadDate()}-${text.hashCode()}"
        }
        val likes = item.getTextualLikeCount().orEmpty().ifBlank {
            item.getLikeCount().takeIf { it >= 0 }?.toString().orEmpty()
        }
        return YouTubeComment(
            id = id,
            author = item.getUploaderName().orEmpty().ifBlank { "Użytkownik YouTube" },
            text = text,
            publishedText = item.getTextualUploadDate().orEmpty(),
            likeText = likes,
            isPinned = item.isPinned(),
            isChannelOwner = item.isChannelOwner(),
            isVerified = item.isUploaderVerified()
        )
    }

    private fun formatDuration(totalSeconds: Long): String {
        if (totalSeconds < 0L) return "Czas nieznany"
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }

    private fun formatViews(count: Long): String {
        if (count < 0L) return "Wyświetlenia: —"
        val formatted = when {
            count >= 1_000_000_000L -> "%.1f mld".format(count / 1_000_000_000.0)
            count >= 1_000_000L -> "%.1f mln".format(count / 1_000_000.0)
            count >= 1_000L -> "%.1f tys.".format(count / 1_000.0)
            else -> count.toString()
        }
        return "Wyświetlenia: $formatted"
    }

    private fun formatLikes(count: Long): String =
        if (count < 0L) "Polubienia: —" else "Polubienia: ${formatCompactNumber(count)}"

    private fun formatCompactNumber(count: Long): String = when {
        count >= 1_000_000_000L -> "%.1f mld".format(count / 1_000_000_000.0)
        count >= 1_000_000L -> "%.1f mln".format(count / 1_000_000.0)
        count >= 1_000L -> "%.1f tys.".format(count / 1_000.0)
        else -> count.toString()
    }
}

/** OkHttp-backed Downloader adapter required by NewPipe Extractor. */
private class OkHttpExtractorDownloader : Downloader() {
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    override fun execute(request: ExtractorRequest): ExtractorResponse {
        val data = request.dataToSend()
        val requestBody = when {
            data != null -> data.toRequestBody()
            request.httpMethod() != "GET" && request.httpMethod() != "HEAD" -> ByteArray(0).toRequestBody()
            else -> null
        }

        val requestBuilder = OkHttpRequest.Builder()
            .url(request.url())
            .method(request.httpMethod(), requestBody)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0"
            )

        request.headers().forEach { (headerName, headerValues) ->
            requestBuilder.removeHeader(headerName)
            headerValues.forEach { headerValue -> requestBuilder.addHeader(headerName, headerValue) }
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            return ExtractorResponse(
                response.code,
                response.message,
                response.headers.toMultimap(),
                response.body?.string(),
                response.request.url.toString()
            )
        }
    }
}
