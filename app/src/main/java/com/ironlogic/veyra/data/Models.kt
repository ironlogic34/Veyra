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
    /** A subtitle file found next to the video (only in folders you added yourself). */
    val subtitleUri: Uri? = null,
    /** Your own labels for the file, edited in the details panel. */
    val tags: List<String> = emptyList(),
    /** False = never offered to other devices, even from a shared folder. */
    val shareable: Boolean = true,
)

/** One day: time spent watching videos, and time spent only listening. */
data class DayWatch(val date: LocalDate, val watchedMs: Long, val listenedMs: Long = 0L)

data class Comment(val positionMs: Long, val text: String, val createdAt: Long)

/** How the video library is shown. */
enum class ViewType(val label: String) {
    ListView("List"),
    Cards("Cards"),
    ByDate("By date"),
}

/** How lists of videos and songs are ordered. */
enum class SortKey(val label: String) {
    Added("Date"),
    Name("Name"),
    Length("Length"),
    Size("Size"),
}

/** What to list when looking through another device. */
enum class MediaKind(val label: String) {
    All("All"),
    Videos("Videos"),
    Audio("Audio"),
}

/** Which way the phone's full-screen player turns. */
enum class PlayerOrientation(val label: String) {
    Auto("Match video"),
    Follow("Follow phone"),
    Landscape("Landscape"),
    Portrait("Portrait"),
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
    Liquid("Liquid"),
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

/** Which side the tablet shows folders and which side it shows their files. */
enum class FolderLayout(val label: String) {
    FoldersLeft("Folders left, files right"),
    FilesLeft("Files left, folders right"),
}

/** How a folder's contents arrive when you open it. */
enum class FolderAnim(val label: String) {
    Fluid("Fluid expand"),
    Slide("Slide in"),
    Bracket("Bracket open"),
}

/** How the live search window opens. */
enum class SearchStyle(val label: String) {
    Bubble("Bubble morph"),
    Sheet("Bottom sheet"),
}

/** The glass look of the main panels over the liquid background. */
enum class GlassEffect(val label: String) {
    Auto("Auto"),
    Full("Full"),
    Light("Light"),
    Off("Off"),
}

/** Colours of the liquid background. [Accent] follows the theme colour. */
enum class LiquidPalette(val label: String, val colors: List<Long>) {
    Accent("Theme colour", emptyList()),
    Ocean("Ocean", listOf(0xFF1166FF, 0xFF00C2A8, 0xFF5B3BFF)),
    Lava("Lava", listOf(0xFFFF3D2E, 0xFFFF9A1F, 0xFF9B1D64)),
    Forest("Forest", listOf(0xFF1FAF5B, 0xFF9BD63B, 0xFF0E6E78)),
    Candy("Candy", listOf(0xFFFF4FA3, 0xFF8A5CFF, 0xFF35D0FF)),
    Ink("Ink", listOf(0xFF5C6480, 0xFF2D3350, 0xFF8890A8)),
}

/** A button you can put in the "Custom options" strip. */
enum class CustomButton(val key: String, val label: String) {
    Aspect("aspect", "Aspect"),
    Speed("speed", "Speed"),
    Subtitles("subtitles", "Subtitles"),
    AudioTrack("audio_track", "Audio track"),
    Repeat("repeat", "Repeat"),
    Lock("lock", "Lock"),
    Sleep("sleep", "Sleep timer"),
    Pip("pip", "Picture in picture"),
    Background("background", "Background play"),
    AbLoop("ab_loop", "A-B loop"),
    Screenshot("screenshot", "Screenshot"),
    Boost("boost", "Volume boost"),
    Night("night", "Night filter"),
    Mute("mute", "Mute"),
    AudioOnly("audio_only", "Audio only"),
    SaveAudio("save_audio", "Save audio"),
    AutoResume("auto_resume", "Auto-resume"),
    Ghost("ghost", "Ghost mode");

    companion object {
        /** The chosen buttons, in the order they were added. */
        fun parse(stored: String): List<CustomButton> =
            stored.split(',').mapNotNull { key -> entries.firstOrNull { it.key == key } }.distinct()

        fun toggle(stored: String, button: CustomButton): String {
            val now = parse(stored)
            val next = if (button in now) now - button else now + button
            return next.joinToString(",") { it.key }
        }
    }
}
