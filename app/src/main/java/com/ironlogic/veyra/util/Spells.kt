package com.ironlogic.veyra.util

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

data class SpellPoint(val x: Float, val y: Float)

/** A shape you can draw over the video, and what it does. */
enum class Spell(val glyph: String, val label: String) {
    Pin("P", "Pin this moment"),
    Screenshot("O", "Screenshot"),
    Next(">", "Next video"),
    Previous("<", "Previous video"),
    Ghost("Z", "Ghost mode"),
    Lock("L", "Lock controls"),
}

/** Recognises one-stroke shapes by comparing them with templates. Pure, so it can be tested. */
object SpellReader {
    private const val POINTS = 48
    private const val LIMIT = 0.13f

    private fun p(x: Float, y: Float) = SpellPoint(x, y)

    private fun circle(clockwise: Boolean, from: Double): List<SpellPoint> = (0..32).map {
        val a = from + (if (clockwise) 1 else -1) * it * 2 * PI / 32
        p(cos(a).toFloat(), sin(a).toFloat())
    }

    private val templates: List<Pair<Spell, List<SpellPoint>>> = buildList {
        add(Spell.Next to listOf(p(0f, 0f), p(1f, 1f), p(0f, 2f)))
        add(Spell.Previous to listOf(p(1f, 0f), p(0f, 1f), p(1f, 2f)))
        add(Spell.Ghost to listOf(p(0f, 0f), p(2f, 0f), p(0f, 2f), p(2f, 2f)))
        add(Spell.Lock to listOf(p(0f, 0f), p(0f, 2f), p(1.4f, 2f)))
        // A circle may be started anywhere and drawn either way round.
        for (start in 0 until 4) {
            add(Spell.Screenshot to circle(true, start * PI / 2))
            add(Spell.Screenshot to circle(false, start * PI / 2))
        }
        // P: up the stem, then the bowl.
        add(
            Spell.Pin to listOf(
                p(0f, 2f), p(0f, 0f), p(0.7f, 0f), p(1f, 0.25f), p(1.05f, 0.5f),
                p(1f, 0.75f), p(0.7f, 1f), p(0f, 1f),
            ),
        )
        // P: down the stem first, back up, then the bowl.
        add(
            Spell.Pin to listOf(
                p(0f, 0f), p(0f, 2f), p(0f, 0f), p(0.7f, 0f), p(1f, 0.25f), p(1.05f, 0.5f),
                p(1f, 0.75f), p(0.7f, 1f), p(0f, 1f),
            ),
        )
    }.map { (spell, line) -> spell to normalise(line) }

    /** The spell the stroke looks like, or null when it is too small or like none of them. */
    fun read(stroke: List<SpellPoint>, minSize: Float = 0f): Spell? {
        if (stroke.size < 3) return null
        val width = stroke.maxOf { it.x } - stroke.minOf { it.x }
        val height = stroke.maxOf { it.y } - stroke.minOf { it.y }
        if (max(width, height) <= minSize) return null
        val drawn = normalise(stroke)
        var best: Spell? = null
        var score = LIMIT
        templates.forEach { (spell, template) ->
            var total = 0f
            for (i in 0 until POINTS) total += hypot(drawn[i].x - template[i].x, drawn[i].y - template[i].y)
            if (total / POINTS < score) {
                score = total / POINTS
                best = spell
            }
        }
        return best
    }

    /** Evenly spaced points, centred, with the longer side one unit long. */
    private fun normalise(line: List<SpellPoint>): List<SpellPoint> {
        val lengths = FloatArray(line.size)
        for (i in 1 until line.size) {
            lengths[i] = lengths[i - 1] + hypot(line[i].x - line[i - 1].x, line[i].y - line[i - 1].y)
        }
        val total = lengths.last()
        var segment = 1
        val even = (0 until POINTS).map { i ->
            val at = total * i / (POINTS - 1)
            while (segment < line.size - 1 && lengths[segment] < at) segment++
            val span = lengths[segment] - lengths[segment - 1]
            val t = if (span <= 0f) 0f else ((at - lengths[segment - 1]) / span).coerceIn(0f, 1f)
            val a = line[segment - 1]
            val b = line[segment]
            SpellPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        }
        val minX = even.minOf { it.x }
        val maxX = even.maxOf { it.x }
        val minY = even.minOf { it.y }
        val maxY = even.maxOf { it.y }
        val scale = max(maxX - minX, maxY - minY).takeIf { it > 0f } ?: 1f
        val midX = (minX + maxX) / 2f
        val midY = (minY + maxY) / 2f
        return even.map { SpellPoint((it.x - midX) / scale, (it.y - midY) / scale) }
    }
}
