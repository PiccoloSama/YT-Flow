package pl.ytflow.app.data

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressiveDashManifestTest {

    private fun sampleVideoInput(
        approxDurationMs: Long = 125_500L,
        initStart: Int = 0,
        initEnd: Int = 740,
        indexStart: Int = 741,
        indexEnd: Int = 1280
    ) = ProgressiveDashManifest.Input(
        itag = 137,
        isAudio = false,
        containerMimeType = "video/mp4",
        codec = "avc1.640028",
        bitrate = 4_200_000,
        width = 1920,
        height = 1080,
        fps = 30,
        audioChannels = 0,
        initStart = initStart,
        initEnd = initEnd,
        indexStart = indexStart,
        indexEnd = indexEnd,
        approxDurationMs = approxDurationMs
    )

    @Test
    fun createsValidVideoDashManifestWithByteRanges() {
        val mpd = ProgressiveDashManifest.create(
            url = "https://rr1---sn.googlevideo.com/videoplayback?id=test&itag=137",
            input = sampleVideoInput(),
            durationSecondsFallback = -1L
        )
        assertNotNull(mpd)
        val xml = mpd!!
        assertTrue(xml.contains("mediaPresentationDuration=\"PT125.500S\""))
        assertTrue(xml.contains("mimeType=\"video/mp4\""))
        assertTrue(xml.contains("codecs=\"avc1.640028\""))
        assertTrue(xml.contains("width=\"1920\""))
        assertTrue(xml.contains("height=\"1080\""))
        assertTrue(xml.contains("frameRate=\"30\""))
        assertTrue(xml.contains("indexRange=\"741-1280\""))
        assertTrue(xml.contains("range=\"0-740\""))
        assertTrue(xml.contains("&amp;itag=137"))
    }

    @Test
    fun createsValidAudioDashManifestWithChannelConfigurationAndFallbackDuration() {
        val audioInput = ProgressiveDashManifest.Input(
            itag = 140,
            isAudio = true,
            containerMimeType = "audio/mp4",
            codec = "mp4a.40.2",
            bitrate = 128_000,
            width = 0,
            height = 0,
            fps = 0,
            audioChannels = 2,
            initStart = 0,
            initEnd = 631,
            indexStart = 632,
            indexEnd = 920,
            approxDurationMs = -1L
        )
        val mpd = ProgressiveDashManifest.create(
            url = "https://rr1---sn.googlevideo.com/videoplayback?itag=140",
            input = audioInput,
            durationSecondsFallback = 90L
        )
        assertNotNull(mpd)
        val xml = mpd!!
        assertTrue(xml.contains("mediaPresentationDuration=\"PT90.000S\""))
        assertTrue(xml.contains("AudioChannelConfiguration"))
        assertTrue(xml.contains("value=\"2\""))
    }

    @Test
    fun returnsNullWhenByteRangesOrDurationAreInvalid() {
        assertNull(
            ProgressiveDashManifest.create(
                url = "https://example.com/v",
                input = sampleVideoInput(approxDurationMs = -1L),
                durationSecondsFallback = -1L
            )
        )
        assertNull(
            ProgressiveDashManifest.create(
                url = "https://example.com/v",
                input = sampleVideoInput(initStart = 500, initEnd = 100),
                durationSecondsFallback = 60L
            )
        )
        assertNull(
            ProgressiveDashManifest.create(
                url = "https://example.com/v",
                input = sampleVideoInput(indexStart = -1, indexEnd = 100),
                durationSecondsFallback = 60L
            )
        )
    }

    @Test
    fun createsMultiRepresentationManifestWithSeparateCodecGroupsAndMultiAudio() {
        val videos = listOf(
            ProgressiveDashManifest.RepresentationInput(
                url = "https://rr1.googlevideo.com/videoplayback?itag=401",
                itag = 401,
                isAudio = false,
                containerMimeType = "video/mp4",
                codec = "av01.0.12M.08",
                bitrate = 12_000_000,
                width = 3840,
                height = 2160,
                fps = 30,
                initStart = 0,
                initEnd = 700,
                indexStart = 701,
                indexEnd = 2000,
                approxDurationMs = 1_682_000L
            ),
            ProgressiveDashManifest.RepresentationInput(
                url = "https://rr1.googlevideo.com/videoplayback?itag=313",
                itag = 313,
                isAudio = false,
                containerMimeType = "video/webm",
                codec = "vp09.00.50.08",
                bitrate = 15_000_000,
                width = 3840,
                height = 2160,
                fps = 30,
                initStart = 0,
                initEnd = 220,
                indexStart = 221,
                indexEnd = 1800,
                approxDurationMs = 1_682_000L
            ),
            ProgressiveDashManifest.RepresentationInput(
                url = "https://rr1.googlevideo.com/videoplayback?itag=137",
                itag = 137,
                isAudio = false,
                containerMimeType = "video/mp4",
                codec = "avc1.640028",
                bitrate = 4_200_000,
                width = 1920,
                height = 1080,
                fps = 30,
                initStart = 0,
                initEnd = 740,
                indexStart = 741,
                indexEnd = 1400,
                approxDurationMs = 1_682_000L
            )
        )
        val audios = listOf(
            ProgressiveDashManifest.RepresentationInput(
                url = "https://rr1.googlevideo.com/videoplayback?itag=140&lang=en",
                itag = 140,
                isAudio = true,
                containerMimeType = "audio/mp4",
                codec = "mp4a.40.2",
                bitrate = 128_000,
                audioChannels = 2,
                initStart = 0,
                initEnd = 631,
                indexStart = 632,
                indexEnd = 1100,
                approxDurationMs = 1_682_000L,
                languageCode = "en",
                trackLabel = "Angielski (dubbing AI)",
                trackGroupKey = "en.3",
                role = "dub"
            ),
            ProgressiveDashManifest.RepresentationInput(
                url = "https://rr1.googlevideo.com/videoplayback?itag=140&lang=pl",
                itag = 140,
                isAudio = true,
                containerMimeType = "audio/mp4",
                codec = "mp4a.40.2",
                bitrate = 128_000,
                audioChannels = 2,
                initStart = 0,
                initEnd = 631,
                indexStart = 632,
                indexEnd = 1100,
                approxDurationMs = 1_682_000L,
                languageCode = "pl",
                trackLabel = "Polski (oryginalna)",
                trackGroupKey = "pl.4",
                role = "main"
            )
        )

        val mpd = ProgressiveDashManifest.createMultiRepresentation(videos, audios, durationSecondsFallback = 1682L)
        assertNotNull(mpd)
        val xml = mpd!!
        assertTrue(xml.contains("contentType=\"video\""))
        assertTrue(xml.contains("contentType=\"audio\""))
        assertTrue(xml.contains("height=\"2160\""))
        assertTrue(xml.contains("codecs=\"vp09.00.50.08\""))
        assertTrue(xml.contains("codecs=\"avc1.640028\""))
        assertTrue(xml.contains("codecs=\"av01.0.12M.08\""))
        assertTrue(xml.contains("lang=\"pl\""))
        assertTrue(xml.contains("<Label>Polski (oryginalna)</Label>"))
        assertTrue(xml.contains("value=\"dub\""))

        // Hardware-friendly codecs (H.264, VP9) must appear ahead of AV1, and main audio ahead of dub.
        assertTrue(xml.indexOf("avc1.640028") < xml.indexOf("vp09.00.50.08"))
        assertTrue(xml.indexOf("vp09.00.50.08") < xml.indexOf("av01.0.12M.08"))
        assertTrue(xml.indexOf("Polski (oryginalna)") < xml.indexOf("Angielski (dubbing AI)"))
    }

    @Test
    fun multiRepresentationManifestReturnsNullWhenMissingValidAudioOrVideo() {
        val invalidVideo = ProgressiveDashManifest.RepresentationInput(
            url = "https://example.com/v",
            itag = 137,
            isAudio = false,
            containerMimeType = "video/mp4",
            codec = "avc1.640028",
            bitrate = 4_000_000,
            width = 1920,
            height = 1080,
            initStart = -1,
            initEnd = -1,
            indexStart = -1,
            indexEnd = -1
        )
        assertNull(
            ProgressiveDashManifest.createMultiRepresentation(
                videoInputs = listOf(invalidVideo),
                audioInputs = emptyList(),
                durationSecondsFallback = 120L
            )
        )
    }
}
