package com.ironlogic.veyra.ui.screens

import android.graphics.Bitmap
import android.graphics.RuntimeShader
import android.os.Build
import android.view.TextureView
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.media3.ui.PlayerView
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.Trace
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/** Places around the picture that light comes from: 4 on top, 2 right, 4 below, 2 left, clockwise. */
private const val SPOTS = 12

/** The colour at each spot right now; empty = no light. */
data class AmbientColors(val spots: List<Color>) {
    companion object {
        val Off = AmbientColors(emptyList())
    }
}

private const val SAMPLE_W = 16
private const val SAMPLE_H = 9

/** Which part of the tiny frame feeds each spot. */
private val Regions: List<Pair<IntRange, IntRange>> =
    (0..3).map { (it * 4..it * 4 + 3) to (0..1) } +
        listOf((13..15) to (0..3), (13..15) to (4..8)) +
        (3 downTo 0).map { (it * 4..it * 4 + 3) to (7..8) } +
        listOf((0..2) to (4..8), (0..2) to (0..3))

/** Reads a tiny copy of the frame a few times a second, which costs very little. */
@Composable
internal fun AmbientSampler(vm: VeyraViewModel, view: () -> PlayerView?) {
    val on = vm.settings.ambientGlow
    val playing = vm.player.isPlaying
    val id = vm.player.current?.id
    val audioOnly = vm.player.audioOnly
    LaunchedEffect(on, playing, id, audioOnly, vm.invertColors) {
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
                vm.ambient = AmbientColors(vivid(pixels, vm.invertColors))
            }
            tries++
            delay(200)
        }
    }
}

/** The average of each region, pushed apart from each other and saturated so the light has contrast. */
private fun vivid(pixels: IntArray, invert: Boolean): List<Color> {
    val raw = Regions.map { (xs, ys) ->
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
        val rgb = floatArrayOf(r / (255f * n), g / (255f * n), b / (255f * n))
        if (invert) for (i in 0..2) rgb[i] = 1f - rgb[i]
        rgb
    }
    val mean = FloatArray(3) { i -> raw.sumOf { it[i].toDouble() }.toFloat() / raw.size }
    return raw.map { rgb ->
        val apart = IntArray(3) { i -> ((mean[i] + (rgb[i] - mean[i]) * 1.5f).coerceIn(0f, 1f) * 255).toInt() }
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV(apart[0], apart[1], apart[2], hsv)
        // Greys stay grey; anything with a colour gets much more of it.
        val saturation = if (hsv[1] < 0.06f) hsv[1] else (hsv[1] * 1.7f).coerceAtMost(1f)
        Color.hsv(hsv[0], saturation, (hsv[2] * 1.3f + 0.08f).coerceAtMost(1f))
    }
}

/** What moves: the time, and the colours on their way to the newest ones. */
private class Flow {
    var time = 0f
    var shown = 0f
    val tint = FloatArray(SPOTS * 3)

    fun step(target: List<Color>, seconds: Float) {
        time = (time + seconds) % 600f
        val k = 1f - exp(-seconds * 3f)
        val visible = if (target.isEmpty()) 0f else 1f
        shown += (visible - shown) * k
        target.forEachIndexed { i, c ->
            tint[i * 3] += (c.red - tint[i * 3]) * k
            tint[i * 3 + 1] += (c.green - tint[i * 3 + 1]) * k
            tint[i * 3 + 2] += (c.blue - tint[i * 3 + 2]) * k
        }
    }
}

private fun spots(box: Rect): FloatArray {
    val out = FloatArray(SPOTS * 2)
    var n = 0
    fun put(x: Float, y: Float) {
        out[n++] = x
        out[n++] = y
    }
    for (i in 0..3) put(box.left + box.width * (i + 0.5f) / 4f, box.top)
    for (i in 0..1) put(box.right, box.top + box.height * (i + 0.5f) / 2f)
    for (i in 0..3) put(box.right - box.width * (i + 0.5f) / 4f, box.bottom)
    for (i in 0..1) put(box.left, box.bottom - box.height * (i + 0.5f) / 2f)
    return out
}

@RequiresApi(33)
private class Liquid {
    private val shader = RuntimeShader(AMBIENT_SHADER)
    private val brush = ShaderBrush(shader)

    fun DrawScope.draw(flow: Flow, box: Rect, strength: Float, reach: Float, outset: Float) {
        shader.setFloatUniform("box", box.left, box.top, box.right, box.bottom)
        shader.setFloatUniform("time", flow.time)
        shader.setFloatUniform("strength", strength * flow.shown)
        shader.setFloatUniform("reach", reach)
        shader.setFloatUniform("wave", 68f * density)
        shader.setFloatUniform("unit", 76f * density)
        shader.setFloatUniform("spot", spots(box))
        shader.setFloatUniform("tint", flow.tint)
        drawRect(brush, Offset(-outset, -outset), Size(size.width + outset * 2, size.height + outset * 2))
    }
}

/** For Android 12 and older, which has no custom shaders: drifting pools of light. */
private fun DrawScope.pools(flow: Flow, box: Rect, strength: Float, reach: Float) {
    val at = spots(box)
    for (i in 0 until SPOTS) {
        val turn = flow.time * 0.6f + i * (2f * PI.toFloat() / SPOTS) * 5f
        val centre = Offset(at[i * 2] + cos(turn) * reach * 0.25f, at[i * 2 + 1] + sin(turn * 1.3f) * reach * 0.25f)
        val radius = reach * (1.35f + 0.35f * sin(turn * 0.7f))
        val colour = Color(flow.tint[i * 3], flow.tint[i * 3 + 1], flow.tint[i * 3 + 2])
        drawCircle(
            Brush.radialGradient(
                listOf(colour.copy(alpha = (strength * flow.shown * 0.6f).coerceIn(0f, 1f)), Color.Transparent),
                center = centre,
                radius = radius,
            ),
            radius,
            centre,
        )
    }
}

/**
 * Liquid light flowing away from a picture. [box] says where the picture is, in this piece's own
 * coordinates (null = nowhere yet); [outsetDp] lets the light run past the edges, under the system bars.
 */
@Composable
internal fun AmbientGlow(
    vm: VeyraViewModel,
    modifier: Modifier,
    outsetDp: Int = 0,
    box: DrawScope.() -> Rect?,
) {
    val settings = vm.settings
    if (!settings.ambientGlow || vm.inPip) return
    val flow = remember { Flow() }
    var frame by remember { mutableFloatStateOf(0f) }
    val playing = vm.player.isPlaying
    val target = vm.ambient.spots
    // Flows while the video plays; when paused it settles and stops, to spare the battery.
    LaunchedEffect(playing, if (playing) Unit else target) {
        var last = 0L
        var settling = 0f
        while (playing || settling < 1.5f) {
            withFrameNanos { now ->
                if (last == 0L) {
                    last = now
                } else if (now - last >= 30_000_000L) {
                    val seconds = ((now - last) / 1e9f).coerceAtMost(0.1f)
                    last = now
                    settling += seconds
                    flow.step(vm.ambient.spots, seconds)
                    frame += 1f
                }
            }
        }
    }
    val liquid = remember {
        if (Build.VERSION.SDK_INT >= 33) {
            runCatching { Liquid() }.onFailure { Trace.add("Ambient shader: ${it.message}") }.getOrNull()
        } else {
            null
        }
    }
    Box(
        modifier.drawBehind {
            if (frame < 0f || flow.shown <= 0.01f) return@drawBehind
            val rect = box() ?: return@drawBehind
            val strength = settings.ambientStrength.coerceIn(0f, 1f)
            val reach = max(size.width, size.height) * (0.14f + 0.56f * settings.ambientSpread)
            if (Build.VERSION.SDK_INT >= 33 && liquid != null) {
                with(liquid) { draw(flow, rect, strength, reach, outsetDp * density) }
            } else {
                pools(flow, rect, strength, reach)
            }
        },
    )
}

private const val AMBIENT_SHADER = """
uniform float4 box;
uniform float time;
uniform float strength;
uniform float reach;
uniform float wave;
uniform float unit;
uniform float2 spot[12];
uniform float3 tint[12];

float hash(float2 p) {
    float3 q = fract(float3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x),
               mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y);
}
float fbm(float2 p) {
    return (noise(p) * 0.6 + noise(p * 2.03 + float2(17.0, 9.0)) * 0.3
        + noise(p * 4.1 + float2(3.0, 31.0)) * 0.1);
}

half4 main(float2 p) {
    float2 q = p / unit;
    // Two slow streams of noise push every pixel about, which is what makes the edge wavy.
    float2 push = float2(
        fbm(q * 1.1 + float2(time * 0.31, -time * 0.19)),
        fbm(q * 1.1 + float2(-time * 0.23, time * 0.27) + 5.2)) - 0.5;
    float2 w = p + push * wave * 2.0;

    float2 mid = (box.xy + box.zw) * 0.5;
    float2 halfSize = (box.zw - box.xy) * 0.5;
    // Rounded-rectangle distance keeps the colour field following curved video corners.
    float radius = min(min(halfSize.x, halfSize.y) * 0.22, unit * 0.55);
    float2 d = abs(w - mid) - halfSize + radius;
    float dist = length(max(d, float2(0.0))) + min(max(d.x, d.y), 0.0) - radius;
    float away = max(dist, 0.0);

    float3 sum = float3(0.0);
    float total = 0.0;
    for (int i = 0; i < 12; i++) {
        float2 gap = (w - spot[i]) / unit;
        float k = 1.0 / (dot(gap, gap) + 0.12);
        k = k * k;
        sum += tint[i] * k;
        total += k;
    }
    float3 colour = sum / total;

    // Rings that travel outwards, bent by the noise so they never look like circles.
    float ripple = sin(away / (unit * 0.2) - time * 2.2 + fbm(q * 1.6 - time * 0.12) * 9.0);
    ripple = 0.5 + 0.5 * ripple;
    float fade = reach * (0.9 + 0.95 * fbm(q * 1.4 + float2(0.0, time * 0.25)));
    float glow = exp(-away / fade) * (0.78 + 0.72 * ripple * ripple);
    float rim = exp(-away / (reach * 0.22));

    float alpha = clamp(strength * (glow + rim * 0.62), 0.0, 1.0);
    float3 rgb = clamp(colour * (1.05 + 0.34 * ripple + 0.42 * rim), 0.0, 1.0);
    return half4(half3(rgb * alpha), half(alpha));
}
"""
