package com.ironlogic.veyra.ui.screens

import androidx.activity.compose.BackHandler
import com.ironlogic.veyra.util.StudyLogic
import com.ironlogic.veyra.data.DOUBT_LABEL
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.Lecture
import com.ironlogic.veyra.data.Pin
import com.ironlogic.veyra.ui.components.GlassSurface
import com.ironlogic.veyra.ui.components.IconTap
import com.ironlogic.veyra.ui.components.SearchField
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VIconImage
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.Format
import kotlin.math.roundToInt

/**
 * Lectures, the moments pinned in them, and revising those moments. A tablet shows a big player (or
 * the dashboard) with a side panel; a phone shows one thing at a time.
 */
@Composable
fun StudyScreen(vm: VeyraViewModel, bottomPadding: Dp, modifier: Modifier = Modifier, wide: Boolean = false) {
    // Registered here so that it is still there when the file chooser comes back.
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) {
        if (it != null) vm.exportPins(it) else vm.pendingExport = emptyList()
    }
    val exportPins: (List<Pin>) -> Unit = { pins ->
        vm.pendingExport = pins
        vm.pickingFile = true
        runCatching { export.launch("Veyra notes ${java.time.LocalDate.now()}.pdf") }
            .onFailure { vm.showMessage("No app here can save a file") }
    }
    when {
        wide -> StudyWide(vm, exportPins, modifier)
        vm.openLecture != null -> LecturePage(vm, vm.openLecture!!, bottomPadding, modifier)
        vm.revision != null -> RevisionPage(vm, bottomPadding, modifier)
        else -> StudyHome(vm, bottomPadding, exportPins, modifier)
    }
}

/** Title, syncing and adding. */
@Composable
private fun StudyHeader(vm: VeyraViewModel, trailing: @Composable () -> Unit = {}) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Study",
                color = VeyraColors.TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            IconTap(VIcon.Refresh, { vm.syncStudyNow() }, size = 38.dp)
            VeyraChip("Add", { vm.studyAdd = emptySet() }, selected = true, icon = VIcon.Add)
            trailing()
        }
        Text(syncLine(vm), color = VeyraColors.TextMuted, fontSize = 11.sp)
    }
}

private fun syncLine(vm: VeyraViewModel): String {
    val sync = vm.studySync
    return when {
        sync.running -> "Syncing..."
        sync.lastSyncAt > 0L -> "Synced with ${sync.lastPeer} at " +
            java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(sync.lastSyncAt))
        vm.stream.saved.isEmpty() -> "Pair a device in Stream to sync"
        else -> "Not synced yet. Hosting must be on at the other device."
    }
}

// ---- phone ----------------------------------------------------------------------------------------

@Composable
private fun StudyHome(vm: VeyraViewModel, bottomPadding: Dp, exportPins: (List<Pin>) -> Unit, modifier: Modifier) {
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "title") { StudyHeader(vm) }
        item(key = "tabs") {
            ChipRow {
                VeyraChip("Lectures ${vm.study.lectures.size}", { vm.studyTab = 0 }, selected = vm.studyTab == 0)
                VeyraChip("Pins ${vm.study.pins.size}", { vm.studyTab = 1 }, selected = vm.studyTab == 1)
                VeyraChip("Dashboard", { vm.studyTab = 2 }, selected = vm.studyTab == 2)
            }
        }
        when (vm.studyTab) {
            0 -> lectureList(vm)
            1 -> pinList(vm, exportPins)
            else -> item(key = "dash") { StudyDashboard(vm, twoColumns = false) }
        }
    }
}

// ---- tablet ---------------------------------------------------------------------------------------

@Composable
private fun StudyWide(vm: VeyraViewModel, exportPins: (List<Pin>) -> Unit, modifier: Modifier) {
    val open = vm.openLecture
    val panel = !vm.studyPanelHidden
    // Opening a lecture brings its own pins and comments to the side.
    LaunchedEffect(open) { if (open != null) vm.studyTab = 3 }
    Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight()) {
            when {
                open != null -> WideLecture(vm, open)
                vm.revision != null -> RevisionPage(vm, 12.dp, Modifier)
                else -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Study dashboard", color = VeyraColors.TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    StudyDashboard(vm, twoColumns = true)
                }
            }
        }
        if (panel) {
            GlassSurface(Modifier.width(360.dp).fillMaxHeight(), RoundedCornerShape(22.dp)) {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    item(key = "title") {
                        StudyHeader(vm) { IconTap(VIcon.Close, { vm.studyPanelHidden = true }, size = 36.dp) }
                    }
                    item(key = "tabs") {
                        ChipRow {
                            val here = vm.studyTab == 3 && open != null
                            if (open != null) VeyraChip("This video", { vm.studyTab = 3 }, selected = here)
                            VeyraChip("Lectures", { vm.studyTab = 0 }, selected = !here && vm.studyTab != 1)
                            VeyraChip("Pins", { vm.studyTab = 1 }, selected = vm.studyTab == 1)
                        }
                    }
                    when {
                        vm.studyTab == 1 -> pinList(vm, exportPins)
                        vm.studyTab == 3 && open != null -> thisVideo(vm, open)
                        else -> lectureList(vm)
                    }
                }
            }
        } else {
            GlassSurface(Modifier.width(44.dp).fillMaxHeight(), RoundedCornerShape(22.dp)) {
                IconTap(VIcon.ListRows, { vm.studyPanelHidden = false }, Modifier.align(Alignment.Center))
            }
        }
    }
}

/** The big player with one-tap labelled pins under it. */
@Composable
private fun WideLecture(vm: VeyraViewModel, id: Long) {
    val playing = vm.player.current?.id == id
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LectureHeader(vm, id)
        LecturePlayer(vm, id, Modifier.weight(1f).fillMaxWidth())
        ChipRow(Modifier.fillMaxWidth()) {
            Text("Pin as", color = VeyraColors.TextMuted, fontSize = 12.sp)
            vm.study.labels.forEach { label ->
                LabelChip(label, selected = false) { if (playing) vm.pinWanted = label.id }
            }
            VeyraChip("Pin", { vm.pinWanted = "" }, icon = VIcon.Bookmark, enabled = playing)
        }
    }
}

// ---- lecture page ---------------------------------------------------------------------------------

private fun leaveLecture(vm: VeyraViewModel) {
    vm.player.pause()
    vm.openLecture = null
    if (vm.studyTab == 3) vm.studyTab = 0
}

@Composable
private fun LectureHeader(vm: VeyraViewModel, id: Long) {
    val lecture = vm.study.lectureOf(id)
    BackHandler { leaveLecture(vm) }
    // Leaving the page (another tab) pauses; going fullscreen keeps playing.
    DisposableEffect(id) {
        onDispose { if (!vm.fullscreen && !vm.inPip) vm.player.pause() }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconTap(VIcon.Back, { leaveLecture(vm) })
        Column(Modifier.weight(1f)) {
            Text(
                vm.videoById(id)?.title ?: lecture?.title ?: "Lecture",
                color = VeyraColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (lecture != null) {
            VeyraChip(
                lecture.subject + if (lecture.chapter.isEmpty()) " · set chapter" else " · ${lecture.chapter}",
                { vm.placeTarget = id },
                Modifier.widthIn(max = 260.dp),
                icon = VIcon.Edit,
            )
        }
    }
}

@Composable
private fun LecturePlayer(vm: VeyraViewModel, id: Long, size: Modifier) {
    if (vm.player.current?.id == id) {
        VideoPlayerBox(
            vm = vm,
            fullscreen = false,
            onToggleFullscreen = { vm.fullscreen = true },
            modifier = size.clip(RoundedCornerShape(16.dp)),
            expandable = true,
        )
    } else {
        Box(size, contentAlignment = Alignment.Center) {
            VeyraChip("Play this lecture", { vm.showLecture(id) }, selected = true, icon = VIcon.Play)
        }
    }
}

@Composable
private fun LecturePage(vm: VeyraViewModel, id: Long, bottomPadding: Dp, modifier: Modifier) {
    val playing = vm.player.current?.id == id
    Column(modifier.fillMaxSize().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LectureHeader(vm, id)
        LecturePlayer(vm, id, Modifier.fillMaxWidth().padding(horizontal = 8.dp).aspectRatio(16f / 9f))
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "label") {
                ChipRow {
                    vm.study.labels.forEach { label ->
                        LabelChip(label, selected = false) { if (playing) vm.pinWanted = label.id }
                    }
                }
            }
            thisVideo(vm, id)
        }
    }
}

/** Pins and comments of the video that is open. */
private fun LazyListScope.thisVideo(vm: VeyraViewModel, id: Long) {
    item(key = "this:actions") {
        val playing = vm.player.current?.id == id
        ChipRow {
            VeyraChip("Pin this moment", { vm.pinWanted = "" }, selected = true, icon = VIcon.Bookmark, enabled = playing)
            if (vm.study.isLecture(id)) {
                VeyraChip("Remove from Study", {
                    vm.study.removeLecture(id)
                    leaveLecture(vm)
                })
            } else {
                VeyraChip("Add to Study", { vm.studyAdd = setOf(id) }, icon = VIcon.Book)
            }
        }
    }
    val pins = vm.study.pinsOf(id)
    item(key = "this:pins") { SectionTitle("Pins (${pins.size})") }
    if (pins.isEmpty()) item(key = "this:nopins") { Hint("Pin a moment, give it a label and a note.") }
    items(pins, key = { "v${it.id}" }) { pin ->
        PinRow(vm, pin, onOpen = { vm.showLecture(id, pin.positionMs) })
    }
    if (vm.player.current?.id != id) return
    item(key = "this:comments") { SectionTitle("Comments (${vm.comments.size})") }
    item(key = "this:write") {
        var draft by remember(id) { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchField(draft, { draft = it }, "Comment at this moment", Modifier.weight(1f))
            VeyraChip("Add", {
                vm.addComment(draft)
                draft = ""
            }, selected = true, enabled = draft.isNotBlank())
        }
    }
    items(vm.comments.size) { index ->
        val comment = vm.comments.getOrNull(index) ?: return@items
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VeyraChip(Format.time(comment.positionMs), { vm.player.seekTo(comment.positionMs) })
            Text(comment.text, color = VeyraColors.TextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
            IconTap(VIcon.Close, { vm.deleteComment(index) }, size = 30.dp)
        }
    }
}

// ---- lists ----------------------------------------------------------------------------------------

/** Lectures under their subject and chapter. */
private fun LazyListScope.lectureList(vm: VeyraViewModel) {
    val all = vm.study.lectures
    val subjects = all.map { it.subject }.distinct().sortedBy { it.lowercase() }
    val subject = vm.studySubject.takeIf { it in subjects }.orEmpty()
    if (subjects.size > 1) {
        item(key = "subjects") {
            ChipRow {
                VeyraChip("Every subject", { vm.studySubject = "" }, selected = subject.isEmpty())
                subjects.forEach { name -> VeyraChip(name, { vm.studySubject = name }, selected = subject == name) }
            }
        }
    }
    if (all.isEmpty()) item(key = "none") { Hint("No lectures yet. Tap Add to pick videos from your library.") }
    val groups = all
        .filter { subject.isEmpty() || it.subject == subject }
        .groupBy { it.subject to it.chapter }
        .toList()
        .sortedWith(
            compareBy<Pair<Pair<String, String>, List<Lecture>>> { it.first.first.lowercase() }
                .thenBy { it.first.second.isEmpty() }
                .thenComparator { a, b -> StudyLogic.natural(a.first.second, b.first.second) },
        )
    groups.forEach { (place, lectures) ->
        item(key = "g:${place.first}/${place.second}") {
            SectionTitle("${place.first} · ${place.second.ifEmpty { StudyLogic.NO_CHAPTER }}")
        }
        items(lectures.sortedBy { it.title.lowercase() }, key = { "l${it.videoId}" }) { LectureRow(vm, it) }
    }
}

/** Every pin, organised by subject and chapter, with filters and PDF export. */
private fun LazyListScope.pinList(vm: VeyraViewModel, exportPins: (List<Pin>) -> Unit) {
    val lectures = vm.study.lectures
    val labels = vm.study.labels
    val groupsAll = StudyLogic.organise(vm.study.pins, lectures)
    val subjects = groupsAll.map { it.first.first }.distinct()
    val subject = vm.studySubject.takeIf { it in subjects }.orEmpty()
    val label = vm.studyLabel.takeIf { id -> labels.any { it.id == id } }.orEmpty()
    val shown = groupsAll
        .filter { subject.isEmpty() || it.first.first == subject }
        .map { (place, pins) -> place to pins.filter { label.isEmpty() || it.label == label } }
        .filter { it.second.isNotEmpty() }

    item(key = "f:labels") {
        ChipRow {
            VeyraChip("All", { vm.studyLabel = "" }, selected = label.isEmpty())
            labels.forEach { option ->
                LabelChip(option, selected = label == option.id) {
                    vm.studyLabel = if (label == option.id) "" else option.id
                }
            }
        }
    }
    if (subjects.size > 1) {
        item(key = "f:subjects") {
            ChipRow {
                VeyraChip("Every subject", { vm.studySubject = "" }, selected = subject.isEmpty())
                subjects.forEach { name -> VeyraChip(name, { vm.studySubject = name }, selected = subject == name) }
            }
        }
    }
    item(key = "f:tools") {
        ChipRow {
            VeyraChip(
                "Export PDF",
                { exportPins(shown.flatMap { it.second }) },
                icon = VIcon.Book,
                enabled = shown.isNotEmpty(),
            )
            VeyraChip("Labels", { vm.labelsOpen = true }, icon = VIcon.Tag)
        }
    }
    if (shown.isEmpty()) item(key = "nopins") { Hint("No pins here. Tap the bookmark on any video to make one.") }
    shown.forEach { (place, pins) ->
        item(key = "p:${place.first}/${place.second}") { SectionTitle("${place.first} · ${place.second}") }
        items(pins, key = { it.id }) { pin ->
            PinRow(vm, pin, onOpen = { vm.showLecture(pin.videoId, pin.positionMs) }, showVideo = true)
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = VeyraColors.TextMuted, fontSize = 13.sp)
}

@Composable
private fun LectureRow(vm: VeyraViewModel, lecture: Lecture) {
    val video = vm.videoById(lecture.videoId)
    val local = video != null && video.uri.scheme != "http"
    val open = vm.openLecture == lecture.videoId
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .veyraTouch(shape, bounce = false) { vm.showLecture(lecture.videoId) }
            .background(Color.White.copy(alpha = if (open) 0.14f else 0.06f), shape)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (video != null && local) {
            Thumbnail(video, Modifier.width(76.dp).height(46.dp).clip(RoundedCornerShape(10.dp)))
        } else {
            Box(Modifier.width(76.dp).height(46.dp), contentAlignment = Alignment.Center) {
                VIconImage(if (video == null) VIcon.Book else VIcon.Stream, Modifier.size(24.dp), VeyraColors.Violet)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (local) video!!.title else lecture.title,
                color = VeyraColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val where = when {
                local -> "${(vm.progressOf(video!!) * 100).roundToInt()}% watched"
                video != null -> "on ${vm.studySync.peerFor(lecture.owner)?.name ?: "the other device"}"
                lecture.owner == vm.settings.uid -> "file not found"
                else -> "on a device not connected here"
            }
            Text("${vm.study.pinsOf(lecture.videoId).size} pins · $where", color = VeyraColors.TextMuted, fontSize = 11.sp)
        }
        if (video == null) IconTap(VIcon.Close, { vm.study.removeLecture(lecture.videoId) }, size = 34.dp)
    }
}

/** One pinned moment: its picture, label, time, name and note. */
@Composable
internal fun PinRow(vm: VeyraViewModel, pin: Pin, onOpen: () -> Unit, showVideo: Boolean = false) {
    var sure by remember(pin.id) { mutableStateOf(false) }
    val label = vm.study.labelOf(pin.label)
    val tint = label?.let { Color(it.color) } ?: VeyraColors.Violet
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .veyraTouch(shape, bounce = false, onClick = onOpen)
            .background(tint.copy(alpha = if (label == null) 0.07f else 0.12f), shape)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pin.image.isNotEmpty()) {
            PinPicture(
                rememberPinImage(vm, pin, 240),
                pin.strokes,
                Modifier.width(68.dp).height(42.dp).clip(RoundedCornerShape(8.dp)),
            )
        } else {
            VIconImage(VIcon.Bookmark, Modifier.size(24.dp), tint)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(pin.name, color = VeyraColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    label?.name,
                    Format.time(pin.positionMs),
                    if (pin.resolved) "solved" else null,
                    if (showVideo) pin.videoTitle else null,
                ).joinToString(" · "),
                color = tint,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (pin.note.isNotEmpty()) {
                Text(pin.note, color = VeyraColors.TextMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (pin.label == DOUBT_LABEL) {
            IconTap(
                VIcon.Check,
                { vm.study.setResolved(pin.id, !pin.resolved) },
                size = 32.dp,
                tint = if (pin.resolved) Color(0xFF34C759) else VeyraColors.TextSecondary,
            )
        }
        IconTap(VIcon.Edit, { vm.editPin(pin) }, size = 32.dp)
        // Deleting takes two taps: the first turns the bin red.
        IconTap(
            VIcon.Delete,
            { if (sure) vm.study.delete(pin) else sure = true },
            size = 32.dp,
            tint = if (sure) VeyraColors.Pink else VeyraColors.TextSecondary,
        )
    }
}

@Composable
private fun RevisionPage(vm: VeyraViewModel, bottomPadding: Dp, modifier: Modifier) {
    val ids = vm.revision ?: return
    val pin = vm.study.pins.firstOrNull { it.id == ids.getOrNull(vm.revisionIndex) }
    BackHandler { vm.revision = null }
    if (pin == null) {
        // Deleted while revising: move on.
        LaunchedEffect(vm.revisionIndex) { vm.answerRevision(true) }
        return
    }
    var shown by remember(pin.id) { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Revision ${vm.revisionIndex + 1} of ${ids.size}",
                color = VeyraColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            IconTap(VIcon.Close, { vm.revision = null })
        }
        if (pin.image.isNotEmpty()) {
            val image = rememberPinImage(vm, pin, 1600)
            val ratio = image?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: (16f / 9f)
            val tallest = (LocalConfiguration.current.screenHeightDp * 0.45f).dp
            PinPicture(image, pin.strokes, Modifier.heightIn(max = tallest).aspectRatio(ratio).clip(RoundedCornerShape(14.dp)))
        }
        Text(pin.name, color = VeyraColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text("${pin.videoTitle} · ${Format.time(pin.positionMs)}", color = VeyraColors.TextMuted, fontSize = 12.sp)
        if (shown) {
            Text(pin.note.ifEmpty { "No note on this pin." }, color = VeyraColors.TextSecondary, fontSize = 14.sp)
        } else {
            VeyraChip("Show note", { shown = true })
        }
        VeyraChip(
            "Watch the moment",
            { vm.showLecture(pin.videoId, (pin.positionMs - 10_000L).coerceAtLeast(0L)) },
            icon = VIcon.Play,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            VeyraChip("Again tomorrow", { vm.answerRevision(false) }, icon = VIcon.Replay)
            VeyraChip("Got it", { vm.answerRevision(true) }, selected = true, icon = VIcon.Check)
        }
    }
}

/** Pick library videos, a subject and a chapter to add them to Study. */
@Composable
fun AddLectureDialog(vm: VeyraViewModel) {
    val preset = vm.studyAdd ?: return
    var chosen by remember(preset) { mutableStateOf(preset) }
    var query by remember(preset) { mutableStateOf("") }
    var subject by remember(preset) { mutableStateOf("") }
    var chapter by remember(preset) { mutableStateOf("") }
    val tallest = (LocalConfiguration.current.screenHeightDp * 0.92f).dp
    // A video being streamed is not in the library, but it can still be added.
    val streamed = preset.mapNotNull { id -> vm.videoById(id)?.takeIf { v -> vm.videos.none { it.id == v.id } } }
    val everything = streamed + vm.videos
    val shown = everything
        .filter { it.title.contains(query, true) || it.folder.contains(query, true) }
        .sortedByDescending { it.id in preset }
    Dialog(onDismissRequest = { vm.studyAdd = null }) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = tallest)
                .background(VeyraColors.BgRaised, RoundedCornerShape(24.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Add to Study", color = VeyraColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item(key = "place") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlaceFields(vm, subject, { subject = it }, chapter, { chapter = it })
                        SearchField(query, { query = it }, "Search videos", Modifier.fillMaxWidth())
                    }
                }
                items(shown, key = { it.id }) { video ->
                    val on = video.id in chosen
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .veyraTouch(RoundedCornerShape(12.dp), bounce = false) {
                                chosen = if (on) chosen - video.id else chosen + video.id
                            }
                            .background(Color.White.copy(alpha = if (on) 0.14f else 0.04f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VIconImage(if (on) VIcon.Check else VIcon.VideoLib, Modifier.size(18.dp), VeyraColors.Violet)
                        Spacer(Modifier.width(10.dp))
                        Text(video.title, color = VeyraColors.TextPrimary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val picked = everything.filter { it.id in chosen }
                VeyraChip("Add ${picked.size}", {
                    vm.addToStudy(picked, subject, chapter)
                    vm.studyAdd = null
                }, selected = true, enabled = picked.isNotEmpty())
                VeyraChip("Cancel", { vm.studyAdd = null })
            }
        }
    }
}
