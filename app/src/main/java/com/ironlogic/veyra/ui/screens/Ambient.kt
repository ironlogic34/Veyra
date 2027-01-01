package com.ironlogic.veyra.ui.screens

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.media3.ui.PlayerView
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.ui.components.LiquidState
import kotlinx.coroutines.delay

/** The twelve colours sampled around the edge of the current video frame. */
data class AmbientColors(val spots: List<Color>) {
    companion object {
        val Off = AmbientColors(emptyList())
    }
}

private const val SAMPLE_W = 24
private const val SAMPLE_H = 14

/** Top edge, right edge, bottom edge and left edge, sampled clockwise. */
private val Regions: List<Pair<IntRange, IntRange>> =
    (0..3).map { (it * 6..it * 6 + 5) to (0..2) } +
        listOf((21..23) to (0..6), (21..23) to (7..13)) +
        (3 downTo 0).map { (it * 6..it * 6 + 5) to (11..13) } +
        listOf((0..2) to (7..13), (0..2) to (0..6))

/**
 * Samples the video into the shared liquid background state. No glow view or extra overlay is
 * drawn here: the app background shader consumes these colours directly.
 */
@Composable
internal fun AmbientSampler(vm: VeyraViewModel, view: () -> PlayerView?) {
    val enabled = vm.settings.ambientGlow
    val playing = vm.player.isPlaying
    val videoId = vm.player.current?.id
    val audioOnly = vm.player.audioOnly
    val invert = vm.invertColors

    LaunchedEffect(enabled, playing, videoId, audioOnly, invert) {
        if (!enabled || audioOnly || videoId == null) {
            vm.ambient = AmbientColors.Off
            LiquidState.offerAmbient(emptyList())
            return@LaunchedEffect
        }

        val bitmap = Bitmap.createBitmap(SAMPLE_W, SAMPLE_H, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(SAMPLE_W * SAMPLE_H)
        var attempts = 0
        try {
            // During playback follow scene changes. When paused, refresh for a short period
            // so seeks and newly displayed frames still update the ambient palette.
            while (playing || attempts < 10) {
                val texture = view()?.videoSurfaceView as? TextureView
                if (texture != null && texture.isAvailable) {
                    val frame = runCatching { texture.getBitmap(bitmap) }.getOrNull()
                    if (frame != null) {
                        bitmap.getPixels(pixels, 0, SAMPLE_W, 0, 0, SAMPLE_W, SAMPLE_H)
                        val colors = vivid(pixels, invert)
                        vm.ambient = AmbientColors(colors)
                        LiquidState.offerAmbient(
                            colors,
                            edgePositions(
                                texture,
                                LiquidState.width.coerceAtLeast(1f),
                                LiquidState.height.coerceAtLeast(1f),
                            ),
                        )
                    }
                }
                attempts++
                delay(180)
            }
        } finally {
            bitmap.recycle()
        }
    }
}

/** Maps the twelve samples to the real video frame, in whole-window normalized coordinates. */
private fun edgePositions(texture: TextureView, screenWidth: Float, screenHeight: Float): List<Offset> {
    val location = IntArray(2)
    texture.getLocationInWindow(location)
    val left = location[0].toFloat()
    val top = location[1].toFloat()
    val width = texture.width.toFloat().coerceAtLeast(1f)
    val height = texture.height.toFloat().coerceAtLeast(1f)
    fun point(x: Float, y: Float) = Offset(
        ((left + width * x) / screenWidth).coerceIn(-0.25f, 1.25f),
        ((top + height * y) / screenHeight).coerceIn(-0.25f, 1.25f),
    )
    return listOf(
        point(0.125f, 0f), point(0.375f, 0f), point(0.625f, 0f), point(0.875f, 0f),
        point(1f, 0.25f), point(1f, 0.75f),
        point(0.875f, 1f), point(0.625f, 1f), point(0.375f, 1f), point(0.125f, 1f),
        point(0f, 0.75f), point(0f, 0.25f),
    )
}

/** Pulls regional colours apart in hue and brightness without turning grey scenes neon. */
private fun vivid(pixels: IntArray, invert: Boolean): List<Color> {
    val raw = Regions.map { (xs, ys) ->
        var r = 0
        var g = 0
        var b = 0
        var count = 0
        for (y in ys) for (x in xs) {
            val color = pixels[y * SAMPLE_W + x]
            r += (color shr 16) and 0xFF
            g += (color shr 8) and 0xFF
            b += color and 0xFF
            count++
        }
        val rgb = floatArrayOf(
            r / (255f * count),
            g / (255f * count),
            b / (255f * count),
        )
        if (invert) for (i in 0..2) rgb[i] = 1f - rgb[i]
        rgb
    }
    val mean = FloatArray(3) { channel ->
        raw.sumOf { it[channel].toDouble() }.toFloat() / raw.size
    }

    return raw.map { rgb ->
        val separated = IntArray(3) { channel ->
            ((mean[channel] + (rgb[channel] - mean[channel]) * 1.65f)
                .coerceIn(0f, 1f) * 255f).toInt()
        }
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV(separated[0], separated[1], separated[2], hsv)
        val saturation = if (hsv[1] < 0.055f) hsv[1] else (hsv[1] * 1.65f).coerceAtMost(1f)
        val value = (hsv[2] * 1.18f + 0.06f).coerceAtMost(1f)
        Color.hsv(hsv[0], saturation, value)
    }
}
