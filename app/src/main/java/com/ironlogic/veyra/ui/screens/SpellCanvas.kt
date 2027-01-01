package com.ironlogic.veyra.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.ui.theme.VeyraColors
import com.ironlogic.veyra.util.Spell
import com.ironlogic.veyra.util.SpellPoint
import com.ironlogic.veyra.util.SpellReader

/** Draw a shape with one finger; a tap closes. */
@Composable
internal fun SpellCanvas(onSpell: (Spell) -> Unit, onClose: () -> Unit) {
    val trail = remember { mutableStateListOf<Offset>() }
    var missed by remember { mutableStateOf(false) }
    val latestSpell by rememberUpdatedState(onSpell)
    val latestClose by rememberUpdatedState(onClose)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .pointerInput(Unit) { detectTapGestures { latestClose() } }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = {
                        trail.clear()
                        trail.add(it)
                        missed = false
                    },
                    onDragEnd = {
                        val spell = SpellReader.read(trail.map { SpellPoint(it.x, it.y) }, 48.dp.toPx())
                        trail.clear()
                        if (spell != null) latestSpell(spell) else missed = true
                    },
                    onDragCancel = { trail.clear() },
                    onDrag = { change, _ ->
                        change.consume()
                        trail.add(change.position)
                    },
                )
            },
    ) {
        Column(Modifier.align(Alignment.TopCenter).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (missed) "Not a spell. Try again" else "Draw a spell. Tap to close", color = Color.White, fontSize = 15.sp)
            Text(
                Spell.entries.joinToString("   ") { "${it.glyph} ${it.label}" },
                color = VeyraColors.TextSecondary,
                fontSize = 11.sp,
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            for (i in 1 until trail.size) {
                drawLine(VeyraColors.Violet, trail[i - 1], trail[i], 7.dp.toPx(), StrokeCap.Round)
                drawLine(Color.White, trail[i - 1], trail[i], 2.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}
