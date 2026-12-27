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
import app.miralauncher.TestPhone.key
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.backup.Choice
import app.miralauncher.backup.Theme
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.Themes
import app.miralauncher.model.Action
import app.miralauncher.model.Box
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.settings.Paper
import app.miralauncher.settings.ThemePicture
import app.miralauncher.ui.AppDrawer
import app.miralauncher.ui.BarWithButtons
import app.miralauncher.ui.FolderWindow
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Look
import app.miralauncher.ui.MenuRow
import app.miralauncher.ui.PaperView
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

    /** While a theme or a wallpaper is tried on, what counts is the one that is seen, not the one that is still behind it. Android 8.0 does not tell of any colours. */
    @Config(minSdk = 27)
    @Test fun namesOnAWallpaperThatIsTriedOn() {
        val night = 0xFF101018.toInt(); val day = 0xFFE4E8F2.toInt(); val brown = 0xFF4A2419.toInt(); val pale = 0xFFF0E0D8.toInt(); val dark = 0xFF202124.toInt(); val p = app.prefs; p[P.onboarded] = true
        app.store.save(Item(title = "Aa", customTitle = true, target = Launchable.Do(Action.DEFAULT_PAGE), x = 0f, y = 2f)); p[P.desktopCell.labelShadow] = false
        fun bitmap(left: Int, right: Int = left) = Bitmap.createBitmap(3000, 1200, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).run { drawColor(left); drawRect(1500f, 0f, 3000f, 1200f, android.graphics.Paint().apply { color = right }) } }
        fun LauncherActivity.ink() = window.decorView.all().filterIsInstance<IconView>().single { it.isShown && it.label == "Aa" }.style.color
        fun LauncherActivity.dots() = Look(this, p).dots
        fun preview(page: String, f: (LauncherActivity) -> Unit) = androidx.test.core.app.ActivityScenario.launch<LauncherActivity>(android.content.Intent(app, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, page)).use { s -> s.onActivity { a -> settle(); f(a) } }
        // A theme with its own wallpaper, while the present one is the opposite of it.
        for ((ground, mine, behind) in listOf(Triple(day, brown, night), Triple(night, pale, day))) {
            p[P.desktopCell.labelColor] = Color.WHITE; p[P.indicatorColor] = Color.WHITE
            val png = java.io.ByteArrayOutputStream().also { bitmap(ground).compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            val c = Choice(ThemeFile.of(app, Theme("X", "", mapOf(P.desktopCell.labelColor.key to mine, P.indicatorColor.key to mine), png), "x"), wallpaper = true); val themes = Themes(app); Themes.trying = c; themes.tryOn(c)
            preview(LauncherActivity.TRIAL) { a ->
                assertEquals(mine, a.ink()); assertEquals(mine, a.dots()); a.picture("tried-${Integer.toHexString(ground)}")
                a.wallpaperIs(WallpaperColors(Color.valueOf(behind), null, null)); settle(); assertEquals("the one behind is not seen", mine, a.ink()); assertEquals(mine, a.dots())
                a.findViewById<View>(R.id.way_back).performClick(); settle(); assertEquals("and now it is", if (behind == day) dark else Color.WHITE, a.ink())
            }
            Themes.trying = null
        }
        // A photo that is dark on one side and light on the other: it depends on the part that is seen.
        p[P.desktopCell.labelColor] = pale; Paper.trying = Paper.Trial(bitmap(night, day), true)
        preview(LauncherActivity.PAPER) { a ->
            val v = a.window.decorView.all().filterIsInstance<PaperView>().single(); val h = a.window.decorView.all().filterIsInstance<PaperView.Handle>().single()
            fun lift() = android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_UP, 5f, 5f, 0).let { h.dispatchTouchEvent(it); it.recycle(); settle() }
            v.move(9e6f, 0f); lift(); assertEquals("dark there", pale, a.ink()); v.move(-9e6f, 0f); lift(); assertEquals("light there", dark, a.ink()); a.picture("tried-photo"); v.move(9e6f, 0f); lift(); assertEquals(pale, a.ink())
            v.move(-9e6f, 0f); lift(); a.wallpaperIs(WallpaperColors(Color.valueOf(night), null, null)); a.findViewById<View>(R.id.way_back).performClick(); settle(); assertEquals("the real one is dark", pale, a.ink())
        }
    }

    /** Names, the dots and widgets right on the wallpaper as well: a theme has its colours for its own wallpaper, and people keep theirs. */
    @Test fun namesOnAWallpaperTheyWereNotMadeFor() {
        val night = 0xFF101018.toInt(); val day = 0xFFE4E8F2.toInt(); val brown = 0xFF4A2419.toInt(); val dark = 0xFF202124.toInt(); val p = app.prefs
        fun paper(c: Int) = WallpaperColors(Color.valueOf(c), null, null)
        p[P.dockCell.label] = true
        app.store.save(Item(title = "Aa", customTitle = true, target = Launchable.Do(Action.DEFAULT_PAGE), x = 0f, y = 2f)); app.store.save(Item(title = "Bb", customTitle = true, target = Launchable.Do(Action.DEFAULT_PAGE), container = Box.DOCK, x = 1f, y = 0f))
        for (c in listOf(P.desktopCell, P.dockCell)) { p[c.labelColor] = brown; p[c.labelShadow] = false }; p[P.indicatorColor] = brown; p[P.dockColor] = 0
        launcher { a ->
            fun names() = a.window.decorView.all().filterIsInstance<IconView>().filter { it.isShown && it.label in listOf("Aa", "Bb") }.map { it.style }.toList()
            for ((ground, ink) in listOf(day to brown, night to Color.WHITE, 0xFF7A8090.toInt() to brown, day to brown)) {
                a.wallpaperIs(paper(ground)); settle(); val what = Integer.toHexString(ground); a.picture("names-$what"); assertEquals(2, names().size)
                for (s in names()) { assertEquals("names on $what", ink, s.color); assertEquals("a glow only for what Mira has chosen", ink != brown, s.glow) }
                val l = Look(a, p); assertEquals("dots on $what", ink, l.dots); assertEquals(ink, l.desktop(a).color)
            }
            // White ones have a shadow by themselves, which is enough unless it is nearly white behind them as well.
            for (c in listOf(P.desktopCell, P.dockCell)) { p[c.labelColor] = Color.WHITE; p[c.labelShadow] = true }; p[P.indicatorColor] = Color.WHITE
            for ((ground, ink) in listOf(night to Color.WHITE, 0xFFB4B8BC.toInt() to Color.WHITE, day to dark)) { a.wallpaperIs(paper(ground)); val l = Look(a, p); assertEquals(ink, l.desktop(a).color); assertEquals(ink, l.dock(a).color); assertEquals(ink, l.dots) }
            // A dock that is as good as solid has its own rule. One that lets something through counts with that.
            p[P.dockColor] = 0x90101018.toInt(); a.wallpaperIs(paper(day)); assertEquals("dark enough", Color.WHITE, Look(a, p).dock(a).color)
            // If nothing is known of the wallpaper, everything stays as it was chosen.
            a.wallpaperIs(null); p[P.desktopCell.labelColor] = brown; assertEquals(brown, Look(a, p).desktop(a).color); assertEquals(Color.WHITE, Look(a, p).dots)
        }
    }

    /** Mira's own themes have their colours for the wallpaper they come with, so nothing about them changes on that. */
    @Test fun themesKeepTheirColoursOnTheirOwnWallpaper() {
        for (t in Themes(app).ready().flatMap { it.looks }.flatMap { listOfNotNull(it, it.dark) }) { val main = ThemePicture.main(t) ?: continue; fun <T : Any> get(p: Pref<T>): T { @Suppress("UNCHECKED_CAST") return (t.settings[p.key] ?: p.default) as T }
            for ((what, ink, soft) in listOf(Triple("names", get(P.desktopCell.labelColor), get(P.desktopCell.labelShadow)), Triple("dots", get(P.indicatorColor), true))) assertEquals("${t.name}: $what", ink, Look.readable(ink, main, soft)) }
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
