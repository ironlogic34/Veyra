package com.ironlogic.veyra.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.GalaxyFile
import com.ironlogic.veyra.util.GalaxyLayout
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.min

/**
 * The library as a galaxy: folders are systems, files are stars (videos in the first accent colour,
 * audio in the second). Pinch to zoom, drag to fly, tap a folder to visit it and a star to open it.
 */
@Composable
fun GalaxyScreen(vm: VeyraViewModel, bottomPadding: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    val stream = vm.stream
    var remote by remember { mutableStateOf(false) }
    val peer = stream.browsing ?: stream.saved.firstOrNull()
    val showRemote = remote && peer != null
    val items = stream.remoteItems
    val videos = vm.videos
    val tracks = vm.shelf.tracks

    val files = remember(showRemote, items, videos, tracks) {
        if (showRemote) {
            items.map { GalaxyFile(it.key, it.title, it.folder, it.isAudio) }
        } else {
            videos.map { GalaxyFile("v${it.id}", it.title, it.folder, false) } +
                tracks.map { GalaxyFile("a${it.id}", it.title, it.folder, true) }
        }
    }
    val galaxy = remember(files) { GalaxyLayout.build(files) }

    var zoom by remember(showRemote) { mutableFloatStateOf(0f) } // 0 = not fitted yet
    var pan by remember(showRemote) { mutableStateOf(Offset.Zero) }
    val born = remember(showRemote) { Animatable(0f) }
    LaunchedEffect(showRemote) { born.animateTo(1f, tween(900)) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val latest by rememberUpdatedState(galaxy)

    fun open(file: GalaxyFile) {
        if (showRemote) {
            stream.remoteItems.firstOrNull { it.key == file.key }?.let { item ->
                stream.playItem(item, stream.remoteItems.filter { it.folder == item.folder })
            }
        } else {
            vm.openFromGalaxy(file.key)
        }
    }

    Column(modifier.fillMaxSize().padding(bottom = bottomPadding)) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Galaxy", color = VeyraColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            VeyraChip("This device", { remote = false }, selected = !showRemote)
            if (peer != null) {
                VeyraChip(peer.name, { remote = true; stream.browse(peer) }, selected = showRemote)
            }
            VeyraChip("Fit", { zoom = 0f })
        }
        BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
            val width = constraints.maxWidth.toFloat()
            val height = constraints.maxHeight.toFloat()
            val fit = (min(width, height) / (galaxy.radius * 2.2f)).coerceIn(0.02f, 3f)
            val scale = if (zoom > 0f) zoom else fit
            val middle = Offset(width / 2f, height / 2f)
            val latestFit by rememberUpdatedState(fit)
            val label = remember {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                }
            }

            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(showRemote, width, height) {
                        detectTransformGestures { centroid, move, factor, _ ->
                            val old = if (zoom > 0f) zoom else latestFit
                            val next = (old * factor).coerceIn(latestFit * 0.6f, 6f)
                            // Keep the point between the fingers where it is.
                            pan = (pan + middle - centroid) * (next / old) + centroid - middle + move
                            zoom = next
                        }
                    }
                    .pointerInput(showRemote, width, height) {
                        detectTapGestures { tap ->
                            val s = if (zoom > 0f) zoom else latestFit
                            val world = (tap - middle - pan) / s
                            val reach = 22.dp.toPx() / s
                            val star = latest.stars.minByOrNull { hypot(it.x - world.x, it.y - world.y) }
                            if (star != null && s > 0.35f && hypot(star.x - world.x, star.y - world.y) < reach) {
                                open(star.file)
                                return@detectTapGestures
                            }
                            // The smallest folder under the finger, so nested ones can be picked.
                            val cluster = latest.clusters
                                .filter { hypot(it.x - world.x, it.y - world.y) <= it.radius }
                                .minByOrNull { it.radius } ?: return@detectTapGestures
                            val target = (min(width, height) / (cluster.radius * 2.3f)).coerceIn(min(latestFit, 2.5f), 2.5f)
                            val from = s
                            val fromPan = pan
                            val toPan = Offset(-cluster.x * target, -cluster.y * target)
                            scope.launch {
                                Animatable(0f).animateTo(1f, tween(450)) {
                                    zoom = from + (target - from) * value
                                    pan = fromPan + (toPan - fromPan) * value
                                }
                            }
                        }
                    },
            ) {
                val grow = born.value
                fun screen(x: Float, y: Float) = middle + pan + Offset(x * scale * grow, y * scale * grow)
                val onScreen = { p: Offset, r: Float ->
                    p.x + r > 0f && p.x - r < size.width && p.y + r > 0f && p.y - r < size.height
                }
                galaxy.clusters.forEach { c ->
                    val at = screen(c.x, c.y)
                    val r = c.radius * scale * grow
                    if (c.depth > 0) {
                        drawLine(Color.White.copy(alpha = 0.12f), screen(c.parentX, c.parentY), at, 1.dp.toPx())
                    }
                    if (!onScreen(at, r) || r <= 1f) return@forEach
                    drawCircle(
                        Brush.radialGradient(
                            listOf(VeyraColors.Violet.copy(alpha = 0.16f), Color.Transparent),
                            center = at,
                            radius = r,
                        ),
                        r,
                        at,
                    )
                    drawCircle(VeyraColors.Violet, (if (c.depth == 0) 7f else 4.5f) * density.density, at)
                }
                val dot = (3.5f * density.density * scale.coerceIn(0.6f, 2.2f))
                val playing = vm.player.current?.let { "v${it.id}" }
                galaxy.stars.forEach { star ->
                    val at = screen(star.x, star.y)
                    if (!onScreen(at, dot * 3)) return@forEach
                    val colour = if (star.file.audio) VeyraColors.Pink else VeyraColors.Violet
                    drawCircle(colour.copy(alpha = 0.22f), dot * 2.2f, at)
                    drawCircle(if (star.file.key == playing && !showRemote) Color.White else colour, dot, at)
                }
                drawIntoCanvas { canvas ->
                    label.color = VeyraColors.TextPrimary.toArgb()
                    label.textSize = 12.sp.toPx()
                    label.isFakeBoldText = true
                    galaxy.clusters.forEach { c ->
                        val at = screen(c.x, c.y)
                        // Names appear once their system is big enough to read.
                        if (c.radius * scale > 30.dp.toPx() && onScreen(at, 100f)) {
                            val name = c.path.substringAfterLast('/').ifEmpty { "Library" }
                            canvas.nativeCanvas.drawText(name.take(28), at.x, at.y - 10.dp.toPx(), label)
                        }
                    }
                    if (scale > 1.3f) {
                        label.color = VeyraColors.TextSecondary.toArgb()
                        label.textSize = 10.sp.toPx()
                        label.isFakeBoldText = false
                        galaxy.stars.forEach { star ->
                            val at = screen(star.x, star.y)
                            if (onScreen(at, 20f)) {
                                canvas.nativeCanvas.drawText(star.file.title.take(22), at.x, at.y + 14.dp.toPx(), label)
                            }
                        }
                    }
                }
            }
            if (files.isEmpty()) {
                Text(
                    if (showRemote) (if (stream.busy) "Loading..." else "Nothing is shared there.") else "No files yet.",
                    color = VeyraColors.TextMuted,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            Text(
                "${files.count { !it.audio }} videos · ${files.count { it.audio }} audio",
                color = VeyraColors.TextSecondary,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(50))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}
