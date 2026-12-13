package pl.ytflow.app.data

import kotlin.math.abs

/**
 * Converts odd rendition dimensions reported by YouTube/Media3 (for example 2024p
 * or 1384p) to the nearest familiar YouTube quality tier when the value is close
 * enough. The underlying source height is never changed; this only affects labels.
 */
fun canonicalYouTubeQualityHeight(actualHeight: Int): Int {
    if (actualHeight <= 0) return actualHeight

    val standardHeights = intArrayOf(4320, 2880, 2160, 1440, 1080, 720, 480, 360, 240, 144)
    val nearest = standardHeights.minByOrNull { abs(actualHeight - it) } ?: return actualHeight
    val relativeDifference = abs(actualHeight - nearest).toDouble() / nearest.toDouble()

    // Allows common cropped/cinematic encodes such as 2024 -> 2160 and 1384 -> 1440,
    // while leaving genuinely non-standard sizes alone rather than mislabelling them.
    return if (relativeDifference <= 0.08) nearest else actualHeight
}

/** YouTube-like label: 2160p (4K), 1440p (2K), 1080p (HD), etc. */
fun formatYouTubeQualityLabel(actualHeight: Int, frameRate: Int? = null): String {
    val displayHeight = canonicalYouTubeQualityHeight(actualHeight)
    if (displayHeight <= 0) return "Nieznana jakość"

    val category = when (displayHeight) {
        4320 -> "8K"
        2880 -> "5K"
        2160 -> "4K"
        1440 -> "2K"
        1080, 720 -> "HD"
        else -> null
    }

    return buildString {
        append(displayHeight)
        append('p')
        category?.let {
            append(" (")
            append(it)
            append(')')
        }
        frameRate?.takeIf { it > 0 }?.let {
            append(" · ")
            append(it)
            append(" kl./s")
        }
    }
}

/** Normalizes a resolution string returned by the extractor when pixel height is absent. */
fun formatYouTubeResolutionText(resolution: String): String {
    val match = Regex("""(?i)(\d{3,4})\s*p""").find(resolution) ?: return resolution
    val height = match.groupValues.getOrNull(1)?.toIntOrNull() ?: return resolution
    return formatYouTubeQualityLabel(height)
}
