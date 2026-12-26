package com.ironlogic.veyra.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.provider.Settings
import android.view.WindowManager
import kotlin.math.roundToInt

/** Finds the Activity behind a (possibly wrapped) Context. */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Screen brightness (this app's window only) and media volume, as fractions 0..1.
 * Used by the brightness / volume drag gestures on the player.
 */
class SystemControls(context: Context) {
    private val appContext = context.applicationContext
    private val activity: Activity? = context.findActivity()
    private val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    fun volumeFraction(): Float {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    fun setVolumeFraction(fraction: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val level = (fraction.coerceIn(0f, 1f) * max).roundToInt()
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
    }

    fun brightnessFraction(): Float {
        val window = activity?.window ?: return 0.5f
        val own = window.attributes.screenBrightness
        if (own >= 0f) return own
        return try {
            Settings.System.getInt(appContext.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
        } catch (_: Settings.SettingNotFoundException) {
            0.5f
        }
    }

    fun setBrightnessFraction(fraction: Float) {
        val window = activity?.window ?: return
        val params = window.attributes
        params.screenBrightness = fraction.coerceIn(0.02f, 1f)
        window.attributes = params
    }

    fun resetBrightness() {
        val window = activity?.window ?: return
        val params = window.attributes
        params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = params
    }
}
