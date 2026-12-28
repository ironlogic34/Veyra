package com.ironlogic.veyra.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironlogic.veyra.data.DayWatch
import com.ironlogic.veyra.ui.theme.VeyraColors
import java.time.format.TextStyle as DayTextStyle
import java.util.Locale

private fun curve(points: List<Offset>) = Path().apply {
    moveTo(points.first().x, points.first().y)
    for (i in 1 until points.size) {
        val prev = points[i - 1]
        val cur = points[i]
        val midX = (prev.x + cur.x) / 2f
        cubicTo(midX, prev.y, midX, cur.y, cur.x, cur.y)
    }
}

/** Smooth lines of minutes per day: watching (filled) and listening (the graph box). */
@Composable
fun WatchTimeChart(days: List<DayWatch>, modifier: Modifier = Modifier) {
    val minutes = days.map { it.watchedMs / 60_000f }
    val heard = days.map { it.listenedMs / 60_000f }
    val maxValue = maxOf(minutes.maxOrNull() ?: 0f, heard.maxOrNull() ?: 0f, 10f)

    Column(modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            val inset = 8.dp.toPx()
            val w = size.width - inset * 2
            val h = size.height

            // Grid lines.
            for (i in 0..3) {
                val y = h * i / 3f
                drawLine(
                    color = Color.White.copy(alpha = 0.07f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }
            if (minutes.size < 2) return@Canvas

            fun place(values: List<Float>) = values.mapIndexed { i, v ->
                Offset(
                    x = inset + w * i / (values.size - 1),
                    y = h - (v / maxValue) * h * 0.88f - h * 0.04f,
                )
            }

            val points = place(minutes)
            val line = curve(points)
            val fill = Path().apply {
                addPath(line)
                lineTo(points.last().x, h)
                lineTo(points.first().x, h)
                close()
            }
            drawPath(
                path = fill,
                brush = Brush.verticalGradient(
                    listOf(VeyraColors.Violet.copy(alpha = 0.35f), Color.Transparent),
                ),
            )
            drawPath(
                path = line,
                brush = VeyraColors.accentHorizontal(),
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            points.forEach { p ->
                drawCircle(Color.White, radius = 3.dp.toPx(), center = p)
            }
            val heardPoints = place(heard)
            drawPath(
                path = curve(heardPoints),
                color = VeyraColors.Pink,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            heardPoints.forEach { p ->
                drawCircle(VeyraColors.Pink, radius = 2.5.dp.toPx(), center = p)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            days.forEach { day ->
                Text(
                    text = day.date.dayOfWeek
                        .getDisplayName(DayTextStyle.SHORT, Locale.getDefault())
                        .take(3),
                    color = VeyraColors.TextMuted,
                    fontSize = 10.sp,
                )
            }
        }
    }
}
