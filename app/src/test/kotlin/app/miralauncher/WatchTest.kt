package app.miralauncher

import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.model.AppOverride
import app.miralauncher.model.Box
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.P
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A change is seen where it is made, and nowhere else: nothing blinks, jumps or starts anew, whatever is open at that time. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class WatchTest {
    private val app get() = TestPhone.app
    private fun key(n: Int) = TestPhone.key("t.a$n")
    private fun item(n: Int, x: Int, y: Int, box: Long = Box.DESKTOP) = Item(title = "A$n", target = app.apps[key(n)]!!.target, container = box, x = x.toFloat(), y = y.toFloat()).also(app.store::save)
    private val one get() = app.store.items.single { it.title == "A1" && it.container == Box.DESKTOP }
    private val home get() = app.store.items.single { it.title == "Home" }

    /** Apps on two pages and in the dock, a search bar, and a folder both here and in the drawer. */
    private fun phone() {
        TestPhone.install(*(1..12).map { "t.a$it" to "A$it" }.toTypedArray()); app.store.items.toList().forEach(app.store::delete); app.store.groups.toList().forEach(app.store::delete); app.prefs[P.drawerKeep] = emptySet()
        app.prefs[P.pageCount] = 2; app.prefs[P.defaultPage] = 0
        app.store.save(Item(type = ItemType.SEARCH_BAR, w = 4f)); item(1, 0, 1); item(2, 1, 1); item(3, 2, 1); item(4, 0, 0, Box.DOCK); item(5, 1, 0, Box.DOCK); item(6, 0, 2).apply { screen = 1; app.store.save(this) }
        val f = Item(type = ItemType.FOLDER, title = "Home", x = 3f, y = 1f).also(app.store::save); for (i in 7..9) item(i, 0, 0, f.id).apply { rank = i; app.store.save(this) }
        app.store.save(Group(0, "Games", GroupType.FOLDER, 0, apps = listOf(key(10), key(11), key(12))))
    }

    private class Change(val name: String, vararg val about: String, val act: (LauncherActivity) -> Unit)
    private val changes get() = listOf(
        Change("nothing at all") { it.rebuild(it.openWindows()) },
        Change("an app that is told to have changed") { app.changed() },
        Change("something new on a page") { item(10, 2, 3); app.changed() },
        Change("something new in the dock") { item(10, 3, 0, Box.DOCK); app.changed() },
        Change("something new on another page") { item(10, 2, 3).apply { screen = 1; app.store.save(this) }; app.changed() },
        Change("something that moves", "A1") { one.run { x = 2f; y = 4f; app.store.save(this) }; app.changed() },
        Change("something that is removed", "A1") { app.store.delete(one); app.changed() },
        Change("a name", "A1") { one.run { title = "Other"; customTitle = true; app.store.save(this) }; app.changed() },
        Change("a swipe", "A1") { one.run { swipeUp = target; app.store.save(this) }; app.changed() },
        Change("a folder's name", "Home", "a folder's window", "a folder's page", "A7", "A8", "A9") { home.run { title = "Other"; customTitle = true; app.store.save(this) }; app.changed() },
        Change("another page") { app.prefs[P.pageCount] = 3; app.changed() },
        Change("a page less") { app.prefs[P.pageCount] = 1; app.store.items.filter { it.screen == 1 }.forEach(app.store::delete); app.changed() },
        Change("a drawer folder that is kept out of the main list") { app.prefs[P.drawerKeep] = setOf("x"); app.changed() },
    )
    private fun LauncherActivity.openWindows() = (0 until root.childCount).map(root::getChildAt).filterIsInstance<app.miralauncher.ui.FolderWindow>()

    private fun all(where: String, open: (LauncherActivity) -> Unit) {
        val bad = ArrayList<String>()
        for (c in changes) { phone(); TestPhone.launcher { a -> open(a); settle(); Watch.changes(a, *c.about) { c.act(a) }.mapTo(bad) { "${c.name}, $where: $it" } } }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
    @Test fun onTheHomeScreen() = all("on the home screen") {}
    @Test fun onTheLastPage() = all("between pages") { it.workspace.jumpTo(0); it.workspace.next(); settle(); it.workspace.previous() }
    @Test fun behindAFolder() = all("with a folder open") { it.openFolder(home, null) }
    @Test fun behindTheDrawer() = all("with the drawer open") { it.openDrawer() }
    @Test fun behindAFolderInTheDrawer() = all("with a folder open in the drawer") { it.openDrawer(); settle(); it.openGroup(app.store.groups.single(), null) }

    @Test fun whatIsRemovedCanComeBack() {
        phone()
        TestPhone.launcher { a ->
            assertEquals(emptyList<String>(), Watch.changes(a, "A1") { a.removeItem(one); a.rebuild() })
            settle(); val undo = a.shown().filterIsInstance<android.widget.TextView>().first { it.text.toString() == a.getString(R.string.undo) }
            assertEquals(emptyList<String>(), Watch.changes(a) { undo.performClick() }); settle(); assertEquals("A1", one.title)
            assertTrue(a.shown().any { it is IconView && it.label == "A1" })
        }
    }

    /** What makes way for something goes on from where it is, and does not jump back first. */
    @Test fun whatMovesSlidesThere() {
        phone()
        TestPhone.launcher { a ->
            val v = a.shown().filterIsInstance<IconView>().single { it.label == "A1" }; val from = a.boundsInRoot(v).left; val seen = ArrayList<Int>()
            assertEquals(emptyList<String>(), Watch.changes(a, "A1", each = { seen += a.boundsInRoot(v).left }) { one.run { x = 2f; y = 4f; app.store.save(this) }; app.changed() })
            assertTrue("it is the same view", v.isAttachedToWindow); assertTrue("$from $seen", kotlin.math.abs(seen.first() - from) < 60); assertEquals(seen.sorted(), seen); assertTrue("$seen", seen.last() > from + 200)
        }
    }

    /** All the rest is for changes that concern everything. */
    @Test fun aGeneralChangeIsSeenEverywhere() {
        phone()
        TestPhone.launcher { a ->
            val was = a.workspace; a.rebuild(); assertSame(was, a.workspace)
            app.prefs[P.desktopCols] = 5; a.rebuild(); assertNotSame("another grid", was, a.workspace); val then = a.workspace
            app.prefs[P.nightMode] = "ALWAYS"; a.rebuild(); assertNotSame("dark mode", then, a.workspace)
        }
    }

    @Test fun aNewPictureIsSeen() {
        phone()
        TestPhone.launcher { a ->
            fun view(n: String) = a.shown().filterIsInstance<IconView>().single { it.label == n }
            val other = view("A2"); app.store.setOverride(AppOverride(key(1), "Renamed", null)); app.icons.forget("t.a1"); app.apps.renamed(key(1))
            a.rebuild(); settle(); assertTrue(view("A2") === other); assertTrue(a.shown().filterIsInstance<IconView>().any { it.label == "A1" || it.label == "Renamed" })
        }
    }

    private fun LauncherActivity.touch(what: Int, x: Float, y: Float) { val t = android.os.SystemClock.uptimeMillis(); android.view.MotionEvent.obtain(t, t, what, x, y, 0).let { root.dispatchTouchEvent(it); it.recycle() } }
    private fun LauncherActivity.view(name: String) = shown().filterIsInstance<IconView>().single { it.label == name }
    /** Holds [name], brings it to [to], and looks at everything from the moment it is let go of, or taken away from the finger. */
    private fun drag(name: String, to: (LauncherActivity) -> Pair<Float, Float>, how: Int, vararg about: String, then: (LauncherActivity) -> Unit) {
        phone(); app.prefs[P.wiggle] = false; app.prefs[P.dropTargets] = false
        TestPhone.launcher { a ->
            val v = a.view(name); val b = a.boundsInRoot(v); val (x, y) = to(a); a.touch(android.view.MotionEvent.ACTION_DOWN, b.exactCenterX(), b.exactCenterY()); settle(); assertTrue(v.performLongClick())
            for (i in 1..10) a.touch(android.view.MotionEvent.ACTION_MOVE, b.exactCenterX() + (x - b.exactCenterX()) * i / 10, b.exactCenterY() + (y - b.exactCenterY()) * i / 10); settle(); assertTrue(a.root.dragging)
            assertEquals(emptyList<String>(), Watch.changes(a, name, *about) { a.touch(how, x, y) }); settle(); assertEquals(1f, a.view(name).alpha, 0f); assertEquals(0f, a.view(name).translationX, 0f); then(a)
        }
    }
    private fun cell(a: LauncherActivity, x: Int, y: Int) = a.boundsInRoot(a.workspace).let { b -> val c = a.workspace.getChildAt(0) as app.miralauncher.ui.CellLayout; b.left + c.paddingLeft + (x + .5f) * c.cellW to b.top + c.paddingTop + (y + .5f) * c.cellH }

    @Test fun lettingGoOnAPage() = drag("A1", { cell(it, 2, 3) }, android.view.MotionEvent.ACTION_UP) { assertEquals(2f to 3f, one.run { x to y }) }
    @Test fun lettingGoInTheDock() = drag("A1", { a -> a.boundsInRoot(a.view("A5")).let { it.exactCenterX() + 2 * it.width() to it.exactCenterY() } }, android.view.MotionEvent.ACTION_UP) { assertTrue(app.store.items.any { it.title == "A1" && it.container == Box.DOCK }) }
    @Test fun cutShortOverAFolder() = drag("A2", { a -> a.boundsInRoot(a.view("Home")).let { it.exactCenterX() to it.exactCenterY() } }, android.view.MotionEvent.ACTION_CANCEL) { assertEquals(1f to 1f, app.store.items.single { it.title == "A2" }.run { x to y }) }
    @Test fun aDragThatIsCutShort() = drag("A1", { cell(it, 2, 3) }, android.view.MotionEvent.ACTION_CANCEL) { assertEquals(0f to 1f, one.run { x to y }) }
}
