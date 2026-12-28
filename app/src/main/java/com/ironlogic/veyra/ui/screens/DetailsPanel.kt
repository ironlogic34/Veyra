package com.ironlogic.veyra.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.ui.window.Dialog
import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.VideoItem
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.Format
import com.ironlogic.veyra.util.Search
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private fun dateOf(seconds: Long): LocalDate? =
    if (seconds <= 0L) null else Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).toLocalDate()

private fun LocalDate.pretty(): String = format(DateTimeFormatter.ofPattern("d MMM yyyy"))

/**
 * Everything about one video, in the spirit of the part under a YouTube player: name, facts, tags
 * and description, with the same space turning into an editor for them.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoDetails(
    vm: VeyraViewModel,
    item: VideoItem,
    editing: Boolean,
    onEditing: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    scrolls: Boolean = true,
) {
    // The library copy is the fresh one after an edit.
    val video = vm.videos.firstOrNull { it.id == item.id } ?: item
    Column(
        modifier.then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (editing) {
            DetailsEditor(vm, video, onDone = { onEditing(false) })
        } else {
            val date = dateOf(video.dateAddedSec)
            val facts = buildList {
                if (video.durationMs > 0) add(Format.time(video.durationMs))
                if (video.sizeBytes > 0) add(Format.size(video.sizeBytes))
                if (date != null) add(date.pretty())
                add("${(vm.progressOf(video) * 100).roundToInt()}% watched")
            }
            Text(facts.joinToString("  ·  "), color = VeyraColors.TextSecondary, fontSize = 12.sp)
            Text(video.folder, color = VeyraColors.TextMuted, fontSize = 12.sp)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VeyraChip(if (video.shareable) "Shareable" else "Private", { onEditing(true) })
                video.tags.forEach { tag ->
                    VeyraChip("#$tag", {
                        vm.searchQuery = tag
                        vm.searchOpen = true
                    })
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VeyraChip("Edit", { onEditing(true) }, selected = true, icon = VIcon.Edit)
                VeyraChip(
                    label = vm.extracting?.let { "Saving audio $it%" } ?: "Save audio",
                    onClick = { vm.saveAudio(video) },
                    icon = VIcon.Music,
                )
                VeyraChip(
                    label = if (vm.isWatched(video)) "Mark not watched" else "Mark watched",
                    onClick = { vm.toggleWatched(video) },
                    icon = VIcon.Check,
                )
                VeyraChip("Tags", { vm.tagTarget = video }, icon = VIcon.Tag)
                if (video.uri.scheme != "http") {
                    if (!vm.study.isLecture(video.id) && vm.videos.any { it.id == video.id }) {
                        VeyraChip("Add to Study", { vm.studyAdd = setOf(video.id) }, icon = VIcon.Book)
                    }
                    VeyraChip("Delete file", { vm.askDelete(video) }, icon = VIcon.Delete)
                }
            }
            Text(
                text = vm.descriptionOf(video).ifBlank { "No description yet." },
                color = VeyraColors.TextPrimary,
                fontSize = 14.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsEditor(vm: VeyraViewModel, video: VideoItem, onDone: () -> Unit) {
    val context = LocalContext.current
    var name by remember(video.id) { mutableStateOf(video.title) }
    var date by remember(video.id) { mutableStateOf(dateOf(video.dateAddedSec)) }
    var dateChanged by remember(video.id) { mutableStateOf(false) }
    var shareable by remember(video.id) { mutableStateOf(video.shareable) }
    var tags by remember(video.id) { mutableStateOf(video.tags.joinToString(", ")) }
    var text by remember(video.id) { mutableStateOf(vm.descriptionOf(video)) }

    Field("Name", name, { name = it })
    FieldLabel("Date")
    VeyraChip(date?.pretty() ?: "Pick a date", {
        val start = date ?: LocalDate.now()
        DatePickerDialog(
            context,
            { _, year, month, day ->
                date = LocalDate.of(year, month + 1, day)
                dateChanged = true
            },
            start.year,
            start.monthValue - 1,
            start.dayOfMonth,
        ).show()
    })
    FieldLabel("Who can see it")
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VeyraChip("Shareable", { shareable = true }, selected = shareable)
        VeyraChip("Private", { shareable = false }, selected = !shareable)
    }
    Text(
        if (shareable) "Paired devices see it when its folder is shared." else "Never offered to other devices.",
        color = VeyraColors.TextMuted,
        fontSize = 11.sp,
    )
    Field("Tags (separate with commas)", tags, { tags = it })
    Field("Description", text, { text = it }, lines = 3)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        VeyraChip("Save", {
            val seconds = date?.takeIf { dateChanged }
                ?.atTime(12, 0)?.atZone(ZoneId.systemDefault())?.toEpochSecond()
            vm.saveDetails(video, name, seconds, shareable, Search.parseTags(tags), text)
            onDone()
        }, selected = true, icon = VIcon.Check)
        VeyraChip("Cancel", onDone, icon = VIcon.Close)
    }
}

@Composable
internal fun FieldLabel(text: String) {
    Text(text, color = VeyraColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
}

/** A labelled text box. [lines] above 1 makes it a multi-line box. */
@Composable
internal fun Field(label: String, value: String, onChange: (String) -> Unit, lines: Int = 1) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FieldLabel(label)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = lines == 1,
            minLines = lines,
            textStyle = TextStyle(color = VeyraColors.TextPrimary, fontSize = 14.sp),
            cursorBrush = SolidColor(VeyraColors.Violet),
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.07f), RoundedCornerShape(12.dp))
                .padding(12.dp),
        )
    }
}

/** Quick tagging: tap a tag to take it off, tap a known one to put it on, or type a new one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagsDialog(vm: VeyraViewModel) {
    val item = vm.tagTarget ?: return
    var typed by remember(item.id) { mutableStateOf("") }
    fun has(tag: String) = item.tags.any { it.equals(tag, ignoreCase = true) }
    fun addTyped() {
        val new = Search.parseTags(typed).filterNot { has(it) }
        if (new.isNotEmpty()) vm.setTags(item, item.tags + new)
        typed = ""
    }
    Dialog(onDismissRequest = { vm.tagTarget = null }) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(VeyraColors.BgRaised, RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Tags", color = VeyraColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(item.title, color = VeyraColors.TextMuted, fontSize = 12.sp, maxLines = 1)
            if (item.tags.isEmpty()) Text("No tags yet.", color = VeyraColors.TextSecondary, fontSize = 13.sp)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item.tags.forEach { tag ->
                    VeyraChip("#$tag", { vm.setTags(item, item.tags - tag) }, selected = true, icon = VIcon.Close)
                }
            }
            val others = vm.allTags.filterNot { has(it) }
            if (others.isNotEmpty()) {
                FieldLabel("Used before")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    others.forEach { tag ->
                        VeyraChip("#$tag", { vm.setTags(item, item.tags + tag) }, icon = VIcon.Add)
                    }
                }
            }
            Field("New tag", typed, { typed = it })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraChip("Add", { addTyped() }, selected = true, enabled = typed.isNotBlank())
                VeyraChip("Done", {
                    addTyped()
                    vm.tagTarget = null
                })
            }
        }
    }
}

/** Asked before deleting where Android does not ask on its own. */
@Composable
fun DeleteDialog(vm: VeyraViewModel) {
    val target = vm.deleteAsk ?: return
    Dialog(onDismissRequest = { vm.deleteAsk = null }) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(VeyraColors.BgRaised, RoundedCornerShape(24.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Delete this file?", color = VeyraColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(
                "\"${target.title}\" will be removed from your device. This cannot be undone.",
                color = VeyraColors.TextSecondary,
                fontSize = 13.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VeyraChip("Delete", { vm.confirmDelete() }, selected = true, icon = VIcon.Delete)
                VeyraChip("Cancel", { vm.deleteAsk = null })
            }
        }
    }
}
