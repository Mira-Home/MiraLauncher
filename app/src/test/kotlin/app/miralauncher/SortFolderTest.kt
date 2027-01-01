package app.miralauncher

import android.view.MotionEvent
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.P
import app.miralauncher.ui.AppDrawer
import app.miralauncher.ui.FolderWindow
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What is in a folder is put into another order by dragging it, in the app drawer just as on the home screen, and however deep the folder is. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class SortFolderTest {
    private val app get() = TestPhone.app
    private fun key(n: Int) = TestPhone.key("t.a$n")
    private fun apps(n: Int) = TestPhone.install(*(1..n).map { "t.a$it" to "A$it" }.toTypedArray())
    private fun folder(name: String, vararg inside: String) = Group(0, name, GroupType.FOLDER, app.store.groups.size, hideFromAll = true, apps = inside.toList()).also(app.store::save)
    private fun saved(name: String) = app.store.groups.single { it.title == name }.apps.map { k -> Group.refId(k)?.let { id -> app.store.groups.single { it.id == id }.title } ?: k.substringBefore('/').removePrefix("t.").replace('a', 'A') }

    private fun LauncherActivity.windows() = (0 until root.childCount).map(root::getChildAt).filterIsInstance<FolderWindow>()
    private fun LauncherActivity.window() = windows().single { it.isShown }
    private fun LauncherActivity.inside() = window().let { w -> shown().filterIsInstance<IconView>().filter { v -> generateSequence(v.parent) { it.parent }.any { it === w } } }
    private fun LauncherActivity.icon(name: String) = inside().single { it.label == name }
    private val LauncherActivity.drawerOpen get() = (0 until root.childCount).map(root::getChildAt).filterIsInstance<AppDrawer>().single().isOpen
    private fun LauncherActivity.touch(what: Int, x: Float, y: Float) { val t = android.os.SystemClock.uptimeMillis(); MotionEvent.obtain(t, t, what, x, y, 0).let { root.dispatchTouchEvent(it); it.recycle() } }
    private fun LauncherActivity.middle(v: android.view.View, part: Float = .5f) = boundsInRoot(v).run { left + width() * part to exactCenterY() }

    /** Holds [name] and brings it through all of [to]. */
    private fun LauncherActivity.hold(name: String, vararg to: Pair<Float, Float>) {
        val v = icon(name); var (x, y) = middle(v); touch(MotionEvent.ACTION_DOWN, x, y); settle(); assertTrue(v.performLongClick())
        for ((tx, ty) in to) { for (i in 1..10) touch(MotionEvent.ACTION_MOVE, x + (tx - x) * i / 10, y + (ty - y) * i / 10); x = tx; y = ty; settle() }
        assertTrue("held", root.dragging)
    }
    private fun LauncherActivity.release() { touch(MotionEvent.ACTION_UP, root.lastX, root.lastY); settle() }
    private fun LauncherActivity.open(name: String) { openGroup(app.store.groups.single { it.title == name }, null); settle() }

    @Test fun aDrawerFolderIsSortedByDragging() {
        apps(6); app.prefs[P.drawerMissing] = false; folder("Games", key(1), "t.gone/t.gone.Main#-1", key(2), key(3), key(4))
        TestPhone.launcher { a ->
            a.openDrawer(); settle(); a.open("Games"); val far = a.middle(a.icon("A3"), .95f)
            a.hold("A1", far); a.picture("sort-folder"); assertTrue("the drawer stays", a.drawerOpen); a.release()
            assertEquals("the one that is not installed keeps its place", listOf("A2", "gone", "A3", "A1", "A4"), saved("Games"))
            assertEquals("the folder stays open", listOf("A2", "A3", "A1", "A4"), a.inside().map { it.label }); assertTrue(a.drawerOpen); assertTrue("nothing is added to the home screen", app.store.items.isEmpty())
            a.hold("A4", a.middle(a.icon("A2"), .05f)); a.release(); assertEquals(listOf("A4", "A2", "A3", "A1"), a.inside().map { it.label })
            a.closeFolders(); settle(); a.open("Games"); assertEquals("and so it is the next time", listOf("A4", "A2", "A3", "A1"), a.inside().map { it.label })
        }
    }

    @Test fun anAppThatIsOfferedAgainMovesAsideLikeAnyOther() {
        apps(4); folder("Games", key(1), "t.gone/t.gone.Main#-1", key(2), key(3))
        TestPhone.launcher { a -> a.openDrawer(); settle(); a.open("Games"); assertEquals(4, a.inside().size); a.hold("A1", a.middle(a.icon("A2"), .95f)); a.release(); assertEquals(listOf("gone", "A2", "A1", "A3"), saved("Games")) }
    }

    @Test fun fromRightToLeftToo() {
        RuntimeEnvironment.setQualifiers("+ldrtl"); apps(4); folder("Games", key(1), key(2), key(3))
        TestPhone.launcher { a -> a.openDrawer(); settle(); a.open("Games"); a.hold("A1", a.middle(a.icon("A3"), .05f)); a.release(); assertEquals(listOf("A2", "A3", "A1"), saved("Games")) }
    }

    @Test fun aFolderInAFolderIsSortedToo() {
        apps(6); val deep = folder("Deep", key(1), key(2), key(3)); val sub = folder("Sub", key(4), deep.ref, key(5)); folder("Top", sub.ref, key(6))
        TestPhone.launcher { a ->
            a.openDrawer(); settle(); a.open("Top"); a.icon("Sub").performClick(); settle()
            a.hold("Deep", a.middle(a.icon("A5"), .95f)); a.release(); assertEquals("folders move as well", listOf("A4", "A5", "Deep"), saved("Sub"))
            a.icon("Deep").performClick(); settle(); a.hold("A3", a.middle(a.icon("A1"), .05f)); a.release()
            assertEquals(listOf("A3", "A1", "A2"), saved("Deep")); assertEquals("all of them stay open", 3, a.windows().size); assertEquals(listOf("A3", "A1", "A2"), a.inside().map { it.label })
            a.closeFolder(); settle(); assertEquals(listOf("A4", "A5", "Deep"), a.inside().map { it.label })
        }
    }

    @Test fun appsGoIntoAFolderInThereAndOutOfItAgain() {
        apps(6); val sub = folder("Sub", key(4), key(5)); folder("Top", key(1), key(2), key(3), sub.ref)
        TestPhone.launcher { a ->
            a.openDrawer(); settle(); a.open("Top"); a.hold("A1", a.middle(a.icon("Sub"))); a.release()
            assertEquals(listOf("A2", "A3", "Sub"), saved("Top")); assertEquals(listOf("A4", "A5", "A1"), saved("Sub"))
            val before = a.middle(a.icon("A2"), .05f); a.icon("Sub").performClick(); settle(); val p = a.boundsInRoot(a.window().panel)
            a.hold("A4", p.exactCenterX() to p.bottom + 60f); assertEquals("only the folder inside closes", 1, a.windows().count { it.isShown }); assertTrue(a.drawerOpen)
            a.touch(MotionEvent.ACTION_MOVE, before.first, before.second); settle(); a.release()
            assertEquals(listOf("A4", "A2", "A3", "Sub"), saved("Top")); assertEquals(listOf("A5", "A1"), saved("Sub"))
        }
    }

    @Test fun outOfTheFolderItGoesToTheHomeScreen() {
        apps(4); folder("Games", key(1), key(2), key(3))
        TestPhone.launcher { a ->
            a.openDrawer(); settle(); a.open("Games"); a.hold("A2", 300f to 1100f); assertFalse("the drawer makes way", a.drawerOpen); assertTrue(a.windows().none { it.isShown }); a.release()
            assertEquals("A2", app.store.items.single().title); assertEquals("and it is still in the folder", listOf("A1", "A2", "A3"), saved("Games"))
        }
    }

    @Test fun aLockedHomeScreenKeepsFoldersAsTheyAre() {
        apps(4); folder("Games", key(1), key(2), key(3)); app.prefs[P.desktopLock] = true
        TestPhone.launcher { a -> a.openDrawer(); settle(); a.open("Games"); val (x, y) = a.middle(a.icon("A1")); val to = a.middle(a.icon("A3"), .95f)
            a.touch(MotionEvent.ACTION_DOWN, x, y); a.icon("A1").performLongClick(); for (i in 1..10) a.touch(MotionEvent.ACTION_MOVE, x + (to.first - x) * i / 10, y); assertFalse(a.root.dragging); a.release(); assertEquals(listOf("A1", "A2", "A3"), saved("Games")) }
    }

    /** A long folder goes on while something is held at its edge: here to its end, and back to its beginning. */
    private fun long(scroll: String) {
        apps(60); app.prefs[P.folderScroll] = scroll; app.prefs[P.folderRows] = 4; app.prefs[P.folderCols] = 4; folder("Long", *(1..60).map(::key).toTypedArray())
        val f = Item(type = ItemType.FOLDER, title = "Home", x = 1f, y = 1f).also(app.store::save); app.apps.all.sortedBy { it.label.drop(1).toInt() }.forEachIndexed { i, e -> app.store.save(Item(container = f.id, target = e.target, title = e.label, rank = i)) }
        TestPhone.launcher { a ->
            for (drawer in listOf(true, false)) {
                if (drawer) { a.openDrawer(); settle(); a.open("Long") } else { a.closeFolders(); a.closeDrawer(); settle(); a.openFolder(f, null); settle() }
                fun order() = if (drawer) saved("Long") else app.store.folderItems(f).map { it.title }
                val body = a.inside().first().let { v -> generateSequence(v.parent as android.view.View) { it.parent as? android.view.View }.first { it is android.widget.ScrollView || it is app.miralauncher.ui.PagedView } }
                val b = a.boundsInRoot(body); val end = if (scroll == "VERTICAL") b.exactCenterX() to b.bottom - 10f else b.right - 6f to b.exactCenterY()
                a.hold("A1", end); repeat(20) { settle() }; a.picture("sort-long-$scroll-$drawer")
                a.touch(MotionEvent.ACTION_MOVE, b.exactCenterX(), b.exactCenterY()); settle(); a.release()
                assertTrue("$drawer: far down, ${order()}", order().indexOf("A1") > 35); assertEquals("nothing is lost", 60, order().distinct().size); assertEquals((2..60).map { "A$it" }, order() - "A1")
            }
        }
    }
    @Test fun aLongFolderScrolls() = long("VERTICAL")
    @Test fun aFolderWithPagesTurnsThem() = long("HORIZONTAL")

    @Test fun whatIsNotShownKeepsItsPlace() {
        assertEquals(listOf("c", "x", "a", "b"), Group.arranged(listOf("a", "x", "b", "c"), listOf("c", "a", "b")))
        assertEquals("one that is new", listOf("a", "n", "x", "b"), Group.arranged(listOf("a", "b", "x"), listOf("a", "n", "b")))
        assertEquals("twice in there", listOf("b", "a"), Group.arranged(listOf("a", "b", "a"), listOf("b", "a")))
    }
}
