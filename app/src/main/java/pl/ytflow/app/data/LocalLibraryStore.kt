package pl.ytflow.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A locally stored video entry used by History and Favorites. */
data class SavedVideo(
    val video: YouTubeSearchResult,
    val positionMs: Long,
    val updatedAt: Long
)

/**
 * Small private local store for the first library iteration.
 * Nothing is uploaded: entries live in the app's private SharedPreferences.
 */
object LocalLibraryStore {
    private const val PREFS_NAME = "ytflow_local_library"
    private const val KEY_HISTORY = "history_v1"
    private const val KEY_FAVORITES = "favorites_v1"
    private const val MAX_HISTORY_ITEMS = 100
    private val lock = Any()

    fun getHistory(context: Context): List<SavedVideo> = synchronized(lock) {
        readItems(context, KEY_HISTORY).sortedByDescending { it.updatedAt }
    }

    fun getFavorites(context: Context): List<SavedVideo> = synchronized(lock) {
        readItems(context, KEY_FAVORITES).sortedByDescending { it.updatedAt }
    }

    fun isFavorite(context: Context, url: String): Boolean = synchronized(lock) {
        readItems(context, KEY_FAVORITES).any { it.video.url == url }
    }

    fun getSavedPosition(context: Context, url: String): Long = synchronized(lock) {
        readItems(context, KEY_HISTORY)
            .firstOrNull { it.video.url == url }
            ?.positionMs
            ?: 0L
    }

    fun addToHistory(context: Context, video: YouTubeSearchResult) = synchronized(lock) {
        val existingItems = readItems(context, KEY_HISTORY)
        val existing = existingItems.firstOrNull { it.video.url == video.url }
        val entry = SavedVideo(
            video = mergeVideo(existing?.video, video),
            positionMs = existing?.positionMs ?: 0L,
            updatedAt = System.currentTimeMillis()
        )
        val updated = listOf(entry) + existingItems
            .filterNot { it.video.url == video.url }
            .take(MAX_HISTORY_ITEMS - 1)
        writeItems(context, KEY_HISTORY, updated)
    }

    fun savePosition(context: Context, video: YouTubeSearchResult, positionMs: Long) = synchronized(lock) {
        val existingItems = readItems(context, KEY_HISTORY)
        val existing = existingItems.firstOrNull { it.video.url == video.url }
        val entry = SavedVideo(
            video = mergeVideo(existing?.video, video),
            positionMs = positionMs.coerceAtLeast(0L),
            updatedAt = existing?.updatedAt ?: System.currentTimeMillis()
        )
        val updated = listOf(entry) + existingItems
            .filterNot { it.video.url == video.url }
            .take(MAX_HISTORY_ITEMS - 1)
        writeItems(context, KEY_HISTORY, updated)
    }

    /** Returns true when the item is now a favorite, false when it was removed. */
    fun toggleFavorite(context: Context, video: YouTubeSearchResult): Boolean = synchronized(lock) {
        val current = readItems(context, KEY_FAVORITES)
        val alreadySaved = current.any { it.video.url == video.url }
        val updated = if (alreadySaved) {
            current.filterNot { it.video.url == video.url }
        } else {
            listOf(SavedVideo(video, 0L, System.currentTimeMillis())) + current
        }
        writeItems(context, KEY_FAVORITES, updated)
        !alreadySaved
    }

    fun clearHistory(context: Context) = synchronized(lock) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_HISTORY)
            .apply()
    }

    private fun mergeVideo(
        previous: YouTubeSearchResult?,
        incoming: YouTubeSearchResult
    ): YouTubeSearchResult {
        if (previous == null) return incoming
        return incoming.copy(
            title = incoming.title.ifBlank { previous.title },
            uploader = incoming.uploader.ifBlank { previous.uploader },
            duration = incoming.duration.ifBlank { previous.duration },
            views = incoming.views.ifBlank { previous.views },
            thumbnailUrl = incoming.thumbnailUrl ?: previous.thumbnailUrl,
            publishedText = incoming.publishedText.ifBlank { previous.publishedText },
            shortDescription = incoming.shortDescription.ifBlank { previous.shortDescription },
            uploaderThumbnailUrl = incoming.uploaderThumbnailUrl ?: previous.uploaderThumbnailUrl
        )
    }

    private fun readItems(context: Context, key: String): List<SavedVideo> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(key, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val url = item.optString("url", "")
                    val title = item.optString("title", "")
                    if (url.isBlank() || title.isBlank()) continue
                    val thumbnail = item.optString("thumbnailUrl", "")
                        .takeIf { it.isNotBlank() }
                    add(
                        SavedVideo(
                            video = YouTubeSearchResult(
                                title = title,
                                url = url,
                                uploader = item.optString("uploader", "YouTube"),
                                duration = item.optString("duration", ""),
                                views = item.optString("views", ""),
                                thumbnailUrl = thumbnail,
                                publishedText = item.optString("publishedText", ""),
                                shortDescription = item.optString("shortDescription", ""),
                                uploaderThumbnailUrl = item.optString("uploaderThumbnailUrl", "")
                                    .takeIf { it.isNotBlank() }
                            ),
                            positionMs = item.optLong("positionMs", 0L).coerceAtLeast(0L),
                            updatedAt = item.optLong("updatedAt", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeItems(context: Context, key: String, items: List<SavedVideo>) {
        val array = JSONArray()
        items.forEach { saved ->
            val video = saved.video
            val item = JSONObject()
                .put("url", video.url)
                .put("title", video.title)
                .put("uploader", video.uploader)
                .put("duration", video.duration)
                .put("views", video.views)
                .put("publishedText", video.publishedText)
                .put("shortDescription", video.shortDescription)
                .put("positionMs", saved.positionMs)
                .put("updatedAt", saved.updatedAt)
            video.thumbnailUrl?.let { item.put("thumbnailUrl", it) }
            video.uploaderThumbnailUrl?.let { item.put("uploaderThumbnailUrl", it) }
            array.put(item)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(key, array.toString())
            .apply()
    }
}
