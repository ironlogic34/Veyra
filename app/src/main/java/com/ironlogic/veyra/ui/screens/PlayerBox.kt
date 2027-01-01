package com.ironlogic.veyra.ui.screens

import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.data.Thumbnails
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.Image
import android.net.Uri
import android.media.MediaMetadataRetriever
import android.app.PictureInPictureParams
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.Build
import android.provider.MediaStore
import android.util.Rational
import android.view.LayoutInflater
import android.view.TextureView
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.ironlogic.veyra.R
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.player.AspectMode
import com.ironlogic.veyra.player.VeyraPlayer
import com.ironlogic.veyra.ui.components.SeekBar
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.VeyraLogo
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.theme.LocalButtonRadius
import com.ironlogic.veyra.ui.theme.Motion
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.ui.theme.buttonShape
import com.ironlogic.veyra.util.Format
import com.ironlogic.veyra.util.Heat
import com.ironlogic.veyra.util.Spell
import com.ironlogic.veyra.util.SystemControls
import com.ironlogic.veyra.util.findActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private val InvertPaint: Paint by lazy {
    Paint().apply {
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
}

/** Where an on-screen indicator appears: brightness left, volume right, everything else on top. */
private enum class IndicatorSide { Top, Left, Right }

private data class Indicator(
    val icon: VIcon,
    val text: String,
    val fraction: Float?,
    val side: IndicatorSide,
    val token: Int,
)

/** Short-lived state of one player on screen. */
@Stable
private class PlayerUi {
    var controlsVisible by mutableStateOf(true)
    var interaction by mutableIntStateOf(0)
    var panel by mutableStateOf<PanelSection?>(null)
    var lastPanel by mutableStateOf(PanelSection.All)
    var scrubMs by mutableStateOf<Long?>(null)
    var indicator by mutableStateOf<Indicator?>(null)
    var drawerOpen by mutableStateOf(false)
    /** Waiting for a shape to be drawn. */
    var casting by mutableStateOf(false)
    var unlockHint by mutableStateOf(false)
    var zoom by mutableFloatStateOf(1f)
    var pan by mutableStateOf(Offset.Zero)
    private var counter = 0

    fun resetZoom() {
        zoom = 1f
        pan = Offset.Zero
    }

    /** Pinch and two-finger move. The picture can never be dragged off its own frame. */
    fun applyZoom(factor: Float, move: Offset, width: Int, height: Int) {
        zoom = (zoom * factor).coerceIn(1f, 5f)
        val limitX = width * (zoom - 1f) / 2f
        val limitY = height * (zoom - 1f) / 2f
        val next = pan + move
        pan = Offset(next.x.coerceIn(-limitX, limitX), next.y.coerceIn(-limitY, limitY))
    }

    /** Restarts the auto-hide countdown. */
    fun poke() {
        interaction++
    }

    fun open(section: PanelSection) {
        lastPanel = section
        panel = section
    }

    fun flash(icon: VIcon, text: String, fraction: Float? = null, side: IndicatorSide = IndicatorSide.Top) {
        indicator = Indicator(icon, text, fraction, side, ++counter)
    }
}

/**
 * The video plus Veyra's own overlay. Used by the phone's player page, the tablet's embedded
 * frame and fullscreen.
 *
 * Gestures (each can be switched off in Settings): tap shows/hides controls, double-tap skips,
 * long-press plays at 2x, vertical drag changes brightness (left half) or volume (right half),
 * horizontal drag seeks.
 *
 * [onBack] is set when this player is its own page; the back button pauses, saves and leaves.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerBox(
    vm: VeyraViewModel,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    /** Show the fullscreen button on a phone too (the small player on the Study page). */
    expandable: Boolean = false,
) {
    val player = vm.player
    val settings = vm.settings
    val context = LocalContext.current
    val density = LocalDensity.current
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val ui = remember { PlayerUi() }
    val sys = remember(context) { SystemControls(context) }
    val scope = rememberCoroutineScope()
    val viewRef = remember { arrayOfNulls<PlayerView>(1) }
    val hideSec = settings.controlsHideSec

    // Auto-hide, but never while a menu is open or the timeline is being dragged.
    LaunchedEffect(ui.controlsVisible, player.isPlaying, ui.interaction, ui.panel, ui.scrubMs, hideSec) {
        if (ui.controlsVisible && player.isPlaying && ui.panel == null && ui.scrubMs == null && hideSec > 0f) {
            delay((hideSec * 1000).toLong())
            ui.controlsVisible = false
        }
    }
    LaunchedEffect(ui.indicator) {
        if (ui.indicator != null) {
            delay(900)
            ui.indicator = null
        }
    }
    LaunchedEffect(ui.unlockHint, ui.interaction) {
        if (ui.unlockHint) {
            delay(2500)
            ui.unlockHint = false
        }
    }
    LaunchedEffect(Unit) {
        if (fullscreen) ui.flash(VIcon.Expand, "Fullscreen")
    }
    DisposableEffect(Unit) {
        onDispose { player.setBoost(false) }
    }
    LaunchedEffect(player.current?.id) { ui.resetZoom() }

    BackHandler(enabled = vm.playerLocked) {
        ui.unlockHint = true
        ui.poke()
    }
    BackHandler(enabled = ui.drawerOpen) { ui.drawerOpen = false }
    BackHandler(enabled = ui.panel != null) { ui.panel = null }
    BackHandler(enabled = ui.casting) { ui.casting = false }

    fun lock() {
        vm.playerLocked = true
        ui.panel = null
        ui.drawerOpen = false
        ui.controlsVisible = false
        ui.unlockHint = true
        ui.flash(VIcon.Lock, "Controls locked")
    }

    /** The frame on screen, at the video's own size. */
    fun grab(): Bitmap? {
        val texture = viewRef[0]?.videoSurfaceView as? TextureView ?: return null
        return if (player.videoWidth > 0 && player.videoHeight > 0) {
            texture.getBitmap(player.videoWidth, player.videoHeight)
        } else {
            texture.bitmap
        }
    }

    fun screenshot() {
        if (player.audioOnly) {
            ui.panel = null
            vm.showMessage("Turn the video on to take a screenshot")
            return
        }
        val bitmap = grab()
        ui.panel = null
        if (bitmap == null) {
            vm.showMessage("Nothing to capture yet")
            return
        }
        scope.launch {
            val saved = withContext(Dispatchers.IO) { saveScreenshot(context, bitmap) }
            vm.showMessage(if (saved) "Saved to Pictures/Veyra" else "Screenshots need Android 10 or newer")
        }
    }

    /** Pins this moment, with the frame to draw on when there is one. */
    fun pin(label: String) {
        ui.panel = null
        vm.startPin(if (player.audioOnly) null else grab()?.let { Thumbnails.shrink(it, 1600) }, label)
    }
    fun pin() = pin("")

    fun cast(spell: Spell) {
        ui.casting = false
        when (spell) {
            Spell.Pin -> pin("")
            Spell.Screenshot -> screenshot()
            Spell.Next -> player.next()
            Spell.Previous -> player.previous()
            Spell.Ghost -> player.switchGhost(!player.ghost)
            Spell.Lock -> {
                lock()
                return
            }
        }
        ui.flash(VIcon.Wand, spell.label)
    }

    LaunchedEffect(vm.pinWanted) {
        vm.pinWanted?.let {
            vm.pinWanted = null
            pin(it)
        }
    }

    // The "Screenshot" custom button lives outside the player, so it asks through the view model.
    LaunchedEffect(vm.screenshotWanted) {
        if (vm.screenshotWanted) {
            vm.screenshotWanted = false
            screenshot()
        }
    }

    val fullscreenOrPage = fullscreen || onBack != null
    BoxWithConstraints(modifier = modifier.clipToBounds().background(Color.Black)) {
        val original = vm.aspectMode == AspectMode.Original && player.videoWidth > 0 && player.videoHeight > 0
        val videoModifier = if (original) {
            // Real pixel size, centred; only ever shrunk to fit, never enlarged.
            val w = with(density) { player.videoWidth.toDp() }
            val h = with(density) { player.videoHeight.toDp() }
            val scale = minOf(1f, maxWidth / w, maxHeight / h)
            Modifier.align(Alignment.Center).size(w * scale, h * scale)
        } else {
            Modifier.fillMaxSize()
        }

        AmbientSampler(vm) { viewRef[0] }
        // Ambient lighting must not shrink the video into a rectangular frame.
        val frame = 1f
        val fills = vm.aspectMode == AspectMode.Fill || vm.aspectMode == AspectMode.Stretch
        // The tablet already owns one full-screen ambient field; do not stack a second one
        // inside the player. Phones keep the local player field.
        if (!tablet) {
            AmbientGlow(vm, Modifier.fillMaxSize()) {
                val vw = player.videoWidth.toFloat()
                val vh = player.videoHeight.toFloat()
                if (vw <= 0f || vh <= 0f) return@AmbientGlow null
                var scale = minOf(size.width / vw, size.height / vh)
                if (original) scale = minOf(scale, 1f)
                val w = if (fills) size.width else vw * scale
                val h = if (fills) size.height else vh * scale
                androidx.compose.ui.geometry.Rect(
                    (size.width - w) / 2f, (size.height - h) / 2f, (size.width + w) / 2f, (size.height + h) / 2f,
                )
            }
        }

        AndroidView(
            modifier = videoModifier.graphicsLayer {
                scaleX = ui.zoom * frame
                scaleY = ui.zoom * frame
                translationX = ui.pan.x
                translationY = ui.pan.y
            },
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.veyra_player_view, null) as PlayerView)
                    .also {
                        it.player = player.exo
                        viewRef[0] = it
                    }
            },
            onRelease = { it.player = null },
            update = { view ->
                view.resizeMode = vm.aspectMode.resizeMode
                view.keepScreenOn = player.isPlaying
                if (vm.invertColors) {
                    view.setLayerType(View.LAYER_TYPE_HARDWARE, InvertPaint)
                } else {
                    view.setLayerType(View.LAYER_TYPE_NONE, null)
                }
                styleSubtitles(view, settings.subtitleSize, settings.subtitleBackground)
                view.subtitleView?.visibility =
                    if (player.externalSubtitles.isEmpty()) View.VISIBLE else View.GONE
            },
        )

        if (player.externalSubtitles.isNotEmpty()) {
            FileSubtitles(vm, maxHeight, Modifier.align(Alignment.BottomCenter))
        }

        // Night filter: a little warm and a little dim, over the picture only.
        if (settings.nightFilter) {
            Box(Modifier.fillMaxSize().background(Color(0xFFFF8A00).copy(alpha = 0.14f)))
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.12f)))
        }
        if (player.audioOnly && player.current != null) {
            AudioOnlyCover(player)
        }

        // The small picture-in-picture window shows only the video.
        if (vm.inPip) return@BoxWithConstraints

        // Short or narrow boxes use the compact (phone) arrangement even on a tablet.
        val wide = tablet && maxWidth >= 760.dp
        val showTop = fullscreen || onBack != null
        val insets = if (showTop) Modifier.displayCutoutPadding() else Modifier
        val controlsOn = ui.controlsVisible && !vm.playerLocked && player.current != null
        // A short box (the Study page on a phone) has room for the essentials only.
        val small = maxHeight < 300.dp
        val narrow = maxWidth < 640.dp
        val portrait = LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT

        // Rebuild everything over the picture after the screen turns. Without this some buttons
        // could stay missing until the player was opened again.
        key(LocalConfiguration.current.orientation) {
            GestureLayer(vm, ui, sys)

            if (player.current == null) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    VeyraLogo(Modifier.size(56.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Pick a video to start", color = VeyraColors.TextSecondary, fontSize = 14.sp)
                }
            }

            player.error?.let { message ->
                Text(
                    text = message,
                    color = VeyraColors.Pink,
                    fontSize = 13.sp,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            }

            // ---- top bar: back + title on the left, settings on the right ----
            val tool = if (narrow) 40.dp else 48.dp
            val tools: @Composable () -> Unit = {
                if (player.current != null) {
                    if (!tablet && showTop) {
                        PlayerButton(
                            icon = VIcon.Rotate,
                            size = tool,
                            onClick = {
                                vm.turnOverride = !portrait
                                ui.poke()
                            },
                        )
                    }
                    PlayerButton(
                        icon = VIcon.Music,
                        size = tool,
                        active = player.audioOnly,
                        onClick = {
                            player.switchAudioOnly(!player.audioOnly)
                            ui.flash(VIcon.Music, if (player.audioOnly) "Audio only" else "Video on")
                            ui.poke()
                        },
                    )
                    PlayerButton(
                        icon = VIcon.Tag,
                        size = tool,
                        active = player.current?.tags?.isNotEmpty() == true,
                        onClick = { vm.tagTarget = player.current },
                    )
                    PlayerButton(icon = VIcon.Bookmark, size = tool, onClick = ::pin)
                    PlayerButton(
                        icon = VIcon.Ghost,
                        size = tool,
                        active = player.ghost,
                        onClick = {
                            player.switchGhost(!player.ghost)
                            ui.flash(VIcon.Ghost, if (player.ghost) "Ghost mode: nothing is recorded" else "Ghost mode off")
                            ui.poke()
                        },
                    )
                    if (settings.spells) {
                        PlayerButton(icon = VIcon.Wand, size = tool, onClick = { ui.casting = true })
                    }
                }
            }
            AnimatedVisibility(
                visible = controlsOn || (player.current == null && onBack != null),
                enter = fadeIn(Motion.effects()) + slideInVertically(Motion.spatial()) { -it / 3 },
                exit = fadeOut(Motion.effects()) + slideOutVertically(Motion.effects()) { -it / 3 },
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                        .then(insets)
                        .padding(horizontal = if (wide) 20.dp else 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (narrow) 6.dp else 10.dp),
                    ) {
                        if (showTop) {
                            PlayerButton(
                                icon = VIcon.Back,
                                size = tool,
                                onClick = {
                                    player.pause()
                                    if (fullscreen) onToggleFullscreen() else onBack?.invoke()
                                },
                            )
                        }
                        Text(
                            text = player.current?.title.orEmpty(),
                            color = Color.White,
                            fontSize = if (wide) 18.sp else 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (small) {
                            if (player.current != null) PlayerButton(icon = VIcon.Bookmark, size = tool, onClick = ::pin)
                        } else if (!narrow) {
                            tools()
                        }
                        // The embedded frames can expand; fullscreen can collapse.
                        if ((tablet && (onBack == null || fullscreen)) || expandable) {
                            PlayerButton(
                                icon = if (fullscreen) VIcon.Close else VIcon.Expand,
                                size = tool,
                                onClick = onToggleFullscreen,
                            )
                        }
                        if (!small) PlayerButton(icon = VIcon.Settings, size = tool, onClick = { ui.open(PanelSection.All) })
                    }
                    // A narrow screen has no room beside the title, so the tools get their own line.
                    if (narrow && !small) {
                        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(6.dp)) { tools() }
                    }
                }
            }

            // ---- compact layout: transport buttons in the middle of the screen ----
            if (!wide) {
                AnimatedVisibility(
                    visible = controlsOn,
                    enter = fadeIn(Motion.effects()) + scaleIn(Motion.spatial(), initialScale = 0.9f),
                    exit = fadeOut(Motion.effects()) + scaleOut(Motion.effects(), targetScale = 0.95f),
                    modifier = Modifier.align(Alignment.Center),
                ) {
                    TransportRow(vm, ui, large = false, spacing = if (maxWidth < 420.dp) 6.dp else 24.dp)
                }
            }

            // ---- bottom: timeline and quick icons ----
            AnimatedVisibility(
                visible = controlsOn,
                enter = fadeIn(Motion.effects()) + slideInVertically(Motion.spatial()) { it / 3 },
                exit = fadeOut(Motion.effects()) + slideOutVertically(Motion.effects()) { it / 3 },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                        .then(insets)
                        .padding(horizontal = if (wide) 28.dp else 12.dp, vertical = if (wide) 14.dp else 4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(Format.time(ui.scrubMs ?: player.positionMs), color = Color.White, fontSize = 12.sp)
                        SeekBar(
                            positionMs = player.positionMs,
                            durationMs = player.durationMs,
                            bufferedMs = player.bufferedMs,
                            onSeek = { player.seekTo(it); ui.poke() },
                            modifier = Modifier.weight(1f),
                            onDragPosition = { ui.scrubMs = it },
                            marks = player.current?.let { v -> vm.study.pinsOf(v.id).map { it.positionMs } }.orEmpty(),
                            heat = if (settings.heatmap) Heat.strengths(player.heat) else null,
                        )
                        Text(Format.time(player.durationMs), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                    }
                    if (wide) {
                        Box(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                            QuickLeft(vm, ui, Modifier.align(Alignment.CenterStart))
                            TransportRow(vm, ui, large = true, spacing = 20.dp, Modifier.align(Alignment.Center))
                            QuickRight(vm, ui, ::lock, Modifier.align(Alignment.CenterEnd))
                        }
                    } else if (!small) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            QuickLeft(vm, ui)
                            QuickRight(vm, ui, ::lock)
                        }
                    }
                }
            }

            // ---- zoom reset and frame preview while seeking ----
            if (ui.zoom > 1.01f && controlsOn) {
                VeyraChip(
                    label = "Reset zoom (${(ui.zoom * 10).roundToInt() / 10f}x)",
                    onClick = { ui.resetZoom() },
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = if (narrow) 112.dp else 64.dp),
                )
            }
            val scrub = ui.scrubMs
            val playing = player.current
            if (scrub != null && playing != null && playing.uri.scheme != "http") {
                SeekPreview(playing.uri, scrub, Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp))
            }

            if (player.ghost && player.current != null && !controlsOn) {
                VIconImage(
                    VIcon.Ghost,
                    Modifier.align(Alignment.TopStart).then(insets).padding(12.dp).size(18.dp).alpha(0.6f),
                    Color.White,
                )
            }

            // ---- indicators ----
            ui.indicator?.let { indicator ->
                val align = when (indicator.side) {
                    IndicatorSide.Top -> Alignment.TopCenter
                    IndicatorSide.Left -> Alignment.CenterStart
                    IndicatorSide.Right -> Alignment.CenterEnd
                }
                IndicatorView(
                    indicator,
                    Modifier.align(align).padding(horizontal = 32.dp, vertical = 64.dp),
                )
            }
            if (player.boosting) {
                IndicatorView(
                    Indicator(VIcon.Speed, "2x", null, IndicatorSide.Top, 0),
                    Modifier.align(Alignment.TopCenter).padding(top = 24.dp),
                )
            }

            // ---- lock mode: only the unlock button ----
            AnimatedVisibility(
                visible = vm.playerLocked && ui.unlockHint,
                enter = fadeIn(Motion.effects()) + scaleIn(Motion.spatial(), initialScale = 0.8f),
                exit = fadeOut(Motion.effects()),
                modifier = Modifier.align(Alignment.CenterStart).then(insets).padding(20.dp),
            ) {
                PlayerButton(
                    icon = VIcon.Unlock,
                    size = 60.dp,
                    iconSize = 28.dp,
                    onClick = {
                        vm.playerLocked = false
                        ui.unlockHint = false
                        ui.controlsVisible = true
                        ui.poke()
                        ui.flash(VIcon.Unlock, "Unlocked")
                    },
                )
            }

            // ---- related videos: a small handle on the right edge, about 8% wide ----
            if (controlsOn && !ui.drawerOpen && vm.relatedTo(player.current).isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(maxWidth * 0.08f)
                        .fillMaxHeight(0.34f)
                        .pointerInput(Unit) { detectTapGestures { ui.drawerOpen = true } }
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { change, amount ->
                                change.consume()
                                if (amount < -4f) ui.drawerOpen = true
                            }
                        },
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Box(
                        Modifier
                            .padding(end = 4.dp)
                            .width(5.dp)
                            .height(56.dp)
                            .background(Color.White.copy(alpha = 0.55f), RoundedCornerShape(3.dp)),
                    )
                }
            }
            if (ui.drawerOpen) {
                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { ui.drawerOpen = false } })
            }
            val drawerWidth: Dp = (maxWidth * 0.4f).coerceIn(260.dp, 360.dp)
            AnimatedVisibility(
                visible = ui.drawerOpen,
                enter = fadeIn(Motion.effects()) + slideInHorizontally(Motion.spatial()) { it },
                exit = fadeOut(Motion.effects()) + slideOutHorizontally(Motion.effects()) { it },
                modifier = Modifier.align(Alignment.CenterEnd),
            ) {
                RelatedDrawer(
                    vm = vm,
                    onClose = { ui.drawerOpen = false },
                    modifier = Modifier.width(drawerWidth).fillMaxHeight().padding(8.dp),
                )
            }

            // ---- menu (gear and quick icons) ----
            AnimatedVisibility(
                visible = ui.panel != null,
                enter = fadeIn(Motion.effects()) + if (tablet) {
                    scaleIn(Motion.spatial(), initialScale = 0.92f, transformOrigin = TransformOrigin(1f, 0f))
                } else {
                    slideInVertically(Motion.spatial()) { it / 4 }
                },
                exit = fadeOut(Motion.effects()) + if (tablet) {
                    scaleOut(Motion.effects(), targetScale = 0.95f, transformOrigin = TransformOrigin(1f, 0f))
                } else {
                    slideOutVertically(Motion.effects()) { it / 4 }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                PlayerMenu(
                    vm = vm,
                    section = ui.panel ?: ui.lastPanel,
                    tablet = tablet,
                    onSection = { ui.open(it) },
                    onClose = { ui.panel = null; ui.poke() },
                    onLock = ::lock,
                    onScreenshot = ::screenshot,
                    onPinNow = ::pin,
                    onPip = {
                        ui.panel = null
                        if (!enterPip(context, player)) vm.showMessage("Picture in picture is not available")
                    },
                    onFlash = { icon, text -> ui.flash(icon, text) },
                )
            }

            // ---- gesture spells: on top of everything while one is being drawn ----
            if (ui.casting && player.current != null && !vm.playerLocked) {
                SpellCanvas(onSpell = ::cast, onClose = { ui.casting = false })
            }
        }
    }
}

/** What is on screen while the picture is switched off and only the sound plays. */
@Composable
private fun AudioOnlyCover(player: VeyraPlayer) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(
            Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VIconImage(VIcon.Music, Modifier.size(52.dp), VeyraColors.Violet)
            Text("Audio only", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("The picture is off to save battery", color = VeyraColors.TextSecondary, fontSize = 12.sp)
        }
    }
}

// ---- gestures -----------------------------------------------------------------------------------

@Composable
private fun GestureLayer(vm: VeyraViewModel, ui: PlayerUi, sys: SystemControls) {
    val player = vm.player
    val settings = vm.settings
    val locked = vm.playerLocked
    var suppressTap by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            // First in the chain, so two fingers are claimed before tap and drag see them.
            .pointerInput(locked) {
                if (locked) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        // Three fingers at once call up the spell board.
                        if (settings.spells && event.changes.count { it.pressed } >= 3) ui.casting = true
                        if (event.changes.count { it.pressed } >= 2) {
                            ui.applyZoom(event.calculateZoom(), event.calculatePan(), size.width, size.height)
                            ui.scrubMs = null
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(locked, settings.gestureDoubleTap, settings.gestureLongPress) {
                val onDouble: ((Offset) -> Unit)? = if (!locked && settings.gestureDoubleTap) {
                    { offset ->
                        val step = settings.skipStepSec
                        if (offset.x < size.width / 2f) {
                            player.seekBy(-step * 1000L)
                            ui.flash(VIcon.Replay, "-$step s")
                        } else {
                            player.seekBy(step * 1000L)
                            ui.flash(VIcon.Forward, "+$step s")
                        }
                    }
                } else {
                    null
                }
                detectTapGestures(
                    onDoubleTap = onDouble,
                    onPress = {
                        suppressTap = false
                        if (!locked && settings.gestureLongPress && player.current != null) {
                            val released = withTimeoutOrNull(450L) { tryAwaitRelease() }
                            if (released == null) {
                                suppressTap = true
                                player.setBoost(true)
                                tryAwaitRelease()
                                player.setBoost(false)
                            }
                        }
                    },
                    onTap = {
                        if (suppressTap) {
                            suppressTap = false
                        } else {
                            if (locked) ui.unlockHint = true else ui.controlsVisible = !ui.controlsVisible
                            ui.poke()
                        }
                    },
                )
            }
            .pointerInput(locked, settings.gestureBrightness, settings.gestureVolume, settings.gestureSeek) {
                if (locked) return@pointerInput
                val decideAfter = 14f
                var axis = 0 // 0 = undecided, 1 = seek, 2 = brightness/volume, 3 = ignore
                var accX = 0f
                var accY = 0f
                var leftSide = true
                var startValue = 0f
                var base = 0L
                var target = 0L
                detectDragGestures(
                    onDragStart = { offset ->
                        axis = 0
                        accX = 0f
                        accY = 0f
                        leftSide = offset.x < size.width / 2f
                    },
                    onDragEnd = {
                        if (axis == 1) player.seekTo(target)
                        ui.scrubMs = null
                    },
                    onDragCancel = { ui.scrubMs = null },
                    onDrag = { change, drag ->
                        change.consume()
                        accX += drag.x
                        accY += drag.y
                        if (axis == 0 && max(abs(accX), abs(accY)) > decideAfter) {
                            if (abs(accX) > abs(accY)) {
                                axis = if (settings.gestureSeek && player.durationMs > 0) 1 else 3
                                base = player.positionMs
                                target = base
                                accX = 0f
                            } else {
                                val enabled = if (leftSide) settings.gestureBrightness else settings.gestureVolume
                                axis = if (enabled) 2 else 3
                                if (enabled) {
                                    startValue = if (leftSide) sys.brightnessFraction() else sys.volumeFraction()
                                }
                                accY = 0f
                            }
                        }
                        if (axis == 1) {
                            // A swipe across the whole width moves 90 seconds (times sensitivity).
                            val delta = (accX / size.width * 90_000f * settings.gestureSensitivity).toLong()
                            target = (base + delta).coerceIn(0L, player.durationMs.coerceAtLeast(0L))
                            val seconds = ((target - base) / 1000f).roundToInt()
                            val sign = if (seconds >= 0) "+" else "-"
                            ui.scrubMs = target
                            ui.flash(VIcon.Seek, "${Format.time(target)}  ($sign${abs(seconds)} s)")
                        } else if (axis == 2) {
                            val value = (startValue - accY / size.height * 1.2f * settings.gestureSensitivity)
                                .coerceIn(0f, 1f)
                            val percent = "${(value * 100).roundToInt()}%"
                            if (leftSide) {
                                sys.setBrightnessFraction(value)
                                ui.flash(VIcon.Brightness, percent, value, IndicatorSide.Left)
                            } else {
                                sys.setVolumeFraction(value)
                                ui.flash(VIcon.Volume, percent, value, IndicatorSide.Right)
                            }
                        }
                    },
                )
            },
    )
}

// ---- subtitle file and seek preview --------------------------------------------------------------

/** Draws the loaded .srt/.vtt line. Kept separate so the clock only redraws this part. */
@Composable
private fun FileSubtitles(vm: VeyraViewModel, boxHeight: Dp, modifier: Modifier = Modifier) {
    val text = vm.player.subtitleAt(vm.player.positionMs) ?: return
    val scale = when (vm.settings.subtitleSize) {
        0 -> 0.042f
        2 -> 0.068f
        else -> 0.053f
    }
    val size = with(LocalDensity.current) { (boxHeight * scale).toSp() }
    Text(
        text = text,
        color = Color.White,
        fontSize = size,
        lineHeight = size * 1.25f,
        textAlign = TextAlign.Center,
        style = TextStyle(shadow = Shadow(Color.Black, Offset(1f, 2f), 6f)),
        modifier = modifier
            .padding(start = 24.dp, end = 24.dp, bottom = boxHeight * 0.08f)
            .background(
                if (vm.settings.subtitleBackground) Color.Black.copy(alpha = 0.6f) else Color.Transparent,
                RoundedCornerShape(6.dp),
            )
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** The frame at the position being scrubbed to. */
@Composable
private fun SeekPreview(uri: Uri, positionMs: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    var frame by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    val step = positionMs / 2_000L // one new frame for every two seconds moved
    LaunchedEffect(uri, step) {
        val bitmap = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.getFrameAtTime(step * 2_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?.let { Thumbnails.shrink(it, 360) }
            } catch (_: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
        if (bitmap != null) frame = bitmap.asImageBitmap()
    }
    val image = frame ?: return
    Image(
        bitmap = image,
        contentDescription = null,
        modifier = modifier
            .width(170.dp)
            .aspectRatio(image.width.toFloat() / image.height.coerceAtLeast(1))
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, VeyraColors.GlassBorder, RoundedCornerShape(12.dp)),
    )
}

// ---- buttons ------------------------------------------------------------------------------------

@Composable
private fun PlayerButton(
    icon: VIcon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    iconSize: Dp = 24.dp,
    width: Dp = size,
    enabled: Boolean = true,
    accent: Boolean = false,
    active: Boolean = false,
    content: (@Composable () -> Unit)? = null,
) {
    val shape = buttonShape(LocalButtonRadius.current)
    val face = if (accent) {
        VeyraColors.accentDiagonal()
    } else {
        Brush.linearGradient(listOf(Color.Black.copy(alpha = 0.42f), Color.Black.copy(alpha = 0.30f)))
    }
    Box(
        modifier = modifier
            .width(width)
            .height(size)
            .alpha(if (enabled) 1f else 0.4f)
            .veyraTouch(shape, enabled = enabled, bounce = false, onClick = onClick)
            .background(face, shape)
            .border(1.dp, if (active) VeyraColors.Violet else Color.White.copy(alpha = 0.12f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (content != null) {
            content()
        } else {
            val tint = when {
                accent -> VeyraColors.OnAccent
                active -> VeyraColors.Violet
                else -> Color.White
            }
            VIconImage(icon, Modifier.size(iconSize), tint)
        }
    }
}

/** Previous, skip back, play/pause, skip forward, next. */
@Composable
private fun TransportRow(
    vm: VeyraViewModel,
    ui: PlayerUi,
    large: Boolean,
    spacing: Dp,
    modifier: Modifier = Modifier,
) {
    val player = vm.player
    val step = vm.settings.skipStepSec
    val side: Dp = if (large) 56.dp else 52.dp
    val main: Dp = if (large) 76.dp else 70.dp
    val sideIcon: Dp = if (large) 28.dp else 25.dp
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerButton(
            icon = VIcon.Prev,
            size = side,
            iconSize = sideIcon,
            onClick = { player.previous(); ui.poke() },
        )
        SkipButton(VIcon.Replay, step, side, sideIcon) {
            player.seekBy(-step * 1000L)
            ui.flash(VIcon.Replay, "-$step s")
            ui.poke()
        }
        PlayerButton(
            icon = VIcon.Play,
            size = main,
            accent = true,
            onClick = { player.togglePlay(); ui.poke() },
        ) {
            Crossfade(targetState = player.isPlaying, animationSpec = Motion.effects()) { playing ->
                VIconImage(
                    if (playing) VIcon.Pause else VIcon.Play,
                    Modifier.size(if (large) 44.dp else 40.dp),
                    VeyraColors.OnAccent,
                )
            }
        }
        SkipButton(VIcon.Forward, step, side, sideIcon) {
            player.seekBy(step * 1000L)
            ui.flash(VIcon.Forward, "+$step s")
            ui.poke()
        }
        PlayerButton(
            icon = VIcon.Next,
            size = side,
            iconSize = sideIcon,
            enabled = player.hasNext,
            onClick = { player.next(); ui.poke() },
        )
    }
}

@Composable
private fun SkipButton(icon: VIcon, seconds: Int, size: Dp, iconSize: Dp, onClick: () -> Unit) {
    PlayerButton(icon = icon, size = size, onClick = onClick) {
        Box(contentAlignment = Alignment.Center) {
            VIconImage(icon, Modifier.size(iconSize + 4.dp), Color.White)
            Text(
                text = "$seconds",
                color = Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

/** Speed, subtitles, aspect ratio. */
@Composable
private fun QuickLeft(vm: VeyraViewModel, ui: PlayerUi, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PlayerButton(
            icon = VIcon.Speed,
            width = 60.dp,
            active = vm.player.speed != 1f,
            onClick = { ui.open(PanelSection.Speed) },
        ) {
            Text(speedLabel(vm.player.speed), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        PlayerButton(
            icon = VIcon.Subtitles,
            active = vm.player.subtitleTracks.any { it.selected },
            onClick = { ui.open(PanelSection.Subtitles) },
        )
        PlayerButton(icon = VIcon.AspectRatio, onClick = { ui.open(PanelSection.Aspect) })
    }
}

/** Repeat, lock, queue. */
@Composable
private fun QuickRight(vm: VeyraViewModel, ui: PlayerUi, onLock: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PlayerButton(
            icon = VIcon.RepeatOne,
            active = vm.player.repeatOne,
            onClick = {
                vm.player.setRepeat(!vm.player.repeatOne)
                ui.flash(VIcon.RepeatOne, if (vm.player.repeatOne) "Repeat on" else "Repeat off")
                ui.poke()
            },
        )
        PlayerButton(icon = VIcon.Lock, onClick = onLock)
        PlayerButton(icon = VIcon.Queue, onClick = { ui.open(PanelSection.Queue) })
    }
}

// ---- indicators ---------------------------------------------------------------------------------

@Composable
private fun IndicatorView(indicator: Indicator, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(22.dp)
    val face = modifier.background(Color.Black.copy(alpha = 0.66f), shape)
    val fraction = indicator.fraction
    if (fraction == null) {
        Row(
            modifier = face.padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VIconImage(indicator.icon, Modifier.size(20.dp), Color.White)
            Text(indicator.text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    } else {
        // Brightness / volume: a vertical level bar.
        Column(
            modifier = face.width(56.dp).padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VIconImage(indicator.icon, Modifier.size(22.dp), Color.White)
            Box(
                Modifier
                    .width(6.dp)
                    .height(110.dp)
                    .background(Color.White.copy(alpha = 0.2f), RoundedCornerShape(3.dp)),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    Modifier
                        .width(6.dp)
                        .fillMaxHeight(fraction.coerceIn(0f, 1f))
                        .background(VeyraColors.accentDiagonal(), RoundedCornerShape(3.dp)),
                )
            }
            Text(indicator.text, color = Color.White, fontSize = 11.sp)
        }
    }
}

// ---- video view helpers -------------------------------------------------------------------------

@OptIn(UnstableApi::class)
private fun styleSubtitles(view: PlayerView, size: Int, darkBackground: Boolean) {
    val subtitles = view.subtitleView ?: return
    subtitles.setFractionalTextSize(
        when (size) {
            0 -> 0.040f
            2 -> 0.072f
            else -> 0.0533f
        },
    )
    subtitles.setStyle(
        CaptionStyleCompat(
            android.graphics.Color.WHITE,
            if (darkBackground) android.graphics.Color.argb(176, 0, 0, 0) else android.graphics.Color.TRANSPARENT,
            android.graphics.Color.TRANSPARENT,
            if (darkBackground) CaptionStyleCompat.EDGE_TYPE_NONE else CaptionStyleCompat.EDGE_TYPE_OUTLINE,
            android.graphics.Color.BLACK,
            null,
        ),
    )
}

/** Saves a frame into Pictures/Veyra. Android 10+ only (older versions would need a permission). */
private fun saveScreenshot(context: Context, bitmap: Bitmap): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Veyra_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Veyra")
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: false
    } catch (_: Exception) {
        false
    }
}

internal fun enterPip(context: Context, player: VeyraPlayer): Boolean {
    val activity = context.findActivity() ?: return false
    if (player.current == null) return false
    val width = player.videoWidth.takeIf { it > 0 } ?: 16
    val height = player.videoHeight.takeIf { it > 0 } ?: 9
    // Android only accepts window shapes between about 1:2.39 and 2.39:1.
    val ratio = (width.toFloat() / height).coerceIn(0.42f, 2.38f)
    return try {
        activity.enterPictureInPictureMode(
            PictureInPictureParams.Builder().setAspectRatio(Rational((ratio * 1000).toInt(), 1000)).build(),
        )
    } catch (_: Exception) {
        false
    }
}
