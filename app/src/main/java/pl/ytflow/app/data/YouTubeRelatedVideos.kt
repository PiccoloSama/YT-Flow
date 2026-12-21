package pl.ytflow.app.data

/**
 * Pure-JVM helpers for cleaning up related videos ("Up next") returned alongside
 * playback metadata and selecting the next video for autoplay without bouncing
 * immediately back to recently watched videos.
 */
internal object YouTubeRelatedVideosFilter {
    private const val DEFAULT_MAX_ITEMS = 16

    fun videoKey(url: String): String =
        YouTubeUrlParser.extractVideoId(url) ?: url.trim().substringBefore('&')

    fun filterAndDeduplicate(
        currentVideoUrl: String,
        candidates: List<YouTubeSearchResult>,
        maxItems: Int = DEFAULT_MAX_ITEMS
    ): List<YouTubeSearchResult> {
        if (candidates.isEmpty() || maxItems <= 0) return emptyList()
        val currentKey = videoKey(currentVideoUrl)
        val seen = HashSet<String>()
        if (currentKey.isNotBlank()) seen += currentKey

        return buildList {
            for (video in candidates) {
                if (video.url.isBlank() || video.title.isBlank()) continue
                val key = videoKey(video.url)
                if (key.isBlank() || !seen.add(key)) continue
                add(video)
                if (size >= maxItems) break
            }
        }
    }

    fun selectNextAutoplayVideo(
        currentVideoUrl: String,
        relatedVideos: List<YouTubeSearchResult>,
        recentlyPlayedKeys: Set<String>
    ): YouTubeSearchResult? {
        val currentKey = videoKey(currentVideoUrl)
        val eligible = relatedVideos.filter { candidate ->
            candidate.url.isNotBlank() && videoKey(candidate.url) != currentKey
        }
        if (eligible.isEmpty()) return null
        return eligible.firstOrNull { videoKey(it.url) !in recentlyPlayedKeys }
            ?: eligible.first()
    }
}
