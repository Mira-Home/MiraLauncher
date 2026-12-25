package app.miralauncher

import android.app.WallpaperColors
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.app
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.model.Box
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.TestPhone.key
import app.miralauncher.TestPhone.shown
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
import app.miralauncher.ui.AppDrawer
import app.miralauncher.ui.BarWithButtons
import app.miralauncher.ui.FolderWindow
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.MenuRow
import app.miralauncher.ui.PopupMenu
import app.miralauncher.ui.SearchBar
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The shadow of a search bar falls beside it and never on it, however much of what is behind can be seen through it. */
@RunWith(RobolectricTestRunner::class)
class ShadeTest {
    private class Seen(val all: Bitmap, val x: Int, val y: Int, val w: Int, val h: Int) {
        fun light(x: Int, y: Int) = all.getPixel(x, y).let { Color.red(it) + Color.green(it) + Color.blue(it) }
    }

    /** The bar without and with its shadow. */
    private fun both(name: String, shadow: Pref<Boolean>, open: (LauncherActivity) -> Unit = {}): List<Seen> = listOf(false, true).map { on ->
        lateinit var seen: Seen
        app.prefs[shadow] = on; app.prefs[P.wallpaperZoom] = false
        launcher { a ->
            open(a); settle(); val root = a.window.decorView; if (on) a.picture("shade-$name")
            val bar = root.all().filterIsInstance<BarWithButtons>().single { it.isShown }; val at = IntArray(2).also(bar::getLocationInWindow)
            seen = Seen(Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).run { drawColor(0xFF9AA6C8.toInt()); root.draw(this) } }, at[0], at[1], bar.width, bar.height)
        }
        seen
    }

    private fun check(name: String, two: List<Seen>) {
        val (off, on) = two; assertEquals(listOf(off.x, off.y, off.w, off.h), listOf(on.x, on.y, on.w, on.h)); val x = on.x + on.w / 2; val y = on.y + on.h / 2
        // All of it except the corners, which are round, and in the middle up to its edges.
        val r = minOf(on.w, on.h) / 4; val within = (on.x + r until on.x + on.w - r).flatMap { px -> (on.y + r until on.y + on.h - r).map { px to it } }
        for ((px, py) in within + (on.y + 2 until on.y + on.h - 2).map { x to it } + (on.x + 2 until on.x + on.w - 2).map { it to y }) assertEquals("$name: on the bar at $px, $py", off.all.getPixel(px, py), on.all.getPixel(px, py))
        for ((side, p) in mapOf("above" to (x to on.y - 2), "below" to (x to on.y + on.h + 1), "to the left" to (on.x - 2 to y), "to the right" to (on.x + on.w + 1 to y)))
            assertTrue("$name: $side of the bar, ${off.light(p.first, p.second)} and ${on.light(p.first, p.second)}", on.light(p.first, p.second) < off.light(p.first, p.second) - 8)
        // Where the parent of the bar ends, it goes on.
        if (on.y + on.h + 5 < on.all.height) assertTrue("$name: further below", on.light(x, on.y + on.h + 5) < off.light(x, on.y + on.h + 5))
    }

    @Test fun inTheDrawer() {
        install("t.mail" to "Mail")
        check("drawer", both("drawer", P.drawerSearchShadow) { it.openDrawer() })
        app.prefs[P.drawerSearchColor] = 0x6020C040; app.prefs[P.glass] = true; check("drawer, glass", both("drawer-glass", P.drawerSearchShadow) { it.openDrawer() })
    }

    @Test fun onTheHomeScreen() {
        app.prefs[P.searchBarColor] = 0x40FFFFFF
        for (place in listOf("TOP", "DOCK_ABOVE", "DOCK_BELOW")) { app.prefs[P.searchBar] = place; check(place, both(place, P.searchBarShadow)) }
        app.prefs[P.glass] = true; check("glass", both("glass", P.searchBarShadow))
    }

    @Config(qualifiers = "w800dp-h360dp-land")
    @Test fun besideTheDock() { app.prefs[P.searchBarColor] = 0x40FFFFFF; app.prefs[P.searchBar] = "DOCK_ABOVE"; check("side", both("side", P.searchBarShadow)) }

    @Test fun onAPage() {
        app.prefs[P.searchBar] = "NONE"; app.prefs[P.searchBarColor] = 0x40FFFFFF
        app.store.save(Item(type = ItemType.SEARCH_BAR, container = Box.DESKTOP, x = 0f, y = 1f, w = 4f, h = 1f))
        check("page", both("page", P.searchBarShadow))
    }

    /** Dark words on a dark wallpaper cannot be read, whatever accent colour Android has made of it. */
    @Test fun theWordsGoByTheWallpaper() {
        app.prefs[P.searchBar] = "DOCK_ABOVE"; app.prefs[P.searchBarColor] = 0x50FFFFFF; app.prefs[P.searchBarButtons] = setOf("DATE")
        fun words(a: LauncherActivity) = a.window.decorView.all().filterIsInstance<SearchBar>().single { it.isShown }.all().filterIsInstance<TextView>()
        fun paper(c: Int) = WallpaperColors(Color.valueOf(c), null, null)
        launcher { a ->
            for ((paper, ink) in listOf(0xFF101018.toInt() to Color.WHITE, 0xFFE4E8F2.toInt() to 0xFF202124.toInt(), 0xFF101018.toInt() to Color.WHITE)) {
                a.wallpaperIs(paper(paper)); settle(); val w = words(a); assertEquals(2, w.size)
                for (v in w) { assertEquals("${v.text} on ${Integer.toHexString(paper)}", ink, v.currentTextColor); assertTrue("glows", v.shadowRadius > 0); assertNotEquals("in another colour", ink and 0xFFFFFF, v.shadowColor and 0xFFFFFF) }
                a.picture("words-${Integer.toHexString(paper)}")
            }
        }
        app.prefs[P.searchBarColor] = Color.WHITE
        launcher { a -> a.wallpaperIs(paper(0xFF101018.toInt())); settle(); for (v in words(a)) { assertEquals("a solid bar hides the wallpaper", 0xFF202124.toInt(), v.currentTextColor); assertEquals(0f, v.shadowRadius) } }
    }

    /** The same goes for everything else that lets the wallpaper through, unless it lies on something that does not. */
    @Test fun theWordsOnSeeThroughColors() {
        val veil = 0x50FFFFFF; fun on(ground: Int) = ColorUtils.compositeColors(veil, ground)
        install("t.a" to "Aa", "t.b" to "Bb", "t.c" to "Cc"); app.store.save(Group(1, "Money", GroupType.FOLDER, 1, apps = listOf(key("t.a"))))
        for (solid in listOf(false, true)) {
            for (c in listOf(P.drawerColor, P.folderBackground, P.popupColor, P.searchColor)) app.prefs[c] = if (solid && c === P.drawerColor) 0xFFFFFFFF.toInt() else veil
            launcher { a ->
                for (paper in listOf(0xFF101018.toInt(), 0xFFE4E8F2.toInt())) {
                    a.wallpaperIs(WallpaperColors(Color.valueOf(paper), null, null)); settle()
                    fun check(what: String, ground: Int, root: View) {
                        val icons = root.all().filterIsInstance<IconView>().filter { it.isShown }.map { it.style.color }
                        val words = root.all().filterIsInstance<TextView>().filter { it.isShown && it.text.isNotBlank() }.map { it.currentTextColor or (0xFF shl 24) }
                        a.picture("see-through-$what-${Integer.toHexString(paper)}-$solid"); assertTrue("$what has something to read", icons.isNotEmpty() || words.isNotEmpty())
                        for (c in icons + words) ColorUtils.calculateContrast(c, ground).let { assertTrue("$what on ${Integer.toHexString(paper)}, a solid drawer: $solid. ${Integer.toHexString(c)} on ${Integer.toHexString(ground)} is $it", it >= 3) }
                    }
                    fun menu(what: String, ground: Int) { a.menu(listOf(MenuRow("One") {}, MenuRow("Two") {}, MenuRow("Three") {}), 300, 500, 600); settle(); check(what, on(ground), a.shown().filterIsInstance<PopupMenu>().single()); a.closePopup() }
                    val drawer = if (solid) Color.WHITE else on(paper)
                    menu("menu", paper)
                    a.openDrawer(); settle(); check("drawer", drawer, a.shown().filterIsInstance<AppDrawer>().single()); menu("menu-in-the-drawer", drawer)
                    a.shown().filterIsInstance<IconView>().first { it.label == "Money" }.performClick(); settle(); check("folder-in-the-drawer", on(drawer), a.shown().filterIsInstance<FolderWindow>().single())
                    a.closeFolders(); settle(); a.closeDrawer(); settle()
                    a.openSearch("a"); settle(); check("search", on(paper), a.search!!); a.closeSearch(false); settle()
                }
            }
        }
    }

    /** What moves takes its shadow along, and what is gone leaves none. */
    @Test fun itGoesAlong() {
        app.prefs[P.searchBar] = "TOP"; app.prefs[P.searchBarShadow] = true
        launcher { a ->
            val root = a.window.decorView; val bar = root.all().filterIsInstance<BarWithButtons>().single { it.isShown }
            fun dark(y: Int) = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).let { b -> Canvas(b).run { drawColor(Color.WHITE); root.draw(this) }; Color.red(b.getPixel(root.width / 2, y)) < 250 }
            val y = IntArray(2).also(bar::getLocationInWindow)[1] + bar.height + 2; val far = bar.height * 3
            assertTrue(dark(y)); assertFalse(dark(y + far))
            (bar.layoutParams as LinearLayout.LayoutParams).topMargin += far; bar.requestLayout(); settle(); assertTrue("moved along", dark(y + far)); assertFalse("and is not left behind", dark(y))
            bar.visibility = View.INVISIBLE; settle(); assertFalse("gone", dark(y + far))
        }
    }
}
