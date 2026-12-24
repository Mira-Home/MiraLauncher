package app.miralauncher

import android.content.ComponentName
import android.content.Intent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.model.Box
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.settings.GroupsActivity
import app.miralauncher.settings.Hole
import app.miralauncher.settings.Page
import app.miralauncher.settings.SettingsActivity
import app.miralauncher.settings.SetupActivity
import app.miralauncher.ui.CellLayout
import app.miralauncher.ui.GestureLayer
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.ResizeFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs

/**
 * Arabic runs from right to left, and so does everything on the screen. Each screen is opened twice in the same language, once in each
 * direction: the second has to be the mirror image of the first, down to where every text begins.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi", sdk = [36])
class RightToLeftTest(private val name: String, private val way: String, private val open: ((View) -> Unit) -> Unit) {
    companion object {
        /** What the first direction looked like. Each has a phone of its own, and the second is compared with the first. */
        private val first = HashMap<String, List<Place>>()
        private fun home(f: (LauncherActivity) -> Unit): ((View) -> Unit) -> Unit = { look ->
            TestPhone.launcher { a ->
                val app = TestPhone.app; app.store.items.toList().forEach(app.store::delete)
                app.store.save(icon("Mail", 0f, 3f)); app.store.save(icon("Maps", 3f, 2f))
                val f = Item(id = 900, type = ItemType.FOLDER, title = "Games", customTitle = true, x = 1f, y = 1f, container = Box.DESKTOP); app.store.save(f)
                for (i in 0..4) app.store.save(icon("App $i", 0f, 0f).copy(container = 900, rank = i))
                app.changed(); settle(); f(a); settle(); look(a.window.decorView)
            }
        }
        private fun icon(name: String, x: Float, y: Float) = Item(title = name, customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), x = x, y = y)
        private fun window(c: Class<out android.app.Activity>, page: String? = null): ((View) -> Unit) -> Unit = { look ->
            ActivityScenario.launch<android.app.Activity>(Intent(TestPhone.app, c).putExtra(SettingsActivity.EXTRA_PAGE, page)).use { s -> s.onActivity { settle(); look(it.window.decorView) } }
        }
        private fun LauncherActivity.hold(name: String) = shown().filterIsInstance<IconView>().first { it.label == name }.performLongClick()

        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}, {1}")
        fun screens() = (mapOf(
            "home" to home {}, "drawer" to home { it.openDrawer() }, "search" to home { it.openSearch("a") }, "empty search" to home { it.openSearch() }, "widgets" to home { it.openWidgets() }, "page previews" to home { it.openPreviews() },
            "editor" to home { a -> a.shown().filterIsInstance<GestureLayer>().first().onLongPress!!() }, "menu at the edge" to home { it.hold("Mail") }, "menu" to home { it.hold("Maps") }, "folder" to home { a -> a.openFolder(TestPhone.app.store.items.first { it.id == 900L }, a.shown().filterIsInstance<IconView>().first { it.label == "Games" }) },
            "setup" to window(SetupActivity::class.java), "groups" to window(GroupsActivity::class.java), "settings" to window(SettingsActivity::class.java),
        ) + Page.TITLES.keys.associate { "settings $it" to window(SettingsActivity::class.java, it) }).flatMap { (k, v) -> listOf("ltr", "rtl").map { arrayOf<Any>(k, it, v) } }
    }

    /** Where something is, from the side where reading starts. */
    class Place(val what: String, val start: Float, val top: Float, val width: Float)

    private fun places(): List<Place> {
        val rtl = way == "rtl"; RuntimeEnvironment.setQualifiers("+ld$way"); TestPhone.install("t.a" to "Aa", "t.b" to "Bb"); val out = ArrayList<Place>()
        open { root -> root.viewTreeObserver.dispatchOnPreDraw(); settle()
            root.picture("$name-$way")
            val w = root.width
            fun put(what: String, left: Float, top: Float, width: Float) { out += Place(if (rtl) what.map { when (it) { '◀' -> '▶'; '▶' -> '◀'; else -> it } }.joinToString("") else what, if (rtl) w - left - width else left, top, width) }
            for (v in root.all().filter { it.isShown && it.width > 0 && it.parent !is Hole }) { // pictures of icons arrive when they are ready
                val scale = generateSequence(v) { it.parent as? View }.fold(1f) { s, x -> s * x.scaleX }
                val at = IntArray(2).also(v::getLocationInWindow)
                if (v !is ViewGroup || v.hasOnClickListeners()) put(v.javaClass.simpleName + ((v as? TextView)?.text?.let { " \"$it\"" } ?: ""), at[0].toFloat(), at[1].toFloat(), v.width * scale)
                val l = (v as? TextView)?.layout ?: continue
                if (v.text.isNotBlank()) put("text \"${v.text}\"", at[0] + (v.totalPaddingLeft + l.getLineLeft(0) - v.scrollX) * scale, at[1].toFloat(), (l.getLineRight(0) - l.getLineLeft(0)) * scale)
            }
        }
        return out
    }

    @Test fun mirrored() {
        val b = places(); assertTrue("something to see", b.isNotEmpty()); if (way == "ltr") { first[name] = b; return }
        val a = first[name].also { assumeTrue("run on its own", it != null) }!!
        assertEquals(a.map { it.what }, b.map { it.what })
        assertEquals("$name: not mirrored", emptyList<String>(), a.zip(b).filter { (x, y) -> abs(x.start - y.start) > 3 || abs(x.width - y.width) > 3 || abs(x.top - y.top) > 3 }.map { (x, y) -> "${x.what}: ${x.start}, ${x.top} (${x.width}) but ${y.start}, ${y.top} (${y.width})" })
    }
}

/** What a finger does, in both directions, and what the code says. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi", sdk = [36])
class BothWaysTest {
    /** Paddings and places that name a side stay there when the rest of the screen turns round. */
    @Test fun nothingNamesASide() {
        val found = File("src/main").walk().filter { it.extension == "kt" || it.extension == "xml" && "layout" in it.parentFile.name }.flatMap { f -> f.readLines().mapIndexedNotNull { n, l ->
            val uneven = Regex("""\bset(?:Padding|Margins)\(((?:[^(),]|\((?:[^()]|\([^()]*\))*\))+),((?:[^(),]|\((?:[^()]|\([^()]*\))*\))+),((?:[^(),]|\((?:[^()]|\([^()]*\))*\))+),""").findAll(l)
                .any { m -> m.groupValues.let { it[1].trim() != it[3].trim().replace("Right", "Left").replace(".right", ".left") } }
            val named = Regex("Gravity\\.RIGHT|(left|right)Margin =|layout_(marginLeft|marginRight|alignParentLeft|alignParentRight|toLeftOf|toRightOf)|android:padding(Left|Right)|gravity=\"[a-z_|]*(left|right)|setCompoundDrawables(WithIntrinsicBounds)?\\(").containsMatchIn(l)
            if (uneven || named) "${f.name}:${n + 1} ${l.trim().take(120)}" else null
        } }.toList()
        assertEquals("use start and end, as in setPaddingRelative", emptyList<String>(), found)
    }

    private fun home(way: String, vararg items: Item, f: (LauncherActivity) -> Unit) {
        RuntimeEnvironment.setQualifiers("+$way"); TestPhone.install("t.a" to "Aa")
        TestPhone.launcher { a -> val app = TestPhone.app; app.store.items.toList().forEach(app.store::delete); items.forEach(app.store::save); app.changed(); settle(); f(a) }
    }
    private fun item(x: Float) = Item(title = "Mail", customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), x = x, y = 1f)
    private fun middle(v: View) = IntArray(2).also(v::getLocationInWindow).let { it[0] + v.width * v.scaleX / 2 to it[1] + v.height * v.scaleY / 2 }
    private fun LauncherActivity.touch(action: Int, x: Float, y: Float) = MotionEvent.obtain(0, 0, action, x, y, 0).let { dispatchTouchEvent(it); it.recycle() }

    /** An icon picked up in the first column and dropped two columns further on is under the finger all the way, and stays there. */
    private fun drag(way: String) = home(way, item(0f)) { a ->
        fun icon() = a.shown().filterIsInstance<IconView>().first { it.label == "Mail" }
        val v = icon(); val (x, y) = middle(v); val step = v.width * (if (way == "ldrtl") -1 else 1)
        assertEquals("starts where reading does", way == "ldrtl", x > a.window.decorView.width / 2)
        a.touch(MotionEvent.ACTION_DOWN, x, y); v.performLongClick(); for (i in 1..20) a.touch(MotionEvent.ACTION_MOVE, x + 2 * step * i / 20f, y); settle()
        a.touch(MotionEvent.ACTION_MOVE, x + 2f * step, y); a.window.decorView.picture("drag-$way")
        val held = a.shown().filterIsInstance<ImageView>().first { it.elevation > 0 && it.alpha in .8f..0.9f }
        assertEquals("under the finger", x + 2 * step, middle(held).first, 4f)
        a.touch(MotionEvent.ACTION_UP, x + 2f * step, y); settle()
        assertEquals("two columns on", 2f, TestPhone.app.store.items.single().x); assertEquals("and there on the screen", x + 2 * step, middle(icon()).first, 4f)
    }
    @Test fun aDraggedIconStaysUnderTheFinger() = drag("ldltr")
    @Test fun aDraggedIconStaysUnderTheFingerFromRightToLeft() = drag("ldrtl")

    /** The handle on the left is pulled one column to the left. */
    private fun resize(way: String, x: Float, w: Float) = home(way, item(2f)) { a ->
        val i = TestPhone.app.store.items.single(); val v = a.shown().filterIsInstance<IconView>().first { it.label == "Mail" }; val (mx, my) = middle(v)
        val frame = ResizeFrame(a, i, v.parent as CellLayout, v); a.addContentView(frame, ViewGroup.LayoutParams(-1, -1)); settle()
        fun touch(action: Int, x: Float) = MotionEvent.obtain(0, 0, action, x, my, 0).let { frame.onTouchEvent(it); it.recycle() }
        val left = mx - v.width / 2f; touch(MotionEvent.ACTION_DOWN, left); touch(MotionEvent.ACTION_MOVE, left - v.width); touch(MotionEvent.ACTION_UP, left - v.width); settle()
        assertEquals(x to w, i.x to i.w)
    }
    @Test fun resizingFollowsTheFinger() = resize("ldltr", 1f, 2f)
    @Test fun resizingFollowsTheFingerFromRightToLeft() = resize("ldrtl", 2f, 2f)
}
