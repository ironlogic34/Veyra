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
import androidx.compose.foundation.layout.width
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
import com.ironlogic.veyra.stream.Transfers
import com.ironlogic.veyra.ui.components.IconTap
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.nav.Route
import com.ironlogic.veyra.ui.theme.VeyraColors

/** The hidden videos. Only reachable with the knock and your screen lock. */
@Composable
fun VaultScreen(vm: VeyraViewModel, onPlay: (VideoItem, List<VideoItem>) -> Unit) {
    // While one of its videos plays (full screen or the player page), the vault steps aside.
    if (!vm.vaultOpen || vm.fullscreen || vm.inPip || vm.stack.last() == Route.Player) return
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
            "Moved files live only inside Veyra. Before uninstalling, take them out, or tick \"Keep app data\".",
            color = VeyraColors.TextMuted,
            fontSize = 12.sp,
        )
        if (Transfers.current?.contains("vault:") == true) {
            Text(
                "Copying ${Transfers.title}: ${Transfers.percent}%",
                color = VeyraColors.Violet,
                fontSize = 13.sp,
            )
        }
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
                    val moved = vm.vault.entry(item.id)?.moved == true
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!moved) {
                            Text("Other apps can still see it", color = VeyraColors.Pink, fontSize = 11.sp)
                            Spacer(Modifier.width(8.dp))
                            VeyraChip("Hide from them too", { vm.moveToVault(item) })
                            Spacer(Modifier.width(8.dp))
                        }
                        VeyraChip("Take out", { vm.takeOutOfVault(item) })
                    }
                }
            }
        }
    }
}
