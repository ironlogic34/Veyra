package com.ironlogic.veyra.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class GalaxySpaceTests {
    private val files = (0 until 120).map {
        val folder = listOf("A", "A/x", "B", "C", "")[it % 5]
        GalaxyFile("f$it", "f$it", folder, false)
    }

    private fun gap(a: FloatArray, i: Int, b: FloatArray, j: Int): Float {
        val x = a[i * 3] - b[j * 3]
        val y = a[i * 3 + 1] - b[j * 3 + 1]
        val z = a[i * 3 + 2] - b[j * 3 + 2]
        return sqrt(x * x + y * y + z * z)
    }

    @Test
    fun parentsComeBeforeTheirChildren() {
        val galaxy = GalaxyLayout.build(files)
        galaxy.clusters.forEachIndexed { i, c -> assertTrue(c.parent < i) }
        galaxy.stars.forEach { assertEquals(it.file.folder, galaxy.clusters[it.cluster].path) }
    }

    @Test
    fun starsMoveButKeepTheirDistanceFromTheirSystem() {
        val galaxy = GalaxyLayout.build(files)
        val motion = GalaxyMotion(galaxy)
        motion.update(0f)
        val before = motion.starAt.copyOf()
        val radii = galaxy.stars.indices.map { gap(motion.starAt, it, motion.clusterAt, galaxy.stars[it].cluster) }
        motion.update(20f)
        galaxy.stars.forEachIndexed { i, star ->
            assertEquals(radii[i], gap(motion.starAt, i, motion.clusterAt, star.cluster), 0.5f)
        }
        assertTrue(galaxy.stars.indices.any { gap(motion.starAt, it, before, it) > 5f })
    }

    @Test
    fun cameraPutsItsTargetInTheMiddleAndShrinksFarThings() {
        val camera = GalaxyCamera()
        camera.yaw = 0f
        camera.pitch = 0f
        camera.distance = 500f
        val out = FloatArray(3)
        assertTrue(camera.project(0f, 0f, 0f, 1000f, 400f, 300f, out))
        assertEquals(400f, out[0], 0.01f)
        assertEquals(300f, out[1], 0.01f)
        assertEquals(2f, out[2], 0.001f)
        camera.project(0f, 0f, 500f, 1000f, 400f, 300f, out)
        assertEquals(1f, out[2], 0.001f)
        assertFalse(camera.project(0f, 0f, -600f, 1000f, 400f, 300f, out))
    }

    @Test
    fun zoomingKeepsWhatIsUnderTheFingersInPlace() {
        val camera = GalaxyCamera()
        camera.distance = 800f
        val out = FloatArray(3)
        // A point level with the target, as seen 120 px right and 80 px above the middle.
        camera.move(120f * 800f / 1000f, 80f * 800f / 1000f)
        val px = camera.x
        val py = camera.y
        val pz = camera.z
        camera.x = 0f
        camera.y = 0f
        camera.z = 0f
        camera.project(px, py, pz, 1000f, 400f, 300f, out)
        assertEquals(520f, out[0], 0.1f)
        assertEquals(220f, out[1], 0.1f)
        camera.zoomAbout(2f, 120f, -80f, 1000f, 10f, 5000f)
        assertEquals(400f, camera.distance, 0.01f)
        camera.project(px, py, pz, 1000f, 400f, 300f, out)
        assertEquals(520f, out[0], 0.1f)
        assertEquals(220f, out[1], 0.1f)
    }

    @Test
    fun draggingMovesTheSceneWithTheFingersAndZoomStopsAtItsLimits() {
        val camera = GalaxyCamera()
        camera.distance = 500f
        val out = FloatArray(3)
        camera.drag(50f, 30f, 1000f)
        camera.project(0f, 0f, 0f, 1000f, 400f, 300f, out)
        assertEquals(450f, out[0], 0.1f)
        assertEquals(330f, out[1], 0.1f)
        camera.zoomAbout(100f, 0f, 0f, 1000f, 200f, 900f)
        assertEquals(200f, camera.distance, 0.01f)
        camera.zoomAbout(0.001f, 0f, 0f, 1000f, 200f, 900f)
        assertEquals(900f, camera.distance, 0.01f)
    }

    @Test
    fun lookingDownRaisesWhatIsFurtherAway() {
        val camera = GalaxyCamera()
        camera.yaw = 0f
        camera.pitch = 0.6f
        camera.distance = 500f
        val out = FloatArray(3)
        camera.project(0f, 0f, 100f, 1000f, 400f, 300f, out)
        assertTrue(out[1] < 300f)
        camera.project(0f, 100f, 0f, 1000f, 400f, 300f, out)
        assertTrue(out[1] > 300f)
    }
}
