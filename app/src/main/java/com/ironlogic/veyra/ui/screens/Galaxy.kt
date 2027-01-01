package com.ironlogic.veyra.ui.screens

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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.GalaxyCamera
import com.ironlogic.veyra.util.GalaxyFile
import com.ironlogic.veyra.util.GalaxyLayout
import com.ironlogic.veyra.util.GalaxyMotion
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Where the camera is heading; it glides there instead of jumping. */
private class Flight {
    var follow = -1 // the system to keep in the middle, -1 = the whole galaxy
    var distance = 0f // 0 = fit the screen
    var touched = 0f // time of the last touch
}

/**
 * The library as a turning galaxy: folders are systems, files are stars that circle them (videos in
 * the first accent colour, audio in the second). Drag to turn, pinch to travel, tap a system to fly
 * there and a star to play it.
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
    val motion = remember(galaxy) { GalaxyMotion(galaxy) }
    val space = galaxy.radius.coerceAtLeast(320f)
    val sky = remember(space) { GalaxySky(space) }
    val stamp = remember { Stamp() }
    val camera = remember(showRemote) { GalaxyCamera() }
    val flight = remember(showRemote, galaxy) { Flight() }
    var time by remember { mutableFloatStateOf(0f) }
    val latest by rememberUpdatedState(galaxy)
    val latestMotion by rememberUpdatedState(motion)

    // The lens and the distance from which everything fits, kept up to date by the drawing.
    val lens = remember { FloatArray(2) }

    LaunchedEffect(showRemote, galaxy) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                // Bound projection and particle rendering to 30fps on mid-range tablets.
                if (last != 0L && now - last < 33_000_000L) return@withFrameNanos
                val seconds = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now
                val next = time + seconds
                motion.update(next)
                val k = 1f - exp(-seconds * 3.5f)
                val follow = flight.follow
                val at = motion.clusterAt
                camera.x += ((if (follow >= 0) at[follow * 3] else 0f) - camera.x) * k
                camera.y += ((if (follow >= 0) at[follow * 3 + 1] else 0f) - camera.y) * k
                camera.z += ((if (follow >= 0) at[follow * 3 + 2] else 0f) - camera.z) * k
                val goal = if (flight.distance > 0f) flight.distance else lens[1]
                if (goal > 0f) camera.distance += (goal - camera.distance) * k
                // Left alone, the galaxy slowly turns by itself.
                if (next - flight.touched > 2f) camera.yaw += seconds * 0.045f
                time = next
            }
        }
    }

    fun open(file: GalaxyFile) {
        if (showRemote) {
            stream.remoteItems.firstOrNull { it.key == file.key }?.let { item ->
                stream.playItem(item, stream.remoteItems.filter { it.folder == item.folder })
            }
        } else {
            vm.openFromGalaxy(file.key)
        }
    }
    val latestOpen by rememberUpdatedState(::open)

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
            VeyraChip("Fit", {
                flight.follow = -1
                flight.distance = 0f
            })
        }
        BoxWithConstraints(Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp))) {
            val width = constraints.maxWidth.toFloat()
            val height = constraints.maxHeight.toFloat()
            lens[0] = min(width, height) * 1.25f
            lens[1] = space * lens[0] / (max(width * 0.62f, height) * 0.5f)
            val sprites = remember(VeyraColors.Violet, VeyraColors.Pink) {
                listOf(
                    glowSprite(VeyraColors.Violet.toArgb(), true),
                    glowSprite(VeyraColors.Pink.toArgb(), true),
                    glowSprite(-1, true),
                    glowSprite(VeyraColors.Violet.toArgb(), false),
                )
            }
            val label = remember {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    textAlign = android.graphics.Paint.Align.CENTER
                    setShadowLayer(6f, 0f, 0f, android.graphics.Color.BLACK)
                }
            }
            val line = remember {
                android.graphics.Paint().apply {
                    isAntiAlias = true
                    style = android.graphics.Paint.Style.STROKE
                    color = 0x30B79CFF
                }
            }
            val orbitPath = remember { android.graphics.Path() }
            val orbitPaint = remember {
                android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    style = android.graphics.Paint.Style.STROKE
                    strokeCap = android.graphics.Paint.Cap.ROUND
                    strokeJoin = android.graphics.Paint.Join.ROUND
                    xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD)
                }
            }

            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(camera, flight) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            flight.touched = time
                            camera.yaw -= pan.x * 0.005f
                            camera.pitch = (camera.pitch + pan.y * 0.004f).coerceIn(0.08f, 1.45f)
                            val from = if (flight.distance > 0f) flight.distance else lens[1]
                            flight.distance = (from / zoom).coerceIn(60f, max(lens[1] * 1.8f, 120f))
                        }
                    }
                    .pointerInput(camera, flight) {
                        detectTapGestures { tap ->
                            flight.touched = time
                            val spot = FloatArray(3)
                            val midX = size.width / 2f
                            val midY = size.height / 2f
                            fun gap(at: FloatArray, i: Int): Float {
                                val seen = camera.project(
                                    at[i * 3], at[i * 3 + 1], at[i * 3 + 2], lens[0], midX, midY, spot,
                                )
                                return if (seen) hypot(spot[0] - tap.x, spot[1] - tap.y) else Float.MAX_VALUE
                            }
                            var star = -1
                            var best = 24.dp.toPx()
                            latest.stars.indices.forEach { i ->
                                val d = gap(latestMotion.starAt, i)
                                // Too small to aim at from far away: tap the system first.
                                if (d < best && spot[2] > 0.35f) {
                                    best = d
                                    star = i
                                }
                            }
                            if (star >= 0) {
                                latestOpen(latest.stars[star].file)
                                return@detectTapGestures
                            }
                            var system = -1
                            var near = Float.MAX_VALUE
                            latest.clusters.forEachIndexed { i, c ->
                                if (c.depth == 0) return@forEachIndexed
                                val d = gap(latestMotion.clusterAt, i)
                                if (d < max(40.dp.toPx(), c.radius * spot[2]) && d < near) {
                                    near = d
                                    system = i
                                }
                            }
                            if (system >= 0) {
                                flight.follow = system
                                flight.distance = latest.clusters[system].radius * lens[0] /
                                    (min(size.width, size.height) * 0.42f)
                            }
                        }
                    },
            ) {
                val now = time
                val focal = lens[0]
                val midX = size.width / 2f
                val midY = size.height / 2f
                val spot = FloatArray(3)
                val playing = vm.player.current?.let { "v${it.id}" }
                drawIntoCanvas { canvas ->
                    val paper = canvas.nativeCanvas
                    sky.draw(paper, stamp, camera, now, size.width, size.height, focal, density)

                    // Threads from each system to the one it circles.
                    val at = motion.clusterAt
                    val from = FloatArray(3)
                    line.strokeWidth = density
                    galaxy.clusters.forEachIndexed { i, c ->
                        val p = c.parent
                        if (p < 0) return@forEachIndexed
                        if (camera.project(at[i * 3], at[i * 3 + 1], at[i * 3 + 2], focal, midX, midY, spot) &&
                            camera.project(at[p * 3], at[p * 3 + 1], at[p * 3 + 2], focal, midX, midY, from)
                        ) {
                            paper.drawLine(from[0], from[1], spot[0], spot[1], line)
                        }
                    }

                    galaxy.clusters.forEachIndexed { i, c ->
                        if (c.depth == 0) return@forEachIndexed
                        val cx = at[i * 3]
                        val cy = at[i * 3 + 1]
                        val cz = at[i * 3 + 2]
                        val orbitRadius = c.radius * 0.78f
                        orbitPath.reset()
                        var started = false
                        for (step in 0..56) {
                            val angle = step / 56f * (2f * Math.PI.toFloat())
                            val x = cx + kotlin.math.cos(angle) * orbitRadius
                            val y = cy + kotlin.math.sin(angle) * orbitRadius * 0.09f
                            val z = cz + kotlin.math.sin(angle) * orbitRadius
                            if (camera.project(x, y, z, focal, midX, midY, spot)) {
                                if (started) orbitPath.lineTo(spot[0], spot[1])
                                else {
                                    orbitPath.moveTo(spot[0], spot[1])
                                    started = true
                                }
                            } else {
                                started = false
                            }
                        }
                        orbitPaint.color = if (c.depth % 2 == 0) VeyraColors.Pink.toArgb() else VeyraColors.Violet.toArgb()
                        orbitPaint.alpha = if (c.depth == 1) 54 else 32
                        orbitPaint.strokeWidth = density * if (c.depth == 1) 1.45f else 0.9f
                        paper.drawPath(orbitPath, orbitPaint)

                        if (!camera.project(cx, cy, cz, focal, midX, midY, spot)) return@forEachIndexed
                        val r = c.radius * spot[2]
                        stamp.draw(paper, sprites[3], spot[0], spot[1], r, 0.28f)
                        stamp.draw(paper, sprites[2], spot[0], spot[1], (22f * spot[2]).coerceIn(5f * density, 26f * density), 0.9f)
                    }

                    // Stars. Light adds up, so the order does not matter.
                    val stars = motion.starAt
                    val titles = galaxy.stars.size < 60
                    galaxy.stars.forEachIndexed { i, star ->
                        if (!camera.project(stars[i * 3], stars[i * 3 + 1], stars[i * 3 + 2], focal, midX, midY, spot)) {
                            return@forEachIndexed
                        }
                        if (spot[0] < -40f || spot[0] > size.width + 40f) return@forEachIndexed
                        if (spot[1] < -40f || spot[1] > size.height + 40f) return@forEachIndexed
                        val current = !showRemote && star.file.key == playing
                        val radius = (13f * spot[2]).coerceIn(4f * density, 24f * density)
                        val sprite = if (current) sprites[2] else sprites[if (star.file.audio) 1 else 0]
                        stamp.draw(paper, sprite, spot[0], spot[1], if (current) radius * 1.8f else radius, 1f)
                        if (spot[2] > 1.1f || (titles && spot[2] > 0.7f)) {
                            label.color = VeyraColors.TextSecondary.toArgb()
                            label.textSize = 10.sp.toPx()
                            label.isFakeBoldText = false
                            paper.drawText(star.file.title.take(22), spot[0], spot[1] + radius + 10.dp.toPx(), label)
                        }
                    }

                    label.color = android.graphics.Color.WHITE
                    label.textSize = 12.sp.toPx()
                    label.isFakeBoldText = true
                    galaxy.clusters.forEachIndexed { i, c ->
                        if (c.depth == 0) return@forEachIndexed
                        if (!camera.project(at[i * 3], at[i * 3 + 1], at[i * 3 + 2], focal, midX, midY, spot)) {
                            return@forEachIndexed
                        }
                        // Names appear once their system is big enough to tell apart.
                        if (c.radius * spot[2] > 22.dp.toPx()) {
                            paper.drawText(c.path.substringAfterLast('/').take(28), spot[0], spot[1] - 12.dp.toPx(), label)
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
                "${files.count { !it.audio }} videos · ${files.count { it.audio }} audio · drag to turn, pinch to fly",
                color = Color.White.copy(alpha = 0.75f),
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
