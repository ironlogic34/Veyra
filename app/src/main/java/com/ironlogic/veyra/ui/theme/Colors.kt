package com.ironlogic.veyra.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.ironlogic.veyra.data.AppSettings
import com.ironlogic.veyra.data.BackgroundStyle

/**
 * Veyra's palette. The two accent colours come from the Settings colour bars, so changing the
 * hue recolours the whole app live: every composable that reads [Violet] or [Pink] is redrawn
 * automatically because the settings are Compose state.
 *
 * ([Violet] is the first accent colour and [Pink] the second end of the gradient, whatever hue
 * the user picks; the names are kept from the default violet-to-pink theme.)
 */
object VeyraColors {
    /** Set once by the ViewModel before any UI is drawn. */
    var settings: AppSettings? = null

    private val hue: Float get() = settings?.accentHue ?: 249f
    /** The theme colour's hue, for colours derived from it. */
    val hueNow: Float get() = hue
    private val vibrance: Float get() = settings?.accentVibrance ?: 0.6f
    private val spread: Float get() = settings?.accentSpread ?: 93f

    val Violet: Color get() = Color.hsv(hue.mod(360f), 0.20f + 0.45f * vibrance, 1f)
    val Pink: Color get() = Color.hsv((hue + spread).mod(360f), 0.25f + 0.50f * vibrance, 1f)
    val OnAccent = Color(0xFF14102B)
    val Blue = Color(0xFF6C9CFF)

    /** Deep tint of the accent, used for the aurora background glow. */
    val Deep: Color get() = Color.hsv(hue.mod(360f), 0.55f, 0.16f)

    val Bg: Color
        get() = if (settings?.backgroundStyle == BackgroundStyle.Amoled) Color.Black else Color(0xFF0A0B10)
    val BgRaised = Color(0xFF12141B)
    val Surface = Color(0xFF181B24)

    /** 0..1: how dense the frosted-glass panels are. */
    val glass: Float get() = settings?.glassIntensity ?: 0.5f

    val TextPrimary = Color(0xFFF2F3F8)
    val TextSecondary = Color(0xFFA6A9B8)
    val TextMuted = Color(0xFF6E7183)

    val GlassBorder = Color.White.copy(alpha = 0.16f)

    // Neumorphic light/dark shadow tones for the dark surface.
    val NeuLight = Color(0xFF262A36)
    val NeuDark = Color(0xFF050608)

    fun accentHorizontal(): Brush = Brush.horizontalGradient(listOf(Violet, Pink))
    fun accentDiagonal(): Brush = Brush.linearGradient(listOf(Violet, Pink))
}

/** One-tap colour moods for the Settings screen: hue, vibrance, spread. */
data class ColorMood(val name: String, val hue: Float, val vibrance: Float, val spread: Float)

val ColorMoods = listOf(
    ColorMood("Aurora", 249f, 0.60f, 93f),
    ColorMood("Sunset", 14f, 0.75f, 40f),
    ColorMood("Ocean", 205f, 0.70f, 50f),
    ColorMood("Mint", 150f, 0.55f, 55f),
    ColorMood("Rose", 335f, 0.60f, 35f),
    ColorMood("Gold", 45f, 0.80f, 25f),
    ColorMood("Mono", 220f, 0.00f, 0f),
)
