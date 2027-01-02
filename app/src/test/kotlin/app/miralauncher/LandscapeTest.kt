package app.miralauncher

import android.content.ComponentName
import android.content.ContextWrapper
import android.graphics.Color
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
import androidx.recyclerview.widget.RecyclerView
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
            // What scrolls up and down still has to fit between the sides. A list can also go from side to side.
            val wide = moves && generateSequence(v.parent as? View) { it.parent as? View }.none { it is HorizontalScrollView || it is PagedView || it is Hole || it is RecyclerView && it.layoutManager?.canScrollHorizontally() == true }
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

    /**
     * The dock stands at the right edge with its first icon at the bottom, or at the left with its first icon at the top, as if it had turned
     * with the phone. Or it stays along the bottom. Either way it is upright again after it.
     */
    private fun dock(way: String, side: String = "RIGHT", slides: Boolean = false, bar: String = "") { RuntimeEnvironment.setQualifiers("+$way"); TestPhone.launcher { a ->
        val app = TestPhone.app; app.store.items.toList().forEach(app.store::delete); app.prefs[P.dockOverlay] = slides; app.prefs[P.searchBar] = bar.ifEmpty { "NONE" }; app.prefs[P.dockSide] = side
        for (i in 0..3) app.store.save(Item(title = "D$i", customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), container = Box.DOCK, x = i.toFloat()))
        app.store.save(Item(title = "Home", customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), x = 0f, y = 0f))
        app.changed(); settle(); turn(a, "+w720dp-h360dp-land-xhdpi"); val home = a.places().getValue("Home")
        fun show(on: Boolean) { a.javaClass.getDeclaredMethod("showDock", Boolean::class.java).apply { isAccessible = true }.invoke(a, on); settle() }
        if (slides) { assertEquals("waits", setOf("Home"), a.places().keys); show(true) }
        a.picture("dock-$way-$side-$slides-$bar"); val p = a.places() - "Home"; assertEquals(setOf("D0", "D1", "D2", "D3"), p.keys); val at = { r: Rect -> if (side == "BOTTOM") r.left else r.top }
        when (side) {
            "RIGHT" -> assertTrue("at the right: $p", p.values.all { it.left > 1440 - 300 && it.right <= 1440 && it.left == p["D0"]!!.left })
            "LEFT" -> assertTrue("at the left: $p", p.values.all { it.left >= 0 && it.right < 300 && it.left == p["D0"]!!.left })
            else -> assertTrue("along the bottom: $p", p.values.all { it.top > 720 - 300 && it.bottom <= 720 && it.top == p["D0"]!!.top } && p.values.maxOf { it.right } - p.values.minOf { it.left } > 1440 * .7f)
        }
        val order = p.toSortedMap().values.map(at); assertEquals("in order", if (side == "RIGHT" || side == "BOTTOM" && way == "ldrtl") order.sortedDescending() else order.sorted(), order); assertEquals(4, order.toSet().size)
        if (!slides) assertTrue("the page is beside it: $home $p", p.values.none { Rect.intersects(it, home) })
        if (bar.isNotEmpty()) {
            val b = a.window.decorView.all().filterIsInstance<SearchBar>().single { it.isShown }; val (x, y) = IntArray(2).also(b::getLocationInWindow)
            if (side == "BOTTOM") { assertTrue("lies: ${b.width} by ${b.height}", b.width > b.height * 4); assertEquals("over the dock", bar == "DOCK_ABOVE", y < p["D0"]!!.top); return@launcher }
            assertTrue("stands: ${b.width} by ${b.height}", b.height > b.width * 4); assertEquals("beside the dock, next to the page", (bar == "DOCK_ABOVE") == (side == "RIGHT"), x < p["D0"]!!.left); return@launcher
        }
        // The first icon is carried to the empty fifth place.
        val v = a.window.decorView.all().filterIsInstance<IconView>().first { it.isShown && it.label == "D0" }; val from = p["D0"]!!; val step = 4f * (at(p["D1"]!!) - at(from)); val far = if (side == "BOTTOM") step to 0f else 0f to step
        fun touch(action: Int, t: Float) = MotionEvent.obtain(0, 0, action, from.exactCenterX() + far.first * t, from.exactCenterY() + far.second * t, 0).let { a.dispatchTouchEvent(it); it.recycle() }
        touch(MotionEvent.ACTION_DOWN, 0f); v.performLongClick(); for (i in 1..20) touch(MotionEvent.ACTION_MOVE, i / 20f); a.picture("dock-$way-$side-$slides-$bar-drag"); settle(); touch(MotionEvent.ACTION_UP, 1f); settle()
        assertEquals(4f, app.store.items.first { it.title == "D0" }.x); assertEquals("under the finger", at(from) + step, at(a.places()["D0"]!!).toFloat(), 4f)
        if (slides) { show(false); assertEquals("out of sight again", setOf("Home"), a.places().keys) }
        turn(a, "+w360dp-h720dp-port-xhdpi"); if (!slides) assertEquals("along the bottom again", 1, (a.places() - "Home").values.map { it.top }.distinct().size)
    } }
    /** A thumb at the side starts on the dock. As that has nothing to turn there, the home screen does. */
    @Test fun aSwipeThatStartsOnTheDockTurnsThePage() { RuntimeEnvironment.setQualifiers("+ldltr"); TestPhone.launcher { a ->
        val app = TestPhone.app; app.store.items.toList().forEach(app.store::delete); app.prefs[P.pageCount] = 3; app.prefs[P.dockPages] = 1
        for (i in 0..3) app.store.save(Item(title = "D$i", customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), container = Box.DOCK, x = i.toFloat())); app.changed(); settle()
        fun pages() = a.window.decorView.all().filterIsInstance<PagedView>().filter { it.isShown }.let { l -> l.first { it.childCount == 3 }.page to l.first { it.childCount != 3 }.page }
        var time = 0L
        fun swipe(from: Float, y: Float, by: Float) {
            fun touch(action: Int, t: Float) = MotionEvent.obtain(time, time + (t * 200).toLong(), action, from + by * t, y, 0).let { a.dispatchTouchEvent(it); it.recycle() }
            touch(MotionEvent.ACTION_DOWN, 0f); for (i in 1..10) touch(MotionEvent.ACTION_MOVE, i / 10f); touch(MotionEvent.ACTION_UP, 1f); time += 5000; settle()
        }
        val d = a.places().getValue("D1"); swipe(d.exactCenterX(), d.exactCenterY(), -300f); assertEquals("along the bottom it is the dock's own", 0 to 0, pages())
        for (side in listOf("RIGHT", "LEFT")) {
            app.prefs[P.dockSide] = side; app.prefs[P.dockPages] = 1; app.changed(); settle(); turn(a, "+w720dp-h360dp-land-xhdpi"); val by = if (side == "RIGHT") -600f else 600f
            if (side == "LEFT") { swipe(1100f, 60f, -600f); assertEquals(1 to 0, pages()) }
            val at = a.places().getValue("D1"); swipe(at.exactCenterX(), at.exactCenterY(), by); assertEquals("from the $side", (if (side == "RIGHT") 1 else 0) to 0, pages())
            // A dock with pages of its own turns those.
            app.prefs[P.dockPages] = 2; app.changed(); settle(); val before = pages(); val on = a.places().getValue("D1"); swipe(on.exactCenterX(), on.exactCenterY(), -300f); assertEquals("the dock has two", before.first to 1, pages())
            turn(a, "+w360dp-h720dp-port-xhdpi"); swipe(600f, 300f, 600f); swipe(600f, 300f, 600f)
        }
    } }

    /** A camera at one side and the navigation buttons at the other: the dock ends before them, and its background goes on beneath if that is wanted. */
    private fun between(side: String) = TestPhone.launcher { a ->
        val app = TestPhone.app; app.store.items.toList().forEach(app.store::delete); app.prefs[P.dockSide] = side; app.prefs[P.dockBehindBar] = true; app.prefs[P.dockColor] = Color.RED; app.prefs[P.dockPadW] = 0; app.prefs[P.dockPadH] = 0
        for (i in 0..4) app.store.save(Item(title = "D$i", customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), container = Box.DOCK, x = i.toFloat()))
        app.changed(); settle(); turn(a, "+w720dp-h360dp-land-xhdpi"); val bars = Insets.of(64, 48, 96, 32); Screens.bars = bars; try { Screens.bars(a) } finally { Screens.bars = Insets.NONE }
        fun lay() { settle(); a.window.decorView.run { measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)); layout(0, 0, width, height) }; settle() }
        lay(); val p = a.places(); assertEquals(5, p.size); val free = Rect(bars.left, bars.top, 1440 - bars.right, 720 - bars.bottom); assertTrue("$p", p.values.all(free::contains))
        val b = android.graphics.Bitmap.createBitmap(1440, 720, android.graphics.Bitmap.Config.ARGB_8888).also { a.window.decorView.draw(android.graphics.Canvas(it)) }; a.picture("dock-bars-$side")
        fun red(x: Int, y: Int) = b.getPixel(x, y).let { Color.red(it) > 180 && Color.green(it) < 60 }
        assertEquals(side == "RIGHT", red(1436, 400)); assertEquals(side == "LEFT", red(3, 400)); assertEquals(side == "BOTTOM", red(720, 718))
        assertEquals("without space at its ends it goes to the corners", when (side) { "RIGHT" -> listOf(false, true, false, true); "LEFT" -> listOf(true, false, true, false); else -> listOf(false, false, true, true) }, listOf(red(3, 3), red(1436, 3), red(3, 716), red(1436, 716)))
        // While something is dragged, what is offered at the top leaves the whole dock free.
        val from = p.getValue("D2"); val v = a.window.decorView.all().filterIsInstance<IconView>().first { it.isShown && it.label == "D2" }
        fun touch(action: Int, x: Float, y: Float) = MotionEvent.obtain(0, 0, action, x, y, 0).let { a.dispatchTouchEvent(it); it.recycle() }
        touch(MotionEvent.ACTION_DOWN, from.exactCenterX(), from.exactCenterY()); v.performLongClick(); for (i in 1..20) touch(MotionEvent.ACTION_MOVE, from.exactCenterX() + (720 - from.exactCenterX()) * i / 20, from.exactCenterY() + (360 - from.exactCenterY()) * i / 20); lay(); a.picture("dock-bars-$side-drag")
        val choices = a.window.decorView.all().filter { it is android.widget.TextView && it.isShown && it.text.toString() == a.getString(R.string.remove) }.map { w -> IntArray(2).also(w::getLocationInWindow).let { (x, y) -> Rect(x, y, x + w.width, y + w.height) } }
        assertEquals(1, choices.size); assertTrue("$choices $p", p.values.none { Rect.intersects(it, choices[0]) } && choices[0].left >= bars.left && choices[0].right <= 1440 - bars.right)
        touch(MotionEvent.ACTION_UP, 720f, 360f); lay(); assertEquals("dropped on the page", Box.DESKTOP, app.store.items.first { it.title == "D2" }.container)
    }
    @Test fun atTheRightItEndsBeforeTheBars() = between("RIGHT")
    @Test fun atTheLeftItEndsBeforeTheBars() = between("LEFT")
    @Test fun alongTheBottomItEndsBeforeTheBars() = between("BOTTOM")

    @Test fun theDockStandsAtTheSide() = dock("ldltr")
    @Test fun theDockStandsAtTheSameSideFromRightToLeft() = dock("ldrtl")
    @Test fun aDockThatSlidesInDoesSoFromTheSide() = dock("ldltr", slides = true)
    @Test fun itsSearchBarStandsBesideIt() = dock("ldltr", bar = "DOCK_BELOW")
    @Test fun aSearchBarAboveTheDockIsOnTheOtherSideOfIt() = dock("ldrtl", bar = "DOCK_ABOVE")
    @Test fun theDockCanStandAtTheLeft() = dock("ldltr", "LEFT")
    @Test fun theDockCanStandAtTheLeftFromRightToLeft() = dock("ldrtl", "LEFT")
    @Test fun aDockCanSlideInFromTheLeft() = dock("ldltr", "LEFT", slides = true)
    @Test fun atTheLeftTheSearchBarIsAtTheEdge() = dock("ldltr", "LEFT", bar = "DOCK_BELOW")
    @Test fun atTheLeftTheSearchBarIsNextToThePage() = dock("ldltr", "LEFT", bar = "DOCK_ABOVE")
    @Test fun theDockCanStayAlongTheBottom() = dock("ldltr", "BOTTOM")
    @Test fun theDockCanStayAlongTheBottomFromRightToLeft() = dock("ldrtl", "BOTTOM")
    @Test fun aDockCanSlideInFromTheBottom() = dock("ldltr", "BOTTOM", slides = true)
    @Test fun alongTheBottomTheSearchBarIsAboveIt() = dock("ldltr", "BOTTOM", bar = "DOCK_ABOVE")
    @Test fun alongTheBottomTheSearchBarIsBelowIt() = dock("ldltr", "BOTTOM", bar = "DOCK_BELOW")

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
