package com.ironlogic.veyra.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.VideoItem
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.nav.Destination
import com.ironlogic.veyra.ui.nav.FloatingDock
import com.ironlogic.veyra.ui.nav.Route
import com.ironlogic.veyra.ui.theme.VeyraColors

/**
 * Portrait phone layout (a first version until the phone design is shared): folder chips and the
 * video list, with a floating dock at the bottom. Tapping a video opens the full-screen player page.
 */
@Composable
fun PhoneScreen(
    vm: VeyraViewModel,
    actions: LibraryActions,
    modifier: Modifier = Modifier,
) {
    val dockSpace = 96.dp
    Box(modifier.fillMaxSize()) {
        when (vm.destination) {
            Destination.Video -> PhoneVideo(vm, actions, dockSpace)
            Destination.Music -> ComingSoonScreen("Music")
            Destination.Settings -> SettingsScreen(vm, dockSpace)
        }
        FloatingDock(
            selected = vm.destination,
            onSelect = { vm.destination = it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
        )
    }
}

@Composable
private fun PhoneVideo(vm: VeyraViewModel, actions: LibraryActions, bottomPadding: Dp) {
    val pinned = vm.settings.pinnedFolders
    val folders = remember(vm.videos, pinned) {
        vm.videos.map { it.folder }.distinct()
            .sortedWith(compareBy({ it !in pinned }, { it.lowercase() }))
    }
    val list = vm.phoneVideos()
    val play: (VideoItem, List<VideoItem>) -> Unit = { item, queue ->
        vm.playVideo(item, queue)
        vm.push(Route.Player)
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Your videos",
            color = VeyraColors.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 16.dp, top = 10.dp),
        )
        ViewSwitcher(vm, Modifier.padding(horizontal = 16.dp))
        if (folders.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item { VeyraChip("All", { vm.phoneFolder = null }, selected = vm.phoneFolder == null) }
                val chosen = vm.phoneFolder
                if (chosen != null) {
                    item {
                        VeyraChip(
                            label = if (chosen in pinned) "Unpin" else "Pin",
                            onClick = { vm.togglePin(chosen) },
                            icon = VIcon.Pin,
                        )
                    }
                }
                items(folders, key = { it }) { folder ->
                    VeyraChip(
                        label = folder,
                        onClick = { vm.phoneFolder = folder },
                        selected = vm.phoneFolder == folder,
                        icon = if (folder in pinned) VIcon.Pin else null,
                    )
                }
            }
        }
        VideoLibrary(
            vm = vm,
            list = list,
            onPlay = play,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding),
            header = {
                Column {
                    LibraryNotice(vm, actions)
                    ContinueStrip(vm, onPlay = play)
                }
            },
        )
    }
}
