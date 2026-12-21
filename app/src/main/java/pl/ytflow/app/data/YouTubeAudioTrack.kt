package pl.ytflow.app.data

import java.util.Locale

/** A selectable audio rendition (language/original/dubbed track) for merged playback. */
data class YouTubeAudioTrack(
    val id: String,
    val label: String,
    val url: String,
    val mimeType: String,
    val bitrate: Long = 0L,
    val isOriginal: Boolean = false,
    val isDefault: Boolean = false,
    val isAutoDubbed: Boolean = false,
    val dashManifest: String? = null
)

/**
 * Normalizes, deduplicates, and prioritizes YouTube audio tracks so playback defaults
 * to the creator's original/default audio rather than a random higher-bitrate auto-dub.
 */
internal object YouTubeAudioTrackSelector {
    fun buildLabel(
        displayName: String?,
        locale: Locale?,
        trackTypeName: String?,
        isOriginal: Boolean,
        isAutoDubbed: Boolean,
        fallbackIndex: Int = 1
    ): String {
        val rawName = displayName?.trim().orEmpty()
        val baseName = when {
            rawName.isNotBlank() -> rawName
            locale != null -> locale.getDisplayLanguage(Locale("pl", "PL"))
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("pl", "PL")) else it.toString() }
                .ifBlank { locale.language.uppercase(Locale.US) }
            else -> "Ścieżka $fallbackIndex"
        }

        val lower = baseName.lowercase(Locale.ROOT)
        val hasOriginMarker = "original" in lower || "orygin" in lower
        val hasDubMarker = "dub" in lower || "lektor" in lower
        val hasDescMarker = "descript" in lower || "audiodeskryp" in lower

        return when {
            isAutoDubbed && !hasDubMarker -> "$baseName (dubbing AI)"
            trackTypeName.equals("DUBBED", ignoreCase = true) && !hasDubMarker -> "$baseName (dubbing)"
            trackTypeName.equals("DESCRIPTIVE", ignoreCase = true) && !hasDescMarker -> "$baseName (audiodeskrypcja)"
            isOriginal && !hasOriginMarker -> "$baseName (oryginalna)"
            else -> baseName
        }
    }

    /**
     * Lower rank = higher default priority:
     * 0: original non-dubbed track
     * 1: default non-dubbed track
     * 2: other non-dubbed track
     * 3: auto-dubbed track
     */
    fun defaultPriorityRank(track: YouTubeAudioTrack): Int = when {
        track.isOriginal && !track.isAutoDubbed -> 0
        track.isDefault && !track.isAutoDubbed -> 1
        !track.isAutoDubbed -> 2
        else -> 3
    }

    /**
     * Picks the best audio track to pair with a video stream (matching container when
     * possible, while strictly preferring original/default over auto-dubbed tracks).
     */
    fun selectPreferred(
        tracks: List<YouTubeAudioTrack>,
        preferWebm: Boolean
    ): YouTubeAudioTrack? {
        if (tracks.isEmpty()) return null
        return tracks.minWithOrNull(
            compareBy<YouTubeAudioTrack>(
                { defaultPriorityRank(it) },
                {
                    val isWebm = it.mimeType.contains("webm", ignoreCase = true)
                    if (isWebm == preferWebm) 0 else 1
                },
                { -it.bitrate }
            )
        )
    }

    /**
     * Collapses multiple bitrate/container variants of the same language/track into one
     * user-facing choice per track, keeping the highest-quality stream for each choice.
     */
    fun deduplicateForMenu(tracks: List<YouTubeAudioTrack>): List<YouTubeAudioTrack> {
        if (tracks.isEmpty()) return emptyList()
        return tracks
            .groupBy { track ->
                val normalizedId = track.id.trim().lowercase(Locale.ROOT)
                if (normalizedId.isNotBlank()) normalizedId
                else track.label.trim().lowercase(Locale.ROOT)
            }
            .values
            .mapNotNull { group ->
                group.minWithOrNull(
                    compareBy<YouTubeAudioTrack>(
                        { defaultPriorityRank(it) },
                        { if (it.mimeType.contains("mp4", ignoreCase = true)) 0 else 1 },
                        { -it.bitrate }
                    )
                )
            }
            .sortedWith(
                compareBy<YouTubeAudioTrack>(
                    { defaultPriorityRank(it) },
                    { it.label.lowercase(Locale.ROOT) }
                )
            )
    }
}
