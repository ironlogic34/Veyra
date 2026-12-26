package com.ironlogic.veyra.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.player.AspectMode
import com.ironlogic.veyra.ui.components.GlassSurface
import com.ironlogic.veyra.ui.components.NeuButton
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.VeyraBrand
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.components.WatchTimeChart
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.nav.Destination
import com.ironlogic.veyra.ui.nav.SideRail
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.FolderPath
import com.ironlogic.veyra.util.Format

/**
 * Landscape tablet layout, following the hand-drawn sketch:
 *
 *   accent bar
 *   rail | Folder | Sub Folder + graph (comments open over both) | player
 *   profile pill                                                 | description + edit
 *                                                                | comments / stream
 *                                                                | colour inversion / custom options / brand
 */
@Composable
fun TabletScreen(
    vm: VeyraViewModel,
    actions: LibraryActions,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var railExpanded by remember { mutableStateOf(false) }
    val isVideo = vm.destination == Destination.Video
    val railWidth by animateDpAsState(if (railExpanded) 176.dp else 68.dp, label = "tabletRail")
    val leftWidth = if (isVideo) railWidth + 10.dp + 200.dp else railWidth

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(VeyraColors.accentHorizontal()),
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier
                    .width(leftWidth)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SideRail(
                        selected = vm.destination,
                        onSelect = { vm.destination = it },
                        expanded = railExpanded,
                        onToggleExpand = { railExpanded = !railExpanded },
                        modifier = Modifier.fillMaxHeight(if (isVideo) 0.6f else 1f),
                    )
                    if (isVideo) {
                        FolderColumn(vm, Modifier.weight(1f).fillMaxHeight())
                    }
                }
                if (isVideo) ProfilePill(vm, Modifier.fillMaxWidth())
            }

            when (vm.destination) {
                Destination.Video -> TabletVideoContent(vm, actions, onToggleFullscreen, Modifier.weight(1f))
                Destination.Music -> ComingSoonScreen("Music", Modifier.weight(1f))
                Destination.Settings -> SettingsScreen(vm, 16.dp, Modifier.weight(1f), twoColumns = true)
            }
        }
    }
}

@Composable
private fun TabletVideoContent(
    vm: VeyraViewModel,
    actions: LibraryActions,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showComments by remember { mutableStateOf(false) }

    Row(modifier.fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // Sub Folder + graph, with the comments panel opening over both.
        Box(
            Modifier
                .width(300.dp)
                .fillMaxHeight(),
        ) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SubFolderPanel(vm, actions, Modifier.weight(570f).fillMaxWidth())
                GraphPanel(vm, Modifier.weight(365f).fillMaxWidth())
            }
             androidx.compose.animation.AnimatedVisibility(
                 visible = showComments,
                 enter = fadeIn() + slideInVertically { it / 8 },
                 exit = fadeOut() + slideOutVertically { it / 8 },
                 modifier = Modifier.fillMaxSize(),
             ) {
                 CommentsPanel(
                     vm,
                     onClose = { showComments = false },
                     modifier = Modifier.fillMaxSize()
                 )
             }{
                CommentsPanel(vm, onClose = { showComments = false }, modifier = Modifier.fillMaxSize())
            }
        }

        // Player column.
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .ambientGlow(vm.settings.ambientGlow),
            ) {
                VideoPlayerBox(
                    vm = vm,
                    fullscreen = false,
                    onToggleFullscreen = onToggleFullscreen,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(22.dp)),
                )
            }
            DescriptionBar(vm)
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CommentsPill(vm, showComments, { showComments = !showComments }, Modifier.weight(1f))
                StreamPill(Modifier.weight(1f))
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InversionPill(vm, Modifier.fillMaxHeight().width(200.dp))
                CustomOptions(vm, Modifier.weight(1f).fillMaxHeight())
                VeyraBrand()
            }
        }
    }
}

// ---- left side ------------------------------------------------------------------------------

@Composable
private fun FolderColumn(vm: VeyraViewModel, modifier: Modifier = Modifier) {
    val pinned = vm.settings.pinnedFolders
    val tops = remember(vm.videos, pinned) {
        vm.videos
            .groupBy { FolderPath.top(it.folder) }
            .map { it.key to it.value.size }
            .sortedWith(compareBy({ it.first !in pinned }, { it.first.lowercase() }))
    }
    LaunchedEffect(tops) {
        if (vm.selectedTop == null || tops.none { it.first == vm.selectedTop }) {
            vm.selectedTop = tops.firstOrNull()?.first
            vm.selectedSub = null
        }
    }
    GlassSurface(modifier, RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text("Folders", color = VeyraColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(tops, key = { it.first }) { (name, count) ->
                    val selected = vm.selectedTop == name
                    val shape = RoundedCornerShape(14.dp)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .veyraTouch(shape, onClick = {
                                vm.selectedTop = name
                                vm.selectedSub = null
                            })
                            .background(
                                if (selected) Color.White.copy(alpha = 0.12f) else Color.Transparent,
                                shape,
                            )
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VIconImage(
                            VIcon.Folder,
                            Modifier.size(18.dp),
                            if (selected) VeyraColors.Violet else VeyraColors.TextSecondary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            name,
                            color = VeyraColors.TextPrimary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text("$count", color = VeyraColors.TextMuted, fontSize = 12.sp)
                        Box(
                            Modifier
                                .size(28.dp)
                                .veyraTouch(CircleShape, onClick = { vm.togglePin(name) }),
                            contentAlignment = Alignment.Center,
                        ) {
                            VIconImage(
                                VIcon.Pin,
                                Modifier.size(14.dp),
                                if (name in pinned) VeyraColors.Pink else VeyraColors.TextMuted.copy(alpha = 0.5f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfilePill(vm: VeyraViewModel, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val weekMs = vm.week.sumOf { it.watchedMs }
    GlassSurface(modifier, RoundedCornerShape(30.dp), borderColor = VeyraColors.Blue.copy(alpha = 0.7f)) {
        Column(Modifier.animateContentSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(VeyraColors.accentDiagonal()),
                    contentAlignment = Alignment.Center,
                ) {
                    VIconImage(VIcon.Person, Modifier.size(22.dp), VeyraColors.OnAccent)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        vm.profileName,
                        color = VeyraColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${vm.videos.size} videos · ${Format.duration(weekMs)} this week",
                        color = VeyraColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                NeuButton(
                    icon = if (open) VIcon.ChevronDown else VIcon.ChevronUp,
                    size = 36.dp,
                    onClick = { open = !open },
                )
            }
            if (open) {
                Spacer(Modifier.height(10.dp))
                Text("Display name", color = VeyraColors.TextMuted, fontSize = 11.sp)
                BasicTextField(
                    value = vm.profileName,
                    onValueChange = { vm.updateProfileName(it.take(24)) },
                    singleLine = true,
                    textStyle = TextStyle(color = VeyraColors.TextPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(VeyraColors.Violet),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(10.dp))
                        .padding(10.dp),
                )
            }
        }
    }
}

// ---- middle column --------------------------------------------------------------------------

@Composable
private fun SubFolderPanel(vm: VeyraViewModel, actions: LibraryActions, modifier: Modifier = Modifier) {
    val subs = remember(vm.videos, vm.selectedTop) {
        vm.videos
            .filter { FolderPath.top(it.folder) == vm.selectedTop }
            .map { FolderPath.sub(it.folder) }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()
    }
    val list = vm.tabletVideos()

    GlassSurface(modifier, RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Sub folders",
                color = VeyraColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            LibraryNotice(vm, actions)
            if (subs.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        VeyraChip("All", { vm.selectedSub = null }, selected = vm.selectedSub == null)
                    }
                    items(subs, key = { it }) { sub ->
                        VeyraChip(sub, { vm.selectedSub = sub }, selected = vm.selectedSub == sub)
                    }
                }
            }
            ViewSwitcher(vm)
            VideoLibrary(
                vm = vm,
                list = list,
                onPlay = { item, queue -> vm.playVideo(item, queue) },
                modifier = Modifier.weight(1f),
                header = { ContinueStrip(vm, onPlay = { item, queue -> vm.playVideo(item, queue) }) },
            )
        }
    }
}

@Composable
private fun GraphPanel(vm: VeyraViewModel, modifier: Modifier = Modifier) {
    GlassSurface(modifier, RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text("Watch time", color = VeyraColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                "Last 7 days · ${Format.duration(vm.week.sumOf { it.watchedMs })} total",
                color = VeyraColors.TextMuted,
                fontSize = 11.sp,
            )
            Spacer(Modifier.height(10.dp))
            WatchTimeChart(vm.week, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun CommentsPanel(vm: VeyraViewModel, onClose: () -> Unit, modifier: Modifier = Modifier) {
    var draft by remember { mutableStateOf("") }
    val hasVideo = vm.player.current != null

    GlassSurface(modifier, RoundedCornerShape(22.dp), borderColor = VeyraColors.Pink.copy(alpha = 0.7f)) {
        // Opaque-ish backing so the panels underneath do not show through the list.
        Box(Modifier.fillMaxSize().background(VeyraColors.Bg.copy(alpha = 0.85f)))
        Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Comments",
                    color = VeyraColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    modifier = Modifier.weight(1f),
                )
                NeuButton(VIcon.Close, onClick = onClose, size = 36.dp)
            }
            if (!hasVideo) {
                Text("Play a video to add comments.", color = VeyraColors.TextMuted, fontSize = 13.sp)
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(vm.comments) { index, comment ->
                    GlassSurface(Modifier.fillMaxWidth(), RoundedCornerShape(14.dp)) {
                        Row(
                            Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            VeyraChip(
                                label = Format.time(comment.positionMs),
                                onClick = { vm.player.seekTo(comment.positionMs) },
                            )
                            Text(
                                comment.text,
                                color = VeyraColors.TextPrimary,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f),
                            )
                            NeuButton(VIcon.Close, onClick = { vm.deleteComment(index) }, size = 30.dp)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    textStyle = TextStyle(color = VeyraColors.TextPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(VeyraColors.Violet),
                    decorationBox = { inner ->
                        Box {
                            if (draft.isEmpty()) {
                                Text("Comment at this moment...", color = VeyraColors.TextMuted, fontSize = 14.sp)
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                )
                NeuButton(
                    icon = VIcon.Next,
                    size = 42.dp,
                    accent = true,
                    enabled = hasVideo && draft.isNotBlank(),
                    onClick = {
                        vm.addComment(draft)
                        draft = ""
                    },
                )
            }
        }
    }
}

// ---- right column ---------------------------------------------------------------------------

@Composable
private fun DescriptionBar(vm: VeyraViewModel) {
    var expanded by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val current = vm.player.current

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        GlassSurface(Modifier.weight(1f), RoundedCornerShape(30.dp)) {
            Column(
                Modifier
                    .animateContentSize()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            current?.title ?: "Nothing playing",
                            color = VeyraColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!expanded && !editing) {
                            Text(
                                text = vm.description.ifBlank { "Tap the pencil to add a description" },
                                color = VeyraColors.TextMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    NeuButton(
                        icon = if (expanded) VIcon.ChevronUp else VIcon.ChevronDown,
                        size = 36.dp,
                        onClick = { expanded = !expanded },
                    )
                }
                if (expanded || editing) {
                    Spacer(Modifier.height(8.dp))
                    if (current != null) {
                        Text(
                            buildList {
                                add(current.folder)
                                if (vm.player.durationMs > 0) add(Format.time(vm.player.durationMs))
                                if (current.sizeBytes > 0) add(Format.size(current.sizeBytes))
                            }.joinToString(" · "),
                            color = VeyraColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    if (editing) {
                        BasicTextField(
                            value = vm.description,
                            onValueChange = vm::updateDescription,
                            textStyle = TextStyle(color = VeyraColors.TextPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(VeyraColors.Violet),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(12.dp))
                                .padding(12.dp),
                        )
                    } else {
                        Text(
                            vm.description.ifBlank { "No description yet." },
                            color = VeyraColors.TextPrimary,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
        }
        NeuButton(
            icon = VIcon.Edit,
            size = 64.dp,
            accent = editing,
            enabled = current != null,
            onClick = {
                editing = !editing
                if (editing) expanded = true
            },
        )
    }
}

@Composable
private fun OutlinePill(
    modifier: Modifier,
    borderColor: Color,
    filled: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .veyraTouch(shape, enabled = enabled, onClick = onClick)
            .background(if (filled) borderColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f), shape)
            .border(2.dp, borderColor, shape)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        content()
    }
}

@Composable
private fun CommentsPill(vm: VeyraViewModel, open: Boolean, onClick: () -> Unit, modifier: Modifier) {
    OutlinePill(modifier.fillMaxHeight(), VeyraColors.Pink, filled = open, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VIconImage(VIcon.Comment, Modifier.size(22.dp), VeyraColors.Pink)
            Spacer(Modifier.width(10.dp))
            Text(
                if (vm.comments.isEmpty()) "Comments" else "Comments (${vm.comments.size})",
                color = VeyraColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
            )
        }
    }
}

@Composable
private fun StreamPill(modifier: Modifier) {
    OutlinePill(modifier.fillMaxHeight(), VeyraColors.TextMuted, enabled = false, onClick = {}) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VIconImage(VIcon.Stream, Modifier.size(22.dp), VeyraColors.TextSecondary)
            Spacer(Modifier.width(10.dp))
            Text(
                "Stream this file",
                color = VeyraColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f),
            )
            Text("V2", color = VeyraColors.TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun InversionPill(vm: VeyraViewModel, modifier: Modifier) {
    OutlinePill(
        modifier = modifier,
        borderColor = VeyraColors.Blue,
        filled = vm.invertColors,
        onClick = { vm.updateInvert(!vm.invertColors) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VIconImage(VIcon.Invert, Modifier.size(22.dp), VeyraColors.Blue)
            Spacer(Modifier.width(10.dp))
            Text(
                "Colour inversion",
                color = VeyraColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CustomOptions(vm: VeyraViewModel, modifier: Modifier) {
    GlassSurface(modifier, RoundedCornerShape(50), borderColor = VeyraColors.Violet.copy(alpha = 0.7f)) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Custom options", color = VeyraColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            AspectMode.entries.forEach { mode ->
                VeyraChip(mode.label, { vm.updateAspect(mode) }, selected = vm.aspectMode == mode)
            }
            VeyraChip(
                label = "Auto-resume",
                onClick = { vm.updateAutoResume(!vm.autoResume) },
                selected = vm.autoResume,
            )
        }
    }
}

/** A soft accent light spilling out around the player frame (Settings > Appearance). */
private fun Modifier.ambientGlow(enabled: Boolean): Modifier =
    if (!enabled) {
        this
    } else {
        drawBehind {
            val spread = 40.dp.toPx()
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(VeyraColors.Violet.copy(alpha = 0.28f), Color.Transparent),
                    center = center,
                    radius = size.maxDimension * 0.62f,
                ),
                topLeft = Offset(-spread, -spread),
                size = Size(size.width + spread * 2, size.height + spread * 2),
            )
        }
    }
