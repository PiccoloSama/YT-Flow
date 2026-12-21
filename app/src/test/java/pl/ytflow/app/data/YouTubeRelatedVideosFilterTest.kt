package pl.ytflow.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeRelatedVideosFilterTest {

    private fun video(id: String, url: String = "https://www.youtube.com/watch?v=$id", title: String = "Video $id") =
        YouTubeSearchResult(
            title = title,
            url = url,
            uploader = "Channel",
            duration = "5:00",
            views = "100",
            thumbnailUrl = null
        )

    @Test
    fun filtersOutCurrentVideoAndDeduplicatesAcrossUrlForms() {
        val currentUrl = "https://youtu.be/FPhOvUOoWwk?si=abc"
        val candidates = listOf(
            video("FPhOvUOoWwk", url = "https://www.youtube.com/watch?v=FPhOvUOoWwk"),
            video("dQw4w9WgXcQ", url = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"),
            video("dQw4w9WgXcQ", url = "https://youtu.be/dQw4w9WgXcQ"),
            video("9bZkp7q19f0", url = "https://m.youtube.com/watch?v=9bZkp7q19f0&t=12"),
            video("blankTitle", title = "")
        )

        val cleaned = YouTubeRelatedVideosFilter.filterAndDeduplicate(currentUrl, candidates, maxItems = 10)
        assertEquals(2, cleaned.size)
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", cleaned[0].url)
        assertEquals("https://m.youtube.com/watch?v=9bZkp7q19f0&t=12", cleaned[1].url)
    }

    @Test
    fun autoplaySkipsRecentlyPlayedAndFallsBackWhenAllPlayed() {
        val current = "https://www.youtube.com/watch?v=AAAAAAAAAAA"
        val v1 = video("BBBBBBBBBBB")
        val v2 = video("CCCCCCCCCCC")

        val pick1 = YouTubeRelatedVideosFilter.selectNextAutoplayVideo(
            currentVideoUrl = current,
            relatedVideos = listOf(v1, v2),
            recentlyPlayedKeys = setOf("AAAAAAAAAAA", "BBBBBBBBBBB")
        )
        assertEquals(v2, pick1)

        val pickFallback = YouTubeRelatedVideosFilter.selectNextAutoplayVideo(
            currentVideoUrl = current,
            relatedVideos = listOf(v1, v2),
            recentlyPlayedKeys = setOf("AAAAAAAAAAA", "BBBBBBBBBBB", "CCCCCCCCCCC")
        )
        assertEquals(v1, pickFallback)

        assertNull(
            YouTubeRelatedVideosFilter.selectNextAutoplayVideo(
                currentVideoUrl = current,
                relatedVideos = listOf(video("AAAAAAAAAAA")),
                recentlyPlayedKeys = emptySet()
            )
        )
    }
}
