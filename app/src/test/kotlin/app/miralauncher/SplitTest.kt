package app.miralauncher

import android.view.View
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.model.Box
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.P
import app.miralauncher.settings.Paper
import app.miralauncher.backup.Wallpapers
import app.miralauncher.ui.FolderWindow
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Folders that have the screen come apart and lie between its halves. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class SplitTest {
    private val app get() = TestPhone.app
    private fun key(n: Int) = TestPhone.key("t.a$n")
    private fun item(n: Int, x: Int, y: Int, box: Long = Box.DESKTOP) = Item(title = "A$n", target = app.apps[key(n)]!!.target, container = box, x = x.toFloat(), y = y.toFloat()).also(app.store::save)
    private fun folder(name: String, x: Int, y: Int, box: Long, vararg apps: Int) = Item(type = ItemType.FOLDER, title = name, container = box, x = x.toFloat(), y = y.toFloat()).also { f -> app.store.save(f); apps.forEachIndexed { i, n -> item(n, 0, 0, f.id).apply { rank = i; app.store.save(this) } } }

    private fun phone(test: (LauncherActivity) -> Unit) {
        TestPhone.install(*(1..16).map { "t.a$it" to "A$it" }.toTypedArray()); app.store.items.toList().forEach(app.store::delete); app.store.groups.toList().forEach(app.store::delete)
        app.prefs[P.folderStyle] = "SPLIT"; app.prefs[P.folderTexture] = "FABRIC"; app.prefs[P.folderBackground] = 0xFF4A4F5C.toInt(); app.prefs[P.folderCell.labelColor] = -1; app.prefs[P.pageCount] = 1; app.prefs[P.folderGrey] = false
        item(1, 0, 0); item(2, 1, 0); item(3, 0, 3); item(4, 0, 0, Box.DOCK)
        val high = folder("High", 2, 1, Box.DESKTOP, 5, 6, 7, 8, 9); folder("Low", 3, 0, Box.DOCK, 10, 11); val deep = folder("Deep", 0, 0, high.id, 12, 13, 14, 15, 16, 1, 2, 3, 4); deep.rank = 9; app.store.save(deep)
        app.store.save(Group(0, "Games", GroupType.FOLDER, 0, apps = listOf(key(10), key(11), key(12))))
        TestPhone.launcher(test)
    }
    private fun LauncherActivity.icon(name: String) = shown().filterIsInstance<IconView>().last { it.label == name }
    private fun LauncherActivity.windows() = root.all().filterIsInstance<FolderWindow>()
    private fun LauncherActivity.top() = windows().last()
    /** Nothing is hidden by the bars, and the halves are as far apart as the folder is high. */
    private fun LauncherActivity.check(w: FolderWindow) {
        val (up, down) = w.apart!!; val p = boundsInRoot(w.panel); assertEquals(p.height().toFloat(), up + down, 1f); assertEquals(0, p.left); assertEquals(root.width, p.width())
        assertTrue("$p", p.top >= insets.top && p.bottom <= root.height - insets.bottom)
    }

    @Test fun itOpensBelowItsRow() = phone { a ->
        val at = a.boundsInRoot(a.icon("High")); a.icon("High").performClick(); settle(); val w = a.top(); a.check(w); a.picture("split-high")
        assertEquals("the row stays", 0f, w.apart!!.first, 0f); assertTrue(a.boundsInRoot(w.panel).top in at.bottom..at.bottom + 20)
        a.closeFolders(); settle(); assertEquals(0, a.windows().size); assertEquals(at, a.boundsInRoot(a.icon("High"))); assertNull(a.rift)
    }

    @Test fun fromTheDockItOpensAbove() = phone { a ->
        val at = a.boundsInRoot(a.icon("Low")); a.icon("Low").performClick(); settle(); val w = a.top(); a.check(w); a.picture("split-dock")
        assertEquals("the dock stays", 0f, w.apart!!.second, 0f); assertTrue(a.boundsInRoot(w.panel).bottom <= at.top)
    }

    /** It takes the place of the one it is in, and gives that back. */
    @Test fun oneInAnotherTakesItsPlace() = phone { a ->
        a.icon("High").performClick(); settle(); val outer = a.top(); val cut = a.rift!!.cut; a.icon("Deep").performClick(); settle(); val inner = a.top()
        assertEquals(2, a.windows().size); a.check(inner); assertEquals(cut, a.rift!!.cut); assertEquals(View.INVISIBLE, outer.visibility); assertTrue(a.shown().any { it is IconView && it.label == "A12" }); a.picture("split-inner")
        a.closeFolder(); settle(); assertEquals(listOf(outer), a.windows()); a.check(outer); assertEquals(1f, outer.alpha, 0f); assertTrue(a.shown().any { it is IconView && it.label == "A5" })
        // Anywhere outside closes it.
        outer.performClick(); settle(); assertEquals(0, a.windows().size)
    }

    @Test fun inTheAppDrawer() = phone { a ->
        a.openDrawer(); settle(); a.icon("Games").performClick(); settle(); a.check(a.top()); a.picture("split-drawer"); a.closeFolder(); settle(); assertEquals(0, a.windows().size); assertTrue(a.shown().any { it is IconView && it.label == "Games" })
    }

    @Test fun withoutAnAnchorOrAnimation() = phone { a ->
        app.prefs[P.animSpeed] = 0; val f = app.store.items.single { it.title == "High" }; a.openFolder(f, null); settle(); a.check(a.top()); a.picture("split-middle"); a.closeFolder(); settle(); assertEquals(0, a.windows().size); app.prefs[P.animSpeed] = 100
        // Closed while it is still opening.
        a.icon("High").performClick(); a.closeFolders(); settle(); assertEquals(0, a.windows().size)
    }

    /** A change behind it or in it leaves it where it is. */
    @Test fun itStaysThroughAChange() = phone { a ->
        a.icon("High").performClick(); settle(); val cut = a.rift!!.cut; val was = a.boundsInRoot(a.top().panel)
        app.store.items.single { it.title == "High" }.run { title = "Other"; app.store.save(this) }; app.changed(); settle()
        assertEquals(1, a.windows().size); assertEquals(cut, a.rift!!.cut); assertEquals(was, a.boundsInRoot(a.top().panel)); a.check(a.top())
    }

    /** The halves are drawn as far apart as they are, and nothing between them is lost. */
    @Test fun theHalvesMoveApart() = phone { a ->
        fun row(): android.graphics.Bitmap = android.graphics.Bitmap.createBitmap(a.root.width, a.root.height, android.graphics.Bitmap.Config.ARGB_8888).also { a.root.draw(android.graphics.Canvas(it)) }
        fun full(b: android.graphics.Bitmap, y: Int) = (0 until b.width).any { b.getPixel(it, y) ushr 24 > 200 }
        val v = a.icon("A3"); val y = a.boundsInRoot(v).let { (it.top until it.bottom).first { y -> full(row(), y) } }
        a.icon("High").performClick(); settle(); val (_, down) = a.top().apart!!; val b = row(); val x0 = a.boundsInRoot(v).run { left until right }
        assertTrue("the icon is further down", y + down.toInt() >= b.height || x0.any { b.getPixel(it, y + down.toInt() + 1) ushr 24 > 200 })
    }

    /** If Mira knows the wallpaper, that comes apart as well: above the folder it has moved up, below it down. */
    @Test fun theWallpaperComesApart() = phone { a ->
        val w = a.root.width; val h = a.root.height; fun red(y: Int) = 255 * y / h
        val b = android.graphics.Bitmap.createBitmap(IntArray(w * h) { android.graphics.Color.rgb(red(it / w), 90, 255 - red(it / w)) }, w, h, android.graphics.Bitmap.Config.ARGB_8888)
        assertTrue(Paper.hang(app, b)); Paper.keep(app, Paper.present(app)!!, Wallpapers.file(b, android.graphics.Bitmap.CompressFormat.PNG, 100)); a.bend(); for (i in 1..200) { settle(); if (Paper.now?.picture != null) break; Thread.sleep(10) }
        a.icon("Low").performClick(); settle(); val (up, down) = a.top().apart!!; assertTrue(up > 100 && down == 0f); a.picture("split-wallpaper")
        val seen = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { a.root.draw(android.graphics.Canvas(it)) }
        // What is behind is a fifth darker. The wallpaper itself is a little larger than the screen.
        val y = h / 3; val got = android.graphics.Color.red(seen.getPixel(w / 2, y)); val want = red(y + up.toInt()) * (255 - 0x38) / 255; assertTrue("$got, not $want", kotlin.math.abs(got - want) < 14)
        a.closeFolders(); settle(); assertEquals("only while it is open", false, app.backdrop.watches)
    }

    @Test @Config(qualifiers = "w720dp-h360dp-land-xhdpi") fun onItsSide() = phone { a -> a.icon("High").performClick(); settle(); a.check(a.top()); a.picture("split-side") }
    @Test @Config(qualifiers = "ar-ldrtl-w360dp-h720dp-xhdpi") fun fromRightToLeft() = phone { a -> app.prefs[P.folderTitleAt] = "TOP"; a.icon("High").performClick(); settle(); a.check(a.top()); a.picture("split-rtl") }
}
