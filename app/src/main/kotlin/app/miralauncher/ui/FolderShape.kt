package app.miralauncher.ui

import kotlin.math.ceil
import kotlin.math.sqrt

/** How the apps of a folder are arranged, in its window and in the small preview on its icon. */
object FolderShape {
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
