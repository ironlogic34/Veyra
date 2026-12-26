package com.ironlogic.veyra.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ironlogic.veyra.player.AspectMode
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

    // ---- appearance ----
    /** Theme colour: hue in degrees (0..360). */
    var accentHue by floatPref("accent_hue", 249f)
    /** 0 = soft pastel, 1 = vivid. */
    var accentVibrance by floatPref("accent_vibrance", 0.6f)
    /** Hue distance (degrees) between the two ends of the accent gradient. */
    var accentSpread by floatPref("accent_spread", 93f)
    var backgroundStyle by enumPref("background_style", BackgroundStyle.Aurora, BackgroundStyle.entries)
    /** 0 = very see-through glass, 1 = dense glass. */
    var glassIntensity by floatPref("glass_intensity", 0.5f)
    /** 0 = square corners, 50 = full pill / circle. */
    var buttonRadius by intPref("button_radius", 50)
    var ambientGlow by boolPref("ambient_glow", true)
    var profileName by stringPref("profile_name", "Veyra user")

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

    // ---- pinned folders ----
    var pinnedFolders: Set<String> by Pref(
        prefs, "pinned_folders", emptySet<String>(),
        { p, k, d -> p.getStringSet(k, d)?.toSet() ?: d },
        { e, k, v -> e.putStringSet(k, v.toSet()) },
    )
}

/** Minutes watched per day, shown in the tablet graph. Writes are batched via [flush]. */
class WatchStats(context: Context) {
    private val prefs = context.getSharedPreferences("veyra_stats", Context.MODE_PRIVATE)
    private var pendingMs = 0L

    fun add(ms: Long) {
        if (ms > 0) pendingMs += ms
    }

    fun flush() {
        if (pendingMs <= 0L) return
        val key = key(LocalDate.now())
        prefs.edit().putLong(key, prefs.getLong(key, 0L) + pendingMs).apply()
        pendingMs = 0L
    }

    /** The last seven days, oldest first, including time not yet flushed. */
    fun last7(): List<DayWatch> {
        val today = LocalDate.now()
        return (6 downTo 0).map { back ->
            val date = today.minusDays(back.toLong())
            val stored = prefs.getLong(key(date), 0L)
            DayWatch(date, if (back == 0) stored + pendingMs else stored)
        }
    }

    private fun key(date: LocalDate) = "w_$date"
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
