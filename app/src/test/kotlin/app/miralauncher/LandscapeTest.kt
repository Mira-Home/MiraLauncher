package app.miralauncher

import android.content.ComponentName
import android.content.ContextWrapper
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ScrollingView
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.model.Box
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.settings.Hole
import app.miralauncher.ui.AppDrawer
import app.miralauncher.ui.FolderWindow
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.PagedView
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
    private fun turn(a: LauncherActivity, way: String) {
        RuntimeEnvironment.setQualifiers(way); val c = a.resources.configuration
        a.window.decorView.run { val w = (c.screenWidthDp * 2); val h = c.screenHeightDp * 2; dispatchConfigurationChanged(c); a.onConfigurationChanged(c); measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); layout(0, 0, w, h) }
        settle(); a.window.decorView.run { measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)); layout(0, 0, width, height) }; settle()
    }
    private fun LauncherActivity.places() = window.decorView.all().filterIsInstance<IconView>().filter { it.isShown }.associate { v -> v.label.toString() to IntArray(2).also(v::getLocationInWindow).let { (x, y) -> Rect(x, y, x + v.width, y + v.height) } }

    @Test fun turningThereAndBackChangesNothing() = TestPhone.launcher { a ->
        val app = TestPhone.app; app.store.items.toList().forEach(app.store::delete)
        for ((n, x, y) in listOf(Triple("Mail", 0f, 0f), Triple("Maps", 4f, 4f))) app.store.save(Item(title = n, customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), x = x, y = y))
        app.changed(); settle(); val before = a.places(); val items = app.store.items.map { Triple(it.title, it.x, it.y) }
        assertEquals(setOf("Mail", "Maps"), before.keys)
        turn(a, "w720dp-h360dp-land-xhdpi"); val side = a.places(); a.picture("turned")
        assertEquals(1440, a.window.decorView.width); assertEquals(before.keys, side.keys)
        assertTrue("uses the whole width: $side", side["Maps"]!!.right > 1300 && side.values.all { it.bottom <= 720 })
        turn(a, "w360dp-h720dp-port-xhdpi"); assertEquals(before, a.places()); assertEquals(items, app.store.items.map { Triple(it.title, it.x, it.y) })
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
