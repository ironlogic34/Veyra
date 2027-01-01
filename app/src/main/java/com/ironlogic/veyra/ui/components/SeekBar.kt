package com.ironlogic.veyra.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.ui.theme.Motion
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.Format
import kotlin.math.abs
import kotlin.math.roundToInt

private val PopupWidth = 84.dp

/**
 * Veyra's seek bar: played / buffered / remaining track, a thumb, tap to jump and drag to scrub.
 *
 * While the finger is down the bar grows slightly and a small popup follows the thumb showing the
 * target time (and how far it is from the current position). The popup is clamped so it never
 * leaves the bar's width. The seek is committed once on release, so the video does not stutter
 * while dragging.
 *
 * [onDragPosition] is called with the target position while dragging and with null when the drag
 * ends; the player uses it to keep the controls visible and to show the target time.
 */
@Composable
fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onDragPosition: (Long?) -> Unit = {},
    /** Positions to tick on the track (pinned moments). */
    marks: List<Long> = emptyList(),
    /** 0..1 for each equal part of the video: how much it has been replayed. */
    heat: FloatArray? = null,
) {
    var dragFraction by remember { mutableFloatStateOf(-1f) } // -1 = not dragging
    var widthPx by remember { mutableIntStateOf(0) }
    val dragging = dragFraction >= 0f

    val duration = durationMs.coerceAtLeast(1L)
    val fraction = if (dragging) dragFraction else (positionMs.toFloat() / duration).coerceIn(0f, 1f)
    val buffered = (bufferedMs.toFloat() / duration).coerceIn(0f, 1f)

    val trackHeight by animateDpAsState(if (dragging) 8.dp else 4.dp, Motion.spatial(), label = "seekTrack")
    val thumbRadius by animateDpAsState(if (dragging) 11.dp else 6.dp, Motion.spatial(), label = "seekThumb")

    val latestSeek by rememberUpdatedState(onSeek)
    val latestDragPosition by rememberUpdatedState(onDragPosition)
    val latestDuration by rememberUpdatedState(duration)

    val density = LocalDensity.current
    val targetMs = (fraction * duration).toLong()
    val deltaSec = ((targetMs - positionMs) / 1000f).roundToInt()

    Box(modifier = modifier.fillMaxWidth().height(40.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .onSizeChanged { widthPx = it.width }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        latestSeek((f * latestDuration).toLong())
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            val f = (offset.x / size.width).coerceIn(0f, 1f)
                            dragFraction = f
                            latestDragPosition((f * latestDuration).toLong())
                        },
                        onDragEnd = {
                            val f = dragFraction
                            if (f >= 0f) latestSeek((f * latestDuration).toLong())
                            dragFraction = -1f
                            latestDragPosition(null)
                        },
                        onDragCancel = {
                            dragFraction = -1f
                            latestDragPosition(null)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val f = (change.position.x / size.width).coerceIn(0f, 1f)
                            dragFraction = f
                            latestDragPosition((f * latestDuration).toLong())
                        },
                    )
                },
        ) {
            val trackH = trackHeight.toPx()
            val cy = size.height / 2f
            val top = cy - trackH / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)

            heat?.forEachIndexed { i, strength ->
                if (strength <= 0f) return@forEachIndexed
                val part = size.width / heat.size
                val high = 3.dp.toPx() + 11.dp.toPx() * strength
                drawRect(
                    color = Color(0xFFFF7A1A).copy(alpha = 0.35f + 0.5f * strength),
                    topLeft = Offset(i * part, top - high),
                    size = Size(part, high),
                )
            }
            // Remaining (the whole track), then buffered, then played.
            drawRoundRect(
                color = Color.White.copy(alpha = 0.16f),
                topLeft = Offset(0f, top),
                size = Size(size.width, trackH),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.30f),
                topLeft = Offset(0f, top),
                size = Size(size.width * buffered, trackH),
                cornerRadius = corner,
            )
            val playedX = size.width * fraction
            if (playedX > 0f) {
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(VeyraColors.Violet, VeyraColors.Pink),
                        startX = 0f,
                        endX = size.width.coerceAtLeast(1f),
                    ),
                    topLeft = Offset(0f, top),
                    size = Size(playedX, trackH),
                    cornerRadius = corner,
                )
            }
            if (durationMs > 0) {
                marks.forEach { mark ->
                    val x = size.width * (mark.toFloat() / durationMs).coerceIn(0f, 1f)
                    drawCircle(Color(0xFFFFD54A), radius = 3.5.dp.toPx(), center = Offset(x, cy))
                }
            }
            drawCircle(
                color = VeyraColors.Violet.copy(alpha = if (dragging) 0.35f else 0.22f),
                radius = thumbRadius.toPx() * 1.9f,
                center = Offset(playedX, cy),
            )
            drawCircle(color = Color.White, radius = thumbRadius.toPx(), center = Offset(playedX, cy))
        }

        // Seek-preview popup: fades and scales in above the thumb and follows the finger.
        val popupWidthPx = with(density) { PopupWidth.toPx() }
        val popupX = (widthPx * fraction - popupWidthPx / 2f)
            .coerceIn(0f, (widthPx - popupWidthPx).coerceAtLeast(0f))
        val popupLift = with(density) { 64.dp.toPx() }
        AnimatedVisibility(
            visible = dragging,
            enter = fadeIn(Motion.effects()) + scaleIn(Motion.spatial(), initialScale = 0.8f),
            exit = fadeOut(Motion.effects()) + scaleOut(Motion.effects(), targetScale = 0.9f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset { IntOffset(popupX.roundToInt(), -popupLift.roundToInt()) },
        ) {
            Column(
                modifier = Modifier
                    .width(PopupWidth)
                    .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(14.dp))
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = Format.time(targetMs),
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = (if (deltaSec >= 0) "+" else "-") + abs(deltaSec) + " s",
                    color = if (deltaSec >= 0) VeyraColors.Violet else VeyraColors.Pink,
                    fontSize = 11.sp,
                )
            }
        }
    }
}
