package com.ironlogic.veyra.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class ExtrasTests {
    private fun file(key: String, folder: String) = GalaxyFile(key, key, folder, false)

    @Test
    fun galaxyPlacesEveryFileWithoutOverlappingFolders() {
        val files = (0 until 300).map { file("f$it", listOf("A", "A/x", "A/y", "B", "C/d/e", "Root")[it % 6]) }
        val galaxy = GalaxyLayout.build(files)
        assertEquals(300, galaxy.stars.size)
        val siblings = galaxy.clusters.filter { it.depth > 0 }.groupBy { it.parentX to it.parentY }
        siblings.values.forEach { group ->
            for (i in group.indices) for (j in i + 1 until group.size) {
                val a = group[i]
                val b = group[j]
                assertTrue(hypot(a.x - b.x, a.y - b.y) >= a.radius + b.radius - 0.5f)
            }
        }
    }

    @Test
    fun emptyGalaxyStillHasACentre() {
        assertEquals(1, GalaxyLayout.build(emptyList()).clusters.size)
    }

    private fun path(vararg xy: Float): List<SpellPoint> = (0 until xy.size / 2 - 1).flatMap { s ->
        (0..10).map { k ->
            val t = k / 10f
            SpellPoint(
                xy[s * 2] + (xy[s * 2 + 2] - xy[s * 2]) * t,
                xy[s * 2 + 1] + (xy[s * 2 + 3] - xy[s * 2 + 1]) * t,
            )
        }
    }

    @Test
    fun spellsAreRecognised() {
        assertEquals(Spell.Next, SpellReader.read(path(10f, 10f, 100f, 100f, 12f, 190f)))
        assertEquals(Spell.Previous, SpellReader.read(path(100f, 10f, 10f, 100f, 100f, 190f)))
        assertEquals(Spell.Ghost, SpellReader.read(path(0f, 0f, 100f, 0f, 0f, 100f, 100f, 100f)))
        assertEquals(Spell.Lock, SpellReader.read(path(0f, 0f, 0f, 140f, 100f, 140f)))
        val circle = (0..40).map { SpellPoint(200 + 90 * cos(it * 0.157f), 200 + 90 * sin(it * 0.157f)) }
        assertEquals(Spell.Screenshot, SpellReader.read(circle))
    }

    @Test
    fun aStraightLineOrATinyScribbleIsNoSpell() {
        assertNull(SpellReader.read(path(0f, 0f, 200f, 0f)))
        assertNull(SpellReader.read(path(0f, 0f, 5f, 5f, 0f, 10f), minSize = 50f))
    }

    @Test
    fun onlyTheSecretKnockOpens() {
        assertTrue(Rhythm.matches(listOf(0L, 160L, 320L, 1320L, 1480L)))
        assertFalse(Rhythm.matches(listOf(0L, 160L, 320L, 1320L)))
        assertFalse(Rhythm.matches(listOf(0L, 200L, 400L, 600L, 800L)))
        assertFalse(Rhythm.matches(listOf(0L, 200L, 1200L)))
    }

    @Test
    fun onlyReplayedPartsGlow() {
        val counts = IntArray(Heat.BUCKETS)
        counts[3] = 1
        assertEquals(0f, Heat.strengths(counts)[3], 0f)
        counts[5] = 4
        assertEquals(1f, Heat.strengths(counts)[5], 0.001f)
        assertEquals(0f, Heat.strengths(counts)[3], 0f)
        assertEquals(4, Heat.decode(Heat.encode(counts))[5])
        assertEquals(99, Heat.bucket(1000L, 1000L))
        assertEquals(-1, Heat.bucket(5L, 0L))
    }
}
