package com.ironlogic.veyra.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.CrashLog
import com.ironlogic.veyra.data.Trace
import com.ironlogic.veyra.stream.Hosting
import com.ironlogic.veyra.ui.components.VeyraChip

private val Matrix = Color(0xFF39FF6A)

/** God mode: what the app is doing right now, and the switches behind it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GodConsole(vm: VeyraViewModel) {
    if (!vm.godOpen || vm.inPip) return
    val context = LocalContext.current
    val settings = vm.settings
    BackHandler { vm.godOpen = false }
    val runtime = Runtime.getRuntime()
    val facts = listOf(
        "videos ${vm.videos.size} · songs ${vm.shelf.tracks.size} · pins ${vm.study.pins.size}",
        "memory ${(runtime.totalMemory() - runtime.freeMemory()) / 1_048_576} of ${runtime.maxMemory() / 1_048_576} MB",
        "hosting ${if (Hosting.running) "on, ${Hosting.address}:${Hosting.port}" else "off"}",
        "paired ${vm.stream.saved.joinToString { it.name }.ifEmpty { "none" }}",
        "last sync ${vm.studySync.lastPeer.ifEmpty { "never" }}",
    )
    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xF2000500))
            .pointerInput(Unit) { detectTapGestures { } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Mono("> GOD MODE_", 20)
        facts.forEach { Mono(it) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            VeyraChip("Ghost", { vm.player.switchGhost(!vm.player.ghost) }, selected = vm.player.ghost)
            VeyraChip("Spells", { settings.spells = !settings.spells }, selected = settings.spells)
            VeyraChip("Heatmap", { settings.heatmap = !settings.heatmap }, selected = settings.heatmap)
            VeyraChip("Sync now", { vm.syncStudyNow() })
            VeyraChip("Rescan", { vm.refreshLibraries() })
            VeyraChip("Share crash log", {
                if (CrashLog.read(context) == null) vm.showMessage("No crash recorded") else CrashLog.share(context)
            })
            VeyraChip("Test a crash", { throw IllegalStateException("Test crash from God mode") })
            VeyraChip("Close", { vm.godOpen = false })
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), reverseLayout = true) {
            items(Trace.lines.asReversed()) { Mono(it, 11) }
        }
    }
}

@Composable
private fun Mono(text: String, size: Int = 12) {
    Text(text, color = Matrix, fontSize = size.sp, fontFamily = FontFamily.Monospace)
}
