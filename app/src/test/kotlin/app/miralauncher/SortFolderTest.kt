package app.miralauncher

import android.view.MotionEvent
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.backup.MiraBackup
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
import org.robolectric.shadows.ShadowChoreographer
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

    /** A finger hardly ever rests. What makes way for it has to get there all the same. */
    @Test fun iconsMakeWayWhileTheFingerKeepsMoving() {
        apps(6); folder("Games", *(1..6).map(::key).toTypedArray())
        TestPhone.launcher { a ->
            a.openDrawer(); settle(); a.open("Games"); val (x, y) = a.middle(a.icon("A3"), .93f); val two = a.icon("A2"); val was = a.middle(two)
            a.hold("A1", a.middle(a.icon("A1"), .95f)); assertEquals(0f, two.translationX, 1f)
            for (i in 0 until 20) { a.touch(MotionEvent.ACTION_MOVE, x + 4 * kotlin.math.cos(i.toFloat()), y + 6 * kotlin.math.sin(i.toFloat())); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(16, java.util.concurrent.TimeUnit.MILLISECONDS) }
            assertEquals("moved over by a whole place", a.middle(a.icon("A1")).first, a.middle(two).first, 4f); assertTrue(was.first > a.middle(two).first); a.release()
        }
    }

    /** What is held over an app for a moment becomes a folder with it. That can be seen before it is let go. */
    @Test fun twoAppsInADrawerFolderBecomeAFolder() {
        apps(5); folder("Games", *(1..5).map(::key).toTypedArray())
        TestPhone.launcher { a ->
            a.openDrawer(); settle(); a.open("Games"); val three = a.icon("A3"); a.hold("A1", a.middle(three)); assertEquals("opens up", 1f, three.open, 0f); a.picture("aim-drawer-app"); a.release()
            val new = a.getString(R.string.unnamed_folder); assertEquals(listOf("A2", new, "A4", "A5"), saved("Games")); assertEquals(listOf("A3", "A1"), saved(new)); assertEquals(listOf("A2", new, "A4", "A5"), a.inside().map { it.label })
            val f = a.icon(new); a.hold("A5", a.middle(f)); assertEquals(1f, f.open, 0f); a.picture("aim-drawer-folder"); a.touch(MotionEvent.ACTION_MOVE, a.middle(a.icon("A2"), .05f).first, a.middle(f).second); settle(); assertEquals("and closes again", 0f, f.open, 0f)
            a.touch(MotionEvent.ACTION_MOVE, a.middle(f).first, a.middle(f).second); settle(); a.release(); assertEquals(listOf("A3", "A1", "A5"), saved(new))
            a.icon(new).performClick(); settle(); a.hold("A1", a.middle(a.icon("A3"))); a.release(); assertEquals("and deeper", listOf(new, "A5").size, app.store.groups.single { it.title == new && app.store.groups.any { o -> o.title == "Games" && it.ref in o.apps } }.apps.size)
        }
    }

    /** Letting go in a folder must not draw the rest of the screen anew, nor the folder anywhere else for a moment. */
    private fun calm(drawer: Boolean, over: Boolean) {
        apps(8); app.prefs[P.wiggle] = false; app.prefs[P.dropTargets] = false
        val sub = folder("Sub", key(6), key(7)); folder("Games", key(1), key(2), key(3), sub.ref, key(4))
        val f = Item(type = ItemType.FOLDER, title = "Home", x = 1f, y = 1f).also(app.store::save); val e = app.apps.all.sortedBy { it.label }
        for (i in 0..3) app.store.save(Item(container = f.id, target = e[i].target, title = e[i].label, rank = i))
        val inner = Item(type = ItemType.FOLDER, title = "Sub", customTitle = true, container = f.id, rank = 4).also(app.store::save); for (i in 4..5) app.store.save(Item(container = inner.id, target = e[i].target, title = e[i].label, rank = i))
        TestPhone.launcher { a ->
            if (drawer) { a.openDrawer(); settle(); a.open("Games") } else { a.openFolder(f, null); settle() }
            val place = a.boundsInRoot(a.window().panel); val behind = a.root.all().filter { v -> generateSequence(v) { it.parent as? android.view.View }.none { it is FolderWindow } }.toList()
            val icons = behind.filterIsInstance<IconView>(); val before = icons.associateWith { it.folder }
            a.hold("A1", if (over) a.middle(a.icon("Sub")) else a.middle(a.icon("A3"), .95f))
            a.touch(MotionEvent.ACTION_UP, a.root.lastX, a.root.lastY)
            var drawn = 0
            val seen = android.view.ViewTreeObserver.OnPreDrawListener { drawn++; assertEquals("frame $drawn", place.left to place.top, a.boundsInRoot(a.window().panel).let { it.left to it.top }); assertEquals(1f, a.window().alpha, 0f); true }
            a.root.viewTreeObserver.addOnPreDrawListener(seen); repeat(20) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(16, java.util.concurrent.TimeUnit.MILLISECONDS) }; a.root.viewTreeObserver.removeOnPreDrawListener(seen)
            assertTrue("was drawn", drawn > 0); assertEquals("all behind it is still there", emptyList<Any>(), behind.filter { !it.isAttachedToWindow && it.parent !== null || it is IconView && !it.isAttachedToWindow })
            assertTrue("and the folder's picture follows", icons.any { it.folder != before[it] }); assertEquals(1, a.windows().size)
            assertEquals(if (over) 4 else 5, a.inside().size)
        }
    }
    @Test fun nothingFlashesInTheDrawer() = calm(drawer = true, over = false)
    @Test fun nothingFlashesInTheDrawerOverAFolder() = calm(drawer = true, over = true)
    @Test fun nothingFlashesOnTheHomeScreen() = calm(drawer = false, over = false)
    @Test fun nothingFlashesOnTheHomeScreenOverAFolder() = calm(drawer = false, over = true)

    /** A folder with one app left goes away. That app comes out of it, rather than being there all of a sudden. */
    @Test fun theLastAppGrowsOutOfItsFolder() {
        apps(3); app.store.items.toList().forEach(app.store::delete); val e = app.apps.all.sortedBy { it.label }
        val f = Item(type = ItemType.FOLDER, title = "Home", x = 1f, y = 1f).also(app.store::save); for (i in 0..1) app.store.save(Item(container = f.id, target = e[i].target, title = e[i].label, rank = i))
        TestPhone.launcher { a ->
            a.openFolder(f, null); settle(); val p = a.boundsInRoot(a.window().panel); a.picture("out-0")
            a.hold("A1", p.exactCenterX() to p.bottom + 200f)
            org.robolectric.shadows.ShadowChoreographer.setPaused(true); org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16)) // or an animation is over at once
            a.touch(MotionEvent.ACTION_UP, a.root.lastX, a.root.lastY)
            val two = a.shown().filterIsInstance<IconView>().single { it.label == "A2" }; assertEquals("still as small as in the folder", 0f, two.out, 0f); a.picture("out-1")
            assertEquals(2, app.store.items.size); assertTrue(app.store.left.isEmpty()); val seen = ArrayList<Float>()
            for (i in 2..60) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(16, java.util.concurrent.TimeUnit.MILLISECONDS); seen += two.out; if (i == 2 || i % 5 == 0 && i < 32) a.picture("out-$i") }
            assertTrue("grows: $seen", seen.count { it > .02f && it < .98f } > 8); assertEquals(seen.sorted(), seen); assertEquals(1f, seen.last(), 0f); a.picture("out-60")
        }
    }

    @Test fun withoutAnimationsItIsJustThere() {
        apps(2); val f = Item(type = ItemType.FOLDER, title = "Home", x = 1f, y = 1f).also(app.store::save); val e = app.apps.all.sortedBy { it.label }; for (i in 0..1) app.store.save(Item(container = f.id, target = e[i].target, title = e[i].label, rank = i))
        app.prefs[P.animSpeed] = 0
        TestPhone.launcher { a -> app.store.delete(app.store.folderItems(f)[0]); app.store.tidyFolder(f); app.changed(); settle(); assertEquals(1f, a.shown().filterIsInstance<IconView>().single { it.label == "A2" }.out, 0f) }
    }

    @Test fun passingOverAnAppOnlySorts() {
        apps(5); folder("Games", *(1..5).map(::key).toTypedArray())
        TestPhone.launcher { a ->
            a.openDrawer(); settle(); a.open("Games"); val (x, y) = a.middle(a.icon("A3"), .6f); a.hold("A1", a.middle(a.icon("A1"), .95f)); a.touch(MotionEvent.ACTION_MOVE, x - 40, y); a.touch(MotionEvent.ACTION_MOVE, x, y)
            val from = android.os.SystemClock.uptimeMillis()
            // Otherwise the clock runs on until everything that moves has come to rest, which can be longer than it takes to make a folder.
            ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16)); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(200, java.util.concurrent.TimeUnit.MILLISECONDS); ShadowChoreographer.setPaused(false)
            assertEquals("only for a moment", 200L, android.os.SystemClock.uptimeMillis() - from); a.release(); assertEquals(listOf("A2", "A3", "A1", "A4", "A5"), saved("Games")); assertEquals(1, app.store.groups.size)
        }
    }

    @Test fun inAFolderOfTwoThereIsNothingToGain() {
        apps(2); folder("Games", key(1), key(2))
        TestPhone.launcher { a -> a.openDrawer(); settle(); a.open("Games"); val two = a.icon("A2"); a.hold("A1", a.middle(two, .6f)); assertEquals(0f, two.open, 0f); a.release(); assertEquals(1, app.store.groups.size); assertEquals(listOf("A2", "A1"), saved("Games")) }
    }

    @Test fun twoAppsInAHomeFolderBecomeAFolderToo() {
        apps(4); val f = Item(type = ItemType.FOLDER, title = "Home", x = 1f, y = 1f).also(app.store::save)
        app.apps.all.sortedBy { it.label }.forEachIndexed { i, e -> app.store.save(Item(container = f.id, target = e.target, title = e.label, rank = i)) }
        TestPhone.launcher { a ->
            a.openFolder(f, null); settle(); val three = a.icon("A3"); a.hold("A1", a.middle(three)); assertEquals(1f, three.open, 0f); a.picture("aim-home-folder"); a.release()
            val all = app.store.folderItems(f); assertEquals(listOf("A2", "", "A4"), all.map { it.title }); assertEquals(listOf("A3", "A1"), app.store.folderItems(all[1]).map { it.title }); assertEquals("the folder stays open", 3, a.inside().size)
        }
    }

    @Test fun theHomeScreenShowsWhatADropWouldDo() {
        apps(3); val e = app.apps.all.sortedBy { it.label }
        app.store.items.toList().forEach(app.store::delete)
        for (i in 0..1) app.store.save(Item(target = e[i].target, title = e[i].label, x = i * 2f, y = 1f))
        val f = Item(type = ItemType.FOLDER, title = "Home", x = 1f, y = 3f).also(app.store::save); for (i in 0..2) app.store.save(Item(container = f.id, target = e[i].target, title = e[i].label, rank = i))
        TestPhone.launcher { a ->
            fun at(name: String) = a.shown().filterIsInstance<IconView>().single { it.label == name }
            val one = at("A1"); val two = at("A2"); val home = at("Home"); val (x, y) = a.middle(one); a.touch(MotionEvent.ACTION_DOWN, x, y); settle(); one.performLongClick()
            fun go(v: IconView) { val (tx, ty) = a.middle(v); val fx = a.root.lastX; val fy = a.root.lastY; for (i in 1..10) a.touch(MotionEvent.ACTION_MOVE, fx + (tx - fx) * i / 10, fy + (ty - fy) * i / 10); settle() }
            go(two); assertEquals(1f, two.open, 0f); a.picture("aim-page-app"); go(home); assertEquals(0f, two.open, 0f); assertEquals(1f, home.open, 0f); a.picture("aim-page-folder"); a.release()
            assertEquals(4, app.store.folderItems(f).size)
        }
    }

    @Test fun aFolderCanGoByName() {
        TestPhone.install("t.a1" to "Zebra", "t.a2" to "apple", "t.a3" to "Mango", "t.a4" to "Banana")
        val sub = folder("Citrus", key(4)); val g = folder("Top", key(1), sub.ref, key(2), key(3))
        TestPhone.launcher { a ->
            fun names() = a.inside().map { it.label }
            a.openDrawer(); settle(); a.open("Top"); assertEquals(listOf("Zebra", "Citrus", "apple", "Mango"), names())
            g.sorted = true; app.store.save(g); app.changed(); settle(); assertEquals(listOf("Citrus", "apple", "Mango", "Zebra"), names())
            val to = a.middle(a.icon("Mango"), .95f); val mango = a.icon("Mango"); a.hold("apple", to); assertEquals("nothing makes way", 0f, mango.translationX, 0f); a.release()
            assertEquals(listOf("Citrus", "apple", "Mango", "Zebra"), names()); assertEquals("its own order is kept", listOf("A1", "Citrus", "A2", "A3"), saved("Top"))
            a.hold("apple", a.middle(a.icon("Citrus"))); a.release(); assertEquals("into a folder it still goes", listOf("A4", "A2"), saved("Citrus")); assertTrue(a.drawerOpen)
            a.icon("Citrus").performClick(); settle(); val p = a.boundsInRoot(a.window().panel); a.hold("Banana", p.exactCenterX() to p.bottom + 60f); a.touch(MotionEvent.ACTION_MOVE, to.first, to.second); settle(); a.release()
            assertEquals("and out again, to where its name belongs", listOf("Citrus", "Banana", "Mango", "Zebra"), names())
            g.sorted = false; app.store.save(g); app.changed(); settle(); assertEquals(listOf("Zebra", "Citrus", "Mango", "Banana"), names())
        }
    }

    @Test fun aHomeFolderCanGoByNameToo() {
        TestPhone.install("t.a1" to "Zebra", "t.a2" to "apple", "t.a3" to "Mango")
        val f = Item(type = ItemType.FOLDER, title = "Home", x = 1f, y = 1f).also(app.store::save)
        app.apps.all.sortedBy { it.key }.forEachIndexed { i, e -> app.store.save(Item(container = f.id, target = e.target, title = e.label, rank = i)) }
        TestPhone.launcher { a ->
            fun names() = a.inside().map { it.label }
            a.openFolder(f, null); settle(); assertEquals(listOf("Zebra", "apple", "Mango"), names())
            a.closeFolders(); settle()
            f.sorted = true; app.store.save(f); app.changed(); settle(); a.openFolder(f, null); settle(); assertEquals(listOf("apple", "Mango", "Zebra"), names())
            a.hold("apple", a.middle(a.icon("Zebra"), .95f)); a.release(); assertEquals(listOf("apple", "Mango", "Zebra"), names())
            assertEquals(listOf("Zebra", "apple", "Mango"), app.store.folderItems(f).map { it.title })
        }
    }

    @Test fun theSwitchIsWhereFoldersAreEdited() {
        apps(3); folder("Games", key(3), key(1), key(2))
        TestPhone.launcher { a ->
            a.openDrawer(); settle(); a.open("Games"); a.window().all().single { it.contentDescription == a.getString(R.string.more) }.performClick(); settle(); a.press(R.string.edit_folder); settle()
            val d = org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.AlertDialog; d.window!!.decorView.picture("sort-switch")
            d.window!!.decorView.all().filterIsInstance<android.widget.TextView>().single { it.text.toString() == a.getString(R.string.sort_by_name) }.let { v -> generateSequence(v as android.view.View) { it.parent as? android.view.View }.first { it.isClickable }.performClick() }
            d.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick(); settle()
            assertTrue(app.store.groups.single().sorted); assertEquals(listOf("A1", "A2", "A3"), a.inside().map { it.label })
        }
    }

    @Test fun itIsSavedAndBackedUp() {
        val g = folder("Games", "t.a1/t.a1.Main#-1"); g.sorted = true; app.store.save(g); app.store.save(Item(type = ItemType.FOLDER, title = "Home", sorted = true))
        val all = app.store.snapshot(app.prefs); app.store.apply(all, app.prefs, layout = true, drawer = true, settings = false)
        assertTrue(app.store.groups.single().sorted); assertTrue(app.store.items.single().sorted)
        val file = java.io.ByteArrayOutputStream().also { MiraBackup.write(all, it) }.toByteArray(); val back = MiraBackup.readAny(app, java.io.ByteArrayInputStream(file)).snapshot
        assertTrue(back.groups.single().sorted); assertTrue(back.items.single().sorted)
    }

    @Test fun whatIsNotShownKeepsItsPlace() {
        assertEquals(listOf("c", "x", "a", "b"), Group.arranged(listOf("a", "x", "b", "c"), listOf("c", "a", "b")))
        assertEquals("one that is new", listOf("a", "n", "x", "b"), Group.arranged(listOf("a", "b", "x"), listOf("a", "n", "b")))
        assertEquals("twice in there", listOf("b", "a"), Group.arranged(listOf("a", "b", "a"), listOf("b", "a")))
    }
}
