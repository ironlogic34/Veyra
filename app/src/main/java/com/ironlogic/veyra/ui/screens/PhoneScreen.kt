package com.ironlogic.veyra.ui.screens

import kotlinx.coroutines.launch
import com.ironlogic.veyra.ui.components.EdgeStrip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.VideoItem
import com.ironlogic.veyra.ui.components.GlassSurface
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.nav.Destination
import com.ironlogic.veyra.ui.nav.FloatingDock
import com.ironlogic.veyra.ui.nav.Route
import com.ironlogic.veyra.ui.theme.VeyraColors
import java.time.LocalTime
import com.ironlogic.veyra.ui.theme.Motion
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent

/**
 * The portrait phone design, separate from the tablet one: everything reachable with a thumb.
 * Video home = big continue-watching cards, folder tiles, then the list. The mini player and the
 * floating dock stack at the bottom.
 */
@Composable
fun PhoneScreen(
    vm: VeyraViewModel,
    actions: LibraryActions,
    modifier: Modifier = Modifier,
) {
    val bottomSpace = if (vm.music.current != null) 170.dp else 96.dp
    Box(modifier.fillMaxSize()) {
        // The phone has no galaxy; coming from the tablet layout lands on Video instead.
        LaunchedEffect(vm.destination) {
            if (vm.destination == Destination.Galaxy) vm.destination = Destination.Video
        }
        AnimatedContent(
            targetState = if (vm.destination == Destination.Galaxy) Destination.Video else vm.destination,
            transitionSpec = {
                val way = if (targetState.ordinal > initialState.ordinal) 1 else -1
                (slideInHorizontally(Motion.spatial()) { way * it / 5 } + fadeIn(Motion.effects()))
                    .togetherWith(slideOutHorizontally(Motion.spatial()) { -way * it / 7 } + fadeOut(tween(120)))
            },
            label = "phoneTab",
            modifier = Modifier.fillMaxSize(),
        ) { shown ->
            when (shown) {
                Destination.Music -> MusicScreen(vm, actions, bottomSpace)
                Destination.Stream -> StreamScreen(vm, bottomSpace)
                Destination.Study -> StudyScreen(vm, bottomSpace)
                Destination.Settings -> SettingsScreen(vm, bottomSpace)
                Destination.Video, Destination.Galaxy -> PhoneVideo(vm, actions, bottomSpace)
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MiniPlayer(vm, Modifier.padding(horizontal = 12.dp))
            FloatingDock(
                selected = if (vm.destination == Destination.Galaxy) Destination.Video else vm.destination,
                onSelect = { vm.destination = it },
                onSearch = { vm.searchOpen = true },
                onSearchPlaced = { vm.searchAnchor = it },
            )
        }
    }
}

@Composable
private fun PhoneVideo(vm: VeyraViewModel, actions: LibraryActions, bottomPadding: Dp) {
    val pinned = vm.settings.pinnedFolders
    val folders = remember(vm.videos, pinned) {
        vm.videos.groupBy { it.folder }.entries
            .sortedWith(compareBy({ it.key !in pinned }, { it.key.lowercase() }))
            .map { it.key to it.value }
    }
    val list = vm.phoneVideos()
    val play: (VideoItem, List<VideoItem>) -> Unit = { item, queue ->
        vm.playVideo(item, queue)
        vm.push(Route.Player)
    }
    val greeting = remember {
        when (LocalTime.now().hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val island = remember { IslandState() }
    val scope = rememberCoroutineScope()
    var editingProfile by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .nestedScroll(island.connection),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // The profile card: scroll the list and it pours itself into a small island.
        ProfileIsland(
            vm = vm,
            state = island,
            greeting = greeting,
            onOpenProfile = { editingProfile = true },
            onExpand = { scope.launch { island.expand() } },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
        )
        LibraryToolbar(vm, Modifier.padding(start = 16.dp, end = 8.dp))
        VideoLibrary(
            vm = vm,
            list = list,
            onPlay = play,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding),
            header = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    LibraryNotice(vm, actions)
                    // A search shows only results.
                    if (vm.videoQuery.isBlank()) {
                        HeroRow(vm, play)
                        if (folders.size > 1) FolderTiles(vm, folders)
                        ViewSwitcher(vm)
                    }
                }
            },
        )
    }
    if (editingProfile) ProfileEditor(vm) { editingProfile = false }
}

/** Continue watching as large picture cards. */
@Composable
private fun HeroRow(vm: VeyraViewModel, onPlay: (VideoItem, List<VideoItem>) -> Unit) {
    val list = vm.continueList
    if (list.isEmpty()) return
    val shape = RoundedCornerShape(22.dp)
    val collapsed = vm.settings.continueCollapsed
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        VeyraChip(
            label = "Continue watching  ·  ${list.size}",
            icon = if (collapsed) VIcon.ChevronDown else VIcon.ChevronUp,
            onClick = { vm.settings.continueCollapsed = !collapsed },
        )
        if (!collapsed) {
            EdgeStrip(Modifier.fillMaxWidth(), spacing = 12.dp) { tuck ->
                list.forEach { item ->
                    Box(
                        tuck
                            .width(280.dp)
                            .aspectRatio(16f / 9f)
                            .veyraTouch(shape) { onPlay(item, list) }
                            .clip(shape),
                    ) {
                        Thumbnail(item, Modifier.fillMaxSize())
                        Column(
                            Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("CONTINUE", color = VeyraColors.Violet, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(
                                item.title,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.25f))) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(vm.progressOf(item).coerceIn(0f, 1f))
                                        .height(3.dp)
                                        .background(VeyraColors.accentHorizontal()),
                                )
                            }
                        }
                    }
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(VeyraColors.accentHorizontal(), RoundedCornerShape(1.dp)),
        )
    }
}

@Composable
private fun FolderTiles(vm: VeyraViewModel, folders: List<Pair<String, List<VideoItem>>>) {
    val pinned = vm.settings.pinnedFolders
    val chosen = vm.phoneFolder
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            item(key = "all") {
                FolderTile("All videos", vm.videos.size, VIcon.VideoLib, chosen == null) { vm.phoneFolder = null }
            }
            items(folders, key = { it.first }) { (name, videos) ->
                FolderTile(
                    name.substringAfterLast('/'),
                    videos.size,
                    if (name in pinned) VIcon.Pin else VIcon.Folder,
                    chosen == name,
                ) { vm.phoneFolder = name }
            }
        }
        if (chosen != null) {
            VeyraChip(
                label = if (chosen in pinned) "Unpin $chosen" else "Pin $chosen",
                onClick = { vm.togglePin(chosen) },
                icon = VIcon.Pin,
            )
        }
    }
}

@Composable
private fun FolderTile(name: String, count: Int, icon: VIcon, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    GlassSurface(
        modifier = Modifier.width(118.dp).veyraTouch(shape, onClick = onClick),
        shape = shape,
        borderColor = if (selected) VeyraColors.Violet else VeyraColors.GlassBorder,
    ) {
        Column(Modifier.padding(12.dp)) {
            VIconImage(icon, Modifier.size(22.dp), if (selected) VeyraColors.Violet else VeyraColors.TextSecondary)
            Spacer(Modifier.height(10.dp))
            Text(
                name,
                color = VeyraColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("$count videos", color = VeyraColors.TextMuted, fontSize = 11.sp)
        }
    }
}
