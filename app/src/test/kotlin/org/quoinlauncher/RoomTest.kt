package org.quoinlauncher

import org.junit.Assert.*
import org.junit.Test
import org.quoinlauncher.model.Grid
import org.quoinlauncher.model.Item

/** Icons moving aside to make room for a drop. */
class RoomTest {
    private fun row(vararg xs: Int) = xs.map { Item(x = it.toFloat(), y = 0f, title = "$it") }

    /** Applies the moves and checks that nothing overlaps or leaves the page. */
    private fun check(items: List<Item>, x: Float, y: Float, w: Float, h: Float, cols: Int, rows: Int, step: Float = 1f): Map<String, Pair<Float, Float>>? {
        val m = Grid.makeRoom(items, x, y, w, h, cols, rows, step) ?: return null
        val after = items.map { i -> m[i]?.let { i.copy(x = it.first, y = it.second) } ?: i } + Item(x = x, y = y, w = w, h = h, title = "new")
        for (a in after) assertTrue("${a.title} at ${a.x},${a.y}", Grid.isFree(after, a.x, a.y, a.w, a.h, cols, rows, a))
        return m.entries.associate { it.key.title to it.value }
    }

    @Test fun freeSpaceMovesNothing() = assertEquals(emptyMap<String, Any>(), check(row(0, 1), 2f, 0f, 1f, 1f, 4, 1))

    @Test fun oneIconStepsAside() = assertEquals(mapOf("1" to (2f to 0f)), check(row(0, 1), 1f, 0f, 1f, 1f, 4, 1))

    @Test fun iconsPushEachOtherAlong() =
        assertEquals(mapOf("1" to (2f to 0f), "2" to (3f to 0f)), check(row(0, 1, 2), 1f, 0f, 1f, 1f, 4, 1))

    @Test fun theShorterWayIsChosen() = assertEquals(mapOf("1" to (0f to 0f)), check(row(1, 2, 3), 1f, 0f, 1f, 1f, 5, 1))

    @Test fun aFullPageHasNoRoom() = assertNull(check(row(0, 1, 2, 3), 1f, 0f, 1f, 1f, 4, 1))

    @Test fun aWidgetClearsItsWholeArea() {
        val page = (0 until 4).flatMap { x -> (0 until 2).map { y -> Item(x = x.toFloat(), y = y.toFloat(), title = "$x$y") } }
        assertEquals(4, check(page, 0f, 0f, 2f, 2f, 4, 4)!!.size)
    }

    @Test fun iconsJumpWhenPushingWouldNotFit() {
        // The middle icon is walled in on every side, but there is a free corner.
        val page = (0 until 3).flatMap { x -> (0 until 3).map { y -> Item(x = x.toFloat(), y = y.toFloat(), title = "$x$y") } }.filter { it.title != "22" }
        assertEquals(mapOf("11" to (2f to 2f)), check(page, 1f, 1f, 1f, 1f, 3, 3))
    }

    @Test fun halfCells() { check(listOf(Item(x = .5f, y = 0f, w = 1.5f), Item(x = 2f, y = 0f)), 1f, 0f, 1f, 1f, 5, 2, .5f)!! }

    @Test fun offThePage() = assertNull(Grid.makeRoom(emptyList(), 3f, 0f, 2f, 1f, 4, 1))
}
