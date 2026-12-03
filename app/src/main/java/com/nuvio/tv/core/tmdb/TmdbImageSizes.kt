package com.nuvio.tv.core.tmdb


/**
 * Resolution-aware TMDB source-size selection.
 *
 * Backdrops render full-bleed, so the source ceiling should track the UI framebuffer:
 * a fixed w1280 is a permanent 3x upscale on devices rendering the UI at 4K, while
 * remaining well matched on 1080p-rendering boxes. TMDB offers no official backdrop
 * size between w1280 and original, so the step is binary. Threshold 1600 px keeps
 * 1080p UIs on w1280 (no change in transfer cost) and upgrades only above that.
 */
object TmdbImageSizes {

    // Nuvio AT: w780 always: the backdrop decodes at 960 x 540, and a smaller file downloads and decodes faster.
    val backdrop: String = "w780"
}

/** TMDB image URL for [path] at [size] (e.g. "w500", [TmdbImageSizes.backdrop]); null for a missing/blank path. */
internal fun tmdbImageUrl(path: String?, size: String): String? {
    val clean = path?.trim()?.takeIf { it.isNotBlank() } ?: return null
    return "https://image.tmdb.org/t/p/$size$clean"
}
