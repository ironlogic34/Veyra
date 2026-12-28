package com.ironlogic.veyra.ui.screens

import com.ironlogic.veyra.ui.components.SearchField
import com.ironlogic.veyra.ui.components.IconTap
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.clickable
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.VideoItem
import com.ironlogic.veyra.player.AspectMode
import com.ironlogic.veyra.ui.components.GlassSurface
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.Format
import kotlin.math.abs

/** Which part of the player menu is open. [All] is the gear menu; the others come from the quick icons. */
internal enum class PanelSection(val title: String) {
    All("Player settings"),
    Speed("Playback speed"),
    Aspect("Aspect ratio"),
    Subtitles("Subtitles"),
    Queue("Queue"),
}

internal val SpeedSteps = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** 1f -> "1.0x", 0.25f -> "0.25x". */
internal fun speedLabel(v: Float): String = if (v % 1f == 0f) "${v.toInt()}.0x" else "${v}x"

/**
 * The player's menu. On a phone it is a bottom sheet, on a tablet a floating popup at the top right.
 * Playback is never paused or interrupted while it is open. Tapping outside closes it.
 */
@Composable
internal fun PlayerMenu(
    vm: VeyraViewModel,
    section: PanelSection,
    tablet: Boolean,
    onSection: (PanelSection) -> Unit,
    onClose: () -> Unit,
    onLock: () -> Unit,
    onScreenshot: () -> Unit,
    onPinNow: () -> Unit,
    onPip: () -> Unit,
    onFlash: (VIcon, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        // Dim scrim: a tap outside the panel closes it.
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .pointerInput(Unit) { detectTapGestures { onClose() } },
        )

        val panelModifier = if (tablet) {
            Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
                .width(380.dp)
                .heightIn(max = maxHeight * 0.92f)
        } else {
            Modifier
                .align(Alignment.BottomCenter)
                .padding(8.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.85f)
        }

        GlassSurface(
            modifier = panelModifier.pointerInput(Unit) { detectTapGestures { } }, // swallow taps
            shape = RoundedCornerShape(26.dp),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = section.title,
                        color = VeyraColors.TextPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier
                            .size(48.dp)
                            .veyraTouch(RoundedCornerShape(50), bounce = false, onClick = onClose),
                        contentAlignment = Alignment.Center,
                    ) {
                        VIconImage(VIcon.Close, Modifier.size(22.dp), VeyraColors.TextSecondary)
                    }
                }

                if (section == PanelSection.Queue) {
                    QueueList(vm, Modifier.weight(1f, fill = false))
                } else {
                    Column(
                        Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        when (section) {
                            PanelSection.Speed -> SpeedSection(vm, onFlash)
                            PanelSection.Aspect -> AspectSection(vm, onFlash)
                            PanelSection.Subtitles -> {
                                SubtitleSection(vm)
                                AudioSection(vm)
                            }
                            else -> AllSections(vm, onSection, onLock, onScreenshot, onPinNow, onPip, onFlash)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AllSections(
    vm: VeyraViewModel,
    onSection: (PanelSection) -> Unit,
    onLock: () -> Unit,
    onScreenshot: () -> Unit,
    onPinNow: () -> Unit,
    onPip: () -> Unit,
    onFlash: (VIcon, String) -> Unit,
) {
    vm.player.current?.let { video ->
        val pins = vm.study.pinsOf(video.id)
        SectionTitle("Pins (${pins.size})")
        VeyraChip("Pin this moment", onPinNow, icon = VIcon.Bookmark)
        pins.forEach { PinRow(vm, it, onOpen = { vm.player.seekTo(it.positionMs) }) }
    }
    SectionTitle("Speed")
    SpeedSection(vm, onFlash)
    SectionTitle("Aspect ratio")
    AspectSection(vm, onFlash)
    SectionTitle("Subtitles")
    SubtitleSection(vm)
    AudioSection(vm)
    SectionTitle("Repeat and loop")
    RepeatSection(vm, onFlash)
    SectionTitle("Queue")
    OptionRow {
        VeyraChip(
            label = "Open queue (${vm.player.queue.size})",
            icon = VIcon.Queue,
            onClick = { onSection(PanelSection.Queue) },
        )
    }
    SectionTitle("Sleep timer")
    SleepSection(vm)
    if (vm.player.current != null) {
        SectionTitle("Comments (${vm.comments.size})")
        CommentSection(vm)
    }
    SectionTitle("Tools")
    ToolsSection(vm, onLock, onScreenshot, onPip)
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        color = VeyraColors.TextMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 14.dp, bottom = 8.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionRow(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun SpeedSection(vm: VeyraViewModel, onFlash: (VIcon, String) -> Unit) {
    OptionRow {
        SpeedSteps.forEach { v ->
            VeyraChip(
                label = speedLabel(v),
                selected = abs(vm.player.speed - v) < 0.001f,
                onClick = {
                    vm.player.changeSpeed(v)
                    onFlash(VIcon.Speed, speedLabel(v))
                },
            )
        }
    }
}

@Composable
private fun AspectSection(vm: VeyraViewModel, onFlash: (VIcon, String) -> Unit) {
    OptionRow {
        AspectMode.entries.forEach { mode ->
            VeyraChip(
                label = mode.label,
                selected = vm.aspectMode == mode,
                onClick = {
                    vm.updateAspect(mode)
                    onFlash(VIcon.AspectRatio, mode.label)
                },
            )
        }
    }
    Text(
        text = "Fit shows everything. Fill crops to cover the screen. Stretch distorts to cover. " +
            "Original shows the real pixel size.",
        color = VeyraColors.TextMuted,
        fontSize = 12.sp,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun AudioSection(vm: VeyraViewModel) {
    val tracks = vm.player.audioTracks
    if (tracks.size < 2) return
    SectionTitle("Audio track")
    OptionRow {
        tracks.forEach { t ->
            VeyraChip(label = t.label, selected = t.selected, onClick = { vm.player.selectTrack(t) })
        }
    }
}

@Composable
private fun SubtitleSection(vm: VeyraViewModel) {
    val player = vm.player
    val settings = vm.settings
    val tracks = player.subtitleTracks
    if (tracks.isEmpty()) {
        Text("This video has no subtitle tracks.", color = VeyraColors.TextMuted, fontSize = 13.sp)
    } else {
        OptionRow {
            VeyraChip(
                label = "Off",
                selected = tracks.none { it.selected },
                onClick = { player.turnSubtitlesOff() },
            )
            tracks.forEach { t ->
                VeyraChip(label = t.label, selected = t.selected, onClick = {
                    player.removeSubtitleFile()
                    player.selectTrack(t)
                })
            }
        }
    }
    SubtitleFileControls(vm)
    SectionTitle("Subtitle look")
    OptionRow {
        listOf("Small", "Medium", "Large").forEachIndexed { i, name ->
            VeyraChip(label = name, selected = settings.subtitleSize == i, onClick = { settings.subtitleSize = i })
        }
        VeyraChip(
            label = "Dark background",
            selected = settings.subtitleBackground,
            onClick = { settings.subtitleBackground = !settings.subtitleBackground },
        )
    }
}

/** Load a .srt/.vtt file and shift it earlier or later. */
@Composable
private fun SubtitleFileControls(vm: VeyraViewModel) {
    val player = vm.player
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                vm.keepReadAccess(uri)
            }
            player.loadSubtitleFile(uri) { ok ->
                vm.showMessage(if (ok) "Subtitles loaded" else "No subtitle lines found in that file")
            }
        }
    }
    SectionTitle("Subtitle file")
    OptionRow {
        VeyraChip("Load .srt / .vtt", {
            vm.pickingFile = true
            picker.launch(arrayOf("*/*"))
        }, icon = VIcon.Folder)
        if (player.externalSubtitles.isNotEmpty()) {
            VeyraChip("Remove file", { player.removeSubtitleFile() })
        }
    }
    if (player.externalSubtitles.isEmpty()) {
        Text(
            "Delay can be changed for subtitle files, not for subtitles built into the video.",
            color = VeyraColors.TextMuted,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
        return
    }
    val delay = player.subtitleDelayMs
    SectionTitle("Subtitle delay: ${if (delay > 0) "+" else ""}${delay / 1000f} s")
    OptionRow {
        listOf(-1000L to "-1 s", -100L to "-0.1 s", 100L to "+0.1 s", 1000L to "+1 s").forEach { (step, label) ->
            VeyraChip(label, { player.setSubtitleDelay(player.subtitleDelayMs + step) })
        }
        VeyraChip("Reset", { player.setSubtitleDelay(0L) }, selected = delay == 0L)
    }
}

/** Timestamped comments on the current video (shared with connected devices when streaming). */
@Composable
private fun CommentSection(vm: VeyraViewModel) {
    var draft by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        SearchField(draft, { draft = it }, "Add a comment at this moment", Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        VeyraChip("Add", {
            vm.addComment(draft)
            draft = ""
        }, selected = true)
    }
    vm.comments.forEachIndexed { i, comment ->
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Text(
                text = "${Format.time(comment.positionMs)}  ${comment.text}",
                color = VeyraColors.TextPrimary,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f).clickable { vm.player.seekTo(comment.positionMs) },
            )
            IconTap(VIcon.Delete, { vm.deleteComment(i) }, size = 36.dp)
        }
    }
}

@Composable
private fun RepeatSection(vm: VeyraViewModel, onFlash: (VIcon, String) -> Unit) {
    val player = vm.player
    val a = player.loopA
    val b = player.loopB
    OptionRow {
        VeyraChip(
            label = "Repeat this video",
            icon = VIcon.RepeatOne,
            selected = player.repeatOne,
            onClick = {
                player.setRepeat(!player.repeatOne)
                onFlash(VIcon.RepeatOne, if (player.repeatOne) "Repeat on" else "Repeat off")
            },
        )
        VeyraChip(
            label = when {
                a == null -> "A-B loop: set A"
                b == null -> "Set B (A = ${Format.time(a)})"
                else -> "Loop ${Format.time(a)} - ${Format.time(b)} (clear)"
            },
            selected = a != null,
            onClick = {
                player.cycleLoop()
                onFlash(
                    VIcon.RepeatOne,
                    when {
                        player.loopA == null -> "Loop cleared"
                        player.loopB == null -> "A set"
                        else -> "Looping A-B"
                    },
                )
            },
        )
    }
}

@Composable
private fun SleepSection(vm: VeyraViewModel) {
    val running = vm.sleepAtUptimeMs
    OptionRow {
        VeyraChip(
            label = "Off",
            selected = running == null && !vm.sleepAfterVideo,
            onClick = { vm.cancelSleep() },
        )
        listOf(15, 30, 45, 60).forEach { min ->
            VeyraChip(label = "$min min", onClick = {
                vm.startSleepTimer(min)
                vm.showMessage("Sleep timer: $min min")
            })
        }
        VeyraChip(
            label = "End of video",
            selected = vm.sleepAfterVideo,
            onClick = {
                vm.sleepWhenVideoEnds()
                vm.showMessage("Will pause when this video ends")
            },
        )
    }
    if (running != null) {
        val left = ((running - SystemClock.elapsedRealtime()) / 60_000L + 1).coerceAtLeast(1L)
        Text(
            text = "Pausing in about $left min",
            color = VeyraColors.TextMuted,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
private fun ToolsSection(
    vm: VeyraViewModel,
    onLock: () -> Unit,
    onScreenshot: () -> Unit,
    onPip: () -> Unit,
) {
    val settings = vm.settings
    OptionRow {
        VeyraChip(label = "Lock controls", icon = VIcon.Lock, onClick = onLock)
        VeyraChip(label = "Screenshot", onClick = onScreenshot)
        VeyraChip(label = "Picture in picture", onClick = onPip)
        VeyraChip(label = "Cast to device", icon = VIcon.Stream, onClick = { vm.castPickerOpen = true })
        VeyraChip(label = "Invert colours", selected = vm.invertColors, onClick = { vm.updateInvert(!vm.invertColors) })
        VeyraChip(
            label = "Audio only",
            icon = VIcon.Music,
            selected = vm.player.audioOnly,
            onClick = { vm.player.switchAudioOnly(!vm.player.audioOnly) },
        )
        VeyraChip(
            label = vm.extracting?.let { "Saving audio $it%" } ?: "Save audio",
            enabled = vm.extracting == null && vm.player.current != null,
            onClick = { vm.player.current?.let(vm::saveAudio) },
        )
        VeyraChip(label = "Night filter", selected = settings.nightFilter, onClick = { settings.nightFilter = !settings.nightFilter })
        VeyraChip(label = "Stop", icon = VIcon.Stop, onClick = { vm.player.stop() })
        VeyraChip(
            label = "Delete file",
            icon = VIcon.Delete,
            enabled = vm.player.current?.let { it.uri.scheme != "http" } == true,
            onClick = { vm.player.current?.let { vm.askDelete(it) } },
        )
        VeyraChip(label = "Auto-play next", selected = settings.autoNext, onClick = { vm.updateAutoNext(!settings.autoNext) })
        VeyraChip(
            label = "Keep playing in background",
            selected = settings.backgroundPlay,
            onClick = { settings.backgroundPlay = !settings.backgroundPlay },
        )
    }
    SectionTitle("Volume boost")
    OptionRow {
        listOf(0, 3, 6, 9, 12).forEach { db ->
            VeyraChip(
                label = if (db == 0) "Off" else "+$db dB",
                selected = settings.volumeBoostDb == db,
                onClick = { vm.updateVolumeBoost(db) },
            )
        }
    }
    SectionTitle("Skip step")
    OptionRow {
        listOf(5, 10, 15, 30).forEach { sec ->
            VeyraChip(label = "$sec s", selected = settings.skipStepSec == sec, onClick = { settings.skipStepSec = sec })
        }
    }
}

// ---- queue and related drawer -----------------------------------------------------------------

@Composable
private fun QueueList(vm: VeyraViewModel, modifier: Modifier = Modifier) {
    val player = vm.player
    val state = rememberLazyListState()
    val currentId = player.current?.id
    LaunchedEffect(Unit) {
        val i = player.queue.indexOfFirst { it.id == currentId }
        if (i > 0) state.scrollToItem(i)
    }
    if (player.queue.isEmpty()) {
        Text("Nothing in the queue.", color = VeyraColors.TextMuted, fontSize = 13.sp)
        return
    }
    LazyColumn(modifier = modifier, state = state, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        itemsIndexed(player.queue, key = { _, v -> v.id }) { index, item ->
            MiniRow(
                title = item.title,
                detail = Format.time(item.durationMs),
                highlighted = item.id == currentId,
                leading = if (item.id == currentId) "Now" else "${index + 1}",
                progress = null,
                onClick = { player.playQueueIndex(index) },
            )
        }
    }
}

/** The slide-in drawer on the right edge: other videos from the same folder. */
@Composable
internal fun RelatedDrawer(vm: VeyraViewModel, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val current = vm.player.current
    val folder: List<VideoItem> = if (current == null) emptyList() else vm.videos.filter { it.folder == current.folder }
    val others = folder.filter { it.id != current?.id }

    GlassSurface(
        modifier = modifier.pointerInput(Unit) { detectTapGestures { } },
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Related", color = VeyraColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = current?.folder.orEmpty(),
                        color = VeyraColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    Modifier
                        .size(48.dp)
                        .veyraTouch(RoundedCornerShape(50), bounce = false, onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    VIconImage(VIcon.Close, Modifier.size(22.dp), VeyraColors.TextSecondary)
                }
            }
            if (others.isEmpty()) {
                Text("No other videos in this folder.", color = VeyraColors.TextMuted, fontSize = 13.sp)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    itemsIndexed(others, key = { _, v -> v.id }) { _, item ->
                        MiniRow(
                            title = item.title,
                            detail = Format.time(item.durationMs),
                            highlighted = false,
                            leading = null,
                            progress = vm.progressOf(item),
                            onClick = {
                                vm.playVideo(item, folder)
                                onClose()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniRow(
    title: String,
    detail: String,
    highlighted: Boolean,
    leading: String?,
    progress: Float?,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .veyraTouch(shape, bounce = false, onClick = onClick)
            .background(
                if (highlighted) VeyraColors.Violet.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.05f),
                shape,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Text(
                text = leading,
                color = if (highlighted) VeyraColors.Violet else VeyraColors.TextMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.width(34.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (highlighted) VeyraColors.Violet else VeyraColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (progress != null && progress > 0.01f) {
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(2.dp)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(3.dp)
                            .background(VeyraColors.accentHorizontal(), RoundedCornerShape(2.dp)),
                    )
                }
            }
        }
        Text(text = detail, color = VeyraColors.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(start = 10.dp))
    }
}
