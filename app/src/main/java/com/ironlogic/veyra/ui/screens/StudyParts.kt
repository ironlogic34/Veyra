package com.ironlogic.veyra.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.DOUBT_LABEL
import com.ironlogic.veyra.data.PinLabel
import com.ironlogic.veyra.ui.components.GlassSurface
import com.ironlogic.veyra.ui.components.IconTap
import com.ironlogic.veyra.ui.components.SearchField
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.Format
import com.ironlogic.veyra.util.StudyLogic
import java.time.LocalDate

internal val LabelColors = listOf(
    0xFFFF5A5F, 0xFFFF8A3D, 0xFFFFB020, 0xFF34C759, 0xFF2DD4BF,
    0xFF3D9BFF, 0xFF8B7CFF, 0xFFE879F9, 0xFFFF6FA5, 0xFF9CA3AF,
)

/** A label as a coloured pill. */
@Composable
internal fun LabelChip(label: PinLabel, selected: Boolean, onClick: () -> Unit) {
    val color = Color(label.color)
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .veyraTouch(shape, onClick = onClick)
            .background(color.copy(alpha = if (selected) 0.85f else 0.16f), shape)
            .border(1.dp, color.copy(alpha = if (selected) 1f else 0.55f), shape)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(if (selected) Color.White else color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(label.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** A sideways row that scrolls when it does not fit. */
@Composable
internal fun ChipRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

@Composable
internal fun StudyHeading(text: String) {
    Text(text, color = VeyraColors.Violet, fontSize = 13.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun DashCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    GlassSurface(modifier.fillMaxWidth(), RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, color = VeyraColors.TextPrimary, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, color = VeyraColors.TextMuted, fontSize = 12.sp)
}

/** Revision, time, doubts and weak chapters. Two columns when there is room. */
@Composable
internal fun StudyDashboard(vm: VeyraViewModel, twoColumns: Boolean) {
    if (twoColumns) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RevisionCard(vm)
                DoubtsCard(vm)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TimeCard(vm)
                WeakCard(vm)
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            RevisionCard(vm)
            TimeCard(vm)
            DoubtsCard(vm)
            WeakCard(vm)
        }
    }
}

@Composable
private fun RevisionCard(vm: VeyraViewModel) {
    val due = vm.study.due()
    val all = vm.study.pins.filter { vm.study.isLecture(it.videoId) }
    DashCard("Revision due today") {
        Text("${due.size}", color = VeyraColors.TextPrimary, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Muted("Pins from your lectures come back after 1, 3, 7, 14 and 30 days.")
        if (all.isNotEmpty()) {
            ChipRow {
                if (due.isNotEmpty()) VeyraChip("Revise now", { vm.startRevision(due) }, selected = true)
                VeyraChip("Practise all (${all.size})", { vm.startRevision(all.shuffled()) })
            }
        }
    }
}

@Composable
private fun TimeCard(vm: VeyraViewModel) {
    val days = vm.studyDays
    val today = LocalDate.now().toEpochDay()
    // A day counts towards the streak after one minute.
    val streak = StudyLogic.streak(days.filterValues { it.values.sum() >= 60_000L }.keys, today)
    val week = HashMap<String, Long>()
    for (day in today - 6..today) days[day]?.forEach { (subject, ms) -> week[subject] = (week[subject] ?: 0L) + ms }
    val most = week.values.maxOrNull() ?: 0L
    DashCard("Study time and streak") {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column {
                Text("$streak", color = VeyraColors.TextPrimary, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Muted(if (streak == 1) "day in a row" else "days in a row")
            }
            Column {
                Text(
                    Format.duration(days[today]?.values?.sum() ?: 0L),
                    color = VeyraColors.TextPrimary,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                )
                Muted("today")
            }
        }
        if (week.isEmpty()) Muted("Time counts while a lecture plays.") else Muted("Last 7 days")
        week.entries.sortedByDescending { it.value }.take(6).forEach { (subject, ms) ->
            Meter(subject, Format.duration(ms), if (most > 0) ms.toFloat() / most else 0f, VeyraColors.Violet)
        }
    }
}

@Composable
private fun Meter(name: String, value: String, fraction: Float, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row {
            Text(name, color = VeyraColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(value, color = VeyraColors.TextMuted, fontSize = 12.sp)
        }
        Box(Modifier.fillMaxWidth().height(6.dp).background(Color.White.copy(alpha = 0.1f), CircleShape)) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).height(6.dp).background(color, CircleShape))
        }
    }
}

@Composable
private fun DoubtsCard(vm: VeyraViewModel) {
    val doubts = vm.study.pins.filter { it.label == DOUBT_LABEL && !it.resolved }.sortedByDescending { it.id }
    DashCard("Open doubts (${doubts.size})") {
        if (doubts.isEmpty()) Muted("Pin a moment with the Doubt label and it waits here until you solve it.")
        doubts.take(5).forEach { pin ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .veyraTouch(RoundedCornerShape(12.dp), bounce = false) { vm.showLecture(pin.videoId, pin.positionMs) }
                    .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(12.dp))
                    .padding(start = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(pin.name, color = VeyraColors.TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${Format.time(pin.positionMs)} · ${pin.videoTitle}",
                        color = VeyraColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconTap(VIcon.Check, { vm.study.setResolved(pin.id, true) }, size = 36.dp)
            }
        }
        if (doubts.size > 5) Muted("${doubts.size - 5} more in the Pins list.")
    }
}

@Composable
private fun WeakCard(vm: VeyraViewModel) {
    val weak = StudyLogic.weakChapters(vm.study.lectures, vm.study.pins, LocalDate.now().toEpochDay()).take(5)
    val top = weak.firstOrNull()?.score ?: 1
    DashCard("Weak chapters") {
        if (weak.isEmpty()) Muted("Nothing stands out. Chapters show up here when doubts or missed revisions pile up.")
        weak.forEach {
            val facts = listOfNotNull(
                if (it.openDoubts > 0) "${it.openDoubts} doubts" else null,
                if (it.misses > 0) "${it.misses} missed" else null,
                if (it.overdue > 0) "${it.overdue} overdue" else null,
            ).joinToString(" · ")
            Meter("${it.subject} · ${it.chapter}", facts, it.score.toFloat() / top, VeyraColors.Pink)
        }
    }
}

@Composable
private fun DialogBox(onClose: () -> Unit, content: @Composable () -> Unit) {
    val tallest = (LocalConfiguration.current.screenHeightDp * 0.85f).dp
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = tallest)
                .background(VeyraColors.BgRaised, RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { content() }
    }
}

/** Create and remove pin labels. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LabelsDialog(vm: VeyraViewModel) {
    if (!vm.labelsOpen) return
    var name by remember { mutableStateOf("") }
    var color by remember { mutableStateOf(LabelColors[6]) }
    DialogBox({ vm.labelsOpen = false }) {
        Text("Pin labels", color = VeyraColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        vm.study.labels.forEach { label ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                LabelChip(label, selected = false) {}
                Spacer(Modifier.weight(1f))
                IconTap(VIcon.Delete, { vm.study.removeLabel(label.id) }, size = 36.dp)
            }
        }
        SearchField(name, { name = it.take(24) }, "New label name", Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LabelColors.forEach { option ->
                Box(
                    Modifier
                        .size(30.dp)
                        .veyraTouch(CircleShape) { color = option }
                        .background(Color(option), CircleShape)
                        .border(if (option == color) 3.dp else 0.dp, if (option == color) Color.White else Color.Transparent, CircleShape),
                )
            }
        }
        ChipRow {
            VeyraChip("Create", {
                vm.study.addLabel(name, color)
                name = ""
            }, selected = true, enabled = name.isNotBlank())
            VeyraChip("Done", { vm.labelsOpen = false })
        }
    }
}

/** Change which subject and chapter a lecture (and so its pins) belongs to. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaceDialog(vm: VeyraViewModel) {
    val id = vm.placeTarget ?: return
    val lecture = vm.study.lectureOf(id) ?: return
    var subject by remember(id) { mutableStateOf(lecture.subject) }
    var chapter by remember(id) { mutableStateOf(lecture.chapter) }
    DialogBox({ vm.placeTarget = null }) {
        Text("Subject and chapter", color = VeyraColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        PlaceFields(vm, subject, { subject = it }, chapter, { chapter = it })
        ChipRow {
            VeyraChip("Save", {
                vm.study.setPlace(id, subject, chapter)
                vm.placeTarget = null
            }, selected = true)
            VeyraChip("Cancel", { vm.placeTarget = null })
        }
    }
}

/** Subject and chapter, with the ones already used to tap on. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaceFields(
    vm: VeyraViewModel,
    subject: String,
    onSubject: (String) -> Unit,
    chapter: String,
    onChapter: (String) -> Unit,
) {
    val lectures = vm.study.lectures
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (listOf("Physics", "Chemistry", "Biology") + lectures.map { it.subject }).distinct().forEach { name ->
            VeyraChip(name, { onSubject(name) }, selected = subject == name)
        }
    }
    SearchField(subject, onSubject, "Subject", Modifier.fillMaxWidth())
    val chapters = lectures.filter { it.subject == subject && it.chapter.isNotEmpty() }.map { it.chapter }.distinct()
    if (chapters.isNotEmpty()) {
        ChipRow {
            chapters.sortedWith { a, b -> StudyLogic.natural(a, b) }.forEach { name ->
                VeyraChip(name, { onChapter(name) }, selected = chapter == name)
            }
        }
    }
    SearchField(chapter, onChapter, "Chapter, e.g. 3. Laws of Motion", Modifier.fillMaxWidth())
}
