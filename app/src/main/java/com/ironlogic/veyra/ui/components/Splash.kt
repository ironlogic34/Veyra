package com.ironlogic.veyra.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.data.SplashStyle
import com.ironlogic.veyra.ui.theme.Motion
import com.ironlogic.veyra.ui.theme.VeyraColors
import kotlinx.coroutines.delay

/** The Veyra mark: a gradient disc with a "V". */
@Composable
fun VeyraLogo(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = size.minDimension
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(VeyraColors.Violet, VeyraColors.Pink),
                start = Offset(0f, 0f),
                end = Offset(s, s),
            ),
            radius = s / 2f,
            center = center,
        )
        val v = Path().apply {
            moveTo(s * 0.28f, s * 0.34f)
            lineTo(s * 0.50f, s * 0.70f)
            lineTo(s * 0.72f, s * 0.34f)
        }
        drawPath(
            path = v,
            color = Color.White,
            style = Stroke(width = s * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/**
 * Opening animation: ripple once -> icon spins 360 -> name slides in ->
 * the whole thing fades away downward. Calls [onFinished] when done.
 */
@Composable
fun SplashOverlay(onFinished: () -> Unit) {
    val ripple = remember { Animatable(0f) }
    val rotation = remember { Animatable(0f) }
    val name = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }

    val minimal = Motion.splash == SplashStyle.Minimal

    LaunchedEffect(Unit) {
        if (minimal) {
            // Minimal: logo and name appear together, short pause, fade away.
            name.animateTo(1f, tween(280))
            delay(380)
            exit.animateTo(1f, tween(320))
        } else {
            ripple.animateTo(1f, tween(700))
            rotation.animateTo(360f, tween(800, easing = FastOutSlowInEasing))
            name.animateTo(1f, tween(500))
            delay(350)
            exit.animateTo(1f, tween(600))
        }
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = 1f - exit.value
                translationY = exit.value * 120.dp.toPx()
            }
            .background(VeyraColors.Bg)
            .pointerInput(Unit) {}, // swallow touches while the splash is visible
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val maxR = 320.dp.toPx()
            for (i in 0..2) {
                val p = (ripple.value - i * 0.15f).coerceIn(0f, 1f)
                if (p > 0f && p < 1f) {
                    drawCircle(
                        color = VeyraColors.Violet.copy(alpha = (1f - p) * 0.4f),
                        radius = maxR * p,
                        center = center,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            VeyraLogo(
                Modifier
                    .size(96.dp)
                    .graphicsLayer { rotationZ = rotation.value },
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Veyra",
                color = VeyraColors.TextPrimary,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.graphicsLayer {
                    alpha = name.value
                    translationX = (1f - name.value) * 80.dp.toPx()
                },
            )
        }
    }
}

/** Small animated icon + name badge (bottom-right of the tablet layout). Tap to replay. */
@Composable
fun VeyraBrand(modifier: Modifier = Modifier, onTap: () -> Unit = {}) {
    var replay by remember { mutableIntStateOf(0) }
    val rotation = remember { Animatable(0f) }
    val name = remember { Animatable(0f) }
    val shape = RoundedCornerShape(26.dp)

    LaunchedEffect(replay) {
        rotation.snapTo(0f)
        name.snapTo(0f)
        rotation.animateTo(360f, tween(900, easing = FastOutSlowInEasing))
        name.animateTo(1f, tween(500))
    }

    GlassSurface(
        modifier = modifier.veyraTouch(shape, onClick = {
            replay++
            onTap()
        }),
        shape = shape,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VeyraLogo(
                Modifier
                    .size(36.dp)
                    .graphicsLayer { rotationZ = rotation.value },
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Veyra",
                color = VeyraColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.graphicsLayer {
                    alpha = name.value
                    translationX = (1f - name.value) * 30.dp.toPx()
                },
            )
        }
    }
}
