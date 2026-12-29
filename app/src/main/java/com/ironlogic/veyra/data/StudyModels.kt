package com.ironlogic.veyra.data

// No Android imports here: these are also used by the unit tests.

/** A coloured tag you can put on a pin. */
data class PinLabel(
    val id: String,
    val name: String,
    val color: Long,
    val updatedAt: Long = 0L,
    val deleted: Boolean = false,
)

const val DOUBT_LABEL = "doubt"

val DefaultLabels = listOf(
    PinLabel("important", "Important", 0xFFFF5A5F),
    PinLabel(DOUBT_LABEL, "Doubt", 0xFFFFB020),
    PinLabel("formula", "Formula", 0xFF3D9BFF),
    PinLabel("revision", "Revision", 0xFF34C759),
)

/**
 * A video you added to Study. [videoId] is what the screens use on this device; [owner] and
 * [mediaId] say which device has the file and what it is called there, so both can agree.
 */
data class Lecture(
    val videoId: Long,
    val title: String,
    val subject: String,
    val addedAt: Long,
    val owner: String = "",
    val mediaId: Long = videoId,
    val chapter: String = "",
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val updatedAt: Long = 0L,
    val deleted: Boolean = false,
) {
    val key: String get() = "$owner:$mediaId"
}

/** One drawn line. [points] are x, y pairs and [width] is a size, all as parts of the picture. */
data class DrawStroke(val color: Long, val width: Float, val highlighter: Boolean, val points: List<Float>)

/** A named moment in a video, with an optional note, picture and drawing. */
data class Pin(
    val id: Long,
    val videoId: Long,
    val videoTitle: String,
    val positionMs: Long,
    val name: String,
    val note: String = "",
    /** File name of the saved frame; empty = none. */
    val image: String = "",
    val strokes: List<DrawStroke> = emptyList(),
    val stage: Int = 0,
    val dueDay: Long = 0L,
    /** A [PinLabel] id; empty = no label. */
    val label: String = "",
    /** A doubt that has been cleared. */
    val resolved: Boolean = false,
    /** How often revision answered "again". */
    val misses: Int = 0,
    val owner: String = "",
    val mediaId: Long = videoId,
    val updatedAt: Long = 0L,
    val deleted: Boolean = false,
)
