package com.ironlogic.veyra.data

import android.net.Uri
import java.time.LocalDate

/**
 * One video. [id] is the MediaStore id for scanned videos; for a file opened from the
 * picker or another app it is a hash of the Uri (so progress is still remembered).
 * [folder] is the normalized relative folder path such as "Movies/Anime", or "Root".
 */
data class VideoItem(
    val id: Long,
    val uri: Uri,
    val title: String,
    val folder: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val dateAddedSec: Long,
)

data class DayWatch(val date: LocalDate, val watchedMs: Long)

data class Comment(val positionMs: Long, val text: String, val createdAt: Long)

/** How the video library is shown. */
enum class ViewType(val label: String) {
    ListView("List"),
    Cards("Cards"),
    ByDate("By date"),
}

/** What a swipe on a video row does. Chosen separately for swipe-right and swipe-left in Settings. */
enum class SwipeAction(val label: String) {
    None("None"),
    PlayNext("Play next"),
    ToggleWatched("Mark watched"),
    Details("Details"),
}

/** Look of the screen background behind everything. */
enum class BackgroundStyle(val label: String) {
    Aurora("Aurora"),
    Plain("Plain"),
    Amoled("AMOLED black"),
}

/** Overall feel of animations. Minimal = almost instant, no bounce (also good on slow phones). */
enum class MotionStyle(val label: String) {
    Smooth("Smooth"),
    Snappy("Snappy"),
    Bouncy("Bouncy"),
    Minimal("Minimal"),
}

/** What a touch does visually on a Veyra button. */
enum class TouchEffect(val label: String) {
    Water("Water ripple"),
    Glow("Glow"),
    Press("Press"),
    Off("None"),
}

/** How a new page enters (phone player page, settings pages). */
enum class PageTransition(val label: String) {
    Slide("Slide"),
    Fade("Fade"),
    Scale("Scale"),
}

/** The opening animation. */
enum class SplashStyle(val label: String) {
    Classic("Classic"),
    Minimal("Minimal"),
    Off("Off"),
}

/** One audio or subtitle track the player can switch to. */
data class TrackOption(
    val isAudio: Boolean,
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val selected: Boolean,
)
