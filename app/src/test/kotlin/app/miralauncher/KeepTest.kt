package app.miralauncher

import app.miralauncher.ui.IconView
import android.widget.TextView
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.key
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.turn
import app.miralauncher.model.Box
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.P
import app.miralauncher.ui.FolderWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** What must not get lost, or out of order, while something else happens. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-port-xhdpi")
class KeepTest {
    private val app get() = TestPhone.app
    private val s get() = app.store
    private val p get() = app.prefs
    private fun android.app.Activity.names() = shown().filterIsInstance<IconView>().map { it.label }
    private fun places() = s.inBox(Box.DESKTOP).associate { it.title to "${it.screen} ${it.x} ${it.y}" }
    private fun put(name: String, x: Int, y: Int, page: Int = 0) = Item(title = name, customTitle = true, screen = page, x = x.toFloat(), y = y.toFloat(), target = app.apps.all.first().target).also(s::save)

    @Before fun fresh() { install("t.a" to "Aa"); s.turn(false, p); s.items.toList().forEach(s::delete); s.groups.toList().forEach(s::delete); p[P.pageCount] = 1; p[P.defaultPage] = 0 }

    @Test fun undoingARemovalBringsBackLinksToDrawerFolders() {
        s.save(Group(1, "Money", GroupType.FOLDER, 1, apps = listOf(key("t.a")))); s.save(Item(type = ItemType.FOLDER, title = "Money", link = -1, x = 1f)); val i = put("a", 0, 0)
        launcher { a -> a.removeItem(i); a.rebuild(); assertEquals(1, s.items.size); a.press(R.string.undo); assertEquals(setOf(0L, -1L), s.items.map { it.link }.toSet()) }
    }

    @Test fun undoingARemovalInLandscapeKeepsBothPlaces() {
        p[P.sideGrid] = true; p[P.sideRows] = 4; p[P.sideCols] = 7; put("a", 4, 4); val i = put("b", 0, 0); val up = places()
        launcher { a ->
            turn(a, "w720dp-h360dp-land-xhdpi"); assertTrue(s.turned); val side = places(); assertFalse(up == side)
            a.removeItem(i); a.rebuild(); a.press(R.string.undo); assertTrue(s.turned); assertEquals(side, places())
            s.turn(false, p); assertEquals(up, places())
        }
    }

    @Test fun aRemovedPageComesBackWhole() {
        p[P.pageCount] = 3; p[P.defaultPage] = 2; put("a", 0, 0); put("b", 0, 0, 1); put("c", 1, 3, 1); put("d", 2, 2, 2); val before = places()
        launcher { a ->
            a.removePage(1); a.rebuild(); assertEquals(mapOf("a" to "0 0.0 0.0", "d" to "1 2.0 2.0"), places()); assertEquals(2 to 1, p[P.pageCount] to p[P.defaultPage])
            a.press(R.string.undo); assertEquals(before, places()); assertEquals(3 to 2, p[P.pageCount] to p[P.defaultPage]); assertEquals(3, a.workspace.childCount)
        }
    }

    @Test fun theLastOfAFolderTakesItsPlaceBothWays() {
        p[P.sideGrid] = true; p[P.sideRows] = 4; p[P.sideCols] = 7
        val f = Item(type = ItemType.FOLDER, title = "f", x = 4f, y = 4f).also(s::save); s.turn(true, p); f.x = 0f; f.y = 0f; f.screen = 0; s.save(f)
        val i = put("a", 1, 1); i.container = f.id; s.save(i); s.tidyFolder(f)
        assertEquals(mapOf("a" to "0 0.0 0.0"), places()); s.turn(false, p); assertEquals(mapOf("a" to "0 4.0 4.0"), places())
    }

    @Test fun aHomeFolderLosesNoMoreThanTheDrawerFolderInIt() {
        s.save(Group(1, "Money", GroupType.FOLDER, 1, apps = listOf(key("t.a")))); val f = Item(type = ItemType.FOLDER, title = "f").also(s::save)
        Item(type = ItemType.FOLDER, link = -1, container = f.id).also(s::save); val i = put("a", 3, 3); i.container = f.id; s.save(i)
        s.delete(s.groups.single()); assertEquals("a folder of one is none", listOf(i), s.items.toList()); assertEquals(Box.DESKTOP, i.container)
    }

    @Test fun anOpenFolderOutlivesTheUpdateOfAnApp() {
        val f = Item(type = ItemType.FOLDER, title = "Tools", customTitle = true).also(s::save); for (n in listOf("a", "b")) put(n, 0, 0).let { it.container = f.id; s.save(it) }
        launcher { a ->
            fun open() = a.window.decorView.all().filterIsInstance<FolderWindow>().single()
            a.openFolder(f, null); settle(); val was = open(); app.changed(); settle()
            assertTrue("nothing in it has changed", open() === was); assertTrue("Tools" in a.shown().mapNotNull { (it as? TextView)?.text?.toString() }); assertEquals(was.panel.x, open().panel.x, 0f)
            s.folderItems(f).first().let { it.title = "New"; it.customTitle = true; s.save(it) }; val x = was.panel.x; app.changed(); settle()
            assertTrue("what has is there", a.shown().any { it is IconView && it.label == "New" }); assertEquals(x, open().panel.x, 0f)
            a.closeFolders(); settle(); app.changed(); settle(); assertEquals(0, a.window.decorView.all().count { it is FolderWindow })
        }
    }

    @Test fun theDrawerKeepsTheOrderThatWasChosen() {
        install("t.b" to "Bb", "t.c" to "Cc", "t.o" to "Öl", "t.z" to "Zz"); s.save(Group(1, "Oh", GroupType.FOLDER, 1, apps = listOf(key("t.a")), hideFromAll = false)); s.save(Group(2, "Tab", GroupType.TAB, 2, apps = listOf("t.z", "t.o", "t.b").map(::key), hideFromAll = false))
        p[P.drawerFoldersFirst] = false; p[P.drawerStyle] = "LIST"
        launcher { a -> a.openDrawer(); settle(); a.picture("order-by-name"); assertEquals(listOf("Aa", "Bb", "Cc", "Oh", "Öl", "Zz"), a.names().filter { it.length == 2 })
            a.shown().filterIsInstance<TextView>().first { it.text == "Tab" }.performClick(); settle(); settle(); assertEquals("in a tab too", listOf("Bb", "Öl", "Zz"), a.names().filter { it.length == 2 }) }
        for ((n, x) in listOf("t.b", "t.b", "t.z").withIndex()) s.recordLaunch(key(x)).also { n }; p[P.drawerSort] = "USAGE"
        launcher { a -> a.openDrawer(); settle(); assertEquals("most used first", listOf("Oh", "Bb", "Zz"), a.names().filter { it.length == 2 }.take(3)) }
    }

    @Test fun withoutTabsNothingIsHiddenInOne() {
        install("t.b" to "Bb"); s.save(Group(1, "Fo", GroupType.FOLDER, 1, apps = listOf(key("t.b")))); s.save(Group(2, "Tab", GroupType.TAB, 2, apps = listOf(key("t.a"), Group.ref(1)), hideFromAll = true))
        p[P.drawerTabs] = false; launcher { a -> a.openDrawer(); settle(); assertEquals(setOf("Aa", "Bb", "Fo"), a.names().toSet()) }
        p[P.drawerTabs] = true; launcher { a -> a.openDrawer(); settle(); assertEquals("only what the tab leaves", setOf("Bb"), a.names().toSet()) }
    }

    @Test fun appsAreReadAgainInAnotherLanguage() {
        val was = app.apps.all; RuntimeEnvironment.setQualifiers("+de"); app.onConfigurationChanged(app.resources.configuration)
        assertTrue("names may have changed", app.apps.all !== was); val now = app.apps.all; RuntimeEnvironment.setQualifiers("+land"); app.onConfigurationChanged(app.resources.configuration); assertTrue("but not from turning", app.apps.all === now)
    }
}
