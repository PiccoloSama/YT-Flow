package pl.ytflow.app.ui.player

import android.net.Uri
import androidx.media3.common.C
import java.util.Locale
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import pl.ytflow.app.data.ProgressiveDashManifest
import pl.ytflow.app.data.YouTubePlayableStream
import pl.ytflow.app.data.YouTubeUrlParser
import pl.ytflow.app.data.canonicalYouTubeQualityHeight
import pl.ytflow.app.data.formatYouTubeQualityLabel
import pl.ytflow.app.playback.PlaybackStreamRegistry

internal val INNER_TUBE_SOURCES = setOf("TV_TIZEN", "ANDROID_KIDS", "VISIONOS", "ANDROID_VR")
internal val PLAYER_SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

internal fun formatPlaybackSpeed(speed: Float): String = when {
    kotlin.math.abs(speed - speed.toInt().toFloat()) < 0.01f -> "${speed.toInt()}x"
    kotlin.math.abs(speed * 10f - kotlin.math.round(speed * 10f)) < 0.05f ->
        String.format(Locale.US, "%.1fx", speed)
    else -> String.format(Locale.US, "%.2fx", speed)
}

internal enum class PlaybackFailureReason {
    MEDIA3_ERROR,
    BUFFERING_STALL,
    NO_FIRST_FRAME
}

/** A concrete video rendition discovered from the prepared DASH/HLS media item. */
internal data class PlayerVideoQuality(
    val label: String,
    val height: Int,
    val trackGroup: TrackGroup,
    val trackIndex: Int
)

/** A concrete audio track exposed directly by Media3 (DASH/HLS multi-audio manifests). */
internal data class PlayerAudioTrack(
    val id: String,
    val label: String,
    val languageTag: String?,
    val isSelected: Boolean,
    val isOriginal: Boolean,
    val trackGroup: TrackGroup,
    val trackIndex: Int
)

internal fun collectAudioTrackChoices(tracks: Tracks): List<PlayerAudioTrack> {
    val polishLocale = Locale("pl", "PL")
    return tracks.groups
        .filter { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }
        .flatMapIndexed { groupIndex, group ->
            (0 until group.length).mapNotNull { trackIndex ->
                if (!group.isTrackSupported(trackIndex)) return@mapNotNull null
                val format = group.getTrackFormat(trackIndex)
                val langCode = format.language?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }
                val rawLabel = format.label?.trim()?.takeIf { it.isNotBlank() }
                val languageDisplay = langCode?.let { code ->
                    Locale.forLanguageTag(code).getDisplayLanguage(polishLocale)
                        .takeIf { it.isNotBlank() }
                        ?.replaceFirstChar { if (it.isLowerCase()) it.titlecase(polishLocale) else it.toString() }
                        ?: code.uppercase(Locale.US)
                }
                val isDub = (format.roleFlags and C.ROLE_FLAG_DUB) != 0 ||
                    rawLabel?.contains("dub", ignoreCase = true) == true
                val isDescriptive = (format.roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO) != 0
                val isOriginal = !isDub && !isDescriptive && (
                    (format.roleFlags and C.ROLE_FLAG_MAIN) != 0 ||
                        rawLabel?.contains("original", ignoreCase = true) == true
                    )
                val baseLabel = when {
                    rawLabel != null && languageDisplay != null &&
                        !rawLabel.contains(languageDisplay, ignoreCase = true) -> "$languageDisplay · $rawLabel"
                    rawLabel != null -> rawLabel
                    languageDisplay != null -> languageDisplay
                    else -> "Ścieżka ${groupIndex + 1}"
                }
                val lower = baseLabel.lowercase(Locale.ROOT)
                val finalLabel = when {
                    isDub && "dub" !in lower -> "$baseLabel (dubbing)"
                    isDescriptive && "audiodeskryp" !in lower -> "$baseLabel (audiodeskrypcja)"
                    isOriginal && "orygin" !in lower && "original" !in lower -> "$baseLabel (oryginalna)"
                    else -> baseLabel
                }
                val id = format.id ?: "${langCode.orEmpty()}|$finalLabel|$groupIndex:$trackIndex"
                PlayerAudioTrack(
                    id = id,
                    label = finalLabel,
                    languageTag = langCode,
                    isSelected = group.isTrackSelected(trackIndex),
                    isOriginal = isOriginal,
                    trackGroup = group.mediaTrackGroup,
                    trackIndex = trackIndex
                )
            }
        }
        .sortedWith(
            compareByDescending<PlayerAudioTrack> { it.isSelected }
                .thenByDescending { it.isOriginal }
                .thenBy { it.label.lowercase(Locale.ROOT) }
        )
        .distinctBy { it.label.lowercase(Locale.ROOT) }
}

internal fun collectVideoQualityChoices(tracks: Tracks): List<PlayerVideoQuality> {
    data class RankedQuality(
        val quality: PlayerVideoQuality,
        val heightDelta: Int,
        val codecRank: Int,
        val bitrate: Int
    )

    return tracks.groups
        .filter { it.type == C.TRACK_TYPE_VIDEO && it.isSupported }
        .flatMap { group ->
            (0 until group.length).mapNotNull { trackIndex ->
                if (!group.isTrackSupported(trackIndex)) return@mapNotNull null
                val format = group.getTrackFormat(trackIndex)
                if (format.height <= 0) return@mapNotNull null
                val quality = PlayerVideoQuality(
                    label = formatYouTubeQualityLabel(
                        format.height,
                        format.frameRate.takeIf { it > 0 }?.toInt()
                    ),
                    height = format.height,
                    trackGroup = group.mediaTrackGroup,
                    trackIndex = trackIndex
                )
                RankedQuality(
                    quality = quality,
                    heightDelta = kotlin.math.abs(format.height - canonicalYouTubeQualityHeight(format.height)),
                    codecRank = ProgressiveDashManifest.codecPriorityRank(format.codecs),
                    bitrate = format.bitrate
                )
            }
        }
        // Collapse non-standard dimensions and multi-codec duplicates (e.g. VP9 vs AV1 4K).
        // Prefer canonical height match, then hardware-friendly codecs (H.264 / VP9 over AV1), then higher bitrate.
        .sortedWith(
            compareBy<RankedQuality>({ it.heightDelta }, { it.codecRank }, { -it.bitrate })
        )
        .distinctBy {
            "${canonicalYouTubeQualityHeight(it.quality.height)}|${it.quality.label.substringAfter(" · ", "")}"
        }
        .map { it.quality }
        .sortedByDescending { canonicalYouTubeQualityHeight(it.height) }
}

internal fun buildPlaybackUri(stream: YouTubePlayableStream): Uri {
    val requiresCustomHandling = stream.audioUrl != null ||
        !stream.requestUserAgent.isNullOrBlank() ||
        stream.includeWebRequestHeaders ||
        !stream.videoDashManifest.isNullOrBlank() ||
        !stream.audioDashManifest.isNullOrBlank()
    if (!requiresCustomHandling) return Uri.parse(stream.url)
    return PlaybackStreamRegistry.register(stream)
}

/** Extracts a standard 11-character YouTube video ID from supported URL forms. */
internal fun extractYouTubeVideoId(videoUrl: String): String? =
    YouTubeUrlParser.extractVideoId(videoUrl)
