package com.ironlogic.veyra.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.ironlogic.veyra.data.TouchEffect
import com.ironlogic.veyra.ui.theme.Motion
import com.ironlogic.veyra.ui.theme.VeyraColors
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * Veyra's touch reaction. What it looks like is chosen in Settings > Motion:
 * water ripple (rings spreading from the finger), glow (a soft accent light under the finger),
 * press (just a scale-down) or none. The scale-down and spring follow the chosen Motion style.
 *
 * [bounce] = false is used by the video player's buttons: a quick scale-down and back with no
 * overshoot, as the playback spec asks.
 *
 * Put this BEFORE .background(...) in the chain so the effect draws on top of the background.
 */
fun Modifier.veyraTouch(
    shape: Shape,
    enabled: Boolean = true,
    rippleColor: Color = Color.White,
    bounce: Boolean = true,
    onClick: () -> Unit,
): Modifier = composed {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val progress = remember { Animatable(0f) }
    var origin by remember { mutableStateOf(Offset.Unspecified) }
    var pressed by remember { mutableStateOf(false) }

    val effect = Motion.touch
    val pressedScale = when {
        effect == TouchEffect.Off -> 1f
        bounce -> Motion.pressScale
        else -> 0.93f
    }
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = if (bounce) Motion.spatial() else tween(durationMillis = 90),
        label = "veyraTouchScale",
    )
    val latestClick by rememberUpdatedState(onClick)

    if (!enabled) {
        this
    } else {
        this
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .drawWithContent {
                drawContent()
                val p = progress.value
                if (origin.isSpecified && p > 0f && p < 1f) {
                    val maxR = hypot(size.width, size.height)
                    when (Motion.touch) {
                        TouchEffect.Water -> {
                            val alpha = (1f - p) * 0.35f
                            drawCircle(
                                color = rippleColor.copy(alpha = alpha),
                                radius = maxR * p,
                                center = origin,
                                style = Stroke(width = 2.dp.toPx()),
                            )
                            drawCircle(
                                color = rippleColor.copy(alpha = alpha * 0.5f),
                                radius = maxR * p * 0.6f,
                                center = origin,
                            )
                        }
                        TouchEffect.Glow -> {
                            val radius = (maxR * 0.55f).coerceAtLeast(1f)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        VeyraColors.Violet.copy(alpha = (1f - p) * 0.55f),
                                        Color.Transparent,
                                    ),
                                    center = origin,
                                    radius = radius,
                                ),
                                radius = radius,
                                center = origin,
                            )
                        }
                        TouchEffect.Press, TouchEffect.Off -> Unit
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { offset ->
                        origin = offset
                        pressed = true
                        if (Motion.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch {
                            progress.snapTo(0f)
                            progress.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
                        }
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { latestClick() },
                )
            }
    }
}
