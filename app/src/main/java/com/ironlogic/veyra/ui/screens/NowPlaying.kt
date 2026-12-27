package com.ironlogic.veyra.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.Thumbnails
import com.ironlogic.veyra.data.Track
import com.ironlogic.veyra.ui.components.GlassSurface
import com.ironlogic.veyra.ui.components.IconTap
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.theme.Motion
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.Format
import com.ironlogic.veyra.util.TimedLine
import com.ironlogic.veyra.util.TimedText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

// ---- mini player --------------------------------------------------------------------------------

/**
 * The bar above the navigation. Swipe left/right for next/previous, up to open, down to close.
 * A drag is locked to whichever direction it started in.
 */
@Composable
fun MiniPlayer(vm: VeyraViewModel, modifier: Modifier = Modifier) {
    val music = vm.music
    val track = music.current ?: return
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val shape = RoundedCornerShape(22.dp)

    GlassSurface(
        modifier = modifier
            .offset { IntOffset(drag.value.x.roundToInt(), drag.value.y.roundToInt()) }
            .pointerInput(Unit) {
                var x = 0f
                var y = 0f
                var horizontal: Boolean? = null
                detectDragGestures(
                    onDragStart = {
                        x = 0f
                        y = 0f
                        horizontal = null
                    },
                    onDragEnd = {
                        val action = 72.dp.toPx()
                        when {
                            horizontal == true && x < -action -> music.next()
                            horizontal == true && x > action -> music.previous()
                            horizontal == false && y < -action / 2 -> vm.nowPlayingOpen = true
                            horizontal == false && y > 24.dp.toPx() -> music.close()
                        }
                        scope.launch { drag.animateTo(Offset.Zero, spring(0.8f, 650f)) }
                    },
                    onDragCancel = { scope.launch { drag.animateTo(Offset.Zero) } },
                    onDrag = { change, amount ->
                        change.consume()
                        x += amount.x
                        y += amount.y
                        if (horizontal == null) horizontal = abs(x) > abs(y)
                        val target = if (horizontal == true) Offset(x * 0.5f, 0f) else Offset(0f, y * 0.4f)
                        scope.launch { drag.snapTo(target) }
                    },
                )
            }
            .veyraTouch(shape, bounce = false, onClick = { vm.nowPlayingOpen = true }),
        shape = shape,
    ) {
        Column {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(track, Modifier.size(46.dp), corner = 14.dp, edge = 160)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        track.title,
                        color = VeyraColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        track.artist,
                        color = VeyraColors.TextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    Modifier.size(48.dp).veyraTouch(CircleShape, onClick = { music.togglePlay() }),
                    contentAlignment = Alignment.Center,
                ) {
                    PlayPauseIcon(music.isPlaying, VeyraColors.TextPrimary, Modifier.size(28.dp))
                }
                IconTap(VIcon.Next, { music.next() }, size = 44.dp)
            }
            val fraction = if (music.durationMs > 0) music.positionMs.toFloat() / music.durationMs else 0f
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(2.dp)
                    .background(VeyraColors.accentHorizontal()),
            )
        }
    }
}

/** Play and pause swap with a small spin and spring. */
@Composable
private fun PlayPauseIcon(playing: Boolean, tint: Color, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = playing,
        transitionSpec = {
            (fadeIn(tween(220)) + scaleIn(spring(0.55f, 420f), initialScale = 0.55f)) togetherWith
                (fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.55f))
        },
        label = "playPause",
        modifier = modifier,
    ) { isPlaying ->
        val spin = remember { Animatable(if (isPlaying) -22f else 22f) }
        LaunchedEffect(Unit) { spin.animateTo(0f, spring(0.62f, 460f)) }
        VIconImage(
            if (isPlaying) VIcon.Pause else VIcon.Play,
            Modifier.fillMaxSize().graphicsLayer { rotationZ = spin.value },
            tint,
        )
    }
}

// ---- now playing --------------------------------------------------------------------------------

private enum class Panel(val title: String) {
    Queue("Queue"),
    Lyrics("Lyrics"),
    Sound("Sound"),
    Sleep("Sleep timer"),
}

/** Full-screen player. Drag down (or press back) to close. Wide screens use two columns. */
@Composable
fun NowPlaying(vm: VeyraViewModel, modifier: Modifier = Modifier) {
    val music = vm.music
    val track = music.current
    if (track == null) {
        LaunchedEffect(Unit) { vm.nowPlayingOpen = false }
        return
    }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var dragDown by remember { mutableFloatStateOf(0f) }
    val tint by animateColorAsState(artworkColor(vm, track), tween(600), label = "artColor")

    BackHandler { if (panel != null) panel = null else vm.nowPlayingOpen = false }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .graphicsLayer { translationY = dragDown }
            .background(VeyraColors.Bg)
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.55f), tint.copy(alpha = 0.08f))))
            // Stops touches from reaching the screen underneath.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        val wide = maxWidth > maxHeight
        val closeDrag = Modifier.pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = {
                    if (dragDown > 140.dp.toPx()) vm.nowPlayingOpen = false
                    dragDown = 0f
                },
                onDragCancel = { dragDown = 0f },
                onVerticalDrag = { change, amount ->
                    change.consume()
                    dragDown = (dragDown + amount).coerceAtLeast(0f)
                },
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 20.dp),
        ) {
            Row(closeDrag.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconTap(VIcon.ChevronDown, { vm.nowPlayingOpen = false }, tint = Color.White)
                Text(
                    text = panel?.title ?: "Now playing",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                IconTap(VIcon.Queue, { panel = if (panel == Panel.Queue) null else Panel.Queue }, tint = Color.White)
            }

            music.error?.let { Text(it, color = VeyraColors.Pink, fontSize = 12.sp) }

            val open = panel
            if (wide) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        if (open == null) BigArtwork(vm, track, closeDrag)
                        else PanelContent(vm, open, track, Modifier.fillMaxSize())
                    }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Controls(vm, track, panel) { panel = it }
                    }
                }
            } else {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (open == null) BigArtwork(vm, track, closeDrag)
                    else PanelContent(vm, open, track, Modifier.fillMaxSize())
                }
                Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Controls(vm, track, panel) { panel = it }
                }
            }
        }
    }
}

/** The colour of the cover, or the theme colour when there is no cover or the setting is off. */
@Composable
private fun artworkColor(vm: VeyraViewModel, track: Track): Color {
    val context = LocalContext.current.applicationContext
    val fallback = VeyraColors.Violet
    val enabled = vm.settings.artColors
    var color by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(track.id, enabled) {
        color = if (!enabled) {
            null
        } else {
            Thumbnails.load(context, track.uri, track.thumbKey() + "_320", video = false)
                ?.let { withContext(Dispatchers.Default) { dominantColor(it) } }
        }
    }
    return color ?: fallback
}

/** Average of the cover's colourful pixels, weighted so grey areas count for little. */
private fun dominantColor(source: Bitmap): Color {
    val soft = if (source.config == Bitmap.Config.HARDWARE) {
        source.copy(Bitmap.Config.ARGB_8888, false) ?: return Color.Gray
    } else {
        source
    }
    val small = Bitmap.createScaledBitmap(soft, 24, 24, true)
    var r = 0f
    var g = 0f
    var b = 0f
    var total = 0f
    val hsv = FloatArray(3)
    for (x in 0 until small.width) {
        for (y in 0 until small.height) {
            val pixel = small.getPixel(x, y)
            android.graphics.Color.colorToHSV(pixel, hsv)
            val weight = 0.05f + hsv[1] * hsv[2]
            r += android.graphics.Color.red(pixel) * weight
            g += android.graphics.Color.green(pixel) * weight
            b += android.graphics.Color.blue(pixel) * weight
            total += weight
        }
    }
    return Color(r / total / 255f, g / total / 255f, b / total / 255f)
}

/** The cover: shrinks a little when paused; swipe sideways to change song. */
@Composable
private fun BigArtwork(vm: VeyraViewModel, track: Track, closeDrag: Modifier) {
    val music = vm.music
    val scope = rememberCoroutineScope()
    val slide = remember { Animatable(0f) }
    val scale by animateFloatAsState(
        targetValue = if (music.isPlaying) 1f else 0.84f,
        animationSpec = spring(0.62f, 320f),
        label = "coverScale",
    )
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) * 0.92f
        AnimatedContent(
            targetState = track,
            transitionSpec = {
                (fadeIn(tween(260)) + scaleIn(spring(0.85f, 400f), initialScale = 0.9f)) togetherWith
                    fadeOut(tween(180))
            },
            contentKey = { it.id },
            label = "cover",
        ) { shown ->
            Artwork(
                shown,
                closeDrag
                    .size(side)
                    .pointerInput(Unit) {
                        var total = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { total = 0f },
                            onDragEnd = {
                                if (total < -80.dp.toPx()) music.next()
                                if (total > 80.dp.toPx()) music.previous()
                                scope.launch { slide.animateTo(0f, spring(0.8f, 500f)) }
                            },
                            onDragCancel = { scope.launch { slide.animateTo(0f) } },
                            onHorizontalDrag = { change, amount ->
                                change.consume()
                                total += amount
                                val target = total
                                scope.launch { slide.snapTo(target) }
                            },
                        )
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = slide.value
                        rotationZ = slide.value / 60f
                    },
                corner = 28.dp,
                edge = 900,
            )
        }
    }
}

@Composable
private fun Controls(vm: VeyraViewModel, track: Track, panel: Panel?, onPanel: (Panel?) -> Unit) {
    val music = vm.music
    val scope = rememberCoroutineScope()
    val liked = track.id in vm.shelf.liked
    val heart = remember { Animatable(1f) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(
            targetState = track,
            transitionSpec = {
                (fadeIn(tween(240)) + slideInVertically { it / 2 }) togetherWith
                    (fadeOut(tween(160)) + slideOutVertically { -it / 2 })
            },
            contentKey = { it.id },
            label = "title",
            modifier = Modifier.weight(1f),
        ) { shown ->
            Column {
                Text(
                    shown.title,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    shown.artist,
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconTap(
            if (liked) VIcon.Heart else VIcon.HeartOutline,
            {
                vm.shelf.toggleLike(track)
                scope.launch {
                    heart.snapTo(1.45f)
                    heart.animateTo(1f, spring(0.4f, 500f))
                }
            },
            Modifier.graphicsLayer {
                scaleX = heart.value
                scaleY = heart.value
            },
            size = 52.dp,
            tint = if (liked) VeyraColors.Pink else Color.White,
        )
        IconTap(VIcon.Add, { vm.playlistTarget = track }, size = 44.dp, tint = Color.White)
    }

    WavySeekBar(
        positionMs = music.positionMs,
        durationMs = music.durationMs,
        playing = music.isPlaying,
        wavy = vm.settings.wavySeekBar,
        onSeek = { music.seekTo(it) },
    )

    TransportButtons(vm)

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        ToolButton(VIcon.Lyrics, "Lyrics", panel == Panel.Lyrics) {
            onPanel(if (panel == Panel.Lyrics) null else Panel.Lyrics)
        }
        ToolButton(VIcon.Equalizer, "Sound", panel == Panel.Sound) {
            onPanel(if (panel == Panel.Sound) null else Panel.Sound)
        }
        ToolButton(VIcon.Timer, "Sleep", panel == Panel.Sleep || vm.sleepAtUptimeMs != null) {
            onPanel(if (panel == Panel.Sleep) null else Panel.Sleep)
        }
    }
}

@Composable
private fun ToolButton(icon: VIcon, label: String, active: Boolean, onClick: () -> Unit) {
    val color = if (active) VeyraColors.Violet else Color.White.copy(alpha = 0.8f)
    Column(
        Modifier.veyraTouch(RoundedCornerShape(16.dp), onClick = onClick).padding(horizontal = 18.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        VIconImage(icon, Modifier.size(22.dp), color)
        Text(label, color = color, fontSize = 11.sp)
    }
}

/** Shuffle, previous, play, next, repeat. The play button's corners morph with its state. */
@Composable
private fun TransportButtons(vm: VeyraViewModel) {
    val music = vm.music
    val scope = rememberCoroutineScope()
    val previousNudge = remember { Animatable(0f) }
    val nextNudge = remember { Animatable(0f) }
    val pulse = remember { Animatable(1f) }
    val corner by animateDpAsState(if (music.isPlaying) 20.dp else 36.dp, spring(0.8f, 650f), label = "playCorner")
    val repeat = vm.settings.musicRepeat

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTap(
            VIcon.Shuffle,
            { music.setShuffle(!vm.settings.musicShuffle) },
            tint = if (vm.settings.musicShuffle) VeyraColors.Violet else Color.White.copy(alpha = 0.6f),
        )
        SideButton(VIcon.Prev, previousNudge.value) {
            scope.launch {
                previousNudge.snapTo(-18f)
                previousNudge.animateTo(0f, spring(0.75f, 900f))
            }
            music.previous()
        }
        Box(
            Modifier
                .width(108.dp)
                .height(72.dp)
                .graphicsLayer {
                    scaleX = pulse.value
                    scaleY = pulse.value
                }
                .veyraTouch(RoundedCornerShape(corner), onClick = {
                    scope.launch {
                        pulse.snapTo(1.08f)
                        pulse.animateTo(1f, spring(0.5f, 420f))
                    }
                    music.togglePlay()
                })
                .background(VeyraColors.accentDiagonal(), RoundedCornerShape(corner)),
            contentAlignment = Alignment.Center,
        ) {
            PlayPauseIcon(music.isPlaying, VeyraColors.OnAccent, Modifier.size(38.dp))
        }
        SideButton(VIcon.Next, nextNudge.value) {
            scope.launch {
                nextNudge.snapTo(18f)
                nextNudge.animateTo(0f, spring(0.75f, 900f))
            }
            music.next()
        }
        Box(contentAlignment = Alignment.Center) {
            IconTap(
                if (repeat == 2) VIcon.RepeatOne else VIcon.Repeat,
                { music.cycleRepeat() },
                tint = if (repeat != 0) VeyraColors.Violet else Color.White.copy(alpha = 0.6f),
            )
        }
    }
}

@Composable
private fun SideButton(icon: VIcon, nudge: Float, onClick: () -> Unit) {
    Box(
        Modifier
            .size(58.dp)
            .veyraTouch(RoundedCornerShape(22.dp), onClick = onClick)
            .background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp)),
        contentAlignment = Alignment.Center,
    ) {
        VIconImage(icon, Modifier.size(28.dp).graphicsLayer { translationX = nudge }, Color.White)
    }
}

/** A seek bar whose played part is a moving wave; it flattens while paused or being dragged. */
@Composable
private fun WavySeekBar(
    positionMs: Long,
    durationMs: Long,
    playing: Boolean,
    wavy: Boolean,
    onSeek: (Long) -> Unit,
) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val fraction = dragFraction
        ?: if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val amplitude by animateDpAsState(
        if (wavy && playing && dragFraction == null) 4.dp else 0.dp,
        tween(350),
        label = "waveHeight",
    )
    val phase = remember { Animatable(0f) }
    LaunchedEffect(playing, wavy) {
        if (playing && wavy) {
            phase.snapTo(0f)
            phase.animateTo(1f, infiniteRepeatable(tween(1400, easing = LinearEasing)))
        }
    }
    val latestSeek by androidx.compose.runtime.rememberUpdatedState(onSeek)

    Column {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        if (durationMs > 0) latestSeek((offset.x / size.width * durationMs).toLong())
                    }
                }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragFraction = (it.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = {
                            dragFraction?.let { latestSeek((it * durationMs).toLong()) }
                            dragFraction = null
                        },
                        onDragCancel = { dragFraction = null },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        },
                    )
                },
        ) {
            val middle = size.height / 2f
            val end = size.width * fraction
            val length = 30.dp.toPx()
            val height = amplitude.toPx()
            val stroke = 4.dp.toPx()
            val path = Path()
            var x = 0f
            path.moveTo(0f, middle + height * sin(-phase.value * 2f * PI.toFloat()))
            while (x < end) {
                x = (x + 3f).coerceAtMost(end)
                path.lineTo(x, middle + height * sin((x / length - phase.value) * 2f * PI.toFloat()))
            }
            drawLine(
                Color.White.copy(alpha = 0.22f),
                Offset(end, middle),
                Offset(size.width, middle),
                stroke,
                StrokeCap.Round,
            )
            drawPath(path, VeyraColors.Violet, style = Stroke(width = stroke, cap = StrokeCap.Round))
            drawCircle(Color.White, if (dragFraction != null) 10.dp.toPx() else 7.dp.toPx(), Offset(end, middle))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val shown = if (dragFraction != null) (fraction * durationMs).toLong() else positionMs
            Text(Format.time(shown), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
            Text(Format.time(durationMs), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        }
    }
}

// ---- panels -------------------------------------------------------------------------------------

@Composable
private fun PanelContent(vm: VeyraViewModel, panel: Panel, track: Track, modifier: Modifier) {
    when (panel) {
        Panel.Queue -> MusicQueue(vm, modifier)
        Panel.Lyrics -> Lyrics(vm, track, modifier)
        Panel.Sound -> SoundPanel(vm, modifier)
        Panel.Sleep -> SleepPanel(vm, modifier)
    }
}

/** The queue. Drag the handle to reorder, tap to jump, cross to remove. */
@Composable
private fun MusicQueue(vm: VeyraViewModel, modifier: Modifier) {
    val music = vm.music
    var dragging by remember { mutableStateOf<Long?>(null) }
    var moved by remember { mutableFloatStateOf(0f) }
    val rowHeight: Dp = 58.dp
    val rowPx = with(LocalDensity.current) { rowHeight.toPx() }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (music.index - 1).coerceAtLeast(0))

    LazyColumn(modifier, state = state) {
        itemsIndexed(music.queue, key = { _, e -> e.uid }) { position, entry ->
            val current = position == music.index
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(rowHeight)
                    .zIndex(if (dragging == entry.uid) 1f else 0f)
                    .graphicsLayer { translationY = if (dragging == entry.uid) moved else 0f }
                    .background(
                        if (current) Color.White.copy(alpha = 0.12f) else Color.Transparent,
                        RoundedCornerShape(14.dp),
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .pointerInput(entry.uid) {
                            detectDragGestures(
                                onDragStart = {
                                    dragging = entry.uid
                                    moved = 0f
                                },
                                onDragEnd = { dragging = null },
                                onDragCancel = { dragging = null },
                                onDrag = { change, amount ->
                                    change.consume()
                                    moved += amount.y
                                    var from = music.queue.indexOfFirst { it.uid == entry.uid }
                                    while (moved > rowPx / 2 && from >= 0 && from < music.queue.lastIndex) {
                                        music.move(from, from + 1)
                                        from++
                                        moved -= rowPx
                                    }
                                    while (moved < -rowPx / 2 && from > 0) {
                                        music.move(from, from - 1)
                                        from--
                                        moved += rowPx
                                    }
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    VIconImage(VIcon.Drag, Modifier.size(20.dp), Color.White.copy(alpha = 0.6f))
                }
                Column(Modifier.weight(1f).veyraTouch(RoundedCornerShape(10.dp), bounce = false) {
                    music.jumpTo(music.queue.indexOfFirst { it.uid == entry.uid })
                }) {
                    Text(
                        entry.track.title,
                        color = if (current) VeyraColors.Violet else Color.White,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(entry.track.artist, color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1)
                }
                if (current) PlayingBars(music.isPlaying, Modifier.size(16.dp), VeyraColors.Violet)
                IconTap(VIcon.Close, { music.removeAt(music.queue.indexOfFirst { it.uid == entry.uid }) })
            }
        }
    }
}

/** Synced lyrics follow the song; tap a line to jump there. */
@Composable
private fun Lyrics(vm: VeyraViewModel, track: Track, modifier: Modifier) {
    val context = LocalContext.current.applicationContext
    val music = vm.music
    val scope = rememberCoroutineScope()
    var version by remember(track.id) { mutableIntStateOf(0) }
    var lines by remember(track.id) { mutableStateOf<List<TimedLine>>(emptyList()) }
    var plain by remember(track.id) { mutableStateOf<String?>(null) }
    var searching by remember(track.id) { mutableStateOf(false) }

    LaunchedEffect(track.id, version) {
        val text = withContext(Dispatchers.IO) {
            val file = vm.musicStore.lyricsUri(track.id)?.let { Uri.parse(it) } ?: track.lyricsUri
            val fromFile = file?.let { uri ->
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { TimedText.decode(it.readBytes()) }
                }.getOrNull()
            }
            fromFile ?: vm.musicStore.onlineLyrics(track.id)
        }
        lines = text?.let { TimedText.parseLrc(it) }.orEmpty()
        plain = if (lines.isEmpty()) text else null
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.keepReadAccess(uri)
            vm.musicStore.setLyricsUri(track.id, uri.toString())
            version++
        }
    }

    val state = rememberLazyListState()
    val active = TimedText.indexAt(lines, music.positionMs)
    LaunchedEffect(active) {
        if (active >= 0) state.animateScrollToItem((active - 2).coerceAtLeast(0))
    }

    Column(modifier) {
        when {
            lines.isNotEmpty() -> LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = state) {
                itemsIndexed(lines) { i, line ->
                    val size by animateFloatAsState(if (i == active) 22f else 17f, Motion.spatial(), label = "lyric")
                    Text(
                        line.text.ifEmpty { "♪" },
                        color = Color.White.copy(alpha = if (i == active) 1f else 0.45f),
                        fontSize = size.coerceAtLeast(1f).sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .veyraTouch(RoundedCornerShape(10.dp), bounce = false) { music.seekTo(line.startMs) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                    )
                }
            }
            plain != null -> Text(
                plain.orEmpty(),
                color = Color.White,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            )
            else -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    if (searching) "Searching..." else "No lyrics for this song yet.",
                    color = Color.White.copy(alpha = 0.6f),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            VeyraChip("Load .lrc file", {
                vm.pickingFile = true
                picker.launch(arrayOf("*/*"))
            })
            VeyraChip("Find online", {
                searching = true
                scope.launch {
                    val found = withContext(Dispatchers.IO) { findLyricsOnline(track) }
                    searching = false
                    if (found == null) {
                        vm.showMessage("No lyrics found, or no internet")
                    } else {
                        vm.musicStore.setOnlineLyrics(track.id, found)
                        version++
                    }
                }
            }, enabled = !searching)
        }
    }
}

/** Asks lrclib.net (a free lyrics database). Only the song's title and artist are sent. */
private fun findLyricsOnline(track: Track): String? = try {
    val artist = if (track.artist == "Unknown artist") "" else track.artist
    val url = "https://lrclib.net/api/search?track_name=" + URLEncoder.encode(track.title, "UTF-8") +
        "&artist_name=" + URLEncoder.encode(artist, "UTF-8")
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = 8_000
    connection.readTimeout = 8_000
    connection.setRequestProperty("User-Agent", "Veyra Player (personal app)")
    try {
        val results = JSONArray(connection.inputStream.bufferedReader().use { it.readText() })
        // Prefer timed lyrics from the recording whose length is closest to this file.
        (0 until results.length())
            .map { results.getJSONObject(it) }
            .sortedWith(
                compareBy(
                    { if (it.isNull("syncedLyrics")) 1 else 0 },
                    { abs(it.optDouble("duration", 0.0) - track.durationMs / 1000.0) },
                ),
            )
            .firstNotNullOfOrNull { song ->
                val key = if (song.isNull("syncedLyrics")) "plainLyrics" else "syncedLyrics"
                if (song.isNull(key)) null else song.getString(key).takeIf { it.isNotBlank() }
            }
    } finally {
        connection.disconnect()
    }
} catch (_: Exception) {
    null
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoundPanel(vm: VeyraViewModel, modifier: Modifier) {
    val music = vm.music
    val settings = vm.settings
    LaunchedEffect(Unit) { music.applyEffects() }

    @Composable
    fun Heading(text: String) {
        Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }

    @Composable
    fun Chips(content: @Composable () -> Unit) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { content() }
    }

    val sliderColors = SliderDefaults.colors(
        thumbColor = VeyraColors.Violet,
        activeTrackColor = VeyraColors.Violet,
        inactiveTrackColor = Color.White.copy(alpha = 0.2f),
    )

    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Heading("Speed")
        Chips {
            listOf(0.75f, 0.9f, 1f, 1.15f, 1.25f, 1.5f, 2f).forEach { v ->
                VeyraChip("${v}x", {
                    settings.musicSpeed = v
                    music.applySpeed()
                }, selected = settings.musicSpeed == v)
            }
        }
        Heading("Pitch")
        Chips {
            listOf(0.8f, 0.9f, 1f, 1.1f, 1.2f).forEach { v ->
                VeyraChip("${v}x", {
                    settings.musicPitch = v
                    music.applySpeed()
                }, selected = settings.musicPitch == v)
            }
        }
        Chips {
            VeyraChip("Skip silence", {
                settings.skipSilence = !settings.skipSilence
                music.applySkipSilence()
            }, selected = settings.skipSilence)
            VeyraChip("Wavy seek bar", { settings.wavySeekBar = !settings.wavySeekBar }, selected = settings.wavySeekBar)
            VeyraChip("Cover colours", { settings.artColors = !settings.artColors }, selected = settings.artColors)
        }
        Heading("Soft fade between songs")
        Chips {
            listOf(0, 2, 4, 6).forEach { sec ->
                VeyraChip(if (sec == 0) "Off" else "$sec s", { settings.fadeSec = sec }, selected = settings.fadeSec == sec)
            }
        }
        Heading("Bass boost")
        Slider(
            value = settings.bassBoost.toFloat(),
            onValueChange = {
                settings.bassBoost = it.roundToInt()
                music.applyEffects()
            },
            valueRange = 0f..1000f,
            colors = sliderColors,
        )
        Heading("Equalizer")
        if (music.eqBands.isEmpty()) {
            Text("This phone does not offer an equalizer.", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
        } else {
            Chips {
                VeyraChip("On", {
                    settings.eqEnabled = !settings.eqEnabled
                    music.applyEffects()
                }, selected = settings.eqEnabled)
                music.eqPresets.forEachIndexed { i, name ->
                    VeyraChip(name, {
                        settings.eqEnabled = true
                        music.useEqPreset(i)
                    })
                }
            }
            val (low, high) = music.eqRange
            music.eqBands.forEachIndexed { i, band ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (band.hz >= 1000) "${band.hz / 1000} kHz" else "${band.hz} Hz",
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.width(56.dp),
                    )
                    Slider(
                        value = band.level.toFloat(),
                        onValueChange = { music.setEqBand(i, it.roundToInt()) },
                        valueRange = low.toFloat()..high.toFloat(),
                        enabled = settings.eqEnabled,
                        colors = sliderColors,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SleepPanel(vm: VeyraViewModel, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        val running = vm.sleepAtUptimeMs
        val left = running?.let { ((it - SystemClock.elapsedRealtime()) / 60_000L + 1).coerceAtLeast(1L) }
        var minutes by remember { mutableLongStateOf(20L) }
        Text(
            if (left != null) "Pausing in about $left min" else "$minutes min",
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
        )
        Slider(
            value = minutes.toFloat(),
            onValueChange = { minutes = it.roundToInt().toLong() },
            valueRange = 1f..120f,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            VeyraChip("Start", { vm.startSleepTimer(minutes.toInt()) }, selected = true)
            VeyraChip("End of song", { vm.sleepWhenVideoEnds() }, selected = vm.sleepAfterVideo)
            VeyraChip("Off", { vm.cancelSleep() })
        }
    }
}
