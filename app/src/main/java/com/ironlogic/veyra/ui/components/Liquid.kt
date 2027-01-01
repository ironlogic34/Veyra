package com.ironlogic.veyra.ui.components

import android.app.ActivityManager
import android.content.Context
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ironlogic.veyra.data.FolderAnim
import com.ironlogic.veyra.data.GlassEffect
import com.ironlogic.veyra.data.LiquidPalette
import com.ironlogic.veyra.ui.theme.Motion
import com.ironlogic.veyra.ui.theme.VeyraColors
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.exp
import androidx.compose.ui.graphics.lerp

/** The glass look in use on this device (never [GlassEffect.Auto]). */
val LocalGlass = compositionLocalOf { GlassEffect.Light }

/** "Auto" means full glass where the phone can do it comfortably. */
fun resolveGlass(context: Context, wanted: GlassEffect): GlassEffect {
    val capable = Build.VERSION.SDK_INT >= 33
    return when (wanted) {
        GlassEffect.Off -> GlassEffect.Off
        GlassEffect.Light -> GlassEffect.Light
        GlassEffect.Full -> if (capable) GlassEffect.Full else GlassEffect.Light
        GlassEffect.Auto -> {
            val weak = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
            if (capable && !weak) GlassEffect.Full else GlassEffect.Light
        }
    }
}

/** The liquid's clock and colours, shared so every glass panel bends exactly what is behind it. */
object LiquidState {
    var seconds by mutableFloatStateOf(0f)
    var width by mutableFloatStateOf(1f)
    var height by mutableFloatStateOf(1f)
    var colors by mutableStateOf(listOf(Color(0xFF8E7CFF), Color(0xFFFF7CC0), Color(0xFF4FD8C0)))
    var base by mutableStateOf(Color(0xFF0A0B10))
    var ambientColors by mutableStateOf(List(12) { Color.Black })
    var ambientPositions by mutableStateOf(defaultAmbientPositions())
    var ambientAmount by mutableFloatStateOf(0f)
    var ambientStrength by mutableFloatStateOf(0.72f)
    var ambientSpread by mutableFloatStateOf(1f)

    private var targetAmbient = List(12) { Color.Black }
    private var targetPositions = defaultAmbientPositions()
    private var targetAmount = 0f

    private fun defaultAmbientPositions() = listOf(
        Offset(0.125f, 0f), Offset(0.375f, 0f), Offset(0.625f, 0f), Offset(0.875f, 0f),
        Offset(1f, 0.25f), Offset(1f, 0.75f),
        Offset(0.875f, 1f), Offset(0.625f, 1f), Offset(0.375f, 1f), Offset(0.125f, 1f),
        Offset(0f, 0.75f), Offset(0f, 0.25f),
    )

    /** Video edge samples are inputs to the same flowing shader, never a separate overlay. */
    fun offerAmbient(colors: List<Color>, positions: List<Offset> = defaultAmbientPositions()) {
        targetAmbient = if (colors.size == 12) colors else List(12) { Color.Black }
        targetPositions = if (colors.size == 12 && positions.size == 12) positions else defaultAmbientPositions()
        targetAmount = if (colors.size == 12) 1f else 0f
    }

    /** One shared clock advances both liquid motion and the smoothed video palette/positions. */
    fun advance(seconds: Float, speed: Float) {
        if (speed > 0f) this.seconds = (this.seconds + seconds * speed) % 3600f
        val k = 1f - exp(-seconds.coerceIn(0f, 0.1f) * 3.6f)
        ambientColors = List(12) { i -> lerp(ambientColors[i], targetAmbient[i], k) }
        ambientPositions = List(12) { i ->
            Offset(
                ambientPositions[i].x + (targetPositions[i].x - ambientPositions[i].x) * k,
                ambientPositions[i].y + (targetPositions[i].y - ambientPositions[i].y) * k,
            )
        }
        ambientAmount += (targetAmount - ambientAmount) * k
    }
}

/*
 * A slow, thick colour flow (noise that bends itself), and, when uGlass is 1, a glass lens over
 * it: near the rounded edge the picture behind is pulled inwards and the rim catches light.
 */
private const val LIQUID_SHADER = """
uniform float2 uRes;
uniform float2 uOrigin;
uniform float2 uSize;
uniform float uRadius;
uniform float uTime;
uniform float uGlass;
uniform float uScale;
uniform float3 uA;
uniform float3 uB;
uniform float3 uC;
uniform float3 uBase;
uniform float3 uAmbient[12];
uniform float2 uAmbientPos[12];
uniform float uAmbientAmount;
uniform float uAmbientSpread;

// No sin() here: with large arguments it loses precision on some phone graphics chips and the
// noise breaks into straight lines.
float hash(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float noise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    float top = mix(hash(i), hash(i + float2(1.0, 0.0)), f.x);
    float bottom = mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x);
    return mix(top, bottom, f.y);
}

float fbm(float2 p) {
    float v = 0.0;
    float a = 0.55;
    for (int i = 0; i < 3; i++) {
        v += a * noise(p);
        // Each finer layer is turned a little, so grid lines never stack up.
        p = float2(1.6 * p.x - 1.2 * p.y, 1.2 * p.x + 1.6 * p.y) + float2(3.1, 1.7);
        a *= 0.45;
    }
    return v;
}

float3 liquid(float2 xy) {
    float2 p = xy / max(uRes.x, uRes.y) * 2.8;
    float t = uTime * 0.055;
    float2 q = float2(fbm(p + float2(t, t * 0.6)), fbm(p + float2(5.2, 1.3) - float2(t * 0.7, t)));
    float2 r = float2(
        fbm(p + 2.6 * q + float2(1.7, 9.2) + float2(t * 0.8, 0.0)),
        fbm(p + 2.6 * q + float2(8.3, 2.8) - float2(0.0, t * 0.6))
    );
    float f = fbm(p + 2.8 * r);
    float3 col = mix(uBase, uA, smoothstep(0.30, 0.85, f));
    col = mix(col, uB, smoothstep(0.44, 0.86, q.x) * 0.94);
    col = mix(col, uC, smoothstep(0.48, 0.90, r.y) * 0.86);

    // Video colours become part of this same flowing field. Each sampled edge colour
    // softly influences its nearest region and blends into the palette over time.
    float2 uv = xy / max(uRes, float2(1.0));
    float3 ambient = float3(0.0);
    float ambientWeight = 0.0;
    for (int i = 0; i < 12; i++) {
        float2 delta = (uv - uAmbientPos[i]) * float2(1.15, 1.15) / max(uAmbientSpread, 0.3);
        float weight = 1.0 / (dot(delta, delta) + 0.035);
        weight *= weight;
        ambient += uAmbient[i] * weight;
        ambientWeight += weight;
    }
    ambient /= max(ambientWeight, 0.001);
    float ambientFlow = 0.72 + 0.28 * fbm(p * 1.35 + float2(t * 0.7, -t * 0.45));
    float blend = clamp(uAmbientAmount * ambientFlow * 0.86, 0.0, 0.82);
    col = mix(col, ambient * 1.08, blend);

    // A very faint grain hides the steps between neighbouring shades.
    return mix(uBase, col, 0.84) + (hash(xy) - 0.5) / 255.0;
}

float roundBox(float2 p, float2 hs, float radius) {
    float2 d = abs(p) - hs + radius;
    return length(max(d, float2(0.0))) + min(max(d.x, d.y), 0.0) - radius;
}

half4 main(float2 fragCoord) {
    float2 xy = fragCoord * uScale;
    if (uGlass < 0.5) {
        return half4(half3(liquid(xy)), 1.0);
    }
    float2 hs = uSize * 0.5;
    float2 p = fragCoord - hs;
    float radius = min(uRadius, min(hs.x, hs.y));
    float bevel = max(min(min(hs.x, hs.y) * 0.6, uRes.y * 0.035), 1.0);
    float d = roundBox(p, hs, radius);
    float edge = clamp(1.0 + d / bevel, 0.0, 1.0);
    float2 grad = float2(
        roundBox(p + float2(1.0, 0.0), hs, radius) - roundBox(p - float2(1.0, 0.0), hs, radius),
        roundBox(p + float2(0.0, 1.0), hs, radius) - roundBox(p - float2(0.0, 1.0), hs, radius)
    );
    float2 n = grad / max(length(grad), 0.001);
    float2 bend = -n * edge * edge * bevel * 3.2;
    float3 col = liquid(uOrigin + fragCoord + bend);
    float light = max(dot(n, float2(-0.55, -0.83)), 0.0);
    float back = max(dot(n, float2(0.55, 0.83)), 0.0);
    col += pow(edge, 5.0) * (0.04 + 0.30 * light + 0.12 * back);
    col = mix(col, float3(1.0), 0.035);
    return half4(half3(clamp(col, float3(0.0), float3(1.0))), 1.0);
}
"""

private fun newShader(): RuntimeShader? =
    if (Build.VERSION.SDK_INT >= 33) runCatching { RuntimeShader(LIQUID_SHADER) }.getOrNull() else null

private val ambientUniform = FloatArray(12 * 3)
private val ambientPositionUniform = FloatArray(12 * 2)

private fun setColors(shader: RuntimeShader) {
    if (Build.VERSION.SDK_INT < 33) return
    val colors = LiquidState.colors
    val base = LiquidState.base
    shader.setFloatUniform("uA", colors[0].red, colors[0].green, colors[0].blue)
    shader.setFloatUniform("uB", colors[1].red, colors[1].green, colors[1].blue)
    shader.setFloatUniform("uC", colors[2].red, colors[2].green, colors[2].blue)
    shader.setFloatUniform("uBase", base.red, base.green, base.blue)
    LiquidState.ambientColors.forEachIndexed { i, color ->
        ambientUniform[i * 3] = color.red
        ambientUniform[i * 3 + 1] = color.green
        ambientUniform[i * 3 + 2] = color.blue
    }
    shader.setFloatUniform("uAmbient", ambientUniform)
    LiquidState.ambientPositions.forEachIndexed { i, position ->
        ambientPositionUniform[i * 2] = position.x
        ambientPositionUniform[i * 2 + 1] = position.y
    }
    shader.setFloatUniform("uAmbientPos", ambientPositionUniform)
    shader.setFloatUniform("uAmbientAmount", LiquidState.ambientAmount * LiquidState.ambientStrength)
    shader.setFloatUniform("uAmbientSpread", 0.4f + LiquidState.ambientSpread * 1.8f)
}

/**
 * The moving colour behind the whole app. It is soft, so it is drawn at a third of the screen's
 * size and stretched up, which keeps it cheap. Below Android 13 it is three drifting blobs.
 */
@Composable
fun LiquidBackground(
    palette: LiquidPalette,
    speed: Float,
    modifier: Modifier = Modifier,
    ambientStrength: Float = 0.72f,
    ambientSpread: Float = 0.5f,
) {
    val colors = if (palette.colors.size >= 3) {
        palette.colors.map { Color(it) }
    } else {
        listOf(VeyraColors.Violet, VeyraColors.Pink, Color.hsv((VeyraColors.hueNow + 200f).mod(360f), 0.65f, 0.95f))
    }
    val base = VeyraColors.Bg
    LaunchedEffect(colors, base, ambientStrength, ambientSpread) {
        LiquidState.colors = colors
        LiquidState.base = base
        LiquidState.ambientStrength = ambientStrength.coerceIn(0f, 1f)
        LiquidState.ambientSpread = ambientSpread.coerceIn(0f, 1f)
    }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(speed, owner) {
        // One clock updates the background flow and the eased video palette together.
        // It runs only while the app is visible, even when the user pauses the animation.
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(33)
                LiquidState.advance(0.033f, speed)
            }
        }
    }
    val shader = remember { newShader() }
    BoxWithConstraints(
        modifier.onSizeChanged {
            LiquidState.width = it.width.toFloat()
            LiquidState.height = it.height.toFloat()
        },
    ) {
        if (shader != null && Build.VERSION.SDK_INT >= 33) {
            Canvas(
                Modifier
                    .size(maxWidth / 3, maxHeight / 3)
                    .graphicsLayer {
                        scaleX = 3f
                        scaleY = 3f
                        transformOrigin = TransformOrigin(0f, 0f)
                        compositingStrategy = CompositingStrategy.Offscreen
                    },
            ) {
                shader.setFloatUniform("uRes", size.width * 3f, size.height * 3f)
                shader.setFloatUniform("uOrigin", 0f, 0f)
                shader.setFloatUniform("uSize", size.width, size.height)
                shader.setFloatUniform("uRadius", 0f)
                shader.setFloatUniform("uTime", LiquidState.seconds)
                shader.setFloatUniform("uGlass", 0f)
                shader.setFloatUniform("uScale", 3f)
                setColors(shader)
                drawRect(ShaderBrush(shader))
            }
        } else {
            Canvas(Modifier.size(maxWidth, maxHeight)) {
                drawRect(LiquidState.base)
                val t = LiquidState.seconds * 0.05f
                LiquidState.colors.forEachIndexed { i, color ->
                    val center = Offset(
                        size.width * (0.5f + 0.38f * sin(t * (1f + i * 0.3f) + i * 2.1f)),
                        size.height * (0.5f + 0.38f * cos(t * (0.8f + i * 0.2f) + i * 1.3f)),
                    )
                    val radius = size.maxDimension * 0.55f
                    drawCircle(
                        Brush.radialGradient(listOf(color.copy(alpha = 0.34f), Color.Transparent), center, radius),
                        radius,
                        center,
                    )
                }
                // Older devices use the same sampled video palette, diffused as moving liquid pools.
                if (LiquidState.ambientAmount > 0.01f) {
                    LiquidState.ambientColors.forEachIndexed { i, color ->
                        val point = LiquidState.ambientPositions[i]
                        val drift = 0.035f * sin(t * 0.7f + i * 1.4f)
                        val center = Offset(
                            (point.x + drift).coerceIn(-0.1f, 1.1f) * size.width,
                            (point.y - drift * 0.6f).coerceIn(-0.1f, 1.1f) * size.height,
                        )
                        val ambientRadius = size.maxDimension * (0.22f + 0.36f * LiquidState.ambientSpread)
                        drawCircle(
                            Brush.radialGradient(
                                listOf(
                                    color.copy(alpha = 0.40f * LiquidState.ambientAmount * LiquidState.ambientStrength),
                                    Color.Transparent,
                                ),
                                center,
                                ambientRadius,
                            ),
                            ambientRadius,
                            center,
                        )
                    }
                }
            }
        }
    }
}

/** Draws the liquid behind a panel as seen through glass shaped like [shape]. */
@Composable
fun Modifier.liquidLens(shape: Shape): Modifier {
    val shader = remember { newShader() } ?: return this
    var origin by remember { mutableStateOf(Offset.Zero) }
    return this
        .onGloballyPositioned { origin = it.positionInRoot() }
        .drawBehind {
            if (Build.VERSION.SDK_INT >= 33) {
                val outline = shape.createOutline(size, layoutDirection, this)
                val radius = (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
                shader.setFloatUniform("uRes", LiquidState.width, LiquidState.height)
                shader.setFloatUniform("uOrigin", origin.x, origin.y)
                shader.setFloatUniform("uSize", size.width, size.height)
                shader.setFloatUniform("uRadius", radius)
                shader.setFloatUniform("uTime", LiquidState.seconds)
                shader.setFloatUniform("uGlass", 1f)
                shader.setFloatUniform("uScale", 1f)
                setColors(shader)
                drawRect(ShaderBrush(shader))
            }
        }
}

// ---- slime edges ---------------------------------------------------------------------------------

/**
 * A sideways strip whose ends behave like a viewport made of slime: instead of being cut in half,
 * an item that reaches an edge squashes into a droplet there, and stretches back out when you drag
 * it into view. Put the given modifier on each item.
 */
@Composable
fun EdgeStrip(
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    drop: Dp = 30.dp,
    content: @Composable (tuck: Modifier) -> Unit,
) {
    val scroll = rememberScrollState()
    var viewport by remember { mutableIntStateOf(0) }
    val dropPx = with(LocalDensity.current) { drop.toPx() }
    val tuck = Modifier.tuck(scroll, { viewport }, dropPx)
    Box(modifier.onSizeChanged { viewport = it.width }, contentAlignment = Alignment.CenterStart) {
        Row(
            Modifier.horizontalScroll(scroll),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
            content(tuck)
        }
    }
}

private fun Modifier.tuck(scroll: ScrollState, viewport: () -> Int, dropPx: Float): Modifier = composed {
    var left by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(0f) }
    // onPlaced comes first, so it reports where the item really is, before it gets squashed.
    this
        .onPlaced {
            left = it.positionInParent().x
            width = it.size.width.toFloat()
        }
        .graphicsLayer {
            val view = viewport().toFloat()
            if (view <= 0f || width <= 0f) return@graphicsLayer
            val drop = minOf(dropPx, width)
            val x = left - scroll.value
            var shown = width
            var target = x
            var gone = 0f
            if (x + width > view && x > 0f) {
                shown = (view - x).coerceIn(drop, width)
                target = view - shown
                gone = ((x - (view - drop)) / width).coerceIn(0f, 1f)
            } else if (x < 0f && x + width < view) {
                shown = (x + width).coerceIn(drop, width)
                target = 0f
                gone = ((drop - (x + width)) / width).coerceIn(0f, 1f)
            }
            val squash = (shown / width).coerceIn(0f, 1f)
            transformOrigin = TransformOrigin(0f, 0.5f)
            scaleX = squash
            scaleY = 1f + (1f - squash) * 0.14f
            val visible = (1f - gone * 1.4f).coerceIn(0f, 1f)
            alpha = visible * (0.55f + 0.45f * squash)
            // Fully tucked items are moved away so that they never catch a tap.
            translationX = if (visible <= 0.02f) 100_000f else target - x
        }
}

// ---- opening a folder ----------------------------------------------------------------------------

/** How the new folder's contents replace the old ones. [direction] is +1 deeper, -1 back. */
fun <S> AnimatedContentTransitionScope<S>.folderTransform(anim: FolderAnim, direction: Int): ContentTransform =
    when (anim) {
        FolderAnim.Fluid -> (
            fadeIn(Motion.effects()) +
                scaleIn(spring(dampingRatio = 0.62f, stiffness = 300f), 0.82f, TransformOrigin(0f, 0.15f))
            ) togetherWith (fadeOut(tween(110)) + scaleOut(tween(180), 1.05f))
        FolderAnim.Slide -> (
            slideInHorizontally(Motion.spatial()) { it * direction } + fadeIn(Motion.effects())
            ) togetherWith (slideOutHorizontally(Motion.spatial()) { -it * direction / 3 } + fadeOut(tween(160)))
        FolderAnim.Bracket -> (
            expandVertically(tween(420, easing = FastOutSlowInEasing), Alignment.CenterVertically) + fadeIn(Motion.effects())
            ) togetherWith fadeOut(tween(110))
    }
