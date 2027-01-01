package com.ironlogic.veyra.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ironlogic.veyra.player.AspectMode
import com.ironlogic.veyra.util.Heat
import com.ironlogic.veyra.util.ResumeLogic
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import kotlin.reflect.KProperty

/** Saved playback positions + "Continue Watching" ordering. */
class ProgressStore(context: Context) {
    private val prefs = context.getSharedPreferences("veyra_progress", Context.MODE_PRIVATE)

    fun position(id: Long): Long = prefs.getLong("pos_$id", 0L)
    fun duration(id: Long): Long = prefs.getLong("dur_$id", 0L)

    fun save(id: Long, positionMs: Long, durationMs: Long) {
        prefs.edit()
            .putLong("pos_$id", positionMs.coerceAtLeast(0L))
            .putLong("dur_$id", durationMs.coerceAtLeast(0L))
            .putLong("last_$id", System.currentTimeMillis())
            .apply()
    }

    /** Ids of videos that are partly watched, most recently watched first. */
    fun continueWatching(): List<Long> =
        prefs.all.keys
            .filter { it.startsWith("last_") }
            .mapNotNull { key ->
                val id = key.removePrefix("last_").toLongOrNull() ?: return@mapNotNull null
                if (!ResumeLogic.isResumable(position(id), duration(id))) return@mapNotNull null
                id to prefs.getLong(key, 0L)
            }
            .sortedByDescending { it.second }
            .map { it.first }
}

/**
 * One persisted setting that is also observable by Compose: reading it inside a composable
 * re-draws the UI when it changes, and writing it saves it immediately.
 */
class Pref<T>(
    private val prefs: SharedPreferences,
    private val key: String,
    default: T,
    private val read: (SharedPreferences, String, T) -> T,
    private val write: (SharedPreferences.Editor, String, T) -> Unit,
) {
    private var state by mutableStateOf(read(prefs, key, default))

    operator fun getValue(thisRef: Any?, property: KProperty<*>): T = state

    operator fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
        state = value
        val editor = prefs.edit()
        write(editor, key, value)
        editor.apply()
    }
}

/** Every user-changeable setting in one place. Screens read and write these directly. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("veyra_prefs", Context.MODE_PRIVATE)

    private fun boolPref(key: String, default: Boolean) =
        Pref(prefs, key, default, { p, k, d -> p.getBoolean(k, d) }, { e, k, v -> e.putBoolean(k, v) })

    private fun intPref(key: String, default: Int) =
        Pref(prefs, key, default, { p, k, d -> p.getInt(k, d) }, { e, k, v -> e.putInt(k, v) })

    private fun floatPref(key: String, default: Float) =
        Pref(prefs, key, default, { p, k, d -> p.getFloat(k, d) }, { e, k, v -> e.putFloat(k, v) })

    private fun stringPref(key: String, default: String) =
        Pref(
            prefs, key, default,
            { p, k, d -> p.getString(k, d) ?: d },
            { e, k, v -> e.putString(k, v) },
        )

    private fun <E : Enum<E>> enumPref(key: String, default: E, all: List<E>) =
        Pref(
            prefs, key, default,
            { p, k, d -> all.firstOrNull { it.name == p.getString(k, null) } ?: d },
            { e, k, v -> e.putString(k, v.name) },
        )

    private fun stringSetPref(key: String) =
        Pref(
            prefs, key, emptySet<String>(),
            { p, k, d -> p.getStringSet(k, d)?.toSet() ?: d },
            { e, k, v -> e.putStringSet(k, v.toSet()) },
        )

    // ---- appearance ----
    /** Theme colour: hue in degrees (0..360). */
    var accentHue by floatPref("accent_hue", 249f)
    /** 0 = soft pastel, 1 = vivid. */
    var accentVibrance by floatPref("accent_vibrance", 0.6f)
    /** Hue distance (degrees) between the two ends of the accent gradient. */
    var accentSpread by floatPref("accent_spread", 93f)
    var backgroundStyle by enumPref("background_style", BackgroundStyle.Liquid, BackgroundStyle.entries)
    var liquidPalette by enumPref("liquid_palette", LiquidPalette.Accent, LiquidPalette.entries)
    /** How fast the liquid moves: 0 = still, 1 = the slow default, 3 = lively. */
    var liquidSpeed by floatPref("liquid_speed", 1f)
    var glassEffect by enumPref("glass_effect", GlassEffect.Auto, GlassEffect.entries)
    /** 0 = very see-through glass, 1 = dense glass. */
    var glassIntensity by floatPref("glass_intensity", 0.5f)
    /** 0 = square corners, 50 = full pill / circle. */
    var buttonRadius by intPref("button_radius", 50)
    var ambientGlow by boolPref("ambient_glow", true)
    var ambientStrength by floatPref("ambient_strength", 0.7f)
    var ambientSpread by floatPref("ambient_spread", 0.5f)
    /** Shrinks a full-screen picture a little so the glow has room around it. */
    var ambientFrame by boolPref("ambient_frame", false)
    var profileName by stringPref("profile_name", "Veyra user")
    var username by stringPref("profile_username", "")
    /** Changes every time the picture changes, so screens reload it; 0 = no picture. */
    var photoStamp by intPref("profile_photo", 0)

    /**
     * A random id that tells this install apart from every other one when pairing. It is made
     * once and only shown on request.
     */
    val uid: String = prefs.getString("uid", null) ?: newUid().also { prefs.edit().putString("uid", it).apply() }

    /** Videos hidden in the vault, by id. */
    var vaultIds: Set<String> by stringSetPref("vault_ids")
    var godMode by boolPref("god_mode", false)
    /** Glow on the timeline where you keep rewinding. */
    var heatmap by boolPref("heatmap", true)
    /** Shapes drawn on the video do things. */
    var spells by boolPref("spells", true)

    // ---- motion ----
    var motionStyle by enumPref("motion_style", MotionStyle.Smooth, MotionStyle.entries)
    var touchEffect by enumPref("touch_effect", TouchEffect.Water, TouchEffect.entries)
    var pageTransition by enumPref("page_transition", PageTransition.Slide, PageTransition.entries)
    var splashStyle by enumPref("splash_style", SplashStyle.Classic, SplashStyle.entries)
    var haptics by boolPref("haptics", true)

    // ---- library ----
    var viewType by enumPref("view_type", ViewType.ListView, ViewType.entries)
    var swipeRight by enumPref("swipe_right", SwipeAction.PlayNext, SwipeAction.entries)
    var swipeLeft by enumPref("swipe_left", SwipeAction.ToggleWatched, SwipeAction.entries)

    var folderLayout by enumPref("folder_layout", FolderLayout.FoldersLeft, FolderLayout.entries)
    var folderAnim by enumPref("folder_anim", FolderAnim.Fluid, FolderAnim.entries)
    var foldersCollapsed by boolPref("folders_collapsed", false)
    var filesCollapsed by boolPref("files_collapsed", false)
    var continueCollapsed by boolPref("continue_collapsed", false)
    var searchStyle by enumPref("search_style", SearchStyle.Bubble, SearchStyle.entries)
    /** Keys of the buttons shown in the tablet's "Custom options" strip. */
    var customButtons by stringPref("custom_buttons", "aspect,speed,subtitles,audio_only,sleep,auto_resume")
    var nightFilter by boolPref("night_filter", false)
    /** Stop decoding the picture while the app is hidden or the screen is off. */
    var videoOffInBackground by boolPref("video_off_bg", true)

    // ---- playback ----
    var aspectMode by enumPref("aspect_mode", AspectMode.Fit, AspectMode.entries)
    var autoResume by boolPref("auto_resume", true)
    var invertColors by boolPref("invert_colors", false)
    var defaultSpeed by floatPref("default_speed", 1f)
    /** Seconds skipped by the +/- buttons and double-tap. */
    var skipStepSec by intPref("skip_step", 10)
    /** Seconds before the player overlay hides itself; 0 = never. */
    var controlsHideSec by floatPref("controls_hide", 3.5f)
    /** 0 small, 1 medium, 2 large. */
    var subtitleSize by intPref("subtitle_size", 1)
    var subtitleBackground by boolPref("subtitle_bg", true)
    /** Extra loudness in decibels (0 = off). */
    var volumeBoostDb by intPref("volume_boost_db", 0)
    var autoPip by boolPref("auto_pip", false)

    // ---- gestures ----
    var gestureBrightness by boolPref("g_brightness", true)
    var gestureVolume by boolPref("g_volume", true)
    var gestureSeek by boolPref("g_seek", true)
    var gestureLongPress by boolPref("g_longpress", true)
    var gestureDoubleTap by boolPref("g_doubletap", true)
    /** 0.5 = slower, 2 = faster drag gestures. */
    var gestureSensitivity by floatPref("g_sensitivity", 1f)

    // ---- another device's files ----
    var remoteKind by enumPref("remote_kind", MediaKind.All, MediaKind.entries)
    var remoteSort by enumPref("remote_sort", SortKey.Name, SortKey.entries)
    var remoteSortAscending by boolPref("remote_sort_asc", true)

    var videoSort by enumPref("video_sort", SortKey.Added, SortKey.entries)
    var videoSortAscending by boolPref("video_sort_asc", false)
    var orientation by enumPref("orientation", PlayerOrientation.Auto, PlayerOrientation.entries)
    var backgroundPlay by boolPref("background_play", true)
    var pauseOnMic by boolPref("pause_on_mic", true)
    var autoNext by boolPref("auto_next", true)

    // ---- music ----
    var musicSort by enumPref("music_sort", SortKey.Name, SortKey.entries)
    var musicSortAscending by boolPref("music_sort_asc", true)
    var musicAllAudio by boolPref("music_all_audio", false)
    var musicShuffle by boolPref("music_shuffle", false)
    /** 0 off, 1 whole queue, 2 one song. */
    var musicRepeat by intPref("music_repeat", 0)
    var musicSpeed by floatPref("music_speed", 1f)
    var musicPitch by floatPref("music_pitch", 1f)
    var skipSilence by boolPref("skip_silence", false)
    /** Seconds of soft fade at the start and end of each song; 0 = off. */
    var fadeSec by intPref("fade_sec", 0)
    var eqEnabled by boolPref("eq_enabled", false)
    /** Comma separated band levels in millibels. */
    var eqBands by stringPref("eq_bands", "")
    /** 0..1000, the system bass boost strength. */
    var bassBoost by intPref("bass_boost", 0)
    /** Colour the player from the song's cover art. */
    var artColors by boolPref("art_colors", true)
    var wavySeekBar by boolPref("wavy_seek", true)

    // ---- folders added with the system picker ----
    var extraFolders: Set<String> by stringSetPref("extra_folders")
    /** Library folders that other devices may see while hosting. */
    var sharedFolders: Set<String> by stringSetPref("shared_folders")
    var deviceName by stringPref("device_name", android.os.Build.MODEL ?: "Veyra device")

    // ---- pinned folders ----
    var pinnedFolders: Set<String> by Pref(
        prefs, "pinned_folders", emptySet<String>(),
        { p, k, d -> p.getStringSet(k, d)?.toSet() ?: d },
        { e, k, v -> e.putStringSet(k, v.toSet()) },
    )
}

private fun newUid(): String =
    ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

/** What you changed about a file inside Veyra: name, date, who may see it and tags. */
class DetailsStore(context: Context) {
    private val settings = context.getSharedPreferences("veyra_prefs", Context.MODE_PRIVATE)
    private val prefs = context.getSharedPreferences("veyra_details", Context.MODE_PRIVATE)

    fun apply(item: VideoItem): VideoItem {
        val date = prefs.getLong("date_${item.id}", 0L)
        return item.copy(
            title = prefs.getString("title_${item.id}", null) ?: item.title,
            dateAddedSec = if (date > 0L) date else item.dateAddedSec,
            tags = prefs.getString("tags_${item.id}", "").orEmpty().split(',').filter { it.isNotBlank() },
            shareable = !prefs.getBoolean("private_${item.id}", false),
        )
    }

    /** Local files you have marked as private. */
    fun privateIds(): Set<Long> {
        val marked = prefs.all.entries
            .filter { it.key.startsWith("private_") && it.value == true }
            .mapNotNull { it.key.removePrefix("private_").toLongOrNull() }
        // Anything in the vault is private too.
        val vaulted = settings.getStringSet("vault_ids", null).orEmpty().mapNotNull { it.toLongOrNull() }
        return (marked + vaulted).toHashSet()
    }

    fun saveTags(id: Long, tags: List<String>) {
        prefs.edit().putString("tags_$id", tags.joinToString(",")).apply()
    }

    /** [title] null removes the override; [dateSec] null keeps whatever date is set already. */
    fun save(id: Long, title: String?, dateSec: Long?, tags: List<String>, shareable: Boolean) {
        val edit = prefs.edit()
        if (title == null) edit.remove("title_$id") else edit.putString("title_$id", title)
        if (dateSec != null) edit.putLong("date_$id", dateSec)
        edit.putString("tags_$id", tags.joinToString(","))
        edit.putBoolean("private_$id", !shareable)
        edit.apply()
    }
}

/** The subtitle file and delay chosen for each video. */
class SubtitleStore(context: Context) {
    private val prefs = context.getSharedPreferences("veyra_subs", Context.MODE_PRIVATE)

    fun uri(id: Long): String? = prefs.getString("uri_$id", null)
    fun delayMs(id: Long): Long = prefs.getLong("delay_$id", 0L)
    fun setUri(id: Long, uri: String?) = prefs.edit().putString("uri_$id", uri).apply()
    fun setDelayMs(id: Long, ms: Long) = prefs.edit().putLong("delay_$id", ms).apply()
}

/** How often each part of a video has been played. */
class HeatStore(context: Context) {
    private val prefs = context.getSharedPreferences("veyra_heat", Context.MODE_PRIVATE)

    fun load(id: Long): IntArray = Heat.decode(prefs.getString("h_$id", null))

    fun save(id: Long, counts: IntArray) {
        prefs.edit().putString("h_$id", Heat.encode(counts)).apply()
    }
}

/** Time watched and listened per day, shown in the graph. Writes are batched via [flush]. */
class WatchStats(context: Context) {
    private val prefs = context.getSharedPreferences("veyra_stats", Context.MODE_PRIVATE)
    private var pendingMs = 0L
    private var pendingListenMs = 0L

    fun add(ms: Long) {
        if (ms > 0) pendingMs += ms
    }

    /** Music, and videos played with the picture turned off. */
    fun addListening(ms: Long) {
        if (ms > 0) pendingListenMs += ms
    }

    fun flush() {
        flushStudy()
        if (pendingMs <= 0L && pendingListenMs <= 0L) return
        val today = LocalDate.now()
        prefs.edit()
            .putLong(key(today), prefs.getLong(key(today), 0L) + pendingMs)
            .putLong(listenKey(today), prefs.getLong(listenKey(today), 0L) + pendingListenMs)
            .apply()
        pendingMs = 0L
        pendingListenMs = 0L
    }

    // ---- study time, per subject ----
    private val pendingStudy = HashMap<String, Long>()

    fun addStudy(subject: String, ms: Long) {
        if (ms > 0) pendingStudy[subject] = (pendingStudy[subject] ?: 0L) + ms
    }

    /** Epoch day -> subject -> time spent playing its lectures, including time not yet saved. */
    fun studyDays(): Map<Long, Map<String, Long>> {
        val days = HashMap<Long, HashMap<String, Long>>()
        fun put(day: Long, subject: String, ms: Long) {
            val bySubject = days.getOrPut(day) { HashMap() }
            bySubject[subject] = (bySubject[subject] ?: 0L) + ms
        }
        prefs.all.forEach { (key, value) ->
            if (!key.startsWith("s_") || value !is Long) return@forEach
            val day = key.substring(2).substringBefore('|').toLongOrNull() ?: return@forEach
            put(day, key.substringAfter('|'), value)
        }
        val today = LocalDate.now().toEpochDay()
        pendingStudy.forEach { (subject, ms) -> put(today, subject, ms) }
        return days
    }

    private fun flushStudy() {
        if (pendingStudy.isEmpty()) return
        val today = LocalDate.now().toEpochDay()
        val edit = prefs.edit()
        pendingStudy.forEach { (subject, ms) ->
            val key = "s_$today|$subject"
            edit.putLong(key, prefs.getLong(key, 0L) + ms)
        }
        edit.apply()
        pendingStudy.clear()
    }

    /** The last seven days, oldest first, including time not yet flushed. */
    fun last7(): List<DayWatch> {
        val today = LocalDate.now()
        return (6 downTo 0).map { back ->
            val date = today.minusDays(back.toLong())
            val watched = prefs.getLong(key(date), 0L)
            val listened = prefs.getLong(listenKey(date), 0L)
            if (back == 0) DayWatch(date, watched + pendingMs, listened + pendingListenMs)
            else DayWatch(date, watched, listened)
        }
    }

    private fun key(date: LocalDate) = "w_$date"
    private fun listenKey(date: LocalDate) = "l_$date"
}

/** Per-video description (the "Description" bar) and local comments. */
class NotesStore(context: Context) {
    private val prefs = context.getSharedPreferences("veyra_notes", Context.MODE_PRIVATE)

    fun description(id: Long): String = prefs.getString("desc_$id", "") ?: ""
    fun setDescription(id: Long, text: String) {
        prefs.edit().putString("desc_$id", text).apply()
    }

    fun comments(id: Long): List<Comment> {
        val raw = prefs.getString("comments_$id", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Comment(o.getLong("p"), o.getString("t"), o.getLong("c"))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun setComments(id: Long, comments: List<Comment>) {
        val arr = JSONArray()
        comments.forEach {
            arr.put(JSONObject().put("p", it.positionMs).put("t", it.text).put("c", it.createdAt))
        }
        prefs.edit().putString("comments_$id", arr.toString()).apply()
    }
}
