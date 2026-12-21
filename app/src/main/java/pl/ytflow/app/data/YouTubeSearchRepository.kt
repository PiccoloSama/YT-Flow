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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.Request as OkHttpRequest
import okhttp3.RequestBody.Companion.toRequestBody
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

/** One search-results page and the continuation token for the next page. */
data class YouTubeSearchPage(
    val results: List<YouTubeSearchResult>,
    val nextPage: Page?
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
    /** Add browser Origin/Referer/Sec-Fetch headers for clients such as TVHTML5. */
    val includeWebRequestHeaders: Boolean = false,
    /** Flow-compatible local DASH MPD for the selected video-only Googlevideo format. */
    val videoDashManifest: String? = null,
    /** Flow-compatible local DASH MPD for the matching audio-only Googlevideo format. */
    val audioDashManifest: String? = null,
    /** Codec parsed from the InnerTube MIME type, e.g. avc1.640028 or vp09.00.51.08. */
    val codecString: String? = null,
    /** Identifier and label of the paired audio track for merged streams. */
    val audioTrackId: String? = null,
    val audioTrackLabel: String? = null
)

data class YouTubePlaybackInfo(
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val duration: String,
    val streams: List<YouTubePlayableStream>,
    val audioTracks: List<YouTubeAudioTrack> = emptyList(),
    val relatedVideos: List<YouTubeSearchResult> = emptyList(),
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
    private val suggestionsClient = SharedHttpClient.withTimeouts(
        connectSeconds = 8,
        readSeconds = 8,
        callSeconds = 10
    )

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

    fun searchVideos(query: String): List<YouTubeSearchResult> = searchVideosPage(query).results

    /** Fetches the first or a subsequent YouTube search page. Call from Dispatchers.IO. */
    fun searchVideosPage(query: String, page: Page? = null): YouTubeSearchPage {
        val cleanQuery = query.trim()
        require(cleanQuery.isNotEmpty()) { "Wpisz frazę do wyszukania." }
        ensureInitialized()

        val service = ServiceList.YouTube
        val queryHandler = service.getSearchQHFactory().fromQuery(
            cleanQuery,
            listOf(YoutubeSearchQueryHandlerFactory.VIDEOS),
            ""
        )
        val items = if (page == null) {
            val info = SearchInfo.getInfo(service, queryHandler)
            info.getRelatedItems() to info.getNextPage()
        } else {
            val more = SearchInfo.getMoreItems(service, queryHandler, page)
            more.getItems() to more.getNextPage()
        }

        val results = items.first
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
        return YouTubeSearchPage(results, items.second)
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
    suspend fun getHomeFeed(category: String): List<YouTubeSearchResult> = coroutineScope {
        val key = category.trim().ifBlank { "Dla Ciebie" }
        val now = System.currentTimeMillis()
        homeFeedCache[key]?.let { cached ->
            if (now - cached.loadedAtMs < HOME_FEED_CACHE_TTL_MS && cached.videos.isNotEmpty()) {
                return@coroutineScope cached.videos
            }
        }

        // Rotate discovery queries on each cache miss so Start does not keep
        // returning the same small set of videos after every app launch/refresh.
        val queryPool = when (key) {
            "Technologia" -> listOf(
                "nowości technologiczne recenzje sprzętu", "testy smartfonów i elektroniki",
                "AI technologie ciekawe nowości", "komputery gaming sprzęt test"
            )
            "Rozrywka" -> listOf(
                "rozrywka polska ciekawe filmy", "popularni polscy twórcy YouTube",
                "humor i ciekawostki Polska", "wywiady i programy rozrywkowe"
            )
            "Muzyka" -> listOf(
                "najnowsza muzyka polska teledyski", "koncerty live polska muzyka",
                "nowe piosenki polskie", "muzyka na żywo sesje"
            )
            "Motoryzacja" -> listOf(
                "motoryzacja testy samochodów", "testy samochodów używanych", 
                "nowości motoryzacyjne", "motocykle testy i prezentacje"
            )
            "Sport" -> listOf(
                "sport Polska skróty i najważniejsze wydarzenia", "trening i sport ciekawostki",
                "sportowe podsumowanie tygodnia", "kolarstwo i bieganie poradniki"
            )
            "Nauka" -> listOf(
                "nauka ciekawostki popularnonaukowe", "kosmos astronomia odkrycia",
                "historia nauki dokument", "eksperymenty naukowe wyjaśnienia"
            )
            else -> listOf(
                "popularne filmy Polska", "nowe ciekawe filmy YouTube Polska",
                "technologia rozrywka motoryzacja Polska", "polscy twórcy nowe filmy",
                "ciekawe dokumenty i reportaże", "poradniki i ciekawostki Polska",
                "najpopularniejsze filmy ostatnich dni Polska"
            )
        }
        val queries = queryPool.shuffled().take(if (key == "Dla Ciebie") 3 else 2)

        val perQueryLimit = if (queries.size == 1) 24 else 8
        val outcomes = queries.map { query ->
            async(Dispatchers.IO) {
                runCatching { searchVideos(query).take(perQueryLimit) }
            }
        }.awaitAll()

        val collected = outcomes.flatMap { it.getOrDefault(emptyList()) }
        val firstFailure = outcomes.firstNotNullOfOrNull { it.exceptionOrNull() }

        val uniqueVideos = collected
            .distinctBy { extractVideoIdForFeed(it.url) ?: it.url.substringBefore('&') }
            .shuffled()
            .take(30)

        if (uniqueVideos.isEmpty()) {
            throw firstFailure
                ?: IllegalStateException("YouTube nie zwrócił filmów dla tej kategorii.")
        }

        homeFeedCache[key] = CachedHomeFeed(System.currentTimeMillis(), uniqueVideos)
        uniqueVideos
    }

    fun clearHomeFeedCache(category: String) {
        homeFeedCache.remove(category.trim().ifBlank { "Dla Ciebie" })
    }

    private fun extractVideoIdForFeed(url: String): String? = YouTubeUrlParser.extractVideoId(url)

    /** Extract playback URLs and video details. Call from Dispatchers.IO. */
    suspend fun getPlaybackInfo(url: String): YouTubePlaybackInfo {
        require(url.isNotBlank()) { "Brak adresu filmu." }
        ensureInitialized()
        val videoRef = PlaybackDiagnostics.videoReference(url)
        PlaybackDiagnostics.record("EXTRACT", "Start NewPipe extraction; video=$videoRef")

        val info = try {
            StreamInfo.getInfo(ServiceList.YouTube, url)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            PlaybackDiagnostics.recordError("EXTRACT", "NewPipe extraction failed; video=$videoRef", error)
            // Try a direct-format InnerTube client ladder after NewPipe refuses this video.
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

        val durationSeconds = info.getDuration()

        // YouTube serves high resolutions (1080p/1440p/2160p) as adaptive DASH byte-range streams.
        // Build both a unified multi-representation local DASH MPD (for seamless in-player quality
        // and audio track switching without reloading MediaItem) and individual merged fallbacks.
        val validAudioStreams = info.getAudioStreams()
            .filter { audio ->
                audio.isUrl() && audio.getContent().startsWith("http", ignoreCase = true)
            }
        val audioDashRepresentations = mutableListOf<ProgressiveDashManifest.RepresentationInput>()
        val audioTrackCandidates = validAudioStreams.mapIndexed { index, audio ->
            val audioMime = audio.getFormat()?.getMimeType()?.takeIf { it.startsWith("audio/") }
                ?: if (audio.getCodec().orEmpty().contains("opus", ignoreCase = true)) "audio/webm" else "audio/mp4"
            val rawTrackId = runCatching { audio.getAudioTrackId() }.getOrNull()?.takeIf { it.isNotBlank() }
            val rawTrackName = runCatching { audio.getAudioTrackName() }.getOrNull()?.takeIf { it.isNotBlank() }
            val locale = runCatching { audio.getAudioLocale() }.getOrNull()
            val trackTypeName = runCatching { audio.getAudioTrackType()?.name }.getOrNull()
            val isAutoDubbed = rawTrackName?.contains("auto-dubbed", ignoreCase = true) == true ||
                (trackTypeName.equals("DUBBED", ignoreCase = true) &&
                    rawTrackName?.contains("auto", ignoreCase = true) == true)
            val isOriginal = !isAutoDubbed && (
                trackTypeName.equals("ORIGINAL", ignoreCase = true) ||
                    rawTrackName?.contains("original", ignoreCase = true) == true ||
                    rawTrackId?.endsWith(".4") == true
                )
            val label = YouTubeAudioTrackSelector.buildLabel(
                displayName = rawTrackName,
                locale = locale,
                trackTypeName = trackTypeName,
                isOriginal = isOriginal,
                isAutoDubbed = isAutoDubbed,
                fallbackIndex = index + 1
            )
            val id = rawTrackId ?: locale?.toLanguageTag()?.takeIf { it.isNotBlank() } ?: label
            val itagItem = runCatching { audio.getItagItem() }.getOrNull()
            val bitrateInt = audio.getAverageBitrate().coerceAtLeast(audio.getBitrate())
                .takeIf { it > 0 } ?: (itagItem?.getBitrate()?.takeIf { it > 0 } ?: 128_000)
            val audioChannels = runCatching { itagItem?.getAudioChannels() }.getOrNull()?.takeIf { it > 0 } ?: 2
            val approxDurationMs = runCatching { itagItem?.getApproxDurationMs() }.getOrNull() ?: -1L
            val initStart = runCatching { audio.getInitStart() }.getOrDefault(-1)
            val initEnd = runCatching { audio.getInitEnd() }.getOrDefault(-1)
            val indexStart = runCatching { audio.getIndexStart() }.getOrDefault(-1)
            val indexEnd = runCatching { audio.getIndexEnd() }.getOrDefault(-1)
            val itag = runCatching { audio.getItag() }.getOrDefault(-1)
            val codec = runCatching { audio.getCodec() }.getOrNull()?.takeIf { it.isNotBlank() }
            val dashRole = when {
                isAutoDubbed || trackTypeName.equals("DUBBED", ignoreCase = true) -> "dub"
                trackTypeName.equals("DESCRIPTIVE", ignoreCase = true) -> "description"
                isOriginal || (rawTrackId == null && locale == null) -> "main"
                else -> "alternate"
            }
            val langCode = locale?.toLanguageTag()?.takeIf { it.isNotBlank() && it != "und" }
                ?: rawTrackId?.substringBefore('.')?.takeIf { it.length in 2..8 && it.all { c -> c.isLetter() || c == '-' } }
            val singleAudioDash = ProgressiveDashManifest.create(
                url = audio.getContent(),
                input = ProgressiveDashManifest.Input(
                    itag = itag,
                    isAudio = true,
                    containerMimeType = audioMime,
                    codec = codec,
                    bitrate = bitrateInt,
                    width = 0,
                    height = 0,
                    fps = 0,
                    audioChannels = audioChannels,
                    initStart = initStart,
                    initEnd = initEnd,
                    indexStart = indexStart,
                    indexEnd = indexEnd,
                    approxDurationMs = approxDurationMs
                ),
                durationSecondsFallback = durationSeconds
            )
            audioDashRepresentations += ProgressiveDashManifest.RepresentationInput(
                url = audio.getContent(),
                itag = itag,
                isAudio = true,
                containerMimeType = audioMime,
                codec = codec,
                bitrate = bitrateInt,
                audioChannels = audioChannels,
                initStart = initStart,
                initEnd = initEnd,
                indexStart = indexStart,
                indexEnd = indexEnd,
                approxDurationMs = approxDurationMs,
                languageCode = langCode,
                trackLabel = label,
                trackGroupKey = id,
                role = dashRole
            )
            YouTubeAudioTrack(
                id = id,
                label = label,
                url = audio.getContent(),
                mimeType = audioMime,
                bitrate = bitrateInt.toLong(),
                isOriginal = isOriginal,
                isDefault = isOriginal || (rawTrackId == null && locale == null),
                isAutoDubbed = isAutoDubbed,
                dashManifest = singleAudioDash
            )
        }
        val menuAudioTracks = YouTubeAudioTrackSelector.deduplicateForMenu(audioTrackCandidates)

        val validVideoOnlyStreams = info.getVideoOnlyStreams()
            .filter { stream ->
                stream.isUrl() && stream.getHeight() > 0 &&
                    stream.getContent().startsWith("http", ignoreCase = true)
            }
        val videoDashRepresentations = mutableListOf<ProgressiveDashManifest.RepresentationInput>()
        val separateVideoStreams = validVideoOnlyStreams
            .mapNotNull { stream ->
                val videoMime = stream.getFormat()?.getMimeType()?.takeIf { it.startsWith("video/") }
                    ?: if (stream.getCodec().orEmpty().contains("vp", ignoreCase = true)) "video/webm" else "video/mp4"
                val codec = runCatching { stream.getCodec() }.getOrNull()?.takeIf { it.isNotBlank() }
                val itagItem = runCatching { stream.getItagItem() }.getOrNull()
                val itag = runCatching { stream.getItag() }.getOrDefault(-1)
                val bitrateInt = runCatching { stream.getBitrate() }.getOrDefault(-1)
                    .takeIf { it > 0 } ?: (itagItem?.getBitrate()?.takeIf { it > 0 } ?: 1_000_000)
                val width = runCatching { stream.getWidth() }.getOrDefault(-1)
                    .takeIf { it > 0 } ?: ((stream.getHeight() * 16) / 9)
                val height = stream.getHeight()
                val fps = stream.getFps().coerceAtLeast(0)
                val initStart = runCatching { stream.getInitStart() }.getOrDefault(-1)
                val initEnd = runCatching { stream.getInitEnd() }.getOrDefault(-1)
                val indexStart = runCatching { stream.getIndexStart() }.getOrDefault(-1)
                val indexEnd = runCatching { stream.getIndexEnd() }.getOrDefault(-1)
                val approxDurationMs = runCatching { itagItem?.getApproxDurationMs() }.getOrNull() ?: -1L
                videoDashRepresentations += ProgressiveDashManifest.RepresentationInput(
                    url = stream.getContent(),
                    itag = itag,
                    isAudio = false,
                    containerMimeType = videoMime,
                    codec = codec,
                    bitrate = bitrateInt,
                    width = width,
                    height = height,
                    fps = fps,
                    initStart = initStart,
                    initEnd = initEnd,
                    indexStart = indexStart,
                    indexEnd = indexEnd,
                    approxDurationMs = approxDurationMs
                )
                val singleVideoDash = ProgressiveDashManifest.create(
                    url = stream.getContent(),
                    input = ProgressiveDashManifest.Input(
                        itag = itag,
                        isAudio = false,
                        containerMimeType = videoMime,
                        codec = codec,
                        bitrate = bitrateInt,
                        width = width,
                        height = height,
                        fps = fps,
                        audioChannels = 0,
                        initStart = initStart,
                        initEnd = initEnd,
                        indexStart = indexStart,
                        indexEnd = indexEnd,
                        approxDurationMs = approxDurationMs
                    ),
                    durationSecondsFallback = durationSeconds
                )
                val wantsWebm = videoMime.contains("webm", ignoreCase = true)
                val audio = YouTubeAudioTrackSelector.selectPreferred(audioTrackCandidates, preferWebm = wantsWebm)
                    ?: return@mapNotNull null
                YouTubePlayableStream(
                    label = formatYouTubeQualityLabel(height, fps.takeIf { it > 0 }),
                    url = stream.getContent(),
                    mimeType = videoMime,
                    maxVideoHeight = height,
                    audioUrl = audio.url,
                    audioMimeType = audio.mimeType,
                    videoDashManifest = singleVideoDash,
                    audioDashManifest = audio.dashManifest,
                    codecString = codec,
                    audioTrackId = audio.id,
                    audioTrackLabel = audio.label
                )
            }
            .sortedWith(
                compareBy<YouTubePlayableStream>(
                    { ProgressiveDashManifest.codecPriorityRank(it.codecString) },
                    { if (it.mimeType?.contains("mp4", ignoreCase = true) == true) 0 else 1 },
                    { -(it.maxVideoHeight ?: 0) }
                )
            )
            .distinctBy {
                "${canonicalYouTubeQualityHeight(it.maxVideoHeight ?: 0)}|${it.codecString.orEmpty().take(4)}|${it.label.substringAfter(" · ", "")}"
            }
            .sortedByDescending { canonicalYouTubeQualityHeight(it.maxVideoHeight ?: 0) }

        val localMultiDashManifest = ProgressiveDashManifest.createMultiRepresentation(
            videoInputs = videoDashRepresentations,
            audioInputs = audioDashRepresentations,
            durationSecondsFallback = durationSeconds
        )
        val localMultiDashStreams = if (localMultiDashManifest != null && validVideoOnlyStreams.isNotEmpty()) {
            PlaybackDiagnostics.record(
                "DASH",
                "Built NewPipe multi-representation local DASH MPD (${localMultiDashManifest.length} chars; " +
                    "videos=${videoDashRepresentations.size}; audios=${audioDashRepresentations.size})"
            )
            listOf(
                YouTubePlayableStream(
                    label = "Auto (DASH)",
                    url = validVideoOnlyStreams.first().getContent(),
                    mimeType = "application/dash+xml",
                    maxVideoHeight = null,
                    isAdaptive = true,
                    videoDashManifest = localMultiDashManifest
                )
            )
        } else {
            emptyList()
        }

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
        val remoteDashStreams = if (dashUrl != null) {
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
        val adaptiveStreams = localMultiDashStreams + remoteDashStreams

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
            PlaybackDiagnostics.record("EXTRACT", "NewPipe returned no usable formats; trying InnerTube ANDROID_KIDS/VISIONOS/ANDROID_VR/TV_TIZEN; video=$videoRef")
            getTizenFallbackPlaybackInfo(url)?.let { return it }
            throw IllegalStateException(
                "YouTube nie udostępnił odtwarzalnego strumienia dla tego filmu. Spróbuj innego filmu."
            )
        }

        val relatedCandidates = runCatching { info.getRelatedItems() }
            .getOrDefault(emptyList())
            .filterIsInstance<StreamInfoItem>()
            .map { item ->
                YouTubeSearchResult(
                    title = item.getName(),
                    url = item.getUrl(),
                    uploader = item.getUploaderName().orEmpty().ifBlank { "Nieznany kanał" },
                    duration = formatDuration(item.getDuration()),
                    views = formatViews(item.getViewCount()),
                    thumbnailUrl = item.getThumbnails().firstOrNull()?.getUrl(),
                    publishedText = runCatching { item.getTextualUploadDate().orEmpty() }.getOrDefault(""),
                    shortDescription = runCatching { item.getShortDescription().orEmpty() }.getOrDefault(""),
                    uploaderThumbnailUrl = runCatching {
                        item.getUploaderAvatars().firstOrNull()?.getUrl()
                    }.getOrNull()
                )
            }
        val relatedVideos = YouTubeRelatedVideosFilter.filterAndDeduplicate(
            currentVideoUrl = url,
            candidates = relatedCandidates
        )

        val thumbnail = info.getThumbnails().firstOrNull()?.getUrl()
        val description = info.getDescription().content().orEmpty()
            .let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
        PlaybackDiagnostics.record(
            "EXTRACT",
            "NewPipe playback info ready; video=$videoRef; streams=${fallbackStreams.size}; related=${relatedVideos.size}; " +
                fallbackStreams.take(10).joinToString { it.label + "/" + (it.mimeType ?: "?") }
        )
        return YouTubePlaybackInfo(
            title = info.getName(),
            uploader = info.getUploaderName().orEmpty().ifBlank { "Nieznany kanał" },
            thumbnailUrl = thumbnail,
            duration = formatDuration(info.getDuration()),
            streams = fallbackStreams,
            audioTracks = menuAudioTracks,
            relatedVideos = relatedVideos,
            viewCount = formatViews(info.getViewCount()),
            likeCount = formatLikes(info.getLikeCount()),
            uploadDate = info.getTextualUploadDate().orEmpty(),
            description = description,
            uploaderUrl = info.getUploaderUrl()
        )
    }

    /**
     * Retries stream extraction using the native InnerTube fallback ladder.
     * Tries ANDROID_KIDS, VISIONOS, ANDROID_VR and TV_TIZEN direct-format clients.
     * Call from Dispatchers.IO. Returns null when all clients refuse the video.
     */
    suspend fun getTizenFallbackPlaybackInfo(
        url: String,
        existing: YouTubePlaybackInfo? = null,
        tryKids: Boolean = true,
        tryVisionOs: Boolean = true,
        tryAndroidVr: Boolean = true
    ): YouTubePlaybackInfo? {
        val videoRef = PlaybackDiagnostics.videoReference(url)
        PlaybackDiagnostics.record(
            when {
                tryKids -> "KIDS"
                tryVisionOs -> "VISIONOS"
                tryAndroidVr -> "ANDROID_VR"
                else -> "TV_TIZEN"
            },
            when {
                tryKids && tryVisionOs && tryAndroidVr -> "Starting InnerTube fallback (ANDROID_KIDS -> VISIONOS -> ANDROID_VR -> TV_TIZEN); video=$videoRef"
                tryKids && tryVisionOs -> "Starting InnerTube fallback (ANDROID_KIDS -> VISIONOS -> ${if (tryAndroidVr) "ANDROID_VR -> " else ""}TV_TIZEN); video=$videoRef"
                tryVisionOs && tryAndroidVr -> "Starting InnerTube fallback (VISIONOS -> ANDROID_VR -> TV_TIZEN); video=$videoRef"
                tryAndroidVr -> "Starting InnerTube fallback (ANDROID_VR -> TV_TIZEN); video=$videoRef"
                else -> "Starting TV_TIZEN-only fallback; video=$videoRef"
            }
        )
        val resolved = TizenFallbackStreamResolver.resolve(
            url,
            tryKids = tryKids,
            tryVisionOs = tryVisionOs,
            tryAndroidVr = tryAndroidVr
        )
        if (resolved == null) {
            val routeLabel = when {
                tryKids && tryVisionOs && tryAndroidVr -> "ANDROID_KIDS, VISIONOS, ANDROID_VR and TV_TIZEN"
                tryKids && tryVisionOs -> "ANDROID_KIDS, VISIONOS${if (tryAndroidVr) ", ANDROID_VR" else ""} and TV_TIZEN"
                tryVisionOs && tryAndroidVr -> "VISIONOS, ANDROID_VR and TV_TIZEN"
                tryAndroidVr -> "ANDROID_VR and TV_TIZEN"
                else -> "TV_TIZEN"
            }
            PlaybackDiagnostics.record("TV_TIZEN", "$routeLabel returned no playable streams; video=$videoRef")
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
            audioTracks = resolved.audioTracks,
            relatedVideos = existing?.relatedVideos.orEmpty(),
            viewCount = existing?.viewCount?.takeIf { it.isNotBlank() && it != "Wyświetlenia: —" } ?: resolved.viewCount,
            likeCount = existing?.likeCount ?: "Polubienia: —",
            uploadDate = existing?.uploadDate.orEmpty(),
            description = existing?.description?.takeIf { it.isNotBlank() } ?: resolved.description,
            uploaderUrl = existing?.uploaderUrl ?: resolved.uploaderUrl,
            source = resolved.sourceClient
        )
    }

    /** Retries the last direct-format client only after earlier native client tiers have been exhausted. */
    suspend fun getTvTizenFallbackPlaybackInfo(
        url: String,
        existing: YouTubePlaybackInfo? = null
    ): YouTubePlaybackInfo? = getTizenFallbackPlaybackInfo(
        url, existing, tryKids = false, tryVisionOs = false, tryAndroidVr = false
    )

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
    private val client = SharedHttpClient.withTimeouts(
        connectSeconds = 25,
        readSeconds = 35,
        callSeconds = 45
    )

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
