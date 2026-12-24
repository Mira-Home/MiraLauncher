package app.miralauncher

import android.content.ComponentName
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.settle
import app.miralauncher.model.Box
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** With fewer rows, columns or places in the dock, everything can still be reached. */
@RunWith(RobolectricTestRunner::class)
class SmallerGridTest {
    private val app get() = TestPhone.app

    private fun app(name: String, x: Int, y: Int, box: Long = Box.DESKTOP, page: Int = 0) =
        Item(title = name, customTitle = true, target = Launchable.App(ComponentName("t.$name", "t.Main"), -1), container = box, screen = page, x = x.toFloat(), y = y.toFloat()).also(app.store::save)
    private fun allFit() {
        val p = app.prefs; val on = app.store.items.filter { it.container == Box.DESKTOP }; val dock = app.store.items.filter { it.container == Box.DOCK }
        assertTrue(on.all { it.x >= 0 && it.y >= 0 && it.x + it.w <= p[P.desktopCols] && it.y + it.h <= p[P.desktopRows] && it.screen < p[P.pageCount] })
        assertTrue(dock.all { it.x < p[P.dockCols] && it.screen < p[P.dockPages] })
        for (a in app.store.items) for (b in app.store.items) if (a !== b && a.container == b.container && a.screen == b.screen) assertFalse("$a on $b", a.overlaps(b.x, b.y, b.w, b.h))
    }

    @Before fun empty() { app.store.items.toList().forEach(app.store::delete); app.prefs[P.pageCount] = 1 }

    @Test fun whatNoLongerFitsMoves() {
        for (x in 0..4) for (y in 1..4) app("a$x$y", x, y)
        app.store.save(Item(type = ItemType.SEARCH_BAR, w = 5f)); val inside = app.store.items.first { it.title == "a11" }
        app.prefs[P.desktopCols] = 4; app.prefs[P.desktopRows] = 4
        assertTrue(app.store.gather(app.prefs)); assertEquals(21, app.store.items.size); allFit(); assertEquals(1f to 1f, inside.x to inside.y)
        assertFalse("once is enough", app.store.gather(app.prefs))
    }

    @Test fun aSmallerDockKeepsWhatItCan() {
        for (x in listOf(0, 3, 4)) app("d$x", x, 0, Box.DOCK); app("e", 0, 0, Box.DOCK, 1)
        app.prefs[P.dockCols] = 3; app.prefs[P.dockPages] = 1; assertTrue(app.store.gather(app.prefs)); allFit()
        assertEquals(3, app.store.items.count { it.container == Box.DOCK }); assertEquals(1, app.store.items.count { it.container == Box.DESKTOP })
    }

    /** The slider passes a small grid on its way to a larger one. Only what is chosen at the end counts. */
    @Test fun nothingMovesWhileSettingsAreOpen() = ActivityScenario.launch(LauncherActivity::class.java).use { s ->
        val far = app("far", 4, 4); app.changed(); settle()
        s.moveToState(Lifecycle.State.CREATED); app.prefs[P.desktopCols] = 3; app.changed(); settle(); assertEquals(4f, far.x)
        app.prefs[P.desktopCols] = 5; app.changed(); settle(); s.moveToState(Lifecycle.State.RESUMED); settle(); assertEquals(4f, far.x)
        s.moveToState(Lifecycle.State.CREATED); app.prefs[P.desktopCols] = 3; app.changed(); settle()
        s.moveToState(Lifecycle.State.RESUMED); settle(); assertEquals(2f, far.x)
        s.onActivity { a -> assertTrue("in sight", a.window.decorView.all().filterIsInstance<IconView>().any { it.isShown && it.label == "far" }) }; Unit
    }
}
