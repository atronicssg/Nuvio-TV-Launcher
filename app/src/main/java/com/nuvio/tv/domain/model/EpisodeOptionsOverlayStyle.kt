package com.nuvio.tv.domain.model

/** What sits behind the options overlay shown when holding an episode on the Detail page. */
enum class EpisodeOptionsOverlayStyle {
    /** Episode artwork, always blurred. */
    BLUR,
    /** Episode artwork; blurred only for unwatched episodes when "Blur unwatched" is on. */
    ARTWORK,
    /** The plain full-screen gradient, no artwork. */
    NONE
}
