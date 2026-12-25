package app.miralauncher

import android.content.ComponentName
import android.content.ContextWrapper
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ScrollingView
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.turn
import app.miralauncher.model.Box
import app.miralauncher.model.Group
import app.miralauncher.model.GroupType
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.settings.Hole
import app.miralauncher.ui.AppDrawer
import app.miralauncher.ui.FolderWindow
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.PagedView
import app.miralauncher.ui.SearchBar
import app.miralauncher.ui.SearchOverlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A phone on its side is only half as high. Everything still has to be on the screen, whole, and not on top of something else. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w720dp-h360dp-land-xhdpi", sdk = [36])
class LandscapeTest(private val name: String, private val size: String, private val open: ((View) -> Unit) -> Unit) {
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun screens() = Screens.all.map { (k, v) -> arrayOf<Any>(k, SMALL, v) } +
            // A long phone gives a folder more columns and the previews more room, which is where the bars got in the way.
            Screens.all.filterKeys { !it.startsWith("settings") }.map { (k, v) -> arrayOf<Any>("$k, long phone", "w914dp-h411dp-land-xhdpi", v) }
        private const val SMALL = "w720dp-h360dp-land-xhdpi"
    }

    @Test fun everythingIsOnTheScreen() {
        RuntimeEnvironment.setQualifiers(size); TestPhone.install(*Array(40) { "p.a$it" to "Application $it" }); Screens.crowded = true; Screens.bars = Insets.of(60, 48, 96, 0)
        try { open(::check) } finally { Screens.crowded = false; Screens.bars = Insets.NONE }
    }

    private fun check(root: View) {
        root.viewTreeObserver.dispatchOnPreDraw(); settle(); root.picture("land-$name")
        fun place(v: View) = IntArray(2).also(v::getLocationInWindow).let { (x, y) -> val s = generateSequence(v) { it.parent as? View }.fold(1f) { s, p -> s * p.scaleX }; Rect(x, y, x + (v.width * s).toInt(), y + (v.height * s).toInt()) }
        val bad = ArrayList<String>(); val launcher = generateSequence(root.context) { (it as? ContextWrapper)?.baseContext }.any { it is LauncherActivity } || root.all().any { it.context is LauncherActivity }
        val window = Rect(0, 0, root.width, root.height).apply { if (launcher) { left += Screens.bars.left; top += Screens.bars.top; right -= Screens.bars.right; bottom -= Screens.bars.bottom } }
        for (v in root.all().filter { it.isShown && it.width > 0 && it.alpha > 0 }) {
            val said = (v as? TextView)?.text?.takeIf { it.isNotBlank() } ?: (v as? IconView)?.label ?: v.contentDescription; if (said == null && (!v.isClickable || v.width == root.width && v.height == root.height)) continue // a background goes behind the bars
            val what = "${v.javaClass.simpleName} \"$said\""; val r = place(v)
            val moves = generateSequence(v.parent as? View) { it.parent as? View }.any { it is ScrollView || it is HorizontalScrollView || it is ScrollingView || it is PagedView || it is Hole }
            // What scrolls up and down still has to fit between the sides.
            val wide = moves && generateSequence(v.parent as? View) { it.parent as? View }.none { it is HorizontalScrollView || it is PagedView || it is Hole }
            if (wide && (r.left < window.left - 2 || r.right > window.right + 2)) bad += "$what is outside: $r"
            if (!moves && !Rect(window).apply { inset(-2, -2) }.contains(r)) bad += "$what is outside: $r"
            (v as? TextView)?.layout?.let { l ->
                if ((0 until l.lineCount).any { l.getEllipsisCount(it) > 0 }) bad += "$what is cut off"
                if (l.height > v.height + 2 && v.maxLines != 1) bad += "$what is higher than its room: ${l.height} in ${v.height}"
            }
        }
        // Many keyboards take the whole screen here, unless asked not to: then nobody sees what is found.
        for (v in root.all().filterIsInstance<EditText>().filter { it.imeOptions and EditorInfo.IME_MASK_ACTION in setOf(EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_GO) })
            if (v.imeOptions and EditorInfo.IME_FLAG_NO_EXTRACT_UI == 0) bad += "the keyboard hides what \"${v.hint}\" finds"
        val icons = root.all().filterIsInstance<IconView>().filter { it.isShown && it.width > 0 && it.parent !is Hole }.groupBy { it.parent }
        for (row in icons.values) for (i in row.indices) for (j in 0 until i) if (Rect.intersects(place(row[i]).apply { inset(2, 2) }, place(row[j]))) bad += "${row[i].label} lies on ${row[j].label}"
        for (l in icons.values) for (v in l) if (v.iconBounds().height() < 32 * place(v).width() / v.width * v.resources.displayMetrics.density) bad += "the icon of ${v.label} is tiny: ${v.iconBounds()}"
        assertEquals(name, emptyList<String>(), bad)
    }
}

/** The phone is turned while something is open. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-port-xhdpi", sdk = [36])
class TurnTest {
    private fun LauncherActivity.places() = window.decorView.all().filterIsInstance<IconView>().filter { it.isShown }.associate { v -> v.label.toString() to IntArray(2).also(v::getLocationInWindow).let { (x, y) -> Rect(x, y, x + v.width, y + v.height) } }

    @Test fun turningThereAndBackChangesNothing() = TestPhone.launcher { a ->
        val app = TestPhone.app; app.store.items.toList().forEach(app.store::delete)
        for ((n, x, y) in listOf(Triple("Mail", 0f, 0f), Triple("Maps", 4f, 4f))) app.store.save(Item(title = n, customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), x = x, y = y))
        app.changed(); settle(); val before = a.places(); val items = app.store.items.map { Triple(it.title, it.x, it.y) }
        assertEquals(setOf("Mail", "Maps"), before.keys)
        turn(a, "w720dp-h360dp-land-xhdpi"); val side = a.places(); a.picture("turned")
        assertEquals(1440, a.window.decorView.width); assertEquals(before.keys, side.keys)
        assertTrue("uses the whole width: $side", side["Maps"]!!.right > 1100 && side.values.all { it.bottom <= 720 })
        turn(a, "w360dp-h720dp-port-xhdpi"); assertEquals(before, a.places()); assertEquals(items, app.store.items.map { Triple(it.title, it.x, it.y) })
    }

    /** The number of columns set for a phone on its side is also that of what is found, and of the most used apps in Mira's own feed. */
    @Test fun foundAppsStandInAsManyColumnsAsTheDrawerHas() {
        TestPhone.install(*Array(40) { "t.a$it" to "App $it" }); val prefs = TestPhone.app.prefs; prefs[P.drawerCols] = 4; prefs[P.drawerColsLand] = 8; prefs[P.searchTab] = "NEW"
        TestPhone.launcher { a ->
            /** How many icons stand next to each other in the second row, as the first may hold a single best match. */
            fun row(v: View) = v.all().filterIsInstance<IconView>().filter { it.isShown && it.width > 0 }.groupBy { IntArray(2).also(it::getLocationInWindow)[1] }.maxOf { it.value.size }
            for ((way, cols) in listOf("w720dp-h360dp-land-xhdpi" to 8, "w360dp-h720dp-port-xhdpi" to 4)) {
                turn(a, way); a.openDrawer(); settle(); val drawer = a.window.decorView.all().filterIsInstance<AppDrawer>().single(); assertEquals("drawer, $way", cols, row(drawer))
                val field = drawer.all().filterIsInstance<EditText>().single(); field.setText("app"); settle(); assertEquals("found in the drawer, $way", cols, row(drawer))
                a.closeDrawer(); settle()
                for (q in listOf("", "app")) { a.openSearch(q); settle(); assertEquals("search for '$q', $way", cols, row(a.window.decorView.all().filterIsInstance<SearchOverlay>().last())); a.closeSearch(false); settle() }
            }
        }
    }

    /** Turning the phone, or an app that is updated meanwhile, leaves the drawer where it was: what was typed, the tab, and how far down. */
    @Test fun theOpenDrawerKeepsItsPlace() {
        val app = TestPhone.app; val apps = Array(60) { "t.a$it" to "App ${10 + it}" }; TestPhone.install(*apps, "t.b" to "Bb")
        app.store.save(Group(1, "Mine", GroupType.TAB, 1, apps = (0 until 60).map { TestPhone.key("t.a$it") }))
        val sides = listOf("w720dp-h360dp-land-xhdpi", "w360dp-h720dp-port-xhdpi")
        for (style in listOf("VERTICAL", "HORIZONTAL")) {
            app.prefs[P.drawerStyle] = style
            TestPhone.launcher { a ->
                val drawer = a.window.decorView.all().filterIsInstance<AppDrawer>().single(); fun field() = drawer.all().filterIsInstance<EditText>().single()
                fun pager() = drawer.all().filterIsInstance<PagedView>().single()
                /** The first app that is in sight. */
                fun first() = Rect().let { r -> drawer.all().filterIsInstance<IconView>().filter { it.isShown && it.getGlobalVisibleRect(r) && r.height() == it.height && r.left >= 0 && r.right <= drawer.width }.map { it.label.toString() } }.minOrNull()
                a.openDrawer(); settle(); field().setText("bb"); field().requestFocus(); settle()
                for (way in sides) { turn(a, way); assertTrue(drawer.isOpen); assertEquals(way, "bb", field().text.toString()); assertTrue(field().hasFocus()); assertEquals(listOf("Bb"), drawer.all().filterIsInstance<IconView>().filter { it.isShown }.map { it.label.toString() }) }
                app.changed(); settle(); assertEquals("something changed", "bb", field().text.toString())

                field().setText(""); val tab = pager().childCount - 1
                pager().jumpTo(tab); settle(); (pager().getChildAt(tab) as? androidx.recyclerview.widget.RecyclerView)?.scrollBy(0, 700); settle()
                val before = first(); assertTrue("$style: further down, at $before", before!! > "App 20")
                app.changed(); settle(); assertEquals("$style: something changed", before, first())
                turn(a, sides[0]); assertTrue("$style: from $before to ${first()}", first()!! in "App 20".."App 60"); assertEquals("the same tab", 1, pager().run { if (style == "VERTICAL") page else minOf(page, 1) })
                a.closeDrawer(); settle(); a.openDrawer(); settle(); assertEquals("$style: opened anew, it starts at the top", 0, pager().page); assertEquals("", field().text.toString())
                turn(a, sides[1])
            }
        }
    }

    /** What is open stays open, and is laid out for the new size. */
    @Test fun whatIsOpenStaysOpen() {
        fun open(f: (LauncherActivity) -> Unit, there: (LauncherActivity) -> Boolean) = TestPhone.launcher { a ->
            val app = TestPhone.app; TestPhone.install("t.a" to "Aa"); app.store.items.toList().forEach(app.store::delete)
            app.store.save(Item(id = 900, type = ItemType.FOLDER, title = "Games", customTitle = true, x = 1f, y = 1f, container = Box.DESKTOP))
            app.store.save(Item(title = "Mail", customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), container = 900))
            app.changed(); settle(); f(a); settle(); assertTrue("open", there(a))
            for (way in listOf("w720dp-h360dp-land-xhdpi", "w360dp-h720dp-port-xhdpi")) { turn(a, way); settle(); assertTrue("still open, $way", there(a)) }
        }
        open({ a -> a.openFolder(TestPhone.app.store.items.first { it.id == 900L }, null) }) { a -> a.window.decorView.all().filterIsInstance<FolderWindow>().count { it.isShown && it.panel.width > 0 } == 1 }
        open({ it.openDrawer() }) { a -> a.window.decorView.all().filterIsInstance<AppDrawer>().single().isOpen }
        open({ it.openSearch("ab") }) { a -> a.window.decorView.all().filterIsInstance<SearchOverlay>().singleOrNull()?.field?.text?.toString() == "ab" }
    }

    /** What is in the first row can be moved along it, although the choices to remove it are at the top as well. */
    @Test fun theFirstRowCanBeDroppedOn() = TestPhone.launcher { a ->
        val app = TestPhone.app; app.store.items.toList().forEach(app.store::delete)
        app.store.save(Item(title = "Mail", customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), x = 0f, y = 0f)); app.changed(); settle()
        turn(a, "w720dp-h360dp-land-xhdpi"); Screens.bars = Insets.of(0, 48, 0, 0); try { Screens.bars(a) } finally { Screens.bars = Insets.NONE }
        settle(); a.window.decorView.run { measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)); layout(0, 0, width, height) }
        val r = a.places()["Mail"]!!; val v = a.window.decorView.all().filterIsInstance<IconView>().first { it.isShown && it.label == "Mail" }
        fun touch(action: Int, x: Float) = MotionEvent.obtain(0, 0, action, x, r.exactCenterY(), 0).let { a.dispatchTouchEvent(it); it.recycle() }
        touch(MotionEvent.ACTION_DOWN, r.exactCenterX()); v.performLongClick(); for (i in 1..20) touch(MotionEvent.ACTION_MOVE, r.exactCenterX() + 2f * r.width() * i / 20); a.picture("drag-side"); settle(); touch(MotionEvent.ACTION_UP, r.exactCenterX() + 2f * r.width()); settle()
        assertEquals(2f to 0f, app.store.items.single().let { it.x to it.y })
    }

    /** The dock stands at the right edge with its first icon at the bottom, as if it had turned with the phone, and is upright again after it. */
    private fun dock(way: String, slides: Boolean = false, bar: String = "") = TestPhone.launcher { a ->
        val app = TestPhone.app; app.store.items.toList().forEach(app.store::delete); app.prefs[P.dockOverlay] = slides; app.prefs[P.searchBar] = bar.ifEmpty { "NONE" }
        for (i in 0..3) app.store.save(Item(title = "D$i", customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), container = Box.DOCK, x = i.toFloat()))
        app.changed(); settle(); turn(a, "$way-w720dp-h360dp-land-xhdpi")
        if (slides) { assertTrue("waits", a.places().isEmpty()); a.javaClass.getDeclaredMethod("showDock", Boolean::class.java).apply { isAccessible = true }.invoke(a, true); settle() }
        a.picture("dock-$way-$slides-$bar"); val p = a.places(); assertEquals(setOf("D0", "D1", "D2", "D3"), p.keys)
        assertTrue("at the right: $p", p.values.all { it.left > 1440 - 300 && it.right <= 1440 && it.left == p["D0"]!!.left })
        assertTrue("first at the bottom: $p", (1..3).all { p["D$it"]!!.bottom <= p["D${it - 1}"]!!.top + 2 }); assertTrue("five places: $p", p["D0"]!!.bottom in 700..720)
        if (bar.isNotEmpty()) {
            val b = a.window.decorView.all().filterIsInstance<SearchBar>().single { it.isShown }; assertTrue("stands: ${b.width} by ${b.height}", b.height > b.width * 4)
            val left = IntArray(2).also(b::getLocationInWindow)[0]; assertEquals("beside the dock", bar == "DOCK_ABOVE", left < p["D0"]!!.left); return@launcher
        }
        // The first icon is carried to the empty fifth place, at the top.
        val v = a.window.decorView.all().filterIsInstance<IconView>().first { it.isShown && it.label == "D0" }; val from = p["D0"]!!; val step = p["D0"]!!.top - p["D1"]!!.top
        fun touch(action: Int, y: Float) = MotionEvent.obtain(0, 0, action, from.exactCenterX(), y, 0).let { a.dispatchTouchEvent(it); it.recycle() }
        touch(MotionEvent.ACTION_DOWN, from.exactCenterY()); v.performLongClick(); for (i in 1..20) touch(MotionEvent.ACTION_MOVE, from.exactCenterY() - 4f * step * i / 20); settle(); touch(MotionEvent.ACTION_UP, from.exactCenterY() - 4f * step); settle()
        assertEquals(4f, app.store.items.first { it.title == "D0" }.x); assertEquals("under the finger", from.top - 4f * step, a.places()["D0"]!!.top.toFloat(), 4f)
        turn(a, "$way-w360dp-h720dp-port-xhdpi"); if (!slides) assertEquals("along the bottom again", 1, a.places().values.map { it.top }.distinct().size)
    }
    @Test fun theDockStandsAtTheSide() = dock("ldltr")
    @Test fun theDockStandsAtTheSameSideFromRightToLeft() = dock("ldrtl")
    @Test fun aDockThatSlidesInDoesSoFromTheSide() = dock("ldltr", slides = true)
    @Test fun itsSearchBarStandsBesideIt() = dock("ldltr", bar = "DOCK_BELOW")
    @Test fun aSearchBarAboveTheDockIsOnTheOtherSideOfIt() = dock("ldrtl", bar = "DOCK_ABOVE")

    /** Upright, where a long folder cannot get wider. */
    @Test fun aLongFolderScrollsRatherThanShrinkItsIcons() {
        Screens.crowded = true
        try { Screens.all.getValue("folder").invoke { root ->
            root.picture("long-folder"); val icons = root.all().filterIsInstance<IconView>().filter { it.label.startsWith("App ") }
            assertEquals(30, icons.size); assertTrue("large enough: ${icons[0].iconBounds()}", icons.all { it.iconBounds().height() >= 40 * 2 })
            val scroll = generateSequence(icons[0].parent as View) { it.parent as? View }.first { it is ScrollView }
            assertTrue("the last ones can be scrolled to", scroll.canScrollVertically(1)); scroll.scrollTo(0, 100_000)
            assertTrue("and then show", icons.last().getGlobalVisibleRect(Rect()))
        } } finally { Screens.crowded = false }
    }
}
