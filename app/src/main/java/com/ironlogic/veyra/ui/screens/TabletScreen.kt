package com.ironlogic.veyra.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.CustomButton
import com.ironlogic.veyra.data.FolderLayout
import com.ironlogic.veyra.ui.components.EdgeStrip
import com.ironlogic.veyra.ui.components.GlassSurface
import com.ironlogic.veyra.ui.components.IconTap
import com.ironlogic.veyra.ui.components.NeuButton
import com.ironlogic.veyra.ui.components.SortButton
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.VeyraBrand
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.components.WatchTimeChart
import com.ironlogic.veyra.ui.components.folderTransform
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.nav.Destination
import com.ironlogic.veyra.ui.nav.SideRail
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.FolderPath
import com.ironlogic.veyra.util.Format
import com.ironlogic.veyra.ui.theme.Motion
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.tween

private val StripWidth = 34.dp
private val FoldersWidth = 200.dp
private val FilesWidth = 300.dp

/**
 * Landscape tablet layout, following the hand-drawn sketch:
 *
 *   accent bar
 *   rail | panel 1 | panel 2 + graph (comments open over both) | player
 *   profile pill                                               | title + details + edit
 *                                                              | comments / stream
 *                                                              | colour inversion / custom options / brand
 *
 * Panel 1 and 2 are the folders and their files (which is which is a setting). Each folds into a
 * thin handle so the player gets wider.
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
    val settings = vm.settings
    val foldersFirst = settings.folderLayout == FolderLayout.FoldersLeft
    val firstCollapsed = if (foldersFirst) settings.foldersCollapsed else settings.filesCollapsed
    val firstWidth by animateDpAsState(
        when {
            firstCollapsed -> StripWidth
            foldersFirst -> FoldersWidth
            else -> FilesWidth
        },
        label = "firstPanel",
    )
    val railWidth by animateDpAsState(if (railExpanded) 190.dp else 82.dp, label = "tabletRail")
    val leftWidth = if (isVideo) railWidth + 10.dp + firstWidth else railWidth
    // The tablet has its own live search, so no filter is left over from the phone layout.
    LaunchedEffect(Unit) { vm.videoQuery = "" }

    // Where the player is, so the ambient light can flow out from it across the whole screen.
    var origin by remember { mutableStateOf(Offset.Zero) }
    var playerBox by remember { mutableStateOf(Rect.Zero) }
    val shownLeft by animateDpAsState(leftWidth, Motion.spatial(), label = "leftColumn")

    Box(modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        if (isVideo) {
            AmbientGlow(vm, Modifier.fillMaxSize(), outsetDp = 80) {
                if (playerBox.isEmpty) null else playerBox.translate(-origin.x, -origin.y)
            }
        }
        Column(
            modifier = Modifier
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
                Row(
                    modifier = Modifier
                        .width(shownLeft)
                        .fillMaxHeight(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // The rail runs the full height, so it does not jump between tabs.
                    Column(Modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SideRail(
                            selected = vm.destination,
                            onSelect = { vm.destination = it },
                            expanded = railExpanded,
                            onToggleExpand = { railExpanded = !railExpanded },
                            onSearch = { vm.searchOpen = true },
                            onSearchPlaced = { vm.searchAnchor = it },
                            modifier = Modifier.weight(1f),
                        )
                        if (isVideo && firstCollapsed) ProfilePill(vm, compact = true, Modifier.width(railWidth))
                    }
                    if (isVideo) {
                        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            LibraryPanel(vm, actions, foldersFirst, firstCollapsed, Modifier.weight(1f).fillMaxWidth())
                            if (!firstCollapsed) ProfilePill(vm, compact = false, Modifier.fillMaxWidth())
                        }
                    }
                }

                // The new page rises or drops in, following the direction you moved along the rail.
                AnimatedContent(
                    targetState = vm.destination,
                    transitionSpec = {
                        val way = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        (
                            slideInHorizontally(tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { way * it / 18 } +
                                fadeIn(tween(220, easing = androidx.compose.animation.core.FastOutSlowInEasing))
                            ).togetherWith(
                            slideOutHorizontally(tween(190, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { -way * it / 24 } +
                                fadeOut(tween(150)),
                        )
                    },
                    label = "tabletTab",
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) { shown ->
                    when (shown) {
                        Destination.Video -> TabletVideoContent(
                            vm, actions, foldersFirst, onToggleFullscreen,
                            onPlayerPlaced = { playerBox = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                        Destination.Music -> Column(Modifier.fillMaxSize()) {
                            MusicScreen(vm, actions, 16.dp, Modifier.weight(1f))
                            MiniPlayer(vm)
                        }
                        Destination.Stream -> StreamScreen(vm, 16.dp, Modifier.fillMaxSize(), wide = true)
                        Destination.Study -> StudyScreen(vm, 16.dp, Modifier.fillMaxSize(), wide = true)
                        Destination.Galaxy -> GalaxyScreen(vm, 0.dp, Modifier.fillMaxSize())
                        Destination.Settings -> SettingsScreen(vm, 16.dp, Modifier.fillMaxSize(), twoColumns = true)
                    }
                }
            }
        }
    }
}

/** Either the folders or the files, depending on which side they belong to. */
@Composable
private fun LibraryPanel(
    vm: VeyraViewModel,
    actions: LibraryActions,
    folders: Boolean,
    collapsed: Boolean,
    modifier: Modifier = Modifier,
) {
    val settings = vm.settings
    CollapsiblePanel(
        name = if (folders) "Folders" else "Files",
        collapsed = collapsed,
        onToggle = {
            if (folders) {
                settings.foldersCollapsed = !settings.foldersCollapsed
            } else {
                settings.filesCollapsed = !settings.filesCollapsed
            }
        },
        width = if (folders) FoldersWidth else FilesWidth,
        modifier = modifier,
    ) {
        if (folders) FolderList(vm) else FileList(vm, actions)
    }
}

/**
 * A glass panel with a small handle on top. Folded, it is a thin bar; the contents keep their full
 * width while it moves, so nothing gets squeezed on the way.
 */
@Composable
private fun CollapsiblePanel(
    name: String,
    collapsed: Boolean,
    onToggle: () -> Unit,
    width: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    GlassSurface(modifier, shape, lens = true) {
        if (collapsed) {
            Column(
                Modifier
                    .fillMaxSize()
                    .veyraTouch(shape, onClick = onToggle)
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PanelHandle()
                Text(
                    name.toList().joinToString("\n"),
                    color = VeyraColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Column(
                Modifier
                    .fillMaxHeight()
                    .wrapContentWidth(Alignment.Start, unbounded = true)
                    .width(width),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .width(72.dp)
                        .height(22.dp)
                        .veyraTouch(RoundedCornerShape(11.dp), onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    PanelHandle()
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun PanelHandle() {
    Box(
        Modifier
            .width(26.dp)
            .height(5.dp)
            .background(Color.White.copy(alpha = 0.45f), RoundedCornerShape(3.dp)),
    )
}

// ---- folders ----------------------------------------------------------------------------------

/**
 * The folders one level at a time: opening a folder that has folders inside moves a level down,
 * with a back row to come up again.
 */
@Composable
private fun FolderList(vm: VeyraViewModel) {
    val folders = remember(vm.videos) { vm.videos.map { it.folder } }
    val path = vm.folderPath
    LaunchedEffect(folders) {
        // The open folder may be gone after a refresh.
        if (folders.isNotEmpty() && folders.none { FolderPath.isUnder(it, vm.folderPath) }) vm.openFolder("")
    }
    // A folder without folders inside stays highlighted among its neighbours.
    val level = if (path.isEmpty() || FolderPath.children(folders, path).isNotEmpty()) path else FolderPath.parent(path)
    val anim = vm.settings.folderAnim

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (level.isEmpty()) {
            Text("Folders", color = VeyraColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .veyraTouch(RoundedCornerShape(12.dp), onClick = { vm.openFolder(FolderPath.parent(level)) })
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VIconImage(VIcon.Back, Modifier.size(18.dp), VeyraColors.Violet)
                Spacer(Modifier.width(8.dp))
                Text(
                    level.substringAfterLast('/'),
                    color = VeyraColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AnimatedContent(
            targetState = level,
            transitionSpec = { folderTransform(anim, vm.folderDirection) },
            label = "folderLevel",
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { shown ->
            val pinned = vm.settings.pinnedFolders
            val children = remember(folders, shown, pinned) {
                FolderPath.children(folders, shown)
                    .sortedWith(compareBy({ it.first !in pinned }, { it.first.lowercase() }))
            }
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item(key = "/all") {
                    FolderRow(
                        name = if (shown.isEmpty()) "All videos" else "Everything here",
                        count = folders.count { FolderPath.isUnder(it, shown) },
                        selected = vm.folderPath == shown,
                        icon = VIcon.VideoLib,
                        onClick = { vm.openFolder(shown) },
                    )
                }
                items(children, key = { it.first }) { (child, count) ->
                    FolderRow(
                        name = child.substringAfterLast('/'),
                        count = count,
                        selected = vm.folderPath == child,
                        icon = VIcon.Folder,
                        onClick = { vm.openFolder(child) },
                        pinned = child in pinned,
                        onPin = { vm.togglePin(child) },
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderRow(
    name: String,
    count: Int,
    selected: Boolean,
    icon: VIcon,
    onClick: () -> Unit,
    pinned: Boolean = false,
    onPin: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .veyraTouch(shape, onClick = onClick)
            .background(if (selected) Color.White.copy(alpha = 0.12f) else Color.Transparent, shape)
            .padding(horizontal = 10.dp, vertical = if (onPin == null) 12.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VIconImage(icon, Modifier.size(18.dp), if (selected) VeyraColors.Violet else VeyraColors.TextSecondary)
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
        if (onPin != null) {
            Box(
                Modifier
                    .size(30.dp)
                    .veyraTouch(CircleShape, onClick = onPin),
                contentAlignment = Alignment.Center,
            ) {
                VIconImage(
                    VIcon.Pin,
                    Modifier.size(14.dp),
                    if (pinned) VeyraColors.Pink else VeyraColors.TextMuted.copy(alpha = 0.5f),
                )
            }
        }
    }
}

// ---- files ------------------------------------------------------------------------------------

@Composable
private fun FileList(vm: VeyraViewModel, actions: LibraryActions) {
    val path = vm.folderPath
    val anim = vm.settings.folderAnim
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (path.isEmpty()) "All videos" else path.substringAfterLast('/'),
                color = VeyraColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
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
        LibraryNotice(vm, actions)
        ViewSwitcher(vm)
        AnimatedContent(
            targetState = path,
            transitionSpec = { folderTransform(anim, vm.folderDirection) },
            label = "folderFiles",
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { shown ->
            val list = remember(vm.videos, shown) { vm.filesIn(shown) }
            VideoLibrary(
                vm = vm,
                list = list,
                onPlay = { item, queue -> vm.playVideo(item, queue) },
                modifier = Modifier.fillMaxSize(),
                header = { ContinueStrip(vm, onPlay = { item, queue -> vm.playVideo(item, queue) }) },
            )
        }
    }
}

// ---- profile ----------------------------------------------------------------------------------

@Composable
private fun ProfilePill(vm: VeyraViewModel, compact: Boolean, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(30.dp)
    val weekMs = vm.week.sumOf { it.watchedMs }
    val username = vm.settings.username
    GlassSurface(modifier.veyraTouch(shape, onClick = { open = true }), shape, borderColor = VeyraColors.Blue.copy(alpha = 0.7f), lens = true) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProfileAvatar(vm, 42.dp)
            if (!compact) {
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (username.isEmpty()) vm.profileName else "${vm.profileName}  @$username",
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
            }
        }
    }
    if (open) ProfileEditor(vm) { open = false }
}

// ---- middle column and player -------------------------------------------------------------------

@Composable
private fun TabletVideoContent(
    vm: VeyraViewModel,
    actions: LibraryActions,
    foldersFirst: Boolean,
    onToggleFullscreen: () -> Unit,
    onPlayerPlaced: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showComments by remember { mutableStateOf(false) }
    var detailsOpen by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val settings = vm.settings
    // The second panel is whatever the first one is not.
    val secondIsFolders = !foldersFirst
    val collapsed = if (secondIsFolders) settings.foldersCollapsed else settings.filesCollapsed
    val width by animateDpAsState(
        when {
            showComments -> FilesWidth
            collapsed -> StripWidth
            secondIsFolders -> FoldersWidth
            else -> FilesWidth
        },
        label = "secondPanel",
    )
    // Another video: leave the editor, the fields belong to the old one.
    LaunchedEffect(vm.player.current?.id) { editing = false }

    Row(modifier.fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier
                .width(width)
                .fillMaxHeight(),
        ) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LibraryPanel(vm, actions, secondIsFolders, collapsed, Modifier.weight(570f).fillMaxWidth())
                if (!collapsed) GraphPanel(vm, Modifier.weight(365f).fillMaxWidth())
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = showComments,
                enter = fadeIn() + slideInVertically { it / 8 },
                exit = fadeOut() + slideOutVertically { it / 8 },
                modifier = Modifier.fillMaxSize(),
            ) {
                CommentsPanel(vm, onClose = { showComments = false }, modifier = Modifier.fillMaxSize())
            }
        }

        // Player column.
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                VideoPlayerBox(
                    vm = vm,
                    fullscreen = false,
                    onToggleFullscreen = onToggleFullscreen,
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { onPlayerPlaced(it.boundsInRoot()) }
                        .clip(RoundedCornerShape(22.dp)),
                )
            }
            DetailsSection(
                vm = vm,
                open = detailsOpen,
                editing = editing,
                onOpen = {
                    detailsOpen = it
                    if (!it) editing = false
                },
                onEditing = { editing = it },
            )
            // With the details open everything below the title gives them its room.
            AnimatedVisibility(
                visible = !detailsOpen,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CommentsPill(vm, showComments, { showComments = !showComments }, Modifier.weight(1f))
                        StreamPill(vm, Modifier.weight(1f))
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(64.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        InversionPill(vm, Modifier.fillMaxHeight().width(190.dp))
                        CustomOptions(vm, Modifier.weight(1f).fillMaxHeight())
                        VeyraBrand(onTap = vm::knock)
                    }
                }
            }
        }
    }
}

@Composable
private fun GraphPanel(vm: VeyraViewModel, modifier: Modifier = Modifier) {
    GlassSurface(modifier, RoundedCornerShape(22.dp), lens = true) {
        Column(Modifier.padding(14.dp)) {
            Text("Watch time", color = VeyraColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                "7 days · watched ${Format.duration(vm.week.sumOf { it.watchedMs })} · " +
                    "listened ${Format.duration(vm.week.sumOf { it.listenedMs })}",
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
        Box(
            Modifier
                .fillMaxSize()
                .background(VeyraColors.Bg.copy(alpha = 0.92f))
                .pointerInput(Unit) { detectTapGestures { } },
        )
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

/** The title bar under the player. Tap it (or the arrow) for the details; the pencil edits them. */
@Composable
private fun DetailsSection(
    vm: VeyraViewModel,
    open: Boolean,
    editing: Boolean,
    onOpen: (Boolean) -> Unit,
    onEditing: (Boolean) -> Unit,
) {
    val current = vm.player.current
    val tallest = (LocalConfiguration.current.screenHeightDp * 0.4f).dp

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        GlassSurface(Modifier.weight(1f), RoundedCornerShape(30.dp), lens = true) {
            Column(
                Modifier
                    .animateContentSize()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.veyraTouch(RoundedCornerShape(16.dp), enabled = current != null, onClick = { onOpen(!open) }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            current?.title ?: "Nothing playing",
                            color = VeyraColors.TextPrimary,
                            fontSize = if (open) 20.sp else 17.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = if (open) 3 else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!open) {
                            Text(
                                text = vm.description.ifBlank { "Tap for details" },
                                color = VeyraColors.TextMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    NeuButton(
                        icon = if (open) VIcon.ChevronUp else VIcon.ChevronDown,
                        size = 36.dp,
                        onClick = { onOpen(!open) },
                    )
                }
                if (open && current != null) {
                    VideoDetails(vm, current, editing, onEditing, Modifier.fillMaxWidth().heightIn(max = tallest))
                }
            }
        }
        NeuButton(
            icon = VIcon.Edit,
            size = 64.dp,
            accent = editing,
            enabled = current != null,
            onClick = {
                if (!editing) onOpen(true)
                onEditing(!editing)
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
private fun StreamPill(vm: VeyraViewModel, modifier: Modifier) {
    val casting = vm.stream.cast
    OutlinePill(
        modifier.fillMaxHeight(),
        if (casting != null) VeyraColors.Violet else VeyraColors.TextMuted,
        enabled = true,
        onClick = { if (casting != null) vm.stream.castBubble = false else vm.castPickerOpen = true },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            VIconImage(VIcon.Stream, Modifier.size(22.dp), VeyraColors.TextSecondary)
            Spacer(Modifier.width(10.dp))
            Text(
                if (casting != null) "Casting · show controls" else "Stream this file",
                color = VeyraColors.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f),
            )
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

/** The buttons you chose, in a slime strip: the ones that do not fit squash into its ends. */
@Composable
private fun CustomOptions(vm: VeyraViewModel, modifier: Modifier) {
    var picking by remember { mutableStateOf(false) }
    val buttons = CustomButton.parse(vm.settings.customButtons)
    GlassSurface(modifier, RoundedCornerShape(50), borderColor = VeyraColors.Violet.copy(alpha = 0.7f), lens = true) {
        EdgeStrip(Modifier.fillMaxSize().padding(horizontal = 14.dp)) { tuck ->
            Text(
                "Custom options",
                color = VeyraColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = tuck,
            )
            buttons.forEach { button -> CustomButtonChip(vm, button, tuck) }
            VeyraChip(if (buttons.isEmpty()) "Add buttons" else "Edit", { picking = true }, tuck, icon = VIcon.Add)
        }
    }
    if (picking) CustomButtonsDialog(vm) { picking = false }
}
