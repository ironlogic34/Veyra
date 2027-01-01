package com.ironlogic.veyra.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.SearchStyle
import com.ironlogic.veyra.data.VideoItem
import com.ironlogic.veyra.ui.components.GlassSurface
import com.ironlogic.veyra.ui.components.SearchField
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.Format
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The live search window: it either stretches out of the search button like a drop of liquid, or
 * rises from the bottom as a sheet (Settings > Library). Results change with every letter.
 */
@Composable
fun SearchOverlay(vm: VeyraViewModel, onPlay: (VideoItem, List<VideoItem>) -> Unit) {
    val open = vm.searchOpen
    val progress = remember { Animatable(0f) }
    var pulled by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(open) {
        if (open) {
            pulled = 0f
            progress.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = 320f))
        } else {
            progress.animateTo(0f, spring(dampingRatio = 1f, stiffness = 600f))
        }
    }
    if (!open && progress.value <= 0.01f) return
    BackHandler(enabled = open) { vm.searchOpen = false }

    val sheet = vm.settings.searchStyle == SearchStyle.Sheet
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = 0.4f))
                .pointerInput(Unit) { detectTapGestures { vm.searchOpen = false } },
        )
        val p = progress.value
        val windowModifier = if (sheet) {
            Modifier
                .align(Alignment.BottomCenter)
                .width(minOf(maxWidth, 760.dp))
                .height(maxHeight * 0.76f)
                .offset {
                    val hidden = (1f - progress.value) * (maxHeight * 0.76f).toPx()
                    IntOffset(0, (hidden + pulled).roundToInt())
                }
        } else {
            val fullWidth = minOf(maxWidth * 0.92f, 680.dp)
            val fullHeight = maxHeight * 0.78f
            val start = with(density) { IntOffset(vm.searchAnchor.x.toInt(), vm.searchAnchor.y.toInt()) }
            val button = 44.dp
            val width = lerp(button, fullWidth, p.coerceAtLeast(0f))
            val height = lerp(button, fullHeight, p.coerceAtLeast(0f))
            Modifier
                .width(width)
                .height(height)
                .offset {
                    val buttonPx = button.toPx()
                    val fromX = start.x - buttonPx / 2f
                    val fromY = start.y - buttonPx / 2f
                    val toX = (maxWidth - fullWidth).toPx() / 2f
                    val toY = (maxHeight - fullHeight).toPx() / 2f
                    val t = progress.value
                    IntOffset((fromX + (toX - fromX) * t).roundToInt(), (fromY + (toY - fromY) * t).roundToInt())
                }
        }
        val shape = if (sheet) {
            RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
        } else {
            RoundedCornerShape(lerp(22.dp, 32.dp, p.coerceIn(0f, 1f)))
        }
        GlassSurface(
            windowModifier.pointerInput(Unit) { detectTapGestures { } },
            shape,
            borderColor = VeyraColors.Violet.copy(alpha = 0.55f),
            lens = true,
        ) {
            Box(Modifier.fillMaxSize().background(VeyraColors.BgRaised.copy(alpha = 0.6f)))
            // The contents appear once the window is big enough to hold them.
            if (sheet || p > 0.55f) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = if (sheet) 1f else ((progress.value - 0.55f) / 0.45f).coerceIn(0f, 1f) }
                        .imePadding()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (sheet) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .draggable(
                                    rememberDraggableState { pulled = (pulled + it).coerceAtLeast(0f) },
                                    Orientation.Vertical,
                                    onDragStopped = {
                                        if (pulled > with(density) { 110.dp.toPx() }) {
                                            vm.searchOpen = false
                                        } else {
                                            scope.launch { Animatable(pulled).animateTo(0f) { pulled = value } }
                                        }
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .width(54.dp)
                                    .height(5.dp)
                                    .background(Color.White.copy(alpha = 0.4f), RoundedCornerShape(3.dp)),
                            )
                        }
                    }
                    SearchContent(vm, open, onPlay)
                }
            }
        }
    }
}

@Composable
private fun SearchContent(vm: VeyraViewModel, open: Boolean, onPlay: (VideoItem, List<VideoItem>) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(80)
        if (open) runCatching { focus.requestFocus() }
    }
    val query = vm.searchQuery
    val videos = remember(query, vm.videos) { vm.searchVideos(query) }
    val folders = remember(query, vm.videos) { vm.searchFolders(query) }
    val moments = remember(query, vm.videos, vm.study.pins) { vm.searchMoments(query) }

    SearchField(
        query,
        { vm.searchQuery = it },
        "Search files, pins and comments",
        Modifier.fillMaxWidth().focusRequester(focus),
    )
    Text(
        when {
            query.isBlank() -> "Start typing. Try a name, a folder or a tag."
            videos.isEmpty() && folders.isEmpty() && moments.isEmpty() -> "Nothing matches \"$query\"."
            else -> "${videos.size} videos · ${folders.size} folders · ${moments.size} moments"
        },
        color = VeyraColors.TextMuted,
        fontSize = 12.sp,
    )
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(folders, key = { "folder_$it" }) { path ->
            val shape = RoundedCornerShape(16.dp)
            Row(
                Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .veyraTouch(shape, onClick = { vm.showFolder(path) })
                    .background(Color.White.copy(alpha = 0.07f), shape)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VIconImage(VIcon.Folder, Modifier.size(22.dp), VeyraColors.Violet)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(path.substringAfterLast('/'), color = VeyraColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    Text(path, color = VeyraColors.TextMuted, fontSize = 11.sp)
                }
            }
        }
        items(moments, key = { "moment_${it.key}" }) { moment ->
            val shape = RoundedCornerShape(16.dp)
            Column(
                Modifier
                    .animateItem()
                    .fillMaxWidth()
                    .veyraTouch(shape, onClick = {
                        val video = vm.videoById(moment.videoId)
                        if (video == null) {
                            vm.showMessage("That file is not in the library any more")
                        } else {
                            vm.searchOpen = false
                            onPlay(video, listOf(video))
                            moment.atMs?.let {
                                vm.player.seekTo(it)
                                vm.player.exo.play()
                            }
                        }
                    })
                    .background(VeyraColors.Violet.copy(alpha = 0.14f), shape)
                    .padding(14.dp),
            ) {
                Text(
                    moment.kind + (moment.atMs?.let { " at ${Format.time(it)}" } ?: ""),
                    color = VeyraColors.Violet,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(moment.text, color = VeyraColors.TextPrimary, maxLines = 2, fontSize = 14.sp)
                Text(moment.video, color = VeyraColors.TextMuted, maxLines = 1, fontSize = 11.sp)
            }
        }
        items(videos, key = { it.id }) { item ->
            Column(Modifier.animateItem()) {
                VideoCard(
                    item = item,
                    selected = vm.player.current?.id == item.id,
                    progress = vm.progressOf(item),
                    onClick = {
                        vm.searchOpen = false
                        onPlay(item, videos)
                    },
                )
                if (item.tags.isNotEmpty()) {
                    Text(
                        item.tags.joinToString("  ") { "#$it" },
                        color = VeyraColors.Violet,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(start = 12.dp, top = 2.dp),
                    )
                }
            }
        }
    }
}
