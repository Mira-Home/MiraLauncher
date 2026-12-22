package org.quoinlauncher

import org.junit.Assert.*
import org.junit.Test
import org.quoinlauncher.model.Grid
import org.quoinlauncher.model.Item
import org.quoinlauncher.ui.Calculator
import org.quoinlauncher.ui.Match

class SearchTest {
    @Test fun sums() {
        fun v(s: String) = Calculator.eval(s)?.let(Calculator::format)
        assertEquals("14", v("2+3*4")); assertEquals("20", v("(2+3)*4")); assertEquals("-4", v("-2^2")); assertEquals("0.3", v("0.1+0.2"))
        assertEquals("5", v("50*10%")); assertEquals("512", v("2^3^2")); assertEquals("2", v("4÷2="))
        for (s in listOf("7", "2+", "1/0", "maps", "(1+2", "555-", "")) assertNull(s, v(s))
    }

    @Test fun matching() {
        val order = listOf("Maps", "Google Maps", "Bitmaps", "My amps").map { Match.score(it, "maps") }
        assertTrue(order == order.sortedDescending() && order[2] > 0)
        assertTrue(Match.score("Google Play Store", "gps") > 0); assertTrue(Match.score("Café", "cafe") > 0); assertEquals(0, Match.score("Clock", "maps"))
    }

    @Test fun freeCells() {
        val items = listOf(Item(x = 0f, y = 0f, w = 2f, h = 1f), Item(x = 2.5f, y = 0f))
        assertFalse(Grid.isFree(items, 2f, 0f, 1f, 1f, 4, 1)); assertTrue(Grid.isFree(items, 2f, 0f, .5f, 1f, 4, 1))
        assertNull(Grid.nearest(items, 1f, 1f, 3, 1)); assertEquals(0f to 1f, Grid.nearest(items, 1f, 1f, 4, 2))
    }
}
