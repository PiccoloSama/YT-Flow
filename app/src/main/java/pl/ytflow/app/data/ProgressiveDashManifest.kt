package pl.ytflow.app.data

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.StringWriter
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/**
 * Builds local DASH MPD manifests for YouTube adaptive Googlevideo URLs.
 * Supports both single-representation manifests (legacy merged fallback) and
 * full multi-representation manifests (all video resolutions/codecs + all audio
 * tracks in one AdaptationSet-grouped MPD so Media3 can switch qualities and
 * languages seamlessly via TrackSelection without recreating the MediaItem).
 */
internal object ProgressiveDashManifest {
    data class Input(
        val itag: Int,
        val isAudio: Boolean,
        val containerMimeType: String?,
        val codec: String?,
        val bitrate: Int,
        val width: Int,
        val height: Int,
        val fps: Int,
        val audioChannels: Int,
        val initStart: Int,
        val initEnd: Int,
        val indexStart: Int,
        val indexEnd: Int,
        val approxDurationMs: Long
    )

    data class RepresentationInput(
        val url: String,
        val itag: Int,
        val isAudio: Boolean,
        val containerMimeType: String?,
        val codec: String?,
        val bitrate: Int,
        val width: Int = 0,
        val height: Int = 0,
        val fps: Int = 0,
        val audioChannels: Int = 0,
        val initStart: Int,
        val initEnd: Int,
        val indexStart: Int,
        val indexEnd: Int,
        val approxDurationMs: Long = -1L,
        val languageCode: String? = null,
        val trackLabel: String? = null,
        val trackGroupKey: String? = null,
        val role: String = "main"
    )

    /** Lower rank = preferred hardware-friendly video codec (H.264 / VP9 before AV1). */
    fun codecPriorityRank(codec: String?): Int {
        val value = codec.orEmpty().lowercase(Locale.ROOT)
        return when {
            value.startsWith("avc1") || value.startsWith("avc3") -> 0
            value.startsWith("vp09") || value.startsWith("vp9") -> 1
            value.startsWith("vp8") || value.startsWith("vp08") -> 2
            value.startsWith("hev1") || value.startsWith("hvc1") -> 3
            value.startsWith("av01") -> 4
            else -> 5
        }
    }

    fun codecFamily(codec: String?): String {
        val value = codec.orEmpty().lowercase(Locale.ROOT)
        return when {
            value.startsWith("avc1") || value.startsWith("avc3") -> "avc"
            value.startsWith("vp09") || value.startsWith("vp9") -> "vp9"
            value.startsWith("vp8") || value.startsWith("vp08") -> "vp8"
            value.startsWith("hev1") || value.startsWith("hvc1") -> "hevc"
            value.startsWith("av01") -> "av1"
            else -> "other"
        }
    }

    fun create(url: String, input: Input, durationSecondsFallback: Long): String? {
        val durationMs = when {
            input.approxDurationMs != -1L -> input.approxDurationMs
            durationSecondsFallback > 0L -> durationSecondsFallback * 1000L
            else -> return null
        }
        val mimeType = input.containerMimeType?.takeIf { it.isNotBlank() } ?: return null
        val codec = input.codec?.takeIf { it.isNotBlank() } ?: return null
        if (input.itag <= 0 || input.bitrate <= 0) return null
        if (!input.isAudio && input.width <= 0 && input.height <= 0) return null
        if (input.isAudio && input.audioChannels <= 0) return null
        if (input.indexStart < 0 || input.indexEnd < 0 || input.initStart < 0 || input.initEnd < 0) return null
        if (input.indexEnd < input.indexStart || input.initEnd < input.initStart) return null

        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
        val mpd = document.child(document, "MPD") {
            setAttribute("xmlns:xsi", "http://www.w3.org/2001/XMLSchema-instance")
            setAttribute("xmlns", "urn:mpeg:DASH:schema:MPD:2011")
            setAttribute("xsi:schemaLocation", "urn:mpeg:DASH:schema:MPD:2011 DASH-MPD.xsd")
            setAttribute("minBufferTime", "PT1.500S")
            setAttribute("profiles", "urn:mpeg:dash:profile:full:2011")
            setAttribute("type", "static")
            setAttribute("mediaPresentationDuration", String.format(Locale.ENGLISH, "PT%.3fS", durationMs / 1000.0))
        }
        val period = document.child(mpd, "Period")
        val adaptationSet = document.child(period, "AdaptationSet") {
            setAttribute("id", "0")
            setAttribute("mimeType", mimeType)
            setAttribute("subsegmentAlignment", "true")
        }
        document.child(adaptationSet, "Role") {
            setAttribute("schemeIdUri", "urn:mpeg:DASH:role:2011")
            setAttribute("value", "main")
        }
        val representation = document.child(adaptationSet, "Representation") {
            setAttribute("id", input.itag.toString())
            setAttribute("codecs", codec)
            setAttribute("startWithSAP", "1")
            setAttribute("maxPlayoutRate", "1")
            setAttribute("bandwidth", input.bitrate.toString())
            if (!input.isAudio) {
                setAttribute("width", input.width.toString())
                setAttribute("height", input.height.toString())
                if (input.fps > 0) setAttribute("frameRate", input.fps.toString())
            }
        }
        if (input.isAudio) {
            document.child(representation, "AudioChannelConfiguration") {
                setAttribute("schemeIdUri", "urn:mpeg:dash:23003:3:audio_channel_configuration:2011")
                setAttribute("value", input.audioChannels.toString())
            }
        }
        document.child(representation, "BaseURL") { textContent = url }
        val segmentBase = document.child(representation, "SegmentBase") {
            setAttribute("indexRange", "${input.indexStart}-${input.indexEnd}")
        }
        document.child(segmentBase, "Initialization") {
            setAttribute("range", "${input.initStart}-${input.initEnd}")
        }
        return document.serialize()
    }

    /**
     * Builds one complete multi-representation static DASH MPD containing separate
     * AdaptationSets per video (mimeType + codec family) and per audio track/language.
     * Returns null if fewer than one valid video and one valid audio representation exist.
     */
    fun createMultiRepresentation(
        videoInputs: List<RepresentationInput>,
        audioInputs: List<RepresentationInput>,
        durationSecondsFallback: Long
    ): String? {
        data class ValidatedRep(
            val input: RepresentationInput,
            val mimeType: String,
            val codec: String
        )

        fun validate(item: RepresentationInput, expectAudio: Boolean): ValidatedRep? {
            if (item.isAudio != expectAudio) return null
            if (!item.url.startsWith("http", ignoreCase = true)) return null
            val mime = item.containerMimeType?.takeIf { it.isNotBlank() } ?: return null
            val codec = item.codec?.takeIf { it.isNotBlank() } ?: return null
            if (item.itag <= 0 || item.bitrate <= 0) return null
            if (!item.isAudio && (item.width <= 0 || item.height <= 0)) return null
            if (item.isAudio && item.audioChannels <= 0) return null
            if (item.initStart < 0 || item.initEnd < item.initStart) return null
            if (item.indexStart < 0 || item.indexEnd < item.indexStart) return null
            return ValidatedRep(item, mime.lowercase(Locale.ROOT), codec)
        }

        val validVideos = videoInputs
            .mapNotNull { validate(it, expectAudio = false) }
            .distinctBy { "${it.input.itag}|${it.input.url}" }
        val validAudios = audioInputs
            .mapNotNull { validate(it, expectAudio = true) }
            .distinctBy { "${it.input.itag}|${it.input.trackGroupKey.orEmpty()}|${it.input.url}" }

        if (validVideos.isEmpty() || validAudios.isEmpty()) return null

        val durationMs = (validVideos + validAudios)
            .map { it.input.approxDurationMs }
            .firstOrNull { it > 0L }
            ?: if (durationSecondsFallback > 0L) durationSecondsFallback * 1000L else return null

        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
        val mpd = document.child(document, "MPD") {
            setAttribute("xmlns:xsi", "http://www.w3.org/2001/XMLSchema-instance")
            setAttribute("xmlns", "urn:mpeg:DASH:schema:MPD:2011")
            setAttribute("xsi:schemaLocation", "urn:mpeg:DASH:schema:MPD:2011 DASH-MPD.xsd")
            setAttribute("minBufferTime", "PT1.500S")
            setAttribute("profiles", "urn:mpeg:dash:profile:full:2011")
            setAttribute("type", "static")
            setAttribute("mediaPresentationDuration", String.format(Locale.ENGLISH, "PT%.3fS", durationMs / 1000.0))
        }
        val period = document.child(mpd, "Period")

        var nextAdaptationSetId = 0
        var nextRepOrdinal = 0

        // Group video representations by (mimeType, codecFamily) so ExoPlayer never mixes
        // incompatible codecs (e.g. avc1 and av01) inside one TrackGroup, ordered with
        // hardware-friendly codecs (H.264, VP9) ahead of AV1.
        val videoGroups = validVideos
            .groupBy { it.mimeType to codecFamily(it.codec) }
            .entries
            .sortedWith(
                compareBy(
                    { codecPriorityRank(it.value.firstOrNull()?.codec) },
                    { if (it.key.first.contains("mp4")) 0 else 1 }
                )
            )

        videoGroups.forEach { (key, reps) ->
            val (mimeType, _) = key
            val sortedReps = reps.sortedWith(
                compareByDescending<ValidatedRep> { it.input.height }
                    .thenByDescending { it.input.fps }
                    .thenByDescending { it.input.bitrate }
            )
            val adaptationSet = document.child(period, "AdaptationSet") {
                setAttribute("id", (nextAdaptationSetId++).toString())
                setAttribute("contentType", "video")
                setAttribute("mimeType", mimeType)
                setAttribute("subsegmentAlignment", "true")
            }
            document.child(adaptationSet, "Role") {
                setAttribute("schemeIdUri", "urn:mpeg:DASH:role:2011")
                setAttribute("value", "main")
            }
            sortedReps.forEach { validated ->
                val rep = validated.input
                val repId = "${rep.itag}_${nextRepOrdinal++}"
                val representation = document.child(adaptationSet, "Representation") {
                    setAttribute("id", repId)
                    setAttribute("codecs", validated.codec)
                    setAttribute("startWithSAP", "1")
                    setAttribute("maxPlayoutRate", "1")
                    setAttribute("bandwidth", rep.bitrate.toString())
                    setAttribute("width", rep.width.toString())
                    setAttribute("height", rep.height.toString())
                    if (rep.fps > 0) setAttribute("frameRate", rep.fps.toString())
                }
                document.child(representation, "BaseURL") { textContent = rep.url }
                val segmentBase = document.child(representation, "SegmentBase") {
                    setAttribute("indexRange", "${rep.indexStart}-${rep.indexEnd}")
                }
                document.child(segmentBase, "Initialization") {
                    setAttribute("range", "${rep.initStart}-${rep.initEnd}")
                }
            }
        }

        // Group audio representations by (trackGroupKey, role, mimeType) with original/main tracks first.
        fun audioRoleRank(role: String): Int = when (role.lowercase(Locale.ROOT)) {
            "main" -> 0
            "alternate" -> 1
            "description" -> 2
            "dub" -> 3
            else -> 2
        }

        val audioGroups = validAudios
            .groupBy {
                Triple(
                    it.input.trackGroupKey?.trim()?.lowercase(Locale.ROOT).orEmpty().ifBlank { "default" },
                    it.input.role.lowercase(Locale.ROOT),
                    it.mimeType
                )
            }
            .entries
            .sortedWith(
                compareBy(
                    { audioRoleRank(it.key.second) },
                    { if (it.key.third.contains("mp4")) 0 else 1 },
                    { it.value.firstOrNull()?.input?.trackLabel.orEmpty().lowercase(Locale.ROOT) }
                )
            )

        audioGroups.forEach { (key, reps) ->
            val (_, role, mimeType) = key
            val primary = reps.first().input
            val sortedReps = reps.sortedByDescending { it.input.bitrate }
            val adaptationSet = document.child(period, "AdaptationSet") {
                setAttribute("id", (nextAdaptationSetId++).toString())
                setAttribute("contentType", "audio")
                setAttribute("mimeType", mimeType)
                setAttribute("subsegmentAlignment", "true")
                primary.languageCode?.takeIf { it.isNotBlank() }?.let { setAttribute("lang", it) }
            }
            document.child(adaptationSet, "Role") {
                setAttribute("schemeIdUri", "urn:mpeg:DASH:role:2011")
                setAttribute("value", role)
            }
            primary.trackLabel?.takeIf { it.isNotBlank() }?.let { label ->
                document.child(adaptationSet, "Label") { textContent = label }
            }
            sortedReps.forEach { validated ->
                val rep = validated.input
                val repId = "${rep.itag}_${nextRepOrdinal++}"
                val representation = document.child(adaptationSet, "Representation") {
                    setAttribute("id", repId)
                    setAttribute("codecs", validated.codec)
                    setAttribute("startWithSAP", "1")
                    setAttribute("maxPlayoutRate", "1")
                    setAttribute("bandwidth", rep.bitrate.toString())
                }
                document.child(representation, "AudioChannelConfiguration") {
                    setAttribute("schemeIdUri", "urn:mpeg:dash:23003:3:audio_channel_configuration:2011")
                    setAttribute("value", rep.audioChannels.toString())
                }
                document.child(representation, "BaseURL") { textContent = rep.url }
                val segmentBase = document.child(representation, "SegmentBase") {
                    setAttribute("indexRange", "${rep.indexStart}-${rep.indexEnd}")
                }
                document.child(segmentBase, "Initialization") {
                    setAttribute("range", "${rep.initStart}-${rep.initEnd}")
                }
            }
        }

        return document.serialize()
    }

    private fun Document.child(parent: org.w3c.dom.Node, name: String, configure: Element.() -> Unit = {}): Element =
        createElement(name).also { it.configure() }.also { parent.appendChild(it) }

    private fun Document.serialize(): String {
        val transformer = TransformerFactory.newInstance().newTransformer()
        transformer.setOutputProperty(OutputKeys.VERSION, "1.0")
        transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        transformer.setOutputProperty(OutputKeys.STANDALONE, "no")
        return StringWriter().also {
            transformer.transform(DOMSource(this), StreamResult(it))
        }.toString()
    }
}
