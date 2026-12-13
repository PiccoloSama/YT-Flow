package pl.ytflow.app.data

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * InnerTube fallback used only after NewPipe fails. Made-for-Kids videos are first
 * requested through ANDROID_KIDS (client 18); if that client refuses the video,
 * the resolver falls back to Flow's TV_TIZEN route. Adaptive formats are converted
 * to DASH manifests for Media3.
 */
internal object TizenFallbackStreamResolver {
    private const val TAG = "YTFlowInnerTubeFallback"
    private const val DECODER_BASE = "https://api.pipepipe.dev/decoder"
    private const val PLAYER_URL = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
    private const val KIDS_CLIENT_VERSION = "7.36.1"
    // Public InnerTube client key used by the YouTube Kids Android application.
    private const val KIDS_API_KEY = "AIzaSyAxxQKWYcEX8jHlflLt2Qcbb-rlolzBhhk"
    private const val KIDS_USER_AGENT =
        "com.google.android.apps.youtube.kids/7.36.1 (Linux; U; Android 11) gzip"
    private const val TV_CLIENT_VERSION = "5.20260707"
    private const val TV_USER_AGENT =
        "Mozilla/5.0 (SMART-TV; Linux; Tizen 2.4.0) AppleWebKit/538.1 " +
            "(KHTML, like Gecko) Version/2.4.0 TV Safari/538.1"

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    data class Resolved(
        val streams: List<YouTubePlayableStream>,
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
        val approxDurationMs: Long
    )

    fun resolve(videoUrl: String): Resolved? {
        val videoId = extractVideoId(videoUrl) ?: run {
            PlaybackDiagnostics.record("TIZEN", "Cannot parse YouTube video ID")
            return null
        }
        PlaybackDiagnostics.record("KIDS", "Resolver started; trying ANDROID_KIDS before TV_TIZEN; video=$videoId")
        var activeClient = "ANDROID_KIDS"
        var decoderIdentity: DecoderIdentity? = null
        return try {
            // Client 18 is specifically intended for YouTube Kids content. In community
            // testing it returned adaptive streams for Made-for-Kids videos rejected by
            // VISIONOS / ANDROID_VR. It is intentionally attempted before TV_TIZEN because
            // the latter may be challenged with LOGIN_REQUIRED on some networks.
            val kidsPlayer = runCatching { loadAndroidKidsPlayer(videoId) }
                .onFailure { PlaybackDiagnostics.recordError("KIDS", "ANDROID_KIDS request failed", it) }
                .getOrNull()
            val kidsStatus = kidsPlayer?.optJSONObject("playabilityStatus")?.optString("status").orEmpty()
            val kidsAdaptiveFormats = kidsPlayer?.optJSONObject("streamingData")
                ?.optJSONArray("adaptiveFormats")
            val kidsFormatsCount = kidsAdaptiveFormats?.length() ?: 0
            val kidsHasVideo = (0 until kidsFormatsCount).any { index ->
                kidsAdaptiveFormats?.optJSONObject(index)?.optString("mimeType")?.startsWith("video/") == true
            }
            val kidsHasAudio = (0 until kidsFormatsCount).any { index ->
                kidsAdaptiveFormats?.optJSONObject(index)?.optString("mimeType")?.startsWith("audio/") == true
            }
            if (kidsPlayer != null) {
                val kidsReason = kidsPlayer.optJSONObject("playabilityStatus")
                    ?.optString("reason")?.takeIf { it.isNotBlank() }.orEmpty()
                PlaybackDiagnostics.record(
                    "KIDS",
                    "ANDROID_KIDS playabilityStatus=$kidsStatus; adaptiveFormats=$kidsFormatsCount; " +
                        "video=$kidsHasVideo; audio=$kidsHasAudio; reason=${kidsReason.take(250)}"
                )
            } else {
                PlaybackDiagnostics.record("KIDS", "ANDROID_KIDS returned no player response")
            }

            val player: JSONObject
            if (kidsPlayer != null && kidsStatus == "OK" && kidsFormatsCount > 0 && kidsHasVideo && kidsHasAudio) {
                activeClient = "ANDROID_KIDS"
                player = kidsPlayer
                PlaybackDiagnostics.record("KIDS", "Using ANDROID_KIDS adaptive formats; count=$kidsFormatsCount")
            } else {
                activeClient = "TIZEN"
                PlaybackDiagnostics.record("TIZEN", "ANDROID_KIDS did not provide streams; trying TV_TIZEN")
                decoderIdentity = runCatching { loadDecoderIdentity() }
                    .onFailure { PlaybackDiagnostics.recordError("TIZEN", "PipePipe decoder identity request failed", it) }
                    .getOrNull()
                if (decoderIdentity == null) {
                    PlaybackDiagnostics.record("TIZEN", "PipePipe decoder identity unavailable; cannot form TV_TIZEN request")
                    return null
                }
                PlaybackDiagnostics.record(
                    "TIZEN",
                    "Decoder identity loaded; player=${decoderIdentity!!.playerId}; sts=${decoderIdentity!!.signatureTimestamp}"
                )
                player = loadTizenPlayer(videoId, decoderIdentity!!.signatureTimestamp) ?: run {
                    PlaybackDiagnostics.record("TIZEN", "TV_TIZEN player endpoint returned no JSON response")
                    return null
                }
                val tizenStatus = player.optJSONObject("playabilityStatus")?.optString("status").orEmpty()
                if (tizenStatus != "OK") {
                    val reason = player.optJSONObject("playabilityStatus")
                        ?.optString("reason")?.takeIf { it.isNotBlank() }
                    Log.w(TAG, "TV_TIZEN refused $videoId: $tizenStatus ${reason.orEmpty()}")
                    PlaybackDiagnostics.record("TIZEN", "YouTube playabilityStatus=$tizenStatus; reason=${reason.orEmpty().take(250)}")
                    return null
                }
                PlaybackDiagnostics.record("TIZEN", "TV_TIZEN playabilityStatus=OK")
            }

            fun getDecoderIdentity(): DecoderIdentity? {
                if (decoderIdentity == null) {
                    decoderIdentity = runCatching { loadDecoderIdentity() }
                        .onFailure { PlaybackDiagnostics.recordError(activeClient, "Player transform decoder lookup failed", it) }
                        .getOrNull()
                    PlaybackDiagnostics.record(
                        activeClient,
                        if (decoderIdentity == null) "Player transform decoder unavailable" else "Player transform decoder loaded"
                    )
                }
                return decoderIdentity
            }

            val playerAnsweredAtMs = SystemClock.elapsedRealtime()
            val streamingData = player.optJSONObject("streamingData") ?: run {
                PlaybackDiagnostics.record(activeClient, "$activeClient response has no streamingData object")
                return null
            }
            // Use adaptiveFormats for the Kids and Tizen clients. The DASH manifest below
            // needs the initRange and indexRange values returned with these tracks.
            val rawFormats = streamingData.optJSONArray("adaptiveFormats") ?: run {
                PlaybackDiagnostics.record(activeClient, "$activeClient response has no adaptiveFormats")
                return null
            }
            if (rawFormats.length() == 0) {
                PlaybackDiagnostics.record(activeClient, "$activeClient adaptiveFormats is empty")
                return null
            }
            PlaybackDiagnostics.record(activeClient, "$activeClient returned ${rawFormats.length()} adaptive formats")

            val cipherEntries = (0 until rawFormats.length()).mapNotNull { index ->
                val format = rawFormats.optJSONObject(index) ?: return@mapNotNull null
                val cipherText = format.optString("signatureCipher")
                    .ifBlank { format.optString("cipher") }
                val params = parseQuery(cipherText)
                params["s"]?.takeIf { it.isNotBlank() }?.let { it to params }
            }
            val signatures = cipherEntries.map { it.first }.distinct()
            PlaybackDiagnostics.record(activeClient, "Encrypted signature values=${signatures.size}; requesting signature decode")
            val signatureDecoder = if (signatures.isNotEmpty()) getDecoderIdentity() else decoderIdentity
            val decodedSignatures = if (signatures.isNotEmpty() && signatureDecoder != null) {
                decodeValues(signatureDecoder.playerId, "sig", signatures)
            } else emptyMap()
            PlaybackDiagnostics.record(activeClient, "Decoded signatures=${decodedSignatures.size}/${signatures.size}")

            val preliminary = (0 until rawFormats.length()).mapNotNull { index ->
                val format = rawFormats.optJSONObject(index) ?: return@mapNotNull null
                val cipherText = format.optString("signatureCipher")
                    .ifBlank { format.optString("cipher") }
                val cipher = parseQuery(cipherText)
                val encrypted = cipher["s"]
                // Prefer the cipher URL when present, as Flow does. A direct `url` field
                // can coexist with cipher metadata but must not cause us to skip signing.
                val cipherUrl = cipher["url"]
                val streamUrl = when {
                    !cipherUrl.isNullOrBlank() && !encrypted.isNullOrBlank() -> {
                        val signature = decodedSignatures[encrypted]
                        if (signature != null) {
                            val parameterName = cipher["sp"].takeUnless { it.isNullOrBlank() } ?: "signature"
                            appendQueryParameter(cipherUrl, parameterName, signature)
                        } else {
                            format.optString("url").takeIf { it.startsWith("http") }
                        }
                    }
                    !cipherUrl.isNullOrBlank() -> cipherUrl
                    else -> format.optString("url").takeIf { it.startsWith("http") }
                } ?: return@mapNotNull null
                val resolvedUrl = streamUrl ?: return@mapNotNull null
                val fullMime = format.optString("mimeType")
                val mime = fullMime.substringBefore(';').trim()
                if (!mime.startsWith("video/") && !mime.startsWith("audio/")) return@mapNotNull null
                val codec = Regex("""codecs\s*=\s*[\"']([^\"']+)[\"']""")
                    .find(fullMime)?.groupValues?.getOrNull(1)?.substringBefore(',')?.trim()
                val width = format.optInt("width", 0)
                val height = format.optInt("height", 0)
                if (mime.startsWith("video/") && (width <= 0 || height <= 0)) return@mapNotNull null
                val init = format.optJSONObject("initRange")
                val indexRange = format.optJSONObject("indexRange")
                RawFormat(
                    url = resolvedUrl,
                    mimeType = mime,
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
                    approxDurationMs = format.optString("approxDurationMs").toLongOrNull() ?: -1L
                )
            }
            if (preliminary.isEmpty()) {
                PlaybackDiagnostics.record(activeClient, "No adaptive formats survived URL/signature parsing")
                return null
            }
            PlaybackDiagnostics.record(activeClient, "Formats with resolved URL/signature=${preliminary.size}")

            val nValues = preliminary.mapNotNull { rawN(it.url) }.distinct()
            PlaybackDiagnostics.record(activeClient, "n parameter values=${nValues.size}; requesting n decode")
            val nDecoder = if (nValues.isNotEmpty()) getDecoderIdentity() else decoderIdentity
            val decodedN = if (nValues.isNotEmpty() && nDecoder != null) {
                decodeValues(nDecoder.playerId, "n", nValues)
            } else emptyMap()
            PlaybackDiagnostics.record(activeClient, "Decoded n values=${decodedN.size}/${nValues.size}")
            val playable = preliminary.mapNotNull { format ->
                val n = rawN(format.url)
                if (n == null) format else {
                    val replacement = decodedN[n] ?: run {
                        Log.w(TAG, "Could not decode n parameter for a $activeClient format")
                        return@mapNotNull null
                    }
                    format.copy(url = replaceN(format.url, replacement))
                }
            }

            val videos = playable.filter { it.mimeType.startsWith("video/") }
            val audios = playable.filter { it.mimeType.startsWith("audio/") }
            // Flow's Tizen resolver deliberately requires separate adaptive video and audio tracks.
            // A response without both is not considered playable.
            if (videos.isEmpty() || audios.isEmpty()) {
                Log.w(TAG, "TV_TIZEN returned incomplete adaptive formats: video=${videos.size}, audio=${audios.size}")
                PlaybackDiagnostics.record(activeClient, "Incomplete adaptive formats: video=${videos.size}, audio=${audios.size}")
                return null
            }
            PlaybackDiagnostics.record(activeClient, "Decoded formats ready: video=${videos.size}, audio=${audios.size}")
            val details = player.optJSONObject("videoDetails") ?: JSONObject()
            val durationSeconds = details.optString("lengthSeconds").toLongOrNull() ?: -1L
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
            val streams = videos
                .sortedWith(compareBy<RawFormat>({ codecRank(it.codec) }, { if (it.mimeType.contains("mp4", true)) 0 else 1 }, { -it.height }))
                .mapNotNull { video ->
                    val isWebm = video.mimeType.contains("webm", ignoreCase = true)
                    val audio = audios
                        .filter { it.mimeType.contains(if (isWebm) "webm" else "mp4", ignoreCase = true) }
                        .maxByOrNull { it.bitrate }
                        ?: audios.maxByOrNull { it.bitrate }
                        ?: return@mapNotNull null
                    val videoMpd = manifest(video, isAudio = false)
                    val audioMpd = manifest(audio, isAudio = true)
                    Log.i(TAG, "$activeClient itag=${video.itag}/${audio.itag} codec=${video.codec} " +
                        "ranges(video=${video.initStart}-${video.initEnd};${video.indexStart}-${video.indexEnd}, " +
                        "audio=${audio.initStart}-${audio.initEnd};${audio.indexStart}-${audio.indexEnd}) " +
                        "dash(video=${videoMpd != null}, audio=${audioMpd != null})")
                    YouTubePlayableStream(
                        label = formatYouTubeQualityLabel(video.height, video.fps.takeIf { it > 0 }),
                        url = video.url,
                        mimeType = video.mimeType,
                        maxVideoHeight = video.height,
                        audioUrl = audio.url,
                        audioMimeType = audio.mimeType,
                        // Flow uses the TV_TIZEN User-Agent for the InnerTube player request,
                        // but its Media3 Googlevideo requests use the platform data-source UA.
                        videoDashManifest = videoMpd,
                        audioDashManifest = audioMpd,
                        codecString = video.codec
                    )
                }
                .distinctBy { "${it.maxVideoHeight}|${it.mimeType}|${it.audioUrl}" }
                .sortedWith(compareBy<YouTubePlayableStream>({ codecRank(it.codecString) }, { if (it.mimeType?.contains("mp4", ignoreCase = true) == true) 0 else 1 }, { -(it.maxVideoHeight ?: 0) }))

            Log.i(
                TAG,
                "$activeClient adaptive formats: ${videos.size} video, ${audios.size} audio; " +
                    "playable=${streams.size}; first=" + streams.take(5).joinToString { "${it.label}/${it.mimeType}/audio=${it.audioMimeType}" }
            )
            if (streams.isEmpty()) {
                PlaybackDiagnostics.record(activeClient, "Could not pair video and audio formats into playable streams")
                return null
            }
            PlaybackDiagnostics.record(activeClient, "Built ${streams.size} playable stream pairs; first=${streams.take(8).joinToString { it.label + "/" + it.mimeType + "/" + it.audioMimeType }}")
            waitForStartAd(
                player.optJSONArray("adPlacements"),
                elapsedSincePlayerResponseMs = (SystemClock.elapsedRealtime() - playerAnsweredAtMs).coerceAtLeast(0L),
                clientLabel = activeClient
            )
            val thumbnails = details.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            val thumbnail = thumbnails?.let { values ->
                (values.length() - 1 downTo 0).firstNotNullOfOrNull { i ->
                    values.optJSONObject(i)?.optString("url")?.takeIf { it.startsWith("http") }
                }
            }
            val channelId = details.optString("channelId").takeIf { it.isNotBlank() }
            val rawViews = details.optString("viewCount").toLongOrNull()
            Resolved(
                streams = streams,
                title = details.optString("title").ifBlank { "Film YouTube" },
                uploader = details.optString("author").ifBlank { "Nieznany kanał" },
                thumbnailUrl = thumbnail,
                duration = formatDuration(details.optString("lengthSeconds").toLongOrNull() ?: -1L),
                viewCount = rawViews?.let { "Wyświetlenia: $it" } ?: "Wyświetlenia: —",
                description = details.optString("shortDescription"),
                uploaderUrl = channelId?.let { "https://www.youtube.com/channel/$it" },
                sourceClient = activeClient
            ).also {
                Log.i(TAG, "$activeClient resolved $videoId with ${streams.size} playable qualities")
            }
        } catch (error: Exception) {
            Log.w(TAG, "$activeClient resolution failed: ${error.javaClass.simpleName}: ${error.message}")
            PlaybackDiagnostics.recordError(activeClient, "$activeClient resolver threw an exception", error)
            null
        }
    }

    private data class DecoderIdentity(val playerId: String, val signatureTimestamp: Int)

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

    private fun loadAndroidKidsPlayer(videoId: String): JSONObject? {
        val client = JSONObject()
            .put("clientName", "ANDROID_KIDS")
            .put("clientVersion", KIDS_CLIENT_VERSION)
            .put("androidSdkVersion", 30)
            .put("osName", "Android")
            .put("osVersion", "11")
            .put("platform", "MOBILE")
            .put("hl", "en")
            .put("gl", "US")
        val body = JSONObject()
            .put("context", JSONObject().put("client", client))
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
            .toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?key=$KIDS_API_KEY&prettyPrint=false")
            .post(body)
            .header("User-Agent", KIDS_USER_AGENT)
            .header("Content-Type", "application/json")
            .header("X-YouTube-Client-Name", "18")
            .header("X-YouTube-Client-Version", KIDS_CLIENT_VERSION)
            .header("X-Goog-Api-Format-Version", "1")
            .header("X-Origin", "https://www.youtube.com")
            .header("Referer", "https://www.youtube.com/")
            .header("Accept", "application/json")
            .header("Accept-Language", "pl-PL,pl;q=0.9,en-US;q=0.8,en;q=0.7")
            .header("Cache-Control", "no-cache")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                PlaybackDiagnostics.record("KIDS", "ANDROID_KIDS player endpoint HTTP ${response.code}")
                return null
            }
            return JSONObject(response.body?.string().orEmpty())
        }
    }

    private fun loadTizenPlayer(videoId: String, signatureTimestamp: Int): JSONObject? {
        val client = JSONObject()
            .put("clientName", "TVHTML5")
            .put("clientVersion", TV_CLIENT_VERSION)
            .put("hl", "en")
            .put("gl", "US")
            .put("osName", "Tizen")
            .put("osVersion", "2.4.0")
            .put("deviceMake", "Samsung")
            .put("deviceModel", "SmartTV")
        val contentPlayback = JSONObject()
            .put("signatureTimestamp", signatureTimestamp)
            .put("referer", "https://www.youtube.com/watch?v=$videoId")
            .put("vis", 0)
            .put("splay", false)
            .put("lactMilliseconds", "-1")
            .put("html5Preference", "HTML5_PREF_WANTS")
        val body = JSONObject()
            .put("context", JSONObject().put("client", client))
            .put("videoId", videoId)
            .put("playbackContext", JSONObject().put("contentPlaybackContext", contentPlayback))
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
            .toString()
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(PLAYER_URL)
            .post(body)
            .header("User-Agent", TV_USER_AGENT)
            .header("Content-Type", "application/json")
            .header("X-Goog-Api-Format-Version", "1")
            .header("X-YouTube-Client-Name", "7")
            .header("X-YouTube-Client-Version", TV_CLIENT_VERSION)
            .header("X-Origin", "https://www.youtube.com")
            .header("Referer", "https://www.youtube.com/")
            .header("Accept", "application/json")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Cache-Control", "no-cache")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.w(TAG, "TV_TIZEN player endpoint HTTP ${response.code}")
                return null
            }
            return JSONObject(response.body?.string().orEmpty())
        }
    }

    private fun decodeValues(playerId: String, type: String, values: List<String>): Map<String, String> {
        val unique = values.distinct().filter { it.isNotBlank() }
        if (unique.isEmpty()) return emptyMap()
        val joined = unique.joinToString(",") { encode(it) }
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

    private fun parseQuery(value: String): Map<String, String> = buildMap {
        if (value.isBlank()) return@buildMap
        value.split('&').forEach { pair ->
            val separator = pair.indexOf('=')
            if (separator <= 0) return@forEach
            val key = decode(pair.substring(0, separator))
            val item = decode(pair.substring(separator + 1))
            put(key, item)
        }
    }

    private fun appendQueryParameter(url: String, name: String, value: String): String {
        val separator = if (url.contains('?')) '&' else '?'
        return "$url$separator${encode(name)}=${encode(value)}"
    }

    private fun rawN(url: String): String? {
        val raw = Regex("(?:[?&])n=([^&]+)").find(url)?.groupValues?.getOrNull(1) ?: return null
        return decode(raw)
    }

    private fun replaceN(url: String, value: String): String =
        url.replace(Regex("([?&])n=[^&]+")) { match -> "${match.groupValues[1]}n=${encode(value)}" }

    private fun waitForStartAd(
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
            Thread.sleep(waitMs)
        }
    }

    private fun extractVideoId(url: String): String? {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
        val id = when {
            host == "youtu.be" -> uri.lastPathSegment
            host == "youtube.com" || host.endsWith(".youtube.com") -> {
                uri.getQueryParameter("v") ?: run {
                    val segments = uri.pathSegments
                    val marker = segments.indexOfFirst { it in setOf("shorts", "embed", "live", "v") }
                    if (marker >= 0) segments.getOrNull(marker + 1) else null
                }
            }
            else -> null
        }
        return id?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
    private fun decode(value: String): String = URLDecoder.decode(value, Charsets.UTF_8.name())

    private fun formatDuration(totalSeconds: Long): String {
        if (totalSeconds < 0L) return "Czas nieznany"
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
        else "%d:%02d".format(minutes, seconds)
    }
}
