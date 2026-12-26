package com.ironlogic.veyra.player

/**
 * How the video is fitted into its box. [resizeMode] values are Media3's
 * AspectRatioFrameLayout constants (FIT = 0, FILL = 3, ZOOM = 4), written as plain ints so this
 * file stays free of Android classes.
 *
 * - Fit: whole picture visible, never distorted, bars where needed.
 * - Fill: zooms to cover the whole box without distortion and trims the edges.
 * - Stretch: covers the whole box and DOES distort the picture.
 * - Original: shows the video at its real pixel size, centred; only shrunk (never enlarged)
 *   when it is bigger than the box. The size itself is worked out by the player screen.
 */
enum class AspectMode(val label: String, val resizeMode: Int) {
    Fit("Fit", 0),
    Fill("Fill", 4),
    Stretch("Stretch", 3),
    Original("Original", 0);

    fun next(): AspectMode = entries[(ordinal + 1) % entries.size]
}
