package pl.ytflow.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/** A locally stored video entry used by History and Favorites. */
data class SavedVideo(
    val video: YouTubeSearchResult,
    val positionMs: Long,
    val updatedAt: Long
)

/**
 * Small private local store for History and Favorites.
 * Nothing is uploaded: entries live in the app's private SharedPreferences,
 * backed by an in-memory cache and a dedicated single-thread background writer
 * so UI composition and periodic position saves never parse/serialize JSON on
 * the main thread.
 */
object LocalLibraryStore {
    private const val PREFS_NAME = "ytflow_local_library"
    private const val KEY_HISTORY = "history_v1"
    private const val KEY_FAVORITES = "favorites_v1"
    private const val MAX_HISTORY_ITEMS = 100
    private val lock = Any()
    private val diskWriter = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "YTFlowLibraryIO").apply { isDaemon = true }
    }

    private var cachedHistory: List<SavedVideo>? = null
    private var cachedFavorites: List<SavedVideo>? = null

    fun getHistory(context: Context): List<SavedVideo> = synchronized(lock) {
        loadHistoryLocked(context).sortedByDescending { it.updatedAt }
    }

    fun getFavorites(context: Context): List<SavedVideo> = synchronized(lock) {
        loadFavoritesLocked(context).sortedByDescending { it.updatedAt }
    }

    fun isFavorite(context: Context, url: String): Boolean = synchronized(lock) {
        loadFavoritesLocked(context).any { it.video.url == url }
    }

    fun getSavedPosition(context: Context, url: String): Long = synchronized(lock) {
        loadHistoryLocked(context)
            .firstOrNull { it.video.url == url }
            ?.positionMs
            ?: 0L
    }

    fun addToHistory(context: Context, video: YouTubeSearchResult) {
        val appContext = context.applicationContext
        val snapshot = synchronized(lock) {
            val existingItems = loadHistoryLocked(appContext)
            val existing = existingItems.firstOrNull { it.video.url == video.url }
            val entry = SavedVideo(
                video = mergeVideo(existing?.video, video),
                positionMs = existing?.positionMs ?: 0L,
                updatedAt = System.currentTimeMillis()
            )
            val updated = listOf(entry) + existingItems
                .filterNot { it.video.url == video.url }
                .take(MAX_HISTORY_ITEMS - 1)
            cachedHistory = updated
            updated
        }
        persistAsync(appContext, KEY_HISTORY, snapshot)
    }

    fun savePosition(context: Context, video: YouTubeSearchResult, positionMs: Long) {
        val appContext = context.applicationContext
        val safePositionMs = positionMs.coerceAtLeast(0L)
        val snapshot = synchronized(lock) {
            val existingItems = loadHistoryLocked(appContext)
            val existing = existingItems.firstOrNull { it.video.url == video.url }
            val mergedVideo = mergeVideo(existing?.video, video)
            if (existing != null &&
                kotlin.math.abs(existing.positionMs - safePositionMs) < 1_000L &&
                existing.video == mergedVideo
            ) {
                return
            }
            val entry = SavedVideo(
                video = mergedVideo,
                positionMs = safePositionMs,
                updatedAt = existing?.updatedAt ?: System.currentTimeMillis()
            )
            val updated = listOf(entry) + existingItems
                .filterNot { it.video.url == video.url }
                .take(MAX_HISTORY_ITEMS - 1)
            cachedHistory = updated
            updated
        }
        persistAsync(appContext, KEY_HISTORY, snapshot)
    }

    /** Returns true when the item is now a favorite, false when it was removed. */
    fun toggleFavorite(context: Context, video: YouTubeSearchResult): Boolean {
        val appContext = context.applicationContext
        val (nowFavorite, snapshot) = synchronized(lock) {
            val current = loadFavoritesLocked(appContext)
            val alreadySaved = current.any { it.video.url == video.url }
            val updated = if (alreadySaved) {
                current.filterNot { it.video.url == video.url }
            } else {
                listOf(SavedVideo(video, 0L, System.currentTimeMillis())) + current
            }
            cachedFavorites = updated
            (!alreadySaved) to updated
        }
        persistAsync(appContext, KEY_FAVORITES, snapshot)
        return nowFavorite
    }

    fun clearHistory(context: Context) {
        val appContext = context.applicationContext
        synchronized(lock) {
            cachedHistory = emptyList()
        }
        diskWriter.execute {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_HISTORY)
                .apply()
        }
    }

    private fun loadHistoryLocked(context: Context): List<SavedVideo> {
        cachedHistory?.let { return it }
        return readItems(context.applicationContext, KEY_HISTORY).also { cachedHistory = it }
    }

    private fun loadFavoritesLocked(context: Context): List<SavedVideo> {
        cachedFavorites?.let { return it }
        return readItems(context.applicationContext, KEY_FAVORITES).also { cachedFavorites = it }
    }

    private fun persistAsync(appContext: Context, key: String, items: List<SavedVideo>) {
        diskWriter.execute {
            writeItems(appContext, key, items)
        }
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
