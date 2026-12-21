package pl.ytflow.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeQualityLabelTest {

    @Test
    fun canonicalHeightNormalizesCinematicAndCroppedEncodes() {
        assertEquals(2160, canonicalYouTubeQualityHeight(2024))
        assertEquals(1440, canonicalYouTubeQualityHeight(1384))
        assertEquals(1080, canonicalYouTubeQualityHeight(1080))
        assertEquals(720, canonicalYouTubeQualityHeight(718))
    }

    @Test
    fun canonicalHeightPreservesNonStandardOrInvalidHeights() {
        assertEquals(0, canonicalYouTubeQualityHeight(0))
        assertEquals(-1, canonicalYouTubeQualityHeight(-1))
        assertEquals(900, canonicalYouTubeQualityHeight(900))
    }

    @Test
    fun formatQualityLabelIncludesCategoryAndOptionalFrameRate() {
        assertEquals("2160p (4K) · 60 kl./s", formatYouTubeQualityLabel(2024, 60))
        assertEquals("1440p (2K)", formatYouTubeQualityLabel(1440))
        assertEquals("1080p (HD) · 30 kl./s", formatYouTubeQualityLabel(1080, 30))
        assertEquals("480p", formatYouTubeQualityLabel(480, null))
        assertEquals("Nieznana jakość", formatYouTubeQualityLabel(0))
    }

    @Test
    fun formatResolutionTextNormalizesValidResolutionStrings() {
        assertEquals("1080p (HD)", formatYouTubeResolutionText("1080p60"))
        assertEquals("720p (HD)", formatYouTubeResolutionText("720 p"))
        assertEquals("Auto", formatYouTubeResolutionText("Auto"))
    }
}
