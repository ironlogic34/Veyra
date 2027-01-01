package com.ironlogic.veyra.util

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** One file to place in the galaxy. [key] is unique; [folder] is a path such as "Movies/Anime". */
data class GalaxyFile(val key: String, val title: String, val folder: String, val audio: Boolean)

/** [cluster] is the index of the system the star circles. */
data class GalaxyStar(val file: GalaxyFile, val x: Float, val y: Float, val cluster: Int = 0)

/** A folder: its centre, the radius of everything inside it, and where its parent sits. */
data class GalaxyCluster(
    val path: String,
    val x: Float,
    val y: Float,
    val radius: Float,
    val parentX: Float,
    val parentY: Float,
    val depth: Int,
    /** Index of the system this one circles; -1 for the centre. A parent always comes first. */
    val parent: Int = -1,
)

data class Galaxy(val stars: List<GalaxyStar>, val clusters: List<GalaxyCluster>, val radius: Float)

/**
 * Lays a library out as a galaxy: a folder's own files spiral around its centre and its sub-folders
 * orbit outside them, far enough apart that no two systems overlap. Pure, so it can be tested.
 */
object GalaxyLayout {
    const val SPACING = 26f
    private const val GAP = 34f
    private const val GOLDEN = 2.39996323f

    private class Node(val path: String) {
        val files = ArrayList<GalaxyFile>()
        val children = LinkedHashMap<String, Node>()
        var radius = 0f
        var orbit = 0f
    }

    fun build(files: List<GalaxyFile>): Galaxy {
        val root = Node("")
        files.sortedWith(compareBy({ it.folder.lowercase() }, { it.title.lowercase() })).forEach { file ->
            var node = root
            var path = ""
            file.folder.split('/').filter { it.isNotEmpty() }.forEach { part ->
                path = if (path.isEmpty()) part else "$path/$part"
                node = node.children.getOrPut(part) { Node(path) }
            }
            node.files.add(file)
        }
        measure(root)
        val stars = ArrayList<GalaxyStar>()
        val clusters = ArrayList<GalaxyCluster>()
        place(root, 0f, 0f, 0f, 0f, 0, -1, stars, clusters)
        return Galaxy(stars, clusters, root.radius)
    }

    private fun coreRadius(count: Int): Float = SPACING * (sqrt(count.toFloat()) + 1f)

    private fun measure(node: Node) {
        node.children.values.forEach { measure(it) }
        val core = coreRadius(node.files.size)
        val kids = node.children.values.toList()
        if (kids.isEmpty()) {
            node.radius = core
            return
        }
        val biggest = kids.maxOf { it.radius }
        var orbit = core + biggest + GAP
        // Grow the orbit until the systems on it have room side by side.
        if (kids.size > 1) {
            while (angleNeeded(kids, orbit) > 2 * PI) orbit *= 1.08f
        }
        node.orbit = orbit
        node.radius = orbit + biggest
    }

    private fun halfAngle(child: Node, orbit: Float): Double =
        asin(((child.radius + GAP / 2f) / orbit).toDouble().coerceAtMost(1.0))

    private fun angleNeeded(kids: List<Node>, orbit: Float): Double = kids.sumOf { 2 * halfAngle(it, orbit) }

    private fun place(
        node: Node,
        x: Float,
        y: Float,
        parentX: Float,
        parentY: Float,
        depth: Int,
        parent: Int,
        stars: MutableList<GalaxyStar>,
        clusters: MutableList<GalaxyCluster>,
    ) {
        val index = clusters.size
        clusters.add(GalaxyCluster(node.path, x, y, node.radius, parentX, parentY, depth, parent))
        node.files.forEachIndexed { i, file ->
            // A sunflower spiral keeps neighbours evenly apart.
            val r = SPACING * sqrt(i + 1f)
            val a = i * GOLDEN
            stars.add(GalaxyStar(file, x + r * cos(a), y + r * sin(a), index))
        }
        val kids = node.children.values.toList()
        if (kids.isEmpty()) return
        val spare = max(0.0, 2 * PI - angleNeeded(kids, node.orbit)) / kids.size
        var angle = -PI / 2
        kids.forEach { child ->
            val half = halfAngle(child, node.orbit)
            angle += half
            place(
                child,
                x + (node.orbit * cos(angle)).toFloat(),
                y + (node.orbit * sin(angle)).toFloat(),
                x, y, depth + 1, index, stars, clusters,
            )
            angle += half + spare
        }
    }
}
