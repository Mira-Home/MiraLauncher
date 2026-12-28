package app.miralauncher.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** How the apps of a folder are arranged, in its window and in the small preview on its icon. */
object FolderShape {
    /** How many icons a preview style shows. */
    fun room(preview: String) = when (preview) { "GRID" -> 4; "RADIAL_5" -> 5; "LINE", "STACK", "FAN" -> 3; "FIRST" -> 1; "NONE" -> 0; else -> 9 }

    /**
     * The [n] items to show, those with the lowest [rank] first. If there are more, the preview is the top left corner of the open folder,
     * which has [cols] columns, so that every icon is where it will be. Only what that corner leaves free is filled with others.
     */
    fun <T> pick(items: List<T>, n: Int, cols: Int, rank: (T) -> Int): List<T> {
        if (items.size <= n) return items
        val side = if (n == 4) 2 else 3
        fun beyond(i: Int) = i % cols >= side || i / cols >= side
        val chosen = items.indices.sortedWith(compareBy({ rank(items[it]) }, ::beyond)).take(n)
        return chosen.sortedWith(compareBy(::beyond, { it })).map { items[it] }
    }

    /** Columns that a folder with [n] items opens with, if there may be [most]. */
    fun columns(n: Int, most: Int) = minOf(most, maxOf(side(n), 2))

    /** Columns of the smallest square that holds [n] items. */
    fun side(n: Int) = ceil(sqrt(n.toDouble())).toInt()

    /** The outer cells of that square, clockwise from the top left. Number 4 is the middle one from seven items on, and left out. */
    fun ring(n: Int): List<Int> = when {
        n <= 3 -> List(n) { it }
        n == 4 -> listOf(0, 1, 3, 2)
        n <= 6 -> listOf(0, 1, 2, 5, 4, 3).filter { it < n }
        else -> listOf(0, 1, 2, 5, 8, 7, 6, 3).filter { it < n }
    }

    /** The middle of an icon in a preview and its size, as parts of the folder's width. */
    class Spot(val x: Float, val y: Float, val size: Float)

    private val known = java.util.concurrent.ConcurrentHashMap<Triple<String, Int, Boolean>, List<Spot>>()

    /** Places for [n] icons in a grid or a ring, as large as they can be without touching each other or the edge of a round folder. [square] ones take up more room, and in a ring the edge may round off a corner of theirs. */
    fun spots(preview: String, n: Int, square: Boolean): List<Spot> = known.getOrPut(Triple(preview, n, square)) {
        if (n <= 1) return@getOrPut List(n) { Spot(.5f, .5f, .6f) }
        val grid = preview == "GRID_9" || preview == "GRID" && n > 3; val gap = if (square && !grid) GAP / 2 else GAP
        val at = if (grid) (if (n > 4) 3 else 2).let { c -> List(n) { (it % c - (c - 1) / 2.0) to (it / c - (c - 1) / 2.0) } }
        else {
            // The icons keep the places they have in the open folder, bent into a ring: clockwise from the top left. From seven on, the middle one stays in the middle.
            val ring = ring(n); val first = when { n == 2 -> -PI; n > 4 -> -PI / 2 - 2 * PI / ring.size; else -> -PI / 2 }
            List(n) { i -> val k = ring.indexOf(i); if (k < 0) 0.0 to 0.0 else (first + k * 2 * PI / ring.size).let { cos(it) to sin(it) } }
        }
        val pairs = at.indices.flatMap { i -> (0 until i).map { at[i] to at[it] } }.minOf { (a, b) -> (a.first - b.first to a.second - b.second).let { (x, y) -> if (square) maxOf(abs(x), abs(y)) else hypot(x, y) } }
        /** Half an icon's width if all are [far] times as far apart. */
        fun half(far: Double) = minOf((pairs * far - gap) / 2, at.minOf { (x, y) -> reach(abs(x) * far, abs(y) * far, square && grid) })
        val far = (100..500).map { it / 1000.0 }.maxBy(::half); val size = (half(far) / WITHIN).toFloat()
        at.map { (x, y) -> Spot((.5 + x * far).toFloat(), (.5 + y * far).toFloat(), size) }
    }

    /** How far an icon at this distance from the middle can reach to each side until it meets the edge. */
    private fun reach(x: Double, y: Double, square: Boolean): Double {
        val r = WITHIN - EDGE; val middle = hypot(x, y)
        if (!square) return r - middle
        val corner = (x + y) * (x + y) - 2 * (middle * middle - r * r)
        return if (corner < 0 || x > r || y > r) 0.0 else minOf((sqrt(corner) - x - y) / (2 * CORNER), sqrt(r * r - y * y) - x, sqrt(r * r - x * x) - y)
    }

    /** From the middle of an icon or a folder to its edge: around it is a small margin. */
    private const val WITHIN = .5 - app.miralauncher.icons.Icons.MARGIN
    private const val EDGE = .01
    private const val GAP = .02
    /** Where a rounded corner ends, as a part of the way to where a sharp one would. */
    private const val CORNER = .88
}
