package com.ironlogic.veyra.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.VideoItem
import com.ironlogic.veyra.ui.components.IconTap
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.theme.VeyraColors

/** The hidden videos. Only reachable with the knock and your screen lock. */
@Composable
fun VaultScreen(vm: VeyraViewModel, onPlay: (VideoItem, List<VideoItem>) -> Unit) {
    // While one of its videos plays, the vault steps aside; back on the library it shows again.
    val playingOne = vm.player.current?.id.toString() in vm.settings.vaultIds
    if (!vm.vaultOpen || vm.fullscreen || vm.inPip) return
    if (playingOne && vm.stack.size > 1) return
    val list = vm.vaultVideos
    BackHandler { vm.closeVault() }
    Column(
        Modifier
            .fillMaxSize()
            .background(VeyraColors.Bg)
            .pointerInput(Unit) { detectTapGestures { } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Vault", color = VeyraColors.TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            IconTap(VIcon.Close, { vm.closeVault() })
        }
        Text(
            "Hidden inside Veyra only. Other apps on this device can still see the files.",
            color = VeyraColors.TextMuted,
            fontSize = 12.sp,
        )
        if (list.isEmpty()) {
            Text(
                "Empty. Use \"Hide in vault\" in a video's 3-dot menu.",
                color = VeyraColors.TextSecondary,
                fontSize = 14.sp,
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.id }) { item ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                    VideoCard(
                        item = item,
                        selected = vm.player.current?.id == item.id,
                        progress = vm.progressOf(item),
                        onClick = { onPlay(item, list) },
                    )
                    VeyraChip("Take out", { vm.takeOutOfVault(item) })
                }
            }
        }
    }
}
