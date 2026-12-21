package pl.ytflow.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeUrlParserTest {

    @Test
    fun extractsVideoIdFromAllSupportedYouTubeUrls() {
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://m.youtube.com/watch?list=PL123&v=dQw4w9WgXcQ&t=42"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://youtu.be/dQw4w9WgXcQ?si=abc"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://www.youtube.com/embed/dQw4w9WgXcQ?autoplay=1"))
        assertEquals("dQw4w9WgXcQ", YouTubeUrlParser.extractVideoId("https://www.youtube.com/live/dQw4w9WgXcQ"))
    }

    @Test
    fun rejectsInvalidOrNonYouTubeUrls() {
        assertNull(YouTubeUrlParser.extractVideoId(""))
        assertNull(YouTubeUrlParser.extractVideoId("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertNull(YouTubeUrlParser.extractVideoId("https://www.youtube.com/watch?v=short"))
        assertNull(YouTubeUrlParser.extractVideoId("not a url"))
    }

    @Test
    fun parsesQueryAndReplacesNParameterSafely() {
        val parsed = YouTubeUrlParser.parseQuery("s=abc%3D1&sp=sig&url=https%3A%2F%2Fexample.com")
        assertEquals("abc=1", parsed["s"])
        assertEquals("sig", parsed["sp"])
        assertEquals("https://example.com", parsed["url"])

        val streamUrl = "https://rr1.googlevideo.com/videoplayback?expire=1&n=old%2Bval&itag=18"
        assertEquals("old+val", YouTubeUrlParser.extractRawN(streamUrl))
        assertEquals(
            "https://rr1.googlevideo.com/videoplayback?expire=1&n=newVal&itag=18",
            YouTubeUrlParser.replaceN(streamUrl, "newVal")
        )
        assertEquals(
            "https://rr1.googlevideo.com/videoplayback?itag=18&sig=xyz",
            YouTubeUrlParser.appendQueryParameter("https://rr1.googlevideo.com/videoplayback?itag=18", "sig", "xyz")
        )
    }

    @Test
    fun extractsCanonicalWatchUrlFromSharedTextSnippets() {
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            YouTubeUrlParser.extractVideoUrlFromText("Zobacz ten film: https://youtu.be/dQw4w9WgXcQ?si=xyz123!")
        )
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            YouTubeUrlParser.extractVideoUrlFromText("youtube.com/shorts/dQw4w9WgXcQ.")
        )
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            YouTubeUrlParser.extractVideoUrlFromText("https://m.youtube.com/watch?v=dQw4w9WgXcQ&t=12s")
        )
        assertNull(YouTubeUrlParser.extractVideoUrlFromText("Cześć, bez żadnego linku YouTube"))
        assertNull(YouTubeUrlParser.extractVideoUrlFromText("https://example.com/watch?v=dQw4w9WgXcQ"))
    }
}
