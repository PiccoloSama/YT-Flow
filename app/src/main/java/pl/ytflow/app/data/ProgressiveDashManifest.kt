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
 * Builds the same single-representation DASH manifest used by Flow for YouTube
 * adaptive Googlevideo URLs. The byte ranges are essential: Media3 requests the
 * initialization and sidx ranges instead of downloading a throttled whole file.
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
