package com.ironlogic.veyra.ui.nav

import com.ironlogic.veyra.ui.components.VIcon

/** Pages that can be stacked on top of each other (and swiped back from). */
sealed interface Route {
    /** The four top-level tabs live here; no back gesture. */
    data object Home : Route

    /** Phone only: the full "now playing" page for a video. */
    data object Player : Route

    /** Phone only: one Settings category as its own page. */
    data class Settings(val category: SettingsCategory) : Route
}

/** Settings are split into categories: a left column on tablet, a list of pages on phone. */
enum class SettingsCategory(val label: String, val summary: String, val icon: VIcon) {
    Appearance("Appearance", "Theme colour, background and shape", VIcon.Palette),
    Motion("Motion", "Animations, touch effect and haptics", VIcon.Stream),
    Library("Library", "How videos are listed and swiped", VIcon.Grid),
    Playback("Playback", "Speed, aspect, subtitles and more", VIcon.Play),
    Gestures("Gestures", "Touch controls on the video", VIcon.Gesture),
    About("About", "Version and what is coming", VIcon.Info),
}

/** The tabs inside Music. */
enum class MusicSection(val label: String) {
    Songs("Songs"),
    Albums("Albums"),
    Artists("Artists"),
    Folders("Folders"),
    Playlists("Playlists"),
    Liked("Liked"),
    Recent("Recent"),
    Top("Most played"),
}
