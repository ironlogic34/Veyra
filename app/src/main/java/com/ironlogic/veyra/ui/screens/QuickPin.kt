package com.ironlogic.veyra.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.PinDraft
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.ui.components.IconTap
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.Format
import kotlin.math.roundToInt

/**
 * The small floating box for pinning a moment: pick a label, type a line, save. It can be dragged
 * out of the way, and the picture stays visible behind it.
 */
@Composable
fun QuickPin(vm: VeyraViewModel) {
    val draft = vm.quickPin ?: return
    key(draft) { QuickPinBox(vm, draft) }
}

@Composable
private fun QuickPinBox(vm: VeyraViewModel, draft: PinDraft) {
    var label by remember { mutableStateOf(draft.pin.label) }
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var moved by remember { mutableStateOf(Offset.Zero) }
    BackHandler { vm.closeQuickPin() }

    Box(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .padding(12.dp),
        contentAlignment = Alignment.BottomEnd,
    ) {
        val shape = RoundedCornerShape(22.dp)
        Column(
            Modifier
                .offset { IntOffset(moved.x.roundToInt(), moved.y.roundToInt()) }
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .background(VeyraColors.BgRaised.copy(alpha = 0.96f), shape)
                .border(1.dp, VeyraColors.GlassBorder, shape)
                // Touches on the box never reach the video underneath.
                .pointerInput(Unit) { detectTapGestures { } }
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectDragGestures { change, amount ->
                            change.consume()
                            moved += amount
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Pin · ${Format.time(draft.pin.positionMs)}",
                    color = VeyraColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
                Spacer(Modifier.weight(1f))
                IconTap(VIcon.Close, { vm.closeQuickPin() }, size = 34.dp)
            }
            ChipRow {
                vm.study.labels.forEach { option ->
                    LabelChip(option, selected = label == option.id) {
                        label = if (label == option.id) "" else option.id
                    }
                }
                VeyraChip("Labels", { vm.labelsOpen = true }, icon = VIcon.Add)
            }
            NoteInput(name, { name = it.take(80) }, "Name (optional)", singleLine = true)
            NoteInput(text, { text = it.take(2000) }, "Note (optional)", singleLine = false)
            ChipRow {
                VeyraChip("Save", { vm.saveQuickPin(label, name, text) }, selected = true, icon = VIcon.Check)
                VeyraChip("Draw on frame", { vm.expandQuickPin(label, name, text) }, icon = VIcon.Edit)
            }
        }
    }
}

@Composable
private fun NoteInput(value: String, onChange: (String) -> Unit, hint: String, singleLine: Boolean) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .background(VeyraColors.Surface, shape)
            .border(1.dp, VeyraColors.GlassBorder, shape)
            .heightIn(min = if (singleLine) 44.dp else 76.dp, max = 140.dp)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        if (value.isEmpty()) Text(hint, color = VeyraColors.TextMuted, fontSize = 14.sp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = singleLine,
            textStyle = TextStyle(color = VeyraColors.TextPrimary, fontSize = 14.sp),
            cursorBrush = SolidColor(VeyraColors.Violet),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
