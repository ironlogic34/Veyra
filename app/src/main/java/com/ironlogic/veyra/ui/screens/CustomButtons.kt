package com.ironlogic.veyra.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.CustomButton
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.theme.VeyraColors

/** One button of the "Custom options" strip: its label shows the current state. */
@Composable
fun CustomButtonChip(vm: VeyraViewModel, button: CustomButton, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = vm.player
    val settings = vm.settings
    val playing = player.current != null

    var label = button.label
    var selected = false
    var enabled = true
    val action: () -> Unit
    when (button) {
        CustomButton.Aspect -> {
            label = "Aspect: ${vm.aspectMode.label}"
            action = { vm.updateAspect(vm.aspectMode.next()) }
        }
        CustomButton.Speed -> {
            label = "Speed ${speedLabel(player.speed)}"
            selected = player.speed != 1f
            action = {
                val next = SpeedSteps.firstOrNull { it > player.speed + 0.001f } ?: SpeedSteps.first()
                player.changeSpeed(next)
            }
        }
        CustomButton.Subtitles -> {
            val tracks = player.subtitleTracks
            val on = tracks.indexOfFirst { it.selected }
            label = if (on >= 0) "Subtitles: ${tracks[on].label}" else "Subtitles"
            selected = on >= 0
            action = {
                when {
                    tracks.isEmpty() -> vm.showMessage("This video has no subtitle tracks")
                    on + 1 < tracks.size -> player.selectTrack(tracks[on + 1])
                    else -> player.turnSubtitlesOff()
                }
            }
        }
        CustomButton.AudioTrack -> {
            val tracks = player.audioTracks
            val on = tracks.indexOfFirst { it.selected }
            action = {
                if (tracks.size < 2) {
                    vm.showMessage("Only one audio track")
                } else {
                    val next = tracks[(on + 1) % tracks.size]
                    player.selectTrack(next)
                    vm.showMessage("Audio: ${next.label}")
                }
            }
        }
        CustomButton.Ghost -> {
            selected = player.ghost
            action = { player.switchGhost(!player.ghost) }
        }
        CustomButton.Repeat -> {
            selected = player.repeatOne
            action = { player.setRepeat(!player.repeatOne) }
        }
        CustomButton.Lock -> {
            enabled = playing
            action = {
                vm.playerLocked = true
                vm.showMessage("Controls locked. Tap the video to unlock")
            }
        }
        CustomButton.Sleep -> {
            selected = vm.sleepAtUptimeMs != null || vm.sleepAfterVideo
            action = vm::cycleSleep
        }
        CustomButton.Pip -> {
            enabled = playing
            action = { if (!enterPip(context, player)) vm.showMessage("Picture in picture is not available") }
        }
        CustomButton.Background -> {
            selected = settings.backgroundPlay
            action = { settings.backgroundPlay = !settings.backgroundPlay }
        }
        CustomButton.AbLoop -> {
            enabled = playing
            selected = player.loopA != null
            label = when {
                player.loopA == null -> "A-B loop: set A"
                player.loopB == null -> "A-B loop: set B"
                else -> "Clear A-B loop"
            }
            action = player::cycleLoop
        }
        CustomButton.Screenshot -> {
            enabled = playing && !player.audioOnly
            action = { vm.screenshotWanted = true }
        }
        CustomButton.Boost -> {
            selected = settings.volumeBoostDb > 0
            label = if (settings.volumeBoostDb > 0) "Boost +${settings.volumeBoostDb} dB" else "Volume boost"
            action = { vm.updateVolumeBoost(if (settings.volumeBoostDb >= 12) 0 else settings.volumeBoostDb + 3) }
        }
        CustomButton.Night -> {
            selected = settings.nightFilter
            action = { settings.nightFilter = !settings.nightFilter }
        }
        CustomButton.Mute -> {
            selected = player.muted
            action = player::toggleMute
        }
        CustomButton.AudioOnly -> {
            selected = player.audioOnly
            action = { player.switchAudioOnly(!player.audioOnly) }
        }
        CustomButton.SaveAudio -> {
            enabled = playing
            label = vm.extracting?.let { "Saving $it%" } ?: button.label
            action = { player.current?.let(vm::saveAudio) }
        }
        CustomButton.AutoResume -> {
            selected = vm.autoResume
            action = { vm.updateAutoResume(!vm.autoResume) }
        }
    }
    VeyraChip(label, action, modifier, selected = selected, enabled = enabled)
}

/** Ticks for which buttons the strip shows. They appear in the order you add them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomButtonPicker(vm: VeyraViewModel) {
    val chosen = CustomButton.parse(vm.settings.customButtons)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CustomButton.entries.forEach { button ->
            val place = chosen.indexOf(button)
            VeyraChip(
                label = if (place >= 0) "${place + 1}. ${button.label}" else button.label,
                onClick = { vm.toggleCustomButton(button) },
                selected = place >= 0,
            )
        }
    }
}

@Composable
fun CustomButtonsDialog(vm: VeyraViewModel, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(VeyraColors.BgRaised, RoundedCornerShape(28.dp))
                .border(1.dp, VeyraColors.GlassBorder, RoundedCornerShape(28.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Custom options", color = VeyraColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Tap to add or remove. The number is the order.", color = VeyraColors.TextMuted, fontSize = 12.sp)
            CustomButtonPicker(vm)
            VeyraChip("Done", onClose, selected = true)
        }
    }
}
