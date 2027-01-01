package com.ironlogic.veyra.ui.screens

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import androidx.media3.ui.PlayerView
import com.ironlogic.veyra.VeyraViewModel
import kotlinx.coroutines.delay
import kotlin.math.max

/** The colour along each edge of the picture right now. */
data class AmbientColors(val left: Color, val top: Color, val right: Color, val bottom: Color) {
    companion object {
        val Off = AmbientColors(Color.Transparent, Color.Transparent, Color.Transparent, Color.Transparent)
    }
}

private const val SAMPLE_W = 16
private const val SAMPLE_H = 9

/** Reads a tiny copy of the frame a few times a second, which costs very little. */
@Composable
internal fun AmbientSampler(vm: VeyraViewModel, view: () -> PlayerView?) {
    val on = vm.settings.ambientGlow
    val playing = vm.player.isPlaying
    val id = vm.player.current?.id
    val audioOnly = vm.player.audioOnly
    LaunchedEffect(on, playing, id, audioOnly) {
        if (!on || audioOnly || id == null) {
            vm.ambient = AmbientColors.Off
            return@LaunchedEffect
        }
        val small = Bitmap.createBitmap(SAMPLE_W, SAMPLE_H, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(SAMPLE_W * SAMPLE_H)
        var tries = 0
        // While paused the picture does not change: a few reads after a seek are enough.
        while (playing || tries < 8) {
            val texture = view()?.videoSurfaceView as? TextureView
            if (texture != null && texture.isAvailable) {
                texture.getBitmap(small)
                small.getPixels(pixels, 0, SAMPLE_W, 0, 0, SAMPLE_W, SAMPLE_H)
                vm.ambient = AmbientColors(
                    left = average(pixels, 0..2, 0 until SAMPLE_H, vm.invertColors),
                    top = average(pixels, 0 until SAMPLE_W, 0..1, vm.invertColors),
                    right = average(pixels, SAMPLE_W - 3 until SAMPLE_W, 0 until SAMPLE_H, vm.invertColors),
                    bottom = average(pixels, 0 until SAMPLE_W, SAMPLE_H - 2 until SAMPLE_H, vm.invertColors),
                )
            }
            tries++
            delay(220)
        }
    }
}

private fun average(pixels: IntArray, xs: IntRange, ys: IntRange, invert: Boolean): Color {
    var r = 0
    var g = 0
    var b = 0
    var n = 0
    for (y in ys) for (x in xs) {
        val c = pixels[y * SAMPLE_W + x]
        r += (c shr 16) and 0xFF
        g += (c shr 8) and 0xFF
        b += c and 0xFF
        n++
    }
    if (invert) {
        r = 255 * n - r
        g = 255 * n - g
        b = 255 * n - b
    }
    // A little more saturated than the picture, so the light reads as colour and not as grey.
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV(r / n, g / n, b / n, hsv)
    return Color.hsv(hsv[0], (hsv[1] * 1.35f).coerceAtMost(1f), (hsv[2] * 1.15f).coerceAtMost(1f))
}

/** The colours slide into each other slowly, like light in a thick liquid. */
@Composable
private fun animatedAmbient(vm: VeyraViewModel): List<State<Color>> {
    val c = vm.ambient
    return listOf(c.left, c.top, c.right, c.bottom).map {
        animateColorAsState(it, tween(700), label = "ambient")
    }
}

/**
 * Light from the four edges of a rectangle. [reach] is how far it travels and [strength] how bright
 * it is. [outward] draws it around the box, otherwise from the box's edges towards its middle.
 */
private fun DrawScope.edgeLight(colors: List<State<Color>>, strength: Float, reach: Float, outward: Boolean) {
    val (left, top, right, bottom) = colors.map { s ->
        val c = s.value
        c.copy(alpha = c.alpha * strength.coerceIn(0f, 1f))
    }
    val w = size.width
    val h = size.height
    val clear = Color.Transparent
    if (reach <= 0f) return
    if (outward) {
        drawRect(Brush.horizontalGradient(listOf(clear, left), -reach, 0f), Offset(-reach, 0f), Size(reach, h))
        drawRect(Brush.horizontalGradient(listOf(right, clear), w, w + reach), Offset(w, 0f), Size(reach, h))
        drawRect(Brush.verticalGradient(listOf(clear, top), -reach, 0f), Offset(0f, -reach), Size(w, reach))
        drawRect(Brush.verticalGradient(listOf(bottom, clear), h, h + reach), Offset(0f, h), Size(w, reach))
    } else {
        drawRect(Brush.horizontalGradient(listOf(left, clear), 0f, reach), Offset.Zero, Size(reach, h))
        drawRect(Brush.horizontalGradient(listOf(clear, right), w - reach, w), Offset(w - reach, 0f), Size(reach, h))
        drawRect(Brush.verticalGradient(listOf(top, clear), 0f, reach), Offset.Zero, Size(w, reach))
        drawRect(Brush.verticalGradient(listOf(clear, bottom), h - reach, h), Offset(0f, h - reach), Size(w, reach))
    }
}

/** Behind the picture: fills the black bars with the picture's own colours. */
private fun Modifier.ambientInside(colors: List<State<Color>>, strength: Float, spread: Float): Modifier =
    drawBehind { edgeLight(colors, strength, max(size.width, size.height) * (0.12f + 0.38f * spread), false) }

/** Around the tablet's player frame. */
private fun Modifier.ambientOutside(colors: List<State<Color>>, strength: Float, spread: Float): Modifier =
    drawBehind { edgeLight(colors, strength, (16f + 64f * spread).dp.toPx(), true) }

/** The glow as its own piece: [outward] around the box it fills, otherwise inside it. */
@Composable
internal fun AmbientGlow(vm: VeyraViewModel, outward: Boolean, modifier: Modifier) {
    val settings = vm.settings
    if (!settings.ambientGlow || vm.inPip) return
    val colors = animatedAmbient(vm)
    Box(
        if (outward) {
            modifier.ambientOutside(colors, settings.ambientStrength, settings.ambientSpread)
        } else {
            modifier.ambientInside(colors, settings.ambientStrength, settings.ambientSpread)
        },
    )
}
