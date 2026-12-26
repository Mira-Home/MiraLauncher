package app.miralauncher.settings

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.R
import app.miralauncher.TestPhone
import app.miralauncher.model.Effects
import app.miralauncher.model.P
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.util.concurrent.TimeUnit

/** Choices whose question shows what each of them does. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class MotionTest {
    private val app get() = TestPhone.app
    private fun settle(ms: Long = 300) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
    private fun View.all(): List<View> = listOf(this) + if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).all() } else emptyList()
    private fun View.shot(): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { draw(Canvas(it)) }
    private fun Bitmap.px() = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }.toList()
    private fun save(name: String, b: Bitmap) { System.getenv("PICTURES")?.let { d -> File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }

    private fun ask(page: String, title: Int, scale: Float? = null, f: (SettingsActivity, View) -> Unit) {
        TestPhone.install("t.a" to "Aa", "t.b" to "Bb", "t.c" to "Cc", "t.d" to "Dd"); val i = Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, page)
        ActivityScenario.launch<SettingsActivity>(i).use { s -> s.onActivity { a ->
            settle(); a.window.decorView.all().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().first().let { l -> if (page == "bars" || page == "dock") { l.scrollToPosition(l.adapter!!.itemCount - 1); settle() } }
            val row = a.window.decorView.all().first { it.isShown && (it as? TextView)?.text?.toString() == a.getString(title) }
            // Time is only taken in hand once the page is there, as none would open without it.
            timed(scale) { generateSequence(row) { it.parent as? View }.first { it.isClickable }.performClick(); settle(); f(a, ShadowDialog.getLatestDialog().window!!.decorView) }
        } }
    }

    /** Each is on its way in a manner of its own, and all begin and end alike. */
    private fun moves(page: String, title: Int, name: String, still: Set<String>, some: Int) = ask(page, title) { _, d ->
        val all = d.all().filterIsInstance<Motion>(); assertEquals(name, some, all.size); val names = all.map { v -> generateSequence<View>(v) { it.parent as? View }.first { it.tag is String }.tag as String }
        val times = listOf(0f) + listOf(.17f, .3f, .5f, .77f).map { Motion.START + (Motion.END - Motion.START) * it } + listOf(.7f, .95f); val shots = all.map { v -> times.map { t -> v.show(t); v.shot(); v.shot() } } // what was faded needs to be drawn twice to be quite itself again
        val w = all[0].width; val h = all[0].height; val sheet = Bitmap.createBitmap((w + 6) * all.size, (h + 6) * times.size, Bitmap.Config.ARGB_8888); Canvas(sheet).run { drawColor(-1); shots.forEachIndexed { x, l -> l.forEachIndexed { y, b -> drawBitmap(b, x * (w + 6f), y * (h + 6f), null) } } }; save("motion-$name", sheet)
        save("motion-$name-popup", d.shot())
        val first = shots.map { it[0].px() }; assertEquals("all begin alike", 1, first.toSet().size)
        val last = shots.map { it[5].px() }; assertEquals("all but ${still - "NONE"} end alike", 1, last.filterIndexed { i, _ -> names[i] == "NONE" || names[i] !in still }.toSet().size); assertNotEquals("something came", first[0], last[1])
        val moving = names.indices.filter { names[it] !in still }; val on = moving.map { i -> shots[i].subList(1, 5).map { it.px() } }
        moving.forEachIndexed { k, i -> assertTrue("${names[i]} moves", on[k].toSet().size == 4 && on[k].none { it == first[0] || it == last[1] }) }
        assertEquals("each in its own way", moving.size, on.map { it[2] }.toSet().size)
    }
    @Test fun scrollEffectsPlay() = moves("home_scroll", R.string.scroll_effect, "pages", emptySet(), Effects.names.size)
    @Test fun drawerAnimationsPlay() = moves("drawer_open", R.string.opening_animation, "drawer", setOf("NONE"), 5)
    @Test fun folderAnimationsPlay() = moves("folders_animation", R.string.folder_animation, "folder", setOf("NONE"), 8)
    @Test fun appAnimationsPlay() = moves("bars", R.string.app_animation, "app", setOf("SYSTEM", "NONE"), 9)

    /** With time that passes as on a phone, and Android's own setting for how long animations take. */
    private fun timed(scale: Float?, f: () -> Unit) {
        if (scale == null) return f()
        fun set(x: Float) = ReflectionHelpers.callStaticMethod<Any?>(ValueAnimator::class.java, "setDurationScale", ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType, x))
        val was = ReflectionHelpers.getStaticField<Float>(ValueAnimator::class.java, "sDurationScale")
        ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16)); set(scale)
        try { f() } finally { ShadowChoreographer.setPaused(false); ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(1)); set(was) }
    }
    @Test fun theyPlayByThemselvesAndAreChosen() = ask("home_scroll", R.string.scroll_effect, 1f) { _, d ->
        val v = d.all().filterIsInstance<Motion>().first(); val seen = HashSet<List<Int>>(); repeat(60) { settle(80); seen += v.shot().px() }; assertTrue("${seen.size}", seen.size > 8)
        d.findViewWithTag<View>("CUBE").performClick(); settle(); assertEquals("CUBE", app.prefs[P.scrollEffect]); assertFalse("over with the question", v.isAttachedToWindow)
    }
    private fun View.at() = IntArray(2).also(::getLocationInWindow)

    /** Nobody should take what is in view for all there is. */
    @Test fun itCanBeSeenThatThereIsMore() = ask("home_scroll", R.string.scroll_effect) { _, d ->
        val scroll = d.all().filterIsInstance<android.widget.ScrollView>().single { v -> v.all().any { it is Motion } }; assertTrue(scroll.canScrollVertically(1)); assertFalse("the bar stays", scroll.isScrollbarFadingEnabled); assertTrue(scroll.isVerticalScrollBarEnabled && scroll.isVerticalFadingEdgeEnabled)
        val end = scroll.at()[1] + scroll.height; val cut = d.all().filterIsInstance<Motion>().filter { it.at()[1] < end && it.at()[1] + it.height > end }; assertEquals("a row of two is cut", 2, cut.size); assertTrue(cut.all { end - it.at()[1] in it.height / 4..it.height * 3 / 4 })
    }

    /** It begins at the very edge: above it, what has scrolled out would show in full again. */
    @Test fun whatIsCutFadesAtTheVeryEdge() = ask("home_scroll", R.string.scroll_effect) { _, d ->
        val v = d.all().filterIsInstance<android.widget.ScrollView>().single { v -> v.all().any { it is Motion } }; v.scrollBy(0, v.height / 3); settle()
        save("popup-scrolled", d.shot()); edges(v)
    }
    private fun edges(v: View) {
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b).apply { translate(-v.scrollX.toFloat(), -v.scrollY.toFloat()) })
        fun most(y: Int) = (0 until b.width).maxOf { android.graphics.Color.alpha(b.getPixel(it, y)) }
        assertTrue("there is more above", v.canScrollVertically(-1)); val rows = (0 until b.height / 2).map(::most); assertTrue("something shows, ${rows.max()}", rows.max() > 200)
        for (y in 0..v.context.resources.displayMetrics.density.toInt() * 6) assertTrue("$y: ${rows.take(60)}", rows[y] < 90)
    }

    /** For whoever finds things that move hard to bear. */
    @Test fun nothingMovesWithoutAnimations() = ask("home_scroll", R.string.scroll_effect, 0f) { _, d ->
        val all = d.all().filterIsInstance<Motion>(); val then = all.map { it.shot().px() }; settle(1500); assertEquals(then, all.map { it.shot().px() }); assertTrue("still to be told apart", then.toSet().size > 9)
    }

    @Test fun anAppInEachStyle() = ask("icons", R.string.icon_style) { _, d ->
        fun all() = d.all().filterIsInstance<ImageView>().filter { it.isShown }
        val end = System.currentTimeMillis() + 5_000; while (System.currentTimeMillis() < end && all().any { it.drawable == null }) { Thread.sleep(20); settle(20) }
        save("styles-popup", d.shot()); val looks = all().map { (it.drawable as android.graphics.drawable.BitmapDrawable).bitmap.px() }
        assertTrue("${looks.size}", looks.size >= 4); assertEquals(looks.size, looks.toSet().size); assertEquals("nothing is chosen yet", P.iconStyle.default, app.prefs[P.iconStyle])
        d.findViewWithTag<View>("GLYPH").performClick(); settle(); assertEquals("GLYPH", app.prefs[P.iconStyle])
    }

    /** Pages are turned, and what tells them apart follows in the user's colour. */
    @Test fun pageIndicatorsPlay() { app.prefs[P.indicatorColor] = 0xFF00E000.toInt(); indicators("usual") }
    @Test @Config(qualifiers = "w280dp-h650dp-xhdpi") fun pageIndicatorsPlayOnANarrowScreen() = indicators("narrow")
    @Test @Config(qualifiers = "ar-w360dp-h720dp-xhdpi") fun pageIndicatorsPlayFromRightToLeft() = indicators("rtl")
    private fun indicators(name: String) = ask("home_indicator", R.string.page_indicator) { _, d ->
        val all = d.all().filterIsInstance<Turning>(); save("indicators-$name", d.shot()); assertEquals(4, all.size); assertEquals("two in a row", 2, all.map { it.at()[1] }.toSet().size)
        for (v in all) { val seen = android.graphics.Rect().also(v::getGlobalVisibleRect); assertEquals("all of it is seen", v.width to v.height, seen.width() to seen.height()) }
        val times = listOf(0f, Motion.START + .1f, 1f, 2f, 3f, 4f); val shots = all.map { v -> times.map { t -> v.show(t); v.shot().px() } }
        val sheet = Bitmap.createBitmap((all[0].width + 6) * all.size, (all[0].height + 6) * times.size, Bitmap.Config.ARGB_8888); Canvas(sheet).run { drawColor(-1); all.forEachIndexed { x, v -> times.forEachIndexed { y, t -> v.show(t); drawBitmap(v.shot(), x * (v.width + 6f), y * (v.height + 6f), null) } } }; save("indicators-$name-sheet", sheet)
        for ((i, t) in times.withIndex()) assertEquals("at $t, each looks different", 4, shots.map { it[i] }.toSet().size)
        // Without one, only the icons tell, and here they all look alike.
        for ((i, s) in shots.withIndex()) { assertEquals("three pages and one on the way", if (i < 3) 4 else 2, s.take(4).toSet().size); assertEquals("back again", s[2], s[4]); assertEquals("and over again", s[0], s[5]) }
        // The same place on two pages: only the part between the icons tells them apart.
        fun strip(l: List<Int>) = all[0].run { l.subList(width * (height * 46 / 100), width * (height * 56 / 100)) }
        assertEquals("nothing there", strip(shots[3][0]), strip(shots[3][2])); for (i in 0..2) assertNotEquals(strip(shots[i][0]), strip(shots[i][2]))
        d.findViewWithTag<View>("LINE").performClick(); settle(); assertEquals("LINE", app.prefs[P.indicator])
    }

    /** What is drawn for each place has the dock at that place. */
    @Test fun theDockAtEachSide() = ask("dock", R.string.placement) { _, d ->
        save("dock-side-popup", d.shot()); val all = d.all().filterIsInstance<OnItsSide>(); assertEquals(3, all.size); assertTrue(all.all { it.width > it.height })
        val looks = all.map { it.shot().px() }; assertEquals(3, looks.toSet().size); assertEquals("RIGHT", app.prefs[P.dockSide])
        d.findViewWithTag<View>("BOTTOM").performClick(); settle(); assertEquals("BOTTOM", app.prefs[P.dockSide])
    }
}
