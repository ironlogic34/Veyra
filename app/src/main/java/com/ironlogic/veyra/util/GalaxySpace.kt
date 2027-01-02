package com.ironlogic.veyra.util

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Turns the flat galaxy layout into a moving one in three dimensions: folders circle their parent,
 * files circle their folder (inner ones faster), each system on its own slightly tilted plane.
 * Positions are written as x, y, z triples; y points down. Pure, so it can be tested.
 */
class GalaxyMotion(private val galaxy: Galaxy) {
    val clusterAt = FloatArray(galaxy.clusters.size * 3)
    val starAt = FloatArray(galaxy.stars.size * 3)

    private val tilt = FloatArray(galaxy.clusters.size) { i ->
        val seed = galaxy.clusters[i].path.hashCode()
        // The centre stays almost level, the other systems lean either way.
        val lean = (Math.floorMod(seed, 1000) / 1000f - 0.5f) * 0.9f
        if (galaxy.clusters[i].depth == 0) lean * 0.15f else lean
    }

    fun update(time: Float) {
        galaxy.clusters.forEachIndexed { i, c ->
            if (c.parent < 0) {
                clusterAt[i * 3] = c.x
                clusterAt[i * 3 + 1] = 0f
                clusterAt[i * 3 + 2] = c.y
                return@forEachIndexed
            }
            // Brothers share one speed, so they never run into each other.
            orbit(
                clusterAt, i, clusterAt, c.parent,
                c.x - c.parentX, c.y - c.parentY,
                time * 0.07f * c.depth.coerceAtMost(3), tilt[c.parent] * 0.5f,
            )
        }
        galaxy.stars.forEachIndexed { i, star ->
            val home = galaxy.clusters[star.cluster]
            val dx = star.x - home.x
            val dz = star.y - home.y
            val speed = 0.32f / sqrt(1f + sqrt(dx * dx + dz * dz) / GalaxyLayout.SPACING)
            orbit(starAt, i, clusterAt, star.cluster, dx, dz, time * speed, tilt[star.cluster])
        }
    }

    private fun orbit(
        out: FloatArray, i: Int, centres: FloatArray, centre: Int,
        dx: Float, dz: Float, angle: Float, lean: Float,
    ) {
        val c = cos(angle)
        val s = sin(angle)
        val x = dx * c - dz * s
        val z = dx * s + dz * c
        out[i * 3] = centres[centre * 3] + x
        out[i * 3 + 1] = centres[centre * 3 + 1] + z * sin(lean)
        out[i * 3 + 2] = centres[centre * 3 + 2] + z * cos(lean)
    }
}

/**
 * A camera that circles a point: [yaw] turns around it, [pitch] looks down on it and [distance] is
 * how far away it sits.
 */
class GalaxyCamera {
    var yaw = 0.6f
    var pitch = 0.62f
    var distance = 1000f
    var x = 0f
    var y = 0f
    var z = 0f

    /** Slides the point being looked at, [right] and [up] as seen on screen, in world units. */
    fun move(right: Float, up: Float) {
        val cy = cos(yaw)
        val sy = sin(yaw)
        val cp = cos(pitch)
        val sp = sin(pitch)
        x += cy * right + sy * sp * up
        y += -cp * up
        z += -sy * right + cy * sp * up
    }

    /**
     * Moves closer by [factor] (below 1 = away), keeping whatever is under the fingers under the
     * fingers. [sx] and [sy] are where they are, in pixels from the middle of the screen.
     */
    fun zoomAbout(factor: Float, sx: Float, sy: Float, focal: Float, nearest: Float, farthest: Float) {
        val next = (distance / factor).coerceIn(nearest, farthest)
        val shift = (distance - next) / focal
        move(sx * shift, -sy * shift)
        distance = next
    }

    /** Drags the scene along with two fingers that moved by ([px], [py]) pixels. */
    fun drag(px: Float, py: Float, focal: Float) = move(-px * distance / focal, py * distance / focal)

    /**
     * Where a point lands on screen. Writes screen x, screen y and the size of one world unit there
     * into [out] and returns false when the point is behind the camera. [focal] is the lens length
     * in pixels and ([midX], [midY]) the middle of the screen.
     */
    fun project(px: Float, py: Float, pz: Float, focal: Float, midX: Float, midY: Float, out: FloatArray): Boolean {
        val dx = px - x
        val dy = py - y
        val dz = pz - z
        val cy = cos(yaw)
        val sy = sin(yaw)
        val rx = dx * cy - dz * sy
        val rz = dx * sy + dz * cy
        val cp = cos(pitch)
        val sp = sin(pitch)
        // Looking down: what is further away rises towards the top of the screen.
        val up = rz * sp - dy * cp
        val depth = rz * cp + dy * sp + distance
        if (depth < abs(distance) * 0.05f + 1f) return false
        val scale = focal / depth
        out[0] = midX + rx * scale
        out[1] = midY - up * scale
        out[2] = scale
        return true
    }
}
