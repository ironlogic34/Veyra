package com.ironlogic.veyra.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.saveable.rememberSaveable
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

private val Subjects = listOf("Physics", "Chemistry", "Biology")

/** Lectures, the moments pinned in them, and revising those moments. */
@Composable
fun StudyScreen(vm: VeyraViewModel, bottomPadding: Dp, modifier: Modifier = Modifier, wide: Boolean = false) {
    val open = vm.openLecture
    when {
        open != null -> LecturePage(vm, open, bottomPadding, wide, modifier)
        vm.revision != null -> RevisionPage(vm, bottomPadding, modifier)
        else -> StudyHome(vm, bottomPadding, modifier)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudyHome(vm: VeyraViewModel, bottomPadding: Dp, modifier: Modifier) {
    val study = vm.study
    var showPins by rememberSaveable { mutableStateOf(false) }
    var subject by rememberSaveable { mutableStateOf("") }
    val subjects = study.lectures.map { it.subject }.distinct().sorted()
    if (subject.isNotEmpty() && subject !in subjects) subject = ""
    val lectures = study.lectures.filter { subject.isEmpty() || it.subject == subject }.sortedByDescending { it.addedAt }
    val pins = study.pins.sortedByDescending { it.id }
    val due = study.due()
    val lecturePins = study.pins.filter { study.isLecture(it.videoId) }

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "title") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Study",
                    color = VeyraColors.TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                VeyraChip("Add lecture", { vm.studyAdd = emptySet() }, selected = true, icon = VIcon.Add)
            }
        }
        item(key = "revise") {
            GlassSurface(Modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        when {
                            lecturePins.isEmpty() -> "Revision"
                            due.isEmpty() -> "Nothing due today"
                            due.size == 1 -> "1 pin to revise today"
                            else -> "${due.size} pins to revise today"
                        },
                        color = VeyraColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Pins from your lectures come back after 1, 3, 7, 14 and 30 days.",
                        color = VeyraColors.TextMuted,
                        fontSize = 12.sp,
                    )
                    if (lecturePins.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (due.isNotEmpty()) VeyraChip("Revise now", { vm.startRevision(due) }, selected = true)
                            VeyraChip("Practise all (${lecturePins.size})", { vm.startRevision(lecturePins.shuffled()) })
                        }
                    }
                }
            }
        }
        item(key = "tabs") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraChip("Lectures ${study.lectures.size}", { showPins = false }, selected = !showPins)
                VeyraChip("All pins ${pins.size}", { showPins = true }, selected = showPins)
            }
        }
        if (showPins) {
            if (pins.isEmpty()) item(key = "nopins") { Hint("Tap the bookmark on any video to pin a moment.") }
            items(pins, key = { it.id }) { pin ->
                PinRow(vm, pin, onOpen = { vm.showLecture(pin.videoId, pin.positionMs) }, showVideo = true)
            }
        } else {
            if (subjects.size > 1) {
                item(key = "subjects") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VeyraChip("Every subject", { subject = "" }, selected = subject.isEmpty())
                        subjects.forEach { name -> VeyraChip(name, { subject = name }, selected = subject == name) }
                    }
                }
            }
            if (lectures.isEmpty()) item(key = "none") { Hint("No lectures yet. Add videos from your library.") }
            items(lectures, key = { "l${it.videoId}" }) { LectureRow(vm, it) }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = VeyraColors.TextMuted, fontSize = 13.sp)
}

@Composable
private fun LectureRow(vm: VeyraViewModel, lecture: Lecture) {
    val video = vm.videos.firstOrNull { it.id == lecture.videoId }
    val shape = RoundedCornerShape(16.dp)
    GlassSurface(Modifier.fillMaxWidth().veyraTouch(shape) { vm.showLecture(lecture.videoId) }, shape) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (video != null) {
                Thumbnail(video, Modifier.width(84.dp).height(52.dp).clip(RoundedCornerShape(10.dp)))
            } else {
                VIconImage(VIcon.Book, Modifier.size(28.dp), VeyraColors.TextMuted)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    video?.title ?: lecture.title,
                    color = VeyraColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val pins = vm.study.pinsOf(lecture.videoId).size
                Text(
                    "${lecture.subject} · $pins pins · " +
                        if (video == null) "file not found" else "${(vm.progressOf(video) * 100).roundToInt()}% watched",
                    color = VeyraColors.TextMuted,
                    fontSize = 12.sp,
                )
            }
            if (video == null) IconTap(VIcon.Close, { vm.study.removeLecture(lecture.videoId) }, size = 36.dp)
        }
    }
}

/** One pinned moment: its picture, time, name and note, with edit and delete. */
@Composable
internal fun PinRow(vm: VeyraViewModel, pin: Pin, onOpen: () -> Unit, showVideo: Boolean = false) {
    var sure by remember(pin.id) { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .veyraTouch(shape, bounce = false, onClick = onOpen)
            .background(Color.White.copy(alpha = 0.06f), shape)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pin.image.isNotEmpty()) {
            PinPicture(
                rememberPinImage(vm, pin, 240),
                pin.strokes,
                Modifier.width(76.dp).height(46.dp).clip(RoundedCornerShape(8.dp)),
            )
        } else {
            VIconImage(VIcon.Bookmark, Modifier.size(24.dp), VeyraColors.Violet)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(pin.name, color = VeyraColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                Format.time(pin.positionMs) + if (showVideo) " · ${pin.videoTitle}" else "",
                color = VeyraColors.Violet,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (pin.note.isNotEmpty()) {
                Text(pin.note, color = VeyraColors.TextMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        IconTap(VIcon.Edit, { vm.editPin(pin) }, size = 34.dp)
        // Deleting takes two taps: the first turns the bin red.
        IconTap(
            VIcon.Delete,
            { if (sure) vm.study.delete(pin) else sure = true },
            size = 34.dp,
            tint = if (sure) VeyraColors.Pink else VeyraColors.TextSecondary,
        )
    }
}

@Composable
private fun LecturePage(vm: VeyraViewModel, id: Long, bottomPadding: Dp, wide: Boolean, modifier: Modifier) {
    val video = vm.videoById(id)
    var comments by rememberSaveable(id) { mutableStateOf(false) }
    var draft by remember(id) { mutableStateOf("") }
    val leave = {
        vm.player.pause()
        vm.openLecture = null
    }
    BackHandler { leave() }
    // Leaving the page (another tab) pauses; going fullscreen keeps playing.
    DisposableEffect(id) {
        onDispose { if (!vm.fullscreen && !vm.inPip) vm.player.pause() }
    }
    val playing = vm.player.current?.id == id
    val lecture = vm.study.lectures.firstOrNull { it.videoId == id }

    val header: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTap(VIcon.Back, leave)
            Column(Modifier.weight(1f)) {
                Text(
                    video?.title ?: lecture?.title ?: "Lecture",
                    color = VeyraColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (lecture != null) Text(lecture.subject, color = VeyraColors.TextMuted, fontSize = 12.sp)
            }
        }
    }
    val player: @Composable (Modifier) -> Unit = { size ->
        if (playing) {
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
    val notes: LazyListScope.() -> Unit = {
        item(key = "actions") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraChip("Pin this moment", { vm.pinWanted = true }, selected = true, icon = VIcon.Bookmark, enabled = playing)
                if (lecture != null) {
                    VeyraChip("Remove from Study", {
                        vm.study.removeLecture(id)
                        leave()
                    })
                } else if (video != null) {
                    VeyraChip("Add to Study", { vm.studyAdd = setOf(id) }, icon = VIcon.Book)
                }
            }
        }
        val pins = vm.study.pinsOf(id)
        item(key = "tabs") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraChip("Pins ${pins.size}", { comments = false }, selected = !comments)
                VeyraChip("Comments" + if (playing) " ${vm.comments.size}" else "", { comments = true }, selected = comments)
            }
        }
        if (!comments) {
            if (pins.isEmpty()) item(key = "nopins") { Hint("Pin a moment to name it, add a note and draw on the frame.") }
            items(pins, key = { it.id }) { pin ->
                PinRow(vm, pin, onOpen = { vm.showLecture(id, pin.positionMs) })
            }
        } else if (playing) {
            item(key = "write") {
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
    }

    if (wide) {
        Row(modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                header()
                player(Modifier.weight(1f).fillMaxWidth())
            }
            GlassSurface(Modifier.width(340.dp).fillMaxHeight(), RoundedCornerShape(22.dp)) {
                LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = notes,
                )
            }
        }
    } else {
        Column(modifier.fillMaxSize().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            header()
            player(Modifier.fillMaxWidth().padding(horizontal = 8.dp).aspectRatio(16f / 9f))
            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = notes,
            )
        }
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

/** Pick library videos and a subject to add them to Study. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddLectureDialog(vm: VeyraViewModel) {
    val preset = vm.studyAdd ?: return
    var chosen by remember(preset) { mutableStateOf(preset) }
    var query by remember(preset) { mutableStateOf("") }
    var subject by remember(preset) { mutableStateOf("") }
    val tallest = (LocalConfiguration.current.screenHeightDp * 0.85f).dp
    val shown = vm.videos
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (Subjects + vm.study.lectures.map { it.subject }).distinct().forEach { name ->
                    VeyraChip(name, { subject = name }, selected = subject == name)
                }
            }
            SearchField(subject, { subject = it }, "Subject", Modifier.fillMaxWidth())
            SearchField(query, { query = it }, "Search videos", Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                val picked = vm.videos.filter { it.id in chosen }
                VeyraChip("Add ${picked.size}", {
                    vm.study.addLectures(picked, subject)
                    vm.studyAdd = null
                    vm.showMessage("Added to Study")
                }, selected = true, enabled = picked.isNotEmpty())
                VeyraChip("Cancel", { vm.studyAdd = null })
            }
        }
    }
}
