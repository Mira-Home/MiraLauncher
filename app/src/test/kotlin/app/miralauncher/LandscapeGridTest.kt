package app.miralauncher

import android.content.ComponentName
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.turn
import app.miralauncher.backup.MiraBackup
import app.miralauncher.model.Box
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.model.Store
import app.miralauncher.ui.CellLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Landscape can have rows and columns of its own, and what is moved there stays put upright. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-port-xhdpi")
class LandscapeGridTest {
    private val app get() = TestPhone.app
    private val s get() = app.store
    private val p get() = app.prefs

    private fun icon(name: String, x: Int, y: Int, page: Int = 0) = Item(title = name, customTitle = true, target = Launchable.App(ComponentName("t.$name", "t.Main"), -1), screen = page, x = x.toFloat(), y = y.toFloat()).also(s::save)
    private fun places(of: Store = s) = of.inBox(Box.DESKTOP).associate { it.title to it.seat.toString() }
    private fun fits(cols: Int, rows: Int) {
        val all = s.inBox(Box.DESKTOP); assertTrue(places().toString(), all.all { it.x >= 0 && it.y >= 0 && it.x + it.w <= cols && it.y + it.h <= rows })
        for (a in all) for (b in all) if (a !== b && a.screen == b.screen) assertFalse(a.overlaps(b.x, b.y, b.w, b.h))
    }

    @Before fun fresh() { s.turn(false, p); s.items.toList().forEach(s::delete); p[P.pageCount] = 1; p[P.sideGrid] = true; p[P.sideRows] = 4; p[P.sideCols] = 7 }

    @Test fun eachWayKeepsItsPlaces() {
        for (x in 0..4) for (y in 1..4) icon("a$x$y", x, y); s.save(Item(type = ItemType.SEARCH_BAR, title = "bar", w = 5f)); val up = places()
        assertTrue(s.turn(true, p)); fits(7, 4); assertEquals("the bar is as wide as the page", 7f, s.items.first { it.title == "bar" }.w); assertEquals(1, s.pages(p))
        val moved = s.items.first { it.title == "a00" || it.title == "a01" }; val free = (0..3).flatMap { y -> (0..6).map { it to y } }.first { (x, y) -> s.items.none { it.overlaps(x.toFloat(), y.toFloat(), 1f, 1f) } }
        moved.x = free.first.toFloat(); moved.y = free.second.toFloat(); s.save(moved); val side = places()
        assertEquals("on disk, upright comes first", up, Store(app).run { places(this).also { close() } })
        s.turn(false, p); assertEquals(up, places()); s.turn(true, p); assertEquals(side, places())
    }

    @Test fun whatDoesNotFitGoesToALaterPage() {
        for (x in 0..4) for (y in 0..4) icon("a$x$y", x, y); p[P.sideRows] = 2; val up = places()
        s.turn(true, p); fits(7, 2); assertEquals(2, s.pages(p)); s.turn(false, p); assertEquals("no empty page upright", 1, s.pages(p)); assertEquals(up, places())
    }

    @Test fun whatIsNewInLandscapeHasAPlaceUpright() {
        icon("old", 4, 4); s.turn(true, p); val i = icon("new", 6, 3); s.turn(false, p); fits(5, 5); assertEquals("in the same corner", 0, i.screen)
        val f = Item(type = ItemType.FOLDER, title = "f").also(s::save); i.container = f.id; s.save(i); assertEquals("gone from the page both ways", null, i.side)
    }

    @Test fun aBackupHoldsBoth() {
        icon("a", 4, 4); val up = places(); s.turn(true, p); s.items.single().let { it.x = 3f; it.y = 2f; s.save(it) }; val side = places()
        val f = java.io.ByteArrayOutputStream().also { MiraBackup.write(s.snapshot(p), it) }.toByteArray()
        s.delete(s.items.single()); s.apply(MiraBackup.readAny(app, f.inputStream()).snapshot, p, layout = true, drawer = false, settings = false)
        assertEquals(up, places()); s.turn(true, p); assertEquals(side, places())
    }

    @Test fun turningThePhoneChangesTheGrid() {
        icon("a", 4, 4)
        TestPhone.launcher { a ->
            fun grid() = a.window.decorView.all().filterIsInstance<CellLayout>().first { it.isShown && it.rows > 1 }.run { cols to rows }
            turn(a, "w360dp-h720dp-port-xhdpi"); assertEquals(5 to 5, grid()); turn(a, "w720dp-h360dp-land-xhdpi"); assertEquals(7 to 4, grid()); assertEquals("still the last corner", 6f to 3f, s.items.single().run { x to y })
            turn(a, "w360dp-h720dp-port-xhdpi"); assertEquals(5 to 5, grid()); p[P.sideGrid] = false; app.changed(); turn(a, "w720dp-h360dp-land-xhdpi"); assertEquals("off: the same both ways", 5 to 5, grid())
        }
    }
}
