package com.ironlogic.veyra.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.PinDraft
import com.ironlogic.veyra.VeyraViewModel
import com.ironlogic.veyra.data.DrawStroke
import com.ironlogic.veyra.data.Pin
import com.ironlogic.veyra.ui.components.VIcon
import com.ironlogic.veyra.ui.components.VeyraChip
import com.ironlogic.veyra.ui.components.veyraTouch
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

private val PenColors = listOf(0xFFFF3B30, 0xFFFFD60A, 0xFF34C759, 0xFF0A84FF, 0xFFFFFFFF, 0xFF111111)
private val PenSizes = listOf("Fine" to 0.003f, "Medium" to 0.006f, "Thick" to 0.012f)

/** The saved frame of a pin, scaled down to about [edge] pixels. Null while loading or if none. */
@Composable
internal fun rememberPinImage(vm: VeyraViewModel, pin: Pin, edge: Int): ImageBitmap? {
    val image by produceState<ImageBitmap?>(null, pin.id, pin.image, edge, vm.study.imagesArrived) {
        val file = vm.study.imageFile(pin)
        value = if (file == null) null else withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= edge) sample *= 2
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?.asImageBitmap()
        }
    }
    return image
}

private fun DrawScope.drawStrokes(strokes: List<DrawStroke>) {
    strokes.forEach { stroke ->
        val points = stroke.points
        if (points.size < 2) return@forEach
        val width = stroke.width * size.width * (if (stroke.highlighter) 4f else 1f)
        val color = Color(stroke.color).copy(alpha = if (stroke.highlighter) 0.38f else 1f)
        val first = Offset(points[0] * size.width, points[1] * size.height)
        if (points.size < 4) {
            drawCircle(color, width / 2f, first)
            return@forEach
        }
        val path = Path().apply {
            moveTo(first.x, first.y)
            var i = 2
            while (i + 1 < points.size) {
                lineTo(points[i] * size.width, points[i + 1] * size.height)
                i += 2
            }
        }
        drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** A frame (or a blank board) with what was drawn on it. */
@Composable
internal fun PinPicture(image: ImageBitmap?, strokes: List<DrawStroke>, modifier: Modifier = Modifier) {
    Canvas(modifier.background(Color(0xFF15171F))) {
        if (image != null) drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
        drawStrokes(strokes)
    }
}

/** Name a moment, write a note and draw on its picture. Covers the whole screen while open. */
@Composable
fun PinEditor(vm: VeyraViewModel) {
    val draft = vm.pinDraft ?: return
    key(draft) { PinEditorBody(vm, draft) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PinEditorBody(vm: VeyraViewModel, draft: PinDraft) {
    val saved = rememberPinImage(vm, draft.pin, 1600)
    val fresh = remember(draft) { draft.frame?.asImageBitmap() }
    val image = fresh ?: saved
    var name by remember { mutableStateOf(draft.pin.name) }
    var label by remember { mutableStateOf(draft.pin.label) }
    var note by remember { mutableStateOf(draft.pin.note) }
    var strokes by remember { mutableStateOf(draft.pin.strokes) }
    var history by remember { mutableStateOf(emptyList<List<DrawStroke>>()) }
    var color by remember { mutableStateOf(PenColors.first()) }
    var width by remember { mutableFloatStateOf(PenSizes[1].second) }
    var highlighter by remember { mutableStateOf(false) }
    var eraser by remember { mutableStateOf(false) }
    // Once a stylus is used, fingers no longer draw, so a resting palm leaves no marks.
    var stylusSeen by remember { mutableStateOf(false) }
    val ratio = image?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: (16f / 9f)

    BackHandler { vm.closePin() }

    val board: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier, contentAlignment = Alignment.Center) {
            PinPicture(
                image,
                strokes,
                Modifier
                    .aspectRatio(ratio)
                    .clip(RoundedCornerShape(12.dp))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val stylus = down.type == PointerType.Stylus || down.type == PointerType.Eraser
                            if (stylus) stylusSeen = true else if (stylusSeen) return@awaitEachGesture
                            down.consume()
                            val erasing = eraser || down.type == PointerType.Eraser
                            val before = strokes
                            fun x(p: Offset) = (p.x / size.width).coerceIn(0f, 1f)
                            fun y(p: Offset) = (p.y / size.height).coerceIn(0f, 1f)
                            fun erase(at: Offset) {
                                val reach = size.width * 0.025f
                                strokes = strokes.filterNot { s ->
                                    s.points.chunked(2).any {
                                        hypot(it[0] * size.width - at.x, it[1] * size.height - at.y) < reach
                                    }
                                }
                            }
                            var line = DrawStroke(color, width, highlighter, listOf(x(down.position), y(down.position)))
                            if (erasing) erase(down.position) else strokes = before + line
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                change.consume()
                                if (erasing) {
                                    erase(change.position)
                                } else {
                                    line = line.copy(points = line.points + x(change.position) + y(change.position))
                                    strokes = before + line
                                }
                            }
                            if (strokes != before) history = (history + listOf(before)).takeLast(40)
                        }
                    },
            )
        }
    }

    val controls: @Composable () -> Unit = {
        Text(
            "Pin · ${Format.time(draft.pin.positionMs)}",
            color = VeyraColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PenColors.forEach { option ->
                val chosen = !eraser && option == color
                Box(
                    Modifier
                        .size(32.dp)
                        .veyraTouch(CircleShape) {
                            color = option
                            eraser = false
                        }
                        .background(Color(option), CircleShape)
                        .border(if (chosen) 3.dp else 1.dp, if (chosen) VeyraColors.Violet else Color.White.copy(alpha = 0.4f), CircleShape),
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PenSizes.forEach { (label, value) ->
                VeyraChip(label, { width = value }, selected = width == value)
            }
            VeyraChip("Highlighter", {
                highlighter = !highlighter
                eraser = false
            }, selected = highlighter && !eraser)
            VeyraChip("Eraser", { eraser = !eraser }, selected = eraser)
            VeyraChip("Undo", {
                history.lastOrNull()?.let {
                    strokes = it
                    history = history.dropLast(1)
                }
            }, icon = VIcon.Undo, enabled = history.isNotEmpty())
            VeyraChip("Clear", {
                history = history + listOf(strokes)
                strokes = emptyList()
            }, enabled = strokes.isNotEmpty())
        }
        ChipRow {
            vm.study.labels.forEach { option ->
                LabelChip(option, selected = label == option.id) {
                    label = if (label == option.id) "" else option.id
                }
            }
        }
        Field("Name", name, { name = it.take(80) })
        Field("Note", note, { note = it.take(2000) }, lines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VeyraChip("Save pin", { vm.finishPin(name, note, strokes, label) }, selected = true, icon = VIcon.Check)
            VeyraChip("Cancel", { vm.closePin() }, icon = VIcon.Close)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xF70A0B10))
            .pointerInput(Unit) { detectTapGestures { } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(12.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val tallest = maxHeight * 0.55f
            if (maxWidth > maxHeight) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    board(Modifier.weight(1f).fillMaxHeight())
                    Column(
                        Modifier.width(290.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) { controls() }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    board(Modifier.fillMaxWidth().heightIn(max = tallest))
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) { controls() }
                }
            }
        }
    }
}
