package app.miralauncher.ui

import kotlin.math.ceil
import kotlin.math.sqrt

/** How the apps of a folder are arranged, in its window and in the small preview on its icon. */
object FolderShape {
    /** How many icons a preview style shows. */
    fun room(preview: String) = when (preview) { "GRID" -> 4; "RADIAL_5" -> 5; "LINE", "STACK", "FAN" -> 3; "FIRST" -> 1; "NONE" -> 0; else -> 9 }

    /** The [n] items to show: folders only where apps leave room. Those chosen stay in the order they have in the folder. */
    fun <T> pick(items: List<T>, n: Int, isFolder: (T) -> Boolean): List<T> {
        val chosen = items.indices.sortedBy { isFolder(items[it]) }.take(n)
        return chosen.sorted().map { items[it] }
    }

    /** Columns of the smallest square that holds [n] items. */
    fun side(n: Int) = ceil(sqrt(n.toDouble())).toInt()

    /** The outer cells of that square, clockwise from the top left. Number 4 is the middle one from seven items on, and left out. */
    fun ring(n: Int): List<Int> = when {
        n <= 3 -> List(n) { it }
        n == 4 -> listOf(0, 1, 3, 2)
        n <= 6 -> listOf(0, 1, 2, 5, 4, 3).filter { it < n }
        else -> listOf(0, 1, 2, 5, 8, 7, 6, 3).filter { it < n }
    }
}
