package pl.ytflow.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.util.Locale

class YouTubeAudioTrackSelectorTest {

    @Test
    fun prefersOriginalTrackOverHigherBitrateAutoDub() {
        val autoDub = YouTubeAudioTrack(
            id = "pl.3",
            label = "Polish (auto-dubbed)",
            url = "https://example.com/audio-dub",
            mimeType = "audio/mp4",
            bitrate = 256_000L,
            isOriginal = false,
            isDefault = false,
            isAutoDubbed = true
        )
        val original = YouTubeAudioTrack(
            id = "en.4",
            label = "English original",
            url = "https://example.com/audio-orig",
            mimeType = "audio/mp4",
            bitrate = 128_000L,
            isOriginal = true,
            isDefault = true,
            isAutoDubbed = false
        )

        val chosen = YouTubeAudioTrackSelector.selectPreferred(listOf(autoDub, original), preferWebm = false)
        assertNotNull(chosen)
        assertEquals("en.4", chosen!!.id)
    }

    @Test
    fun deduplicatesBitrateVariantsAndSortsOriginalFirst() {
        val tracks = listOf(
            YouTubeAudioTrack("pl.3", "Polski (dubbing AI)", "https://example.com/pl-low", "audio/mp4", 64_000L, isAutoDubbed = true),
            YouTubeAudioTrack("pl.3", "Polski (dubbing AI)", "https://example.com/pl-high", "audio/mp4", 128_000L, isAutoDubbed = true),
            YouTubeAudioTrack("en.4", "English original", "https://example.com/en-webm", "audio/webm", 160_000L, isOriginal = true),
            YouTubeAudioTrack("en.4", "English original", "https://example.com/en-mp4", "audio/mp4", 128_000L, isOriginal = true)
        )

        val menu = YouTubeAudioTrackSelector.deduplicateForMenu(tracks)
        assertEquals(2, menu.size)
        assertEquals("en.4", menu[0].id)
        assertEquals("https://example.com/en-mp4", menu[0].url)
        assertEquals("pl.3", menu[1].id)
        assertEquals("https://example.com/pl-high", menu[1].url)
    }

    @Test
    fun buildsReadableLabelsForOriginalAndAutoDubbedTracks() {
        assertEquals(
            "English original",
            YouTubeAudioTrackSelector.buildLabel("English original", Locale.ENGLISH, "ORIGINAL", isOriginal = true, isAutoDubbed = false)
        )
        assertEquals(
            "Angielski (oryginalna)",
            YouTubeAudioTrackSelector.buildLabel("Angielski", Locale.ENGLISH, "ORIGINAL", isOriginal = true, isAutoDubbed = false)
        )
        assertEquals(
            "Polski (dubbing AI)",
            YouTubeAudioTrackSelector.buildLabel("Polski", Locale("pl", "PL"), "DUBBED", isOriginal = false, isAutoDubbed = true)
        )
    }
}
