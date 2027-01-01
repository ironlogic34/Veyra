package com.ironlogic.veyra.ui.screens

import com.ironlogic.veyra.ui.components.EdgeStrip
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.SwipeAction
import com.ironlogic.veyra.data.VideoItem
import com.ironlogic.veyra.data.ViewType
import com.ironlogic.veyra.data.rememberThumbnail
import com.ironlogic.veyra.data.thumbKey
import com.ironlogic.veyra.ui.components.IconTap
import com.ironlogic.veyra.ui.components.SearchField
import com.ironlogic.veyra.ui.components.SortButton
import com.ironlogic.veyra.ui.components.GlassSurface
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.theme.Motion
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.DateGroup
import com.ironlogic.veyra.util.Format
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the library UIs can ask the Activity to do. */
class LibraryActions(
    val granted: Boolean,
    val audioGranted: Boolean,
    val requestPermission: () -> Unit,
    val openFile: () -> Unit,
    val addFolder: () -> Unit,
)

/**
 * The video list in whichever view the user chose: list, cards, or grouped by date.
 * [onPlay] receives the tapped video and the queue (in the order shown).
 */
@Composable
fun VideoLibrary(
    vm: VeyraViewModel,
    list: List<VideoItem>,
    onPlay: (VideoItem, List<VideoItem>) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    header: (@Composable () -> Unit)? = null,
) {
    val viewType = vm.settings.viewType
    val query = vm.videoQuery.trim()
    // A search looks through every video, not only the open folder.
    val source = if (query.isEmpty()) list else vm.videos.filter { it.title.contains(query, ignoreCase = true) }
    val shown = remember(source, vm.settings.videoSort, vm.settings.videoSortAscending) {
        vm.sortedVideos(source)
    }
    val sorted = remember(source) { source.sortedByDescending { it.dateAddedSec } }
    val groups = remember(sorted) {
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        sorted.groupBy { DateGroup.label(Instant.ofEpochSecond(it.dateAddedSec).atZone(zone).toLocalDate(), today) }
    }

    LazyVerticalGrid(
        columns = if (viewType == ViewType.Cards) GridCells.Adaptive(150.dp) else GridCells.Fixed(1),
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (header != null) {
            item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
        }
        if (query.isNotEmpty() && shown.isEmpty()) {
            item(key = "nothing", span = { GridItemSpan(maxLineSpan) }) {
                Text("No video matches \"$query\".", color = VeyraColors.TextMuted, fontSize = 13.sp)
            }
        }
        when (viewType) {
            ViewType.ListView -> items(shown, key = { it.id }) { item ->
                SwipeRow(vm, item) { LibraryCard(vm, item, onClick = { onPlay(item, shown) }) }
            }
            ViewType.Cards -> items(shown, key = { it.id }) { item ->
                GridCard(vm, item, onClick = { onPlay(item, shown) })
            }
            ViewType.ByDate -> groups.forEach { (label, videos) ->
                item(key = "date_$label", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        label,
                        color = VeyraColors.Violet,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                items(videos, key = { it.id }) { item ->
                    SwipeRow(vm, item) { LibraryCard(vm, item, onClick = { onPlay(item, sorted) }) }
                }
            }
        }
    }
}

/** Search box, sort menu and refresh. */
@Composable
fun LibraryToolbar(vm: VeyraViewModel, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        SearchField(vm.videoQuery, { vm.videoQuery = it }, "Search videos", Modifier.weight(1f))
        SortButton(
            key = vm.settings.videoSort,
            ascending = vm.settings.videoSortAscending,
            onPick = { key, ascending ->
                vm.settings.videoSort = key
                vm.settings.videoSortAscending = ascending
            },
        )
        IconTap(VIcon.Refresh, {
            vm.refreshLibraries()
            vm.showMessage("Library refreshed")
        })
    }
}

/** List / Cards / By date switcher. */
@Composable
fun ViewSwitcher(vm: VeyraViewModel, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ViewType.entries.forEach { type ->
            VeyraChip(
                label = type.label,
                onClick = { vm.settings.viewType = type },
                selected = vm.settings.viewType == type,
            )
        }
    }
}

/** Swiping a row sideways runs the action chosen for that direction in Settings > Library. */
@Composable
private fun SwipeRow(vm: VeyraViewModel, item: VideoItem, content: @Composable () -> Unit) {
    val right = vm.settings.swipeRight
    val left = vm.settings.swipeLeft
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableIntStateOf(1) }

    Box(Modifier.fillMaxWidth().onSizeChanged { width = it.width }) {
        if (offset.value != 0f) {
            val toRight = offset.value > 0f
            val armed = abs(offset.value) > width * 0.28f
            Text(
                text = if (toRight) right.label else left.label,
                color = if (armed) VeyraColors.Violet else VeyraColors.TextMuted,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                modifier = Modifier
                    .align(if (toRight) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 16.dp),
            )
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .pointerInput(item.id, right, left) {
                    var total = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = {
                            if (abs(total) > size.width * 0.28f) {
                                vm.runAction(if (total > 0f) right else left, item)
                            }
                            scope.launch { offset.animateTo(0f, Motion.spatial()) }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f, Motion.spatial()) } },
                        onHorizontalDrag = { change, amount ->
                            change.consume()
                            val min = if (left == SwipeAction.None) 0f else -size.width * 0.5f
                            val max = if (right == SwipeAction.None) 0f else size.width * 0.5f
                            total = (total + amount).coerceIn(min, max)
                            val target = total
                            scope.launch { offset.snapTo(target) }
                        },
                    )
                },
        ) {
            content()
        }
    }
}

/** The 3-dot button and its menu. */
@Composable
private fun MoreMenu(vm: VeyraViewModel, item: VideoItem) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .size(40.dp)
                .veyraTouch(RoundedCornerShape(50), onClick = { open = true }),
            contentAlignment = Alignment.Center,
        ) {
            VIconImage(VIcon.More, Modifier.size(20.dp), VeyraColors.TextSecondary)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Play next") },
                onClick = {
                    open = false
                    vm.runAction(SwipeAction.PlayNext, item)
                },
            )
            DropdownMenuItem(
                text = { Text(if (vm.isWatched(item)) "Mark as not watched" else "Mark as watched") },
                onClick = {
                    open = false
                    vm.toggleWatched(item)
                },
            )
            DropdownMenuItem(
                text = { Text("Tags") },
                onClick = {
                    open = false
                    vm.tagTarget = item
                },
            )
            DropdownMenuItem(
                text = { Text("Add to Study") },
                onClick = {
                    open = false
                    vm.studyAdd = setOf(item.id)
                },
            )
            DropdownMenuItem(
                text = { Text("Save audio") },
                onClick = {
                    open = false
                    vm.saveAudio(item)
                },
            )
            DropdownMenuItem(
                text = { Text("Hide in vault") },
                onClick = {
                    open = false
                    vm.hideInVault(item)
                },
            )
            DropdownMenuItem(
                text = { Text("Details") },
                onClick = {
                    open = false
                    vm.detailsItem = item
                },
            )
            DropdownMenuItem(
                text = { Text("Delete file") },
                onClick = {
                    open = false
                    vm.askDelete(item)
                },
            )
        }
    }
}

@Composable
private fun LibraryCard(vm: VeyraViewModel, item: VideoItem, onClick: () -> Unit) {
    VideoCard(
        item = item,
        selected = vm.player.current?.id == item.id,
        progress = vm.progressOf(item),
        onClick = onClick,
        trailing = { MoreMenu(vm, item) },
    )
}

@Composable
private fun GridCard(vm: VeyraViewModel, item: VideoItem, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val progress = vm.progressOf(item)
    GlassSurface(
        modifier = Modifier.fillMaxWidth().veyraTouch(shape, onClick = onClick),
        shape = shape,
        borderColor = if (vm.player.current?.id == item.id) VeyraColors.Violet else VeyraColors.GlassBorder,
    ) {
        Column {
            Thumbnail(item, Modifier.fillMaxWidth().aspectRatio(16f / 10f))
            ProgressLine(progress)
            Row(Modifier.padding(start = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        color = VeyraColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        minLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(Format.time(item.durationMs), color = VeyraColors.TextMuted, fontSize = 11.sp)
                }
                MoreMenu(vm, item)
            }
        }
    }
}

/** A frame from the video; a gradient with a play mark until (or unless) one is available. */
@Composable
fun Thumbnail(item: VideoItem, modifier: Modifier) {
    val image = rememberThumbnail(item.uri, item.thumbKey(), video = true)
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                listOf(VeyraColors.Violet.copy(alpha = 0.55f), VeyraColors.Pink.copy(alpha = 0.45f)),
            ),
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(image, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        } else {
            VIconImage(VIcon.Play, Modifier.size(20.dp), Color.White)
        }
    }
}

@Composable
private fun ProgressLine(progress: Float) {
    if (progress <= 0.01f) return
    Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.08f))) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(3.dp)
                .background(VeyraColors.accentHorizontal()),
        )
    }
}

@Composable
fun VideoCard(
    item: VideoItem,
    selected: Boolean,
    progress: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(16.dp)
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .veyraTouch(shape, onClick = onClick),
        shape = shape,
        borderColor = if (selected) VeyraColors.Violet else VeyraColors.GlassBorder,
    ) {
        Column {
            Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Thumbnail(item, Modifier.width(72.dp).height(46.dp).clip(RoundedCornerShape(10.dp)))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        color = VeyraColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildList {
                        if (item.durationMs > 0) add(Format.time(item.durationMs))
                        if (item.sizeBytes > 0) add(Format.size(item.sizeBytes))
                    }.joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(meta, color = VeyraColors.TextMuted, fontSize = 12.sp)
                    }
                    if (item.tags.isNotEmpty()) {
                        Text(
                            item.tags.joinToString(" ") { "#$it" },
                            color = VeyraColors.Violet,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                trailing?.invoke()
            }
            ProgressLine(progress)
        }
    }
}

/** Horizontal strip of partly watched videos. Draws nothing when there are none. */
@Composable
fun ContinueStrip(
    vm: VeyraViewModel,
    onPlay: (VideoItem, List<VideoItem>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val list = vm.continueList
    if (list.isEmpty()) return
    val collapsed = vm.settings.continueCollapsed
    Column(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .veyraTouch(RoundedCornerShape(10.dp), onClick = { vm.settings.continueCollapsed = !collapsed })
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Continue watching  ·  ${list.size}",
                color = VeyraColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            VIconImage(
                if (collapsed) VIcon.ChevronDown else VIcon.ChevronUp,
                Modifier.size(18.dp),
                VeyraColors.TextSecondary,
            )
        }
        AnimatedVisibility(visible = !collapsed, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            EdgeStrip(Modifier.fillMaxWidth().padding(top = 6.dp)) { tuck ->
                list.forEach { item ->
                    VideoCard(
                        item = item,
                        selected = vm.player.current?.id == item.id,
                        progress = vm.progressOf(item),
                        onClick = { onPlay(item, list) },
                        modifier = tuck.width(232.dp),
                    )
                }
            }
        }
        // A clear line between what you were watching and everything in the folder.
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(2.dp).background(VeyraColors.accentHorizontal(), RoundedCornerShape(1.dp)))
            Text(
                "  FILES  ",
                color = VeyraColors.TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
            Box(Modifier.weight(1f).height(2.dp).background(VeyraColors.accentHorizontal(), RoundedCornerShape(1.dp)))
        }
    }
}

/** Shown instead of the list when storage access is missing or no videos were found. */
@Composable
fun LibraryNotice(vm: VeyraViewModel, actions: LibraryActions, modifier: Modifier = Modifier) {
    val text = when {
        !actions.granted -> "Allow access to your videos so Veyra can build your library."
        vm.loading -> "Scanning for videos..."
        vm.videos.isEmpty() -> "No videos found on this device."
        else -> return
    }
    GlassSurface(modifier.fillMaxWidth(), RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text, color = VeyraColors.TextSecondary, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!actions.granted) {
                    VeyraChip("Allow access", actions.requestPermission, selected = true)
                }
                VeyraChip("Add folder", actions.addFolder, icon = VIcon.Add)
                VeyraChip("Open a file", actions.openFile, icon = VIcon.Folder)
            }
        }
    }
}

/** Details of one video, opened from the 3-dot menu or a swipe. */
@Composable
fun DetailsDialog(vm: VeyraViewModel) {
    val item = vm.detailsItem ?: return
    var editing by remember(item.id) { mutableStateOf(false) }
    Dialog(onDismissRequest = { vm.detailsItem = null }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(VeyraColors.BgRaised, RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(item.title, color = VeyraColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            VideoDetails(vm, item, editing, { editing = it }, scrolls = false)
            if (!editing) VeyraChip("Close", { vm.detailsItem = null })
        }
    }
}
