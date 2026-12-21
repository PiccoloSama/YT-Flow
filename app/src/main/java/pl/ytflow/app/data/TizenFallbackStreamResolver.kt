package pl.ytflow.app.data

import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Native InnerTube fallback used when NewPipe cannot provide a reliable video stream.
 * Direct-format client ladder: ANDROID_KIDS -> VISIONOS -> ANDROID_VR -> TV_TIZEN.
 * All selected formats are passed to the existing Media3 service so mini-player and PiP
 * keep the same playback session instead of switching to a disposable WebView.
 */
internal object TizenFallbackStreamResolver {
    private const val TAG = "YTFlowInnerTubeFallback"
    private const val DECODER_BASE = "https://api.pipepipe.dev/decoder"
    private const val PLAYER_URL = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
    // Public InnerTube client key used by the YouTube Kids Android application.
    private const val KIDS_API_KEY = "AIzaSyAxxQKWYcEX8jHlflLt2Qcbb-rlolzBhhk"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val CODEC_REGEX = Regex("""codecs\s*=\s*["']([^"']+)["']""")

    private val http = SharedHttpClient.withTimeouts(
        connectSeconds = 10,
        readSeconds = 15,
        callSeconds = 25
    )

    private enum class InnerTubeClient(
        val id: String,
        val diagTag: String,
        val clientName: String,
        val clientVersion: String,
        val userAgent: String,
        val headerClientName: String,
        val endpointUrl: String,
        val acceptLanguage: String,
        val includeOriginHeaders: Boolean,
        val includeWebRequestHeaders: Boolean,
        val requiresSignatureTimestamp: Boolean
    ) {
        ANDROID_KIDS(
            id = "ANDROID_KIDS",
            diagTag = "KIDS",
            clientName = "ANDROID_KIDS",
            clientVersion = "7.36.1",
            userAgent = "com.google.android.apps.youtube.kids/7.36.1 (Linux; U; Android 11) gzip",
            headerClientName = "18",
            endpointUrl = "https://www.youtube.com/youtubei/v1/player?key=$KIDS_API_KEY&prettyPrint=false",
            acceptLanguage = "pl-PL,pl;q=0.9,en-US;q=0.8,en;q=0.7",
            includeOriginHeaders = true,
            includeWebRequestHeaders = false,
            requiresSignatureTimestamp = false
        ),
        VISIONOS(
            id = "VISIONOS",
            diagTag = "VISIONOS",
            clientName = "VISIONOS",
            clientVersion = "1.02",
            userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 " +
                "(KHTML, like Gecko) Version/26.0 Safari/605.1.15",
            headerClientName = "101",
            endpointUrl = PLAYER_URL,
            acceptLanguage = "en-US,en;q=0.9",
            includeOriginHeaders = true,
            includeWebRequestHeaders = false,
            requiresSignatureTimestamp = false
        ),
        ANDROID_VR(
            id = "ANDROID_VR",
            diagTag = "ANDROID_VR",
            clientName = "ANDROID_VR",
            clientVersion = "1.65.10",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 " +
                "(Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            headerClientName = "28",
            endpointUrl = PLAYER_URL,
            acceptLanguage = "en-US,en;q=0.9",
            includeOriginHeaders = false,
            includeWebRequestHeaders = false,
            requiresSignatureTimestamp = false
        ),
        TV_TIZEN(
            id = "TV_TIZEN",
            diagTag = "TV_TIZEN",
            clientName = "TVHTML5",
            clientVersion = "5.20260707",
            userAgent = "Mozilla/5.0 (SMART-TV; Linux; Tizen 2.4.0) AppleWebKit/538.1 " +
                "(KHTML, like Gecko) Version/2.4.0 TV Safari/538.1",
            headerClientName = "7",
            endpointUrl = PLAYER_URL,
            acceptLanguage = "en-US,en;q=0.9",
            includeOriginHeaders = true,
            includeWebRequestHeaders = true,
            requiresSignatureTimestamp = true
        );

        fun buildClientContext(): JSONObject = JSONObject().apply {
            put("clientName", clientName)
            put("clientVersion", clientVersion)
            put("hl", "en")
            put("gl", "US")
            when (this@InnerTubeClient) {
                ANDROID_KIDS -> {
                    put("androidSdkVersion", 30)
                    put("osName", "Android")
                    put("osVersion", "11")
                    put("platform", "MOBILE")
                }
                VISIONOS -> {
                    put("osName", "visionOS")
                    put("osVersion", "26.5.23O471")
                    put("deviceMake", "Apple")
                    put("deviceModel", "RealityDevice17,1")
                }
                ANDROID_VR -> {
                    put("androidSdkVersion", 32)
                    put("osName", "Android")
                    put("osVersion", "12L")
                    put("deviceMake", "Oculus")
                    put("deviceModel", "Quest 3")
                    put("buildId", "SQ3A.220605.009.A1")
                    put("packageName", "com.google.android.apps.youtube.vr.oculus")
                }
                TV_TIZEN -> {
                    put("osName", "Tizen")
                    put("osVersion", "2.4.0")
                    put("deviceMake", "Samsung")
                    put("deviceModel", "SmartTV")
                }
            }
        }
    }

    data class Resolved(
        val streams: List<YouTubePlayableStream>,
        val audioTracks: List<YouTubeAudioTrack>,
        val title: String,
        val uploader: String,
        val thumbnailUrl: String?,
        val duration: String,
        val viewCount: String,
        val description: String,
        val uploaderUrl: String?,
        val sourceClient: String
    )

    private data class RawFormat(
        val url: String,
        val mimeType: String,
        /** `formats` entries are muxed MP4/WebM files with audio and video in one URL. */
        val isMuxed: Boolean,
        val height: Int,
        val width: Int,
        val bitrate: Long,
        val fps: Int,
        val itag: Int,
        val codec: String?,
        val audioChannels: Int,
        val initStart: Int,
        val initEnd: Int,
        val indexStart: Int,
        val indexEnd: Int,
        val approxDurationMs: Long,
        val audioTrackId: String? = null,
        val audioTrackName: String? = null,
        val isOriginalAudio: Boolean = false,
        val isDefaultAudio: Boolean = false,
        val isAutoDubbedAudio: Boolean = false
    )

    private data class DecoderIdentity(val playerId: String, val signatureTimestamp: Int)

    suspend fun resolve(
        videoUrl: String,
        tryKids: Boolean = true,
        tryVisionOs: Boolean = true,
        tryAndroidVr: Boolean = true
    ): Resolved? {
        val videoId = YouTubeUrlParser.extractVideoId(videoUrl) ?: run {
            PlaybackDiagnostics.record("TV_TIZEN", "Cannot parse YouTube video ID")
            return null
        }

        val ladder = buildList {
            if (tryKids) add(InnerTubeClient.ANDROID_KIDS)
            if (tryVisionOs) add(InnerTubeClient.VISIONOS)
            if (tryAndroidVr) add(InnerTubeClient.ANDROID_VR)
            add(InnerTubeClient.TV_TIZEN)
        }
        val firstClient = ladder.first()
        PlaybackDiagnostics.record(
            firstClient.diagTag,
            "Resolver started; trying ${ladder.joinToString(" -> ") { it.id }}; video=$videoId"
        )

        var decoderIdentity: DecoderIdentity? = null
        var decoderLookupFailed = false

        fun getDecoderIdentity(diagTag: String): DecoderIdentity? {
            if (decoderIdentity == null && !decoderLookupFailed) {
                decoderIdentity = runCatching { loadDecoderIdentity() }
                    .onFailure {
                        PlaybackDiagnostics.recordError(diagTag, "Player transform decoder lookup failed", it)
                    }
                    .getOrNull()
                if (decoderIdentity == null) decoderLookupFailed = true
                PlaybackDiagnostics.record(
                    diagTag,
                    decoderIdentity?.let {
                        "Decoder identity loaded; player=${it.playerId}; sts=${it.signatureTimestamp}"
                    } ?: "Player transform decoder unavailable"
                )
            }
            return decoderIdentity
        }

        for (client in ladder) {
            val resolved = try {
                resolveWithClient(
                    client = client,
                    videoId = videoId,
                    decoderProvider = { getDecoderIdentity(client.diagTag) }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "${client.id} resolution failed: ${error.javaClass.simpleName}: ${error.message}")
                PlaybackDiagnostics.recordError(client.id, "${client.id} resolver threw an exception", error)
                null
            }
            if (resolved != null) return resolved
        }

        return null
    }

    private suspend fun resolveWithClient(
        client: InnerTubeClient,
        videoId: String,
        decoderProvider: () -> DecoderIdentity?
    ): Resolved? {
        val signatureTimestamp = if (client.requiresSignatureTimestamp) {
            val identity = decoderProvider()
            if (identity == null) {
                PlaybackDiagnostics.record(
                    client.diagTag,
                    "PipePipe decoder identity unavailable; cannot form ${client.id} request"
                )
                return null
            }
            identity.signatureTimestamp
        } else {
            null
        }

        val player = runCatching { requestPlayer(client, videoId, signatureTimestamp) }
            .onFailure { PlaybackDiagnostics.recordError(client.diagTag, "${client.id} player request failed", it) }
            .getOrNull()
            ?: run {
                PlaybackDiagnostics.record(client.diagTag, "${client.id} returned no player response")
                return null
            }

        val playerAnsweredAtMs = SystemClock.elapsedRealtime()
        val playability = player.optJSONObject("playabilityStatus")
        val status = playability?.optString("status").orEmpty()
        val reason = playability?.optString("reason").orEmpty()
        val streamingData = player.optJSONObject("streamingData")
        val progressiveFormats = streamingData?.optJSONArray("formats")
        val adaptiveFormats = streamingData?.optJSONArray("adaptiveFormats")

        val rawJsonFormats: List<Pair<JSONObject, Boolean>> = buildList {
            progressiveFormats?.let { array ->
                for (index in 0 until array.length()) array.optJSONObject(index)?.let { add(it to true) }
            }
            adaptiveFormats?.let { array ->
                for (index in 0 until array.length()) array.optJSONObject(index)?.let { add(it to false) }
            }
        }

        val hasMuxedVideo = rawJsonFormats.any { (format, isProgressive) ->
            isProgressive && format.optString("mimeType").startsWith("video/") &&
                format.optInt("height", 0) > 0 && hasFormatUrl(format)
        }
        val hasAdaptiveVideo = rawJsonFormats.any { (format, isProgressive) ->
            !isProgressive && format.optString("mimeType").startsWith("video/") &&
                format.optInt("height", 0) > 0 && hasFormatUrl(format)
        }
        val hasAdaptiveAudio = rawJsonFormats.any { (format, isProgressive) ->
            !isProgressive && format.optString("mimeType").startsWith("audio/") && hasFormatUrl(format)
        }

        PlaybackDiagnostics.record(
            client.diagTag,
            "${client.id} playabilityStatus=$status; adaptive=${adaptiveFormats?.length() ?: 0}; " +
                "progressive=${progressiveFormats?.length() ?: 0}; adaptiveVideo=$hasAdaptiveVideo; " +
                "adaptiveAudio=$hasAdaptiveAudio; muxed=$hasMuxedVideo; reason=${reason.take(220)}"
        )

        if (status != "OK" || (!hasMuxedVideo && !(hasAdaptiveVideo && hasAdaptiveAudio))) {
            if (status != "OK") {
                Log.w(TAG, "${client.id} refused $videoId: $status $reason")
            }
            return null
        }

        val signatures = rawJsonFormats.mapNotNull { (format, _) ->
            val cipherText = format.optString("signatureCipher").ifBlank { format.optString("cipher") }
            YouTubeUrlParser.parseQuery(cipherText)["s"]?.takeIf { it.isNotBlank() }
        }.distinct()

        val decodedSignatures = if (signatures.isNotEmpty()) {
            PlaybackDiagnostics.record(
                client.id,
                "Encrypted signature values=${signatures.size}; requesting signature decode"
            )
            val decoder = decoderProvider()
            val decoded = if (decoder != null) decodeValues(decoder.playerId, "sig", signatures) else emptyMap()
            PlaybackDiagnostics.record(client.id, "Decoded signatures=${decoded.size}/${signatures.size}")
            decoded
        } else {
            emptyMap()
        }

        val preliminary = rawJsonFormats.mapNotNull { (format, isProgressive) ->
            parseRawFormat(format, isProgressive, decodedSignatures)
        }
        if (preliminary.isEmpty()) {
            PlaybackDiagnostics.record(client.id, "No progressive or adaptive formats survived URL/signature parsing")
            return null
        }
        PlaybackDiagnostics.record(client.id, "Formats with resolved URL/signature=${preliminary.size}")

        val nValues = preliminary.mapNotNull { YouTubeUrlParser.extractRawN(it.url) }.distinct()
        val decodedN = if (nValues.isNotEmpty()) {
            PlaybackDiagnostics.record(client.id, "n parameter values=${nValues.size}; requesting n decode")
            val decoder = decoderProvider()
            val decoded = if (decoder != null) decodeValues(decoder.playerId, "n", nValues) else emptyMap()
            PlaybackDiagnostics.record(client.id, "Decoded n values=${decoded.size}/${nValues.size}")
            decoded
        } else {
            emptyMap()
        }

        val undecodedNCount = preliminary.count { format ->
            val n = YouTubeUrlParser.extractRawN(format.url)
            n != null && decodedN[n].isNullOrBlank()
        }
        if (undecodedNCount > 0) {
            PlaybackDiagnostics.record(
                client.id,
                "Could not transform n for $undecodedNCount format(s); keeping original URLs as last-resort candidates"
            )
        }

        val playable = preliminary.map { format ->
            val n = YouTubeUrlParser.extractRawN(format.url)
            val replacement = n?.let { decodedN[it] }
            if (n != null && !replacement.isNullOrBlank()) {
                format.copy(url = YouTubeUrlParser.replaceN(format.url, replacement))
            } else {
                if (n != null) {
                    Log.w(TAG, "Keeping original n parameter for a ${client.id} format as a last resort")
                }
                format
            }
        }

        val muxed = playable.filter { it.isMuxed }
        val videos = playable.filter { it.mimeType.startsWith("video/") && !it.isMuxed }
        val audios = playable.filter { it.mimeType.startsWith("audio/") }
        if (muxed.isEmpty() && (videos.isEmpty() || audios.isEmpty())) {
            Log.w(TAG, "${client.id} returned no complete stream: muxed=${muxed.size}, video=${videos.size}, audio=${audios.size}")
            PlaybackDiagnostics.record(
                client.id,
                "No complete stream: muxed=${muxed.size}, adaptiveVideo=${videos.size}, adaptiveAudio=${audios.size}"
            )
            return null
        }

        val details = player.optJSONObject("videoDetails") ?: JSONObject()
        val durationSeconds = details.optString("lengthSeconds").toLongOrNull() ?: -1L
        val (streams, menuAudioTracks) = buildPlayableStreams(client, muxed, videos, audios, durationSeconds)
        if (streams.isEmpty()) {
            PlaybackDiagnostics.record(client.id, "Could not build any playable streams")
            return null
        }

        Log.i(
            TAG,
            "${client.id} formats: ${muxed.size} muxed, ${videos.size} video-only, ${audios.size} audio-only; " +
                "playable=${streams.size}; first=" +
                streams.take(5).joinToString { "${it.label}/${it.mimeType}/audio=${it.audioMimeType}" }
        )
        PlaybackDiagnostics.record(
            client.id,
            "Built ${streams.size} playable streams; first=" +
                streams.take(8).joinToString { "${it.label}/${it.mimeType}/${it.audioMimeType}" }
        )

        waitForStartAd(
            adPlacements = player.optJSONArray("adPlacements"),
            elapsedSincePlayerResponseMs = (SystemClock.elapsedRealtime() - playerAnsweredAtMs).coerceAtLeast(0L),
            clientLabel = client.id
        )

        val thumbnails = details.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val thumbnail = thumbnails?.let { values ->
            (values.length() - 1 downTo 0).firstNotNullOfOrNull { index ->
                values.optJSONObject(index)?.optString("url")?.takeIf { it.startsWith("http") }
            }
        }
        val channelId = details.optString("channelId").takeIf { it.isNotBlank() }
        val rawViews = details.optString("viewCount").toLongOrNull()

        return Resolved(
            streams = streams,
            audioTracks = menuAudioTracks,
            title = details.optString("title").ifBlank { "Film YouTube" },
            uploader = details.optString("author").ifBlank { "Nieznany kanał" },
            thumbnailUrl = thumbnail,
            duration = formatDuration(durationSeconds),
            viewCount = rawViews?.let { "Wyświetlenia: $it" } ?: "Wyświetlenia: —",
            description = details.optString("shortDescription"),
            uploaderUrl = channelId?.let { "https://www.youtube.com/channel/$it" },
            sourceClient = client.id
        ).also {
            Log.i(TAG, "${client.id} resolved $videoId with ${streams.size} playable qualities")
        }
    }

    private fun hasFormatUrl(format: JSONObject): Boolean =
        format.optString("url").startsWith("http") ||
            format.optString("signatureCipher").isNotBlank() ||
            format.optString("cipher").isNotBlank()

    private fun parseRawFormat(
        format: JSONObject,
        isProgressive: Boolean,
        decodedSignatures: Map<String, String>
    ): RawFormat? {
        val cipherText = format.optString("signatureCipher").ifBlank { format.optString("cipher") }
        val cipher = YouTubeUrlParser.parseQuery(cipherText)
        val encrypted = cipher["s"]
        val cipherUrl = cipher["url"]
        val streamUrl = when {
            !cipherUrl.isNullOrBlank() && !encrypted.isNullOrBlank() -> {
                val signature = decodedSignatures[encrypted]
                if (signature != null) {
                    val paramName = cipher["sp"].takeUnless { it.isNullOrBlank() } ?: "signature"
                    YouTubeUrlParser.appendQueryParameter(cipherUrl, paramName, signature)
                } else {
                    format.optString("url").takeIf { it.startsWith("http") }
                }
            }
            !cipherUrl.isNullOrBlank() -> cipherUrl
            else -> format.optString("url").takeIf { it.startsWith("http") }
        } ?: return null

        val fullMime = format.optString("mimeType")
        val mime = fullMime.substringBefore(';').trim()
        if (!mime.startsWith("video/") && !mime.startsWith("audio/")) return null

        val codecList = CODEC_REGEX.find(fullMime)?.groupValues?.getOrNull(1).orEmpty()
        val codec = codecList.substringBefore(',').trim().takeIf { it.isNotBlank() }
        val width = format.optInt("width", 0)
        val height = format.optInt("height", 0)
        if (mime.startsWith("video/") && (width <= 0 || height <= 0)) return null

        val init = format.optJSONObject("initRange")
        val indexRange = format.optJSONObject("indexRange")
        val audioTrackObj = format.optJSONObject("audioTrack")
        val audioTrackId = audioTrackObj?.optString("id")?.takeIf { it.isNotBlank() }
        val audioTrackName = audioTrackObj?.optString("displayName")?.takeIf { it.isNotBlank() }
        val xtags = format.optString("xtags")
        val isAutoDubbed = audioTrackObj?.optBoolean("isAutoDubbed", false) == true ||
            audioTrackName?.contains("auto-dubbed", ignoreCase = true) == true ||
            audioTrackName?.contains("dubbed", ignoreCase = true) == true ||
            xtags.contains("dubbed", ignoreCase = true)
        val isDefaultAudio = audioTrackObj?.optBoolean("audioIsDefault", false) == true
        val isOriginalAudio = !isAutoDubbed && (
            audioTrackName?.contains("original", ignoreCase = true) == true ||
                xtags.contains("acont=original", ignoreCase = true) ||
                audioTrackId?.endsWith(".4") == true
            )
        return RawFormat(
            url = streamUrl,
            mimeType = mime,
            isMuxed = isProgressive && mime.startsWith("video/"),
            height = height,
            width = width,
            bitrate = format.optLong("averageBitrate", format.optLong("bitrate", 0L)),
            fps = format.optInt("fps", 0),
            itag = format.optInt("itag", -1),
            codec = codec,
            audioChannels = format.optInt("audioChannels", if (mime.startsWith("audio/")) 2 else 0),
            initStart = init?.optString("start")?.toIntOrNull() ?: -1,
            initEnd = init?.optString("end")?.toIntOrNull() ?: -1,
            indexStart = indexRange?.optString("start")?.toIntOrNull() ?: -1,
            indexEnd = indexRange?.optString("end")?.toIntOrNull() ?: -1,
            approxDurationMs = format.optString("approxDurationMs").toLongOrNull() ?: -1L,
            audioTrackId = audioTrackId,
            audioTrackName = audioTrackName,
            isOriginalAudio = isOriginalAudio,
            isDefaultAudio = isDefaultAudio,
            isAutoDubbedAudio = isAutoDubbed
        )
    }

    private fun buildPlayableStreams(
        client: InnerTubeClient,
        muxed: List<RawFormat>,
        videos: List<RawFormat>,
        audios: List<RawFormat>,
        durationSeconds: Long
    ): Pair<List<YouTubePlayableStream>, List<YouTubeAudioTrack>> {
        fun codecRank(codec: String?): Int {
            val value = codec.orEmpty().lowercase()
            return when {
                value.startsWith("avc1") -> 0
                value.startsWith("vp09") -> 1
                value.startsWith("vp8") -> 2
                value.startsWith("hev1") || value.startsWith("hvc1") -> 3
                value.startsWith("av01") -> 4
                else -> 5
            }
        }

        fun manifest(format: RawFormat, isAudio: Boolean): String? =
            ProgressiveDashManifest.create(
                format.url,
                ProgressiveDashManifest.Input(
                    itag = format.itag,
                    isAudio = isAudio,
                    containerMimeType = format.mimeType,
                    codec = format.codec,
                    bitrate = format.bitrate.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                    width = format.width,
                    height = format.height,
                    fps = format.fps,
                    audioChannels = format.audioChannels,
                    initStart = format.initStart,
                    initEnd = format.initEnd,
                    indexStart = format.indexStart,
                    indexEnd = format.indexEnd,
                    approxDurationMs = format.approxDurationMs
                ),
                durationSecondsFallback = durationSeconds
            )

        val formatOrder = compareBy<RawFormat>(
            { codecRank(it.codec) },
            { if (it.mimeType.contains("mp4", ignoreCase = true)) 0 else 1 },
            { -it.height }
        )

        val muxedStreams = muxed.sortedWith(formatOrder).map { format ->
            YouTubePlayableStream(
                label = formatYouTubeQualityLabel(format.height, format.fps.takeIf { it > 0 }),
                url = format.url,
                mimeType = format.mimeType,
                maxVideoHeight = format.height,
                requestUserAgent = client.userAgent,
                includeWebRequestHeaders = client.includeWebRequestHeaders,
                codecString = format.codec
            )
        }

        val allAudioTracks = audios.mapIndexed { index, audio ->
            val trackId = audio.audioTrackId?.takeIf { it.isNotBlank() }
                ?: audio.audioTrackName?.takeIf { it.isNotBlank() }
                ?: "default"
            val trackLabel = YouTubeAudioTrackSelector.buildLabel(
                displayName = audio.audioTrackName,
                locale = null,
                trackTypeName = null,
                isOriginal = audio.isOriginalAudio,
                isAutoDubbed = audio.isAutoDubbedAudio,
                fallbackIndex = index + 1
            )
            YouTubeAudioTrack(
                id = trackId,
                label = trackLabel,
                url = audio.url,
                mimeType = audio.mimeType,
                bitrate = audio.bitrate,
                isOriginal = audio.isOriginalAudio,
                isDefault = audio.isDefaultAudio,
                isAutoDubbed = audio.isAutoDubbedAudio,
                dashManifest = manifest(audio, isAudio = true)
            )
        }
        val menuAudioTracks = YouTubeAudioTrackSelector.deduplicateForMenu(allAudioTracks)

        val adaptiveStreams = videos.sortedWith(formatOrder).mapNotNull { video ->
            val isWebm = video.mimeType.contains("webm", ignoreCase = true)
            val chosenAudio = YouTubeAudioTrackSelector.selectPreferred(allAudioTracks, preferWebm = isWebm)
                ?: return@mapNotNull null
            val videoMpd = manifest(video, isAudio = false)
            YouTubePlayableStream(
                label = formatYouTubeQualityLabel(video.height, video.fps.takeIf { it > 0 }),
                url = video.url,
                mimeType = video.mimeType,
                maxVideoHeight = video.height,
                isAdaptive = true,
                audioUrl = chosenAudio.url,
                audioMimeType = chosenAudio.mimeType,
                requestUserAgent = client.userAgent,
                includeWebRequestHeaders = client.includeWebRequestHeaders,
                videoDashManifest = videoMpd,
                audioDashManifest = chosenAudio.dashManifest,
                codecString = video.codec,
                audioTrackId = chosenAudio.id,
                audioTrackLabel = chosenAudio.label
            )
        }.distinctBy { "${it.maxVideoHeight}|${it.mimeType}|${it.audioUrl}" }

        val multiDashVideoInputs = videos.map { video ->
            ProgressiveDashManifest.RepresentationInput(
                url = video.url,
                itag = video.itag,
                isAudio = false,
                containerMimeType = video.mimeType,
                codec = video.codec,
                bitrate = video.bitrate.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                width = video.width,
                height = video.height,
                fps = video.fps,
                initStart = video.initStart,
                initEnd = video.initEnd,
                indexStart = video.indexStart,
                indexEnd = video.indexEnd,
                approxDurationMs = video.approxDurationMs
            )
        }
        val multiDashAudioInputs = audios.mapIndexed { index, audio ->
            val trackId = audio.audioTrackId?.takeIf { it.isNotBlank() }
                ?: audio.audioTrackName?.takeIf { it.isNotBlank() }
                ?: "default"
            val trackLabel = YouTubeAudioTrackSelector.buildLabel(
                displayName = audio.audioTrackName,
                locale = null,
                trackTypeName = null,
                isOriginal = audio.isOriginalAudio,
                isAutoDubbed = audio.isAutoDubbedAudio,
                fallbackIndex = index + 1
            )
            val langCode = audio.audioTrackId?.substringBefore('.')
                ?.takeIf { it.length in 2..8 && it.all { c -> c.isLetter() || c == '-' } }
            val role = when {
                audio.isAutoDubbedAudio -> "dub"
                audio.isOriginalAudio || audio.isDefaultAudio -> "main"
                else -> "alternate"
            }
            ProgressiveDashManifest.RepresentationInput(
                url = audio.url,
                itag = audio.itag,
                isAudio = true,
                containerMimeType = audio.mimeType,
                codec = audio.codec,
                bitrate = audio.bitrate.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                audioChannels = audio.audioChannels.takeIf { it > 0 } ?: 2,
                initStart = audio.initStart,
                initEnd = audio.initEnd,
                indexStart = audio.indexStart,
                indexEnd = audio.indexEnd,
                approxDurationMs = audio.approxDurationMs,
                languageCode = langCode,
                trackLabel = trackLabel,
                trackGroupKey = trackId,
                role = role
            )
        }
        val multiDashManifest = ProgressiveDashManifest.createMultiRepresentation(
            videoInputs = multiDashVideoInputs,
            audioInputs = multiDashAudioInputs,
            durationSecondsFallback = durationSeconds
        )
        val multiDashStream = if (multiDashManifest != null && videos.isNotEmpty()) {
            PlaybackDiagnostics.record(
                client.id,
                "Built ${client.id} multi-representation DASH MPD (${multiDashManifest.length} chars; " +
                    "videos=${videos.size}; audios=${audios.size})"
            )
            listOf(
                YouTubePlayableStream(
                    label = "Auto (DASH)",
                    url = videos.first().url,
                    mimeType = "application/dash+xml",
                    maxVideoHeight = null,
                    isAdaptive = true,
                    requestUserAgent = client.userAgent,
                    includeWebRequestHeaders = client.includeWebRequestHeaders,
                    videoDashManifest = multiDashManifest
                )
            )
        } else {
            emptyList()
        }

        val fallbackList = (muxedStreams + adaptiveStreams)
            .distinctBy { "${it.maxVideoHeight}|${it.mimeType}|${it.url}|${it.audioUrl.orEmpty()}" }
            .sortedWith(
                compareBy<YouTubePlayableStream>(
                    { it.isAdaptive },
                    { codecRank(it.codecString) },
                    { if (it.mimeType?.contains("mp4", ignoreCase = true) == true) 0 else 1 },
                    { -(it.maxVideoHeight ?: 0) }
                )
            )
        val streams = multiDashStream + fallbackList
        return streams to menuAudioTracks
    }

    private fun requestPlayer(
        client: InnerTubeClient,
        videoId: String,
        signatureTimestamp: Int?
    ): JSONObject? {
        val payload = JSONObject()
            .put("context", JSONObject().put("client", client.buildClientContext()))
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)

        if (signatureTimestamp != null) {
            val contentPlayback = JSONObject()
                .put("signatureTimestamp", signatureTimestamp)
                .put("referer", "https://www.youtube.com/watch?v=$videoId")
                .put("vis", 0)
                .put("splay", false)
                .put("lactMilliseconds", "-1")
                .put("html5Preference", "HTML5_PREF_WANTS")
            payload.put("playbackContext", JSONObject().put("contentPlaybackContext", contentPlayback))
        }

        val requestBuilder = Request.Builder()
            .url(client.endpointUrl)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("User-Agent", client.userAgent)
            .header("Content-Type", "application/json")
            .header("X-Goog-Api-Format-Version", "1")
            .header("X-YouTube-Client-Name", client.headerClientName)
            .header("X-YouTube-Client-Version", client.clientVersion)
            .header("Accept", "application/json")
            .header("Accept-Language", client.acceptLanguage)
            .header("Cache-Control", "no-cache")

        if (client.includeOriginHeaders) {
            requestBuilder
                .header("X-Origin", "https://www.youtube.com")
                .header("Referer", "https://www.youtube.com/")
        }

        http.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                PlaybackDiagnostics.record(client.diagTag, "${client.id} player endpoint HTTP ${response.code}")
                return null
            }
            return JSONObject(response.body?.string().orEmpty())
        }
    }

    private fun loadDecoderIdentity(): DecoderIdentity? {
        val request = Request.Builder()
            .url("$DECODER_BASE/latest-player")
            .header("User-Agent", "PipePipe/4.9.0")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val json = JSONObject(response.body?.string().orEmpty())
            val playerId = json.optString("player").takeIf { it.isNotBlank() } ?: return null
            val sts = json.optInt("signatureTimestamp").takeIf { it > 0 } ?: return null
            return DecoderIdentity(playerId, sts)
        }
    }

    private fun decodeValues(playerId: String, type: String, values: List<String>): Map<String, String> {
        val unique = values.distinct().filter { it.isNotBlank() }
        if (unique.isEmpty()) return emptyMap()
        val joined = unique.joinToString(",") { YouTubeUrlParser.encode(it) }
        val request = Request.Builder()
            .url("$DECODER_BASE/decode?player=$playerId&$type=$joined")
            .header("User-Agent", "PipePipe/4.9.0")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyMap()
            val root = JSONObject(response.body?.string().orEmpty())
            val data = root.optJSONArray("responses")?.optJSONObject(0)?.optJSONObject("data")
                ?: return emptyMap()
            return buildMap {
                unique.forEach { original ->
                    data.optString(original).takeIf { it.isNotBlank() }?.let { put(original, it) }
                }
            }
        }
    }

    private suspend fun waitForStartAd(
        adPlacements: JSONArray?,
        elapsedSincePlayerResponseMs: Long,
        clientLabel: String
    ) {
        val skipOffsets = (0 until (adPlacements?.length() ?: 0)).mapNotNull { index ->
            val renderer = adPlacements?.optJSONObject(index)?.optJSONObject("adPlacementRenderer")
                ?: return@mapNotNull null
            val kind = renderer.optJSONObject("config")?.optJSONObject("adPlacementConfig")
                ?.optString("kind")
            if (kind != "AD_PLACEMENT_KIND_START") return@mapNotNull null
            renderer.optJSONObject("renderer")?.optJSONObject("instreamVideoAdRenderer")
                ?.optString("skipOffsetMilliseconds")?.toLongOrNull()
                ?.let { (it * 0.8).toLong() }
                ?: 8_000L
        }
        val targetWaitMs = skipOffsets.maxOrNull()?.coerceAtMost(8_000L) ?: 0L
        val waitMs = (targetWaitMs - elapsedSincePlayerResponseMs).coerceAtLeast(0L)
        if (waitMs > 0) {
            Log.i(TAG, "Waiting ${waitMs}ms for start ad before opening $clientLabel stream")
            delay(waitMs)
        }
    }

    private fun formatDuration(totalSeconds: Long): String {
        if (totalSeconds < 0L) return "Czas nieznany"
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
        else "%d:%02d".format(minutes, seconds)
    }
}
