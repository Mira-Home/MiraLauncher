package app.miralauncher

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.view.ViewGroup
import android.widget.EdgeEffect
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.icons.Examples
import app.miralauncher.icons.IconPack
import app.miralauncher.model.P
import app.miralauncher.settings.Hole
import app.miralauncher.settings.Paper
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.IconView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** The pictures in the settings. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class PreviewTest {
    private val app = TestPhone.app
    private val p = app.prefs
    private fun open(page: String, f: (SettingsScreen) -> Unit) = ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, page)).use { s -> s.onActivity { settle(); f(it) } }
    private fun wait(until: () -> Boolean) { repeat(200) { settle(); if (until()) return; Thread.sleep(50) }; fail("never came") }

    private fun differ(a: Bitmap, b: Bitmap): Double { var d = 0L; for (y in 0 until a.height step 2) for (x in 0 until a.width step 2) { val i = a.getPixel(x, y); val j = b.getPixel(x, y); d += abs(Color.alpha(i) - Color.alpha(j)) + abs(Color.red(i) - Color.red(j)) + abs(Color.green(i) - Color.green(j)) + abs(Color.blue(i) - Color.blue(j)) }; return d / (a.width * a.height / 4.0) }

    @Test fun eachWayLooksDifferent() {
        TestPhone.install("t.a" to "Aa", "t.b" to "Bb"); val ways = listOf("FILL", "CONTINUE", "MATCH", "NONE", "PACK"); val got = LinkedHashMap<String, List<Bitmap>>()
        app.icons.eachWay(app.apps.visible(), ways) { w, l -> got[w] = l }; wait { got.size == ways.size }
        for (a in ways) for (b in ways) if (a < b) got.getValue(a).zip(got.getValue(b)).take(2).map { (x, y) -> differ(x, y) }.let { assertTrue("$a and $b: $it", it.max() > 12) }
    }

    @Test fun choosingOneLeavesTheListAlone() {
        TestPhone.install("t.a" to "Aa"); p[P.iconFrames] = "FILL"
        open("icons_uncovered") { a ->
            val list = a.window.decorView.all().filterIsInstance<RecyclerView>().first(); val adapter = list.adapter
            fun row(s: Int) = a.shown().filterIsInstance<TextView>().first { it.text == a.getString(s) }
            wait { a.shown().filterIsInstance<Hole>().drop(1).all { h -> h.childCount == 3 && h.getChildAt(0) is ImageView } }; a.picture("ways")
            val was = row(R.string.frame_match)
            generateSequence(was as android.view.View) { it.parent as? android.view.View }.first { it.hasOnClickListeners() }.performClick(); settle()
            assertEquals("MATCH", p[P.iconFrames]); assertSame("the same list", adapter, list.adapter); assertSame("the same row", was, row(R.string.frame_match))
            assertTrue(a.getString(R.string.chosen) in was.contentDescription); assertNull(row(R.string.frame_fill).contentDescription)
        }
    }

    /** The names and the icons in the picture at the top, once there are four. Whatever way is chosen, all but the first have to change with it: that is one which the pack covers. */
    private fun waysChange(pack: IconPack, see: (SettingsScreen, List<IconView>) -> Unit) {
        TestPhone.install("t.a" to "Aa", "t.b" to "Bb", "t.c" to "Cc"); p[P.iconPack] = app.packageName; app.icons.refresh(); org.robolectric.util.ReflectionHelpers.setField(app.icons, "pack", pack)
        // One fills its square, which every way shows differently. The other two look the same in most. It is the first, as the search does not go on for long.
        app.apps.all.first { it.label == "Aa" }.let { x -> x.info.activityInfo.icon = 77; org.robolectric.Shadows.shadowOf(app.packageManager).addDrawableResolution(x.component.packageName, 77, Examples.scene(app)) }
        open("icons_uncovered") { a ->
            fun icons() = a.findViewById<android.view.View>(R.id.sample).all().filterIsInstance<IconView>().toList()
            wait { icons().size >= 3 }; see(a, icons())
            val got = app.icons.ways.associateWith { w -> p[P.iconFrames] = w; settle(); a.picture("ways-top-$w-${app.icons.framesInPack}"); icons().map { it.icon!! } }
            for (x in app.icons.ways) for (y in app.icons.ways) if (x < y) got.getValue(x).zip(got.getValue(y)).takeLast(3).forEachIndexed { i, (b, c) -> assertTrue("$x and $y, icon $i: ${differ(b, c)}", differ(b, c) > 2) }
            p[P.maskUnthemed] = false; settle(); assertTrue("without any of it", differ(icons().last().icon!!, got.getValue("CONTINUE").last()) > 2)
        }
    }
    private fun SettingsScreen.offered() = listOf(R.string.frame_fill, R.string.fill_experimental, R.string.frame_match, R.string.frame_none, R.string.frame_pack, R.string.frame_without).filter { s -> shown().any { it is TextView && it.text == getString(s) } }

    @Test fun theIconsAtTheTopChangeWithEachWay() = waysChange(object : IconPack(app.packageName, app.resources) {
        override val hasMask get() = true
        override var scale = .6f
        override fun back(seed: Int) = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.RECTANGLE; cornerRadius = 40f; setColor(0xFFE9E4DA.toInt()); setSize(192, 192) }
    }) { a, l -> assertEquals(5, a.offered().size); assertFalse(R.string.frame_without in a.offered()); assertTrue("${l.map { it.label }}", l.any { it.label == "Aa" }) }

    @Test fun aPackWithoutFramesLeavesTwoWays() = waysChange(IconPack(app.packageName, app.resources)) { a, l ->
        assertEquals(listOf(R.string.fill_experimental, R.string.frame_without), a.offered()); assertTrue(a.getString(R.string.frames_none_note) in a.shown().filterIsInstance<TextView>().map { it.text.toString() })
        assertTrue("${l.map { it.label }}", l.any { it.label == "Aa" })
        p[P.iconFrames] = "MATCH"; settle()
        fun tap(s: Int) { generateSequence(a.shown().first { it is TextView && it.text == a.getString(s) }) { it.parent as? android.view.View }.first { it.hasOnClickListeners() }.performClick(); settle() }
        tap(R.string.frame_without); assertEquals("kept for a pack that has some", "MATCH", p[P.iconFrames]); tap(R.string.fill_experimental); assertEquals("CONTINUE", p[P.iconFrames]); tap(R.string.frame_without); assertEquals("FILL", p[P.iconFrames])
    }

    /** Before Android 12, lists glow at their end and nothing moves. */
    private fun pull(steps: Boolean) = if (android.os.Build.VERSION.SDK_INT < 31) Unit else open("icons_uncovered") { a ->
        if (steps) { // Otherwise the simulated phone is one without animations.
            org.robolectric.shadows.ShadowChoreographer.setPaused(true); org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16))
            org.robolectric.util.ReflectionHelpers.callStaticMethod<Any?>(android.animation.ValueAnimator::class.java, "setDurationScale", org.robolectric.util.ReflectionHelpers.ClassParameter.from(Float::class.java, 1f))
        }
        fun pass(ms: Long) = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
        val list = a.window.decorView.all().filterIsInstance<RecyclerView>().first(); val hole = list.all().filterIsInstance<Hole>().first { it.isShown }
        fun at() = IntArray(2).also(hole::getLocationInWindow)[1]
        val was = at(); val f = list.edgeEffectFactory
        val e = f.javaClass.getDeclaredMethod("createEdgeEffect", RecyclerView::class.java, Int::class.java).apply { isAccessible = true }.invoke(f, list, RecyclerView.EdgeEffectFactory.DIRECTION_TOP) as EdgeEffect
        e.onPullDistance(.3f, .5f); val far = at(); assertTrue("with the rows", far > was + 20); assertFalse(e.isFinished)
        e.onRelease(); if (steps) { repeat(5) { pass(16) }; assertTrue("on its way", at() in was + 1 until far) }
        repeat(40) { pass(16) }; assertEquals("and back", was, at()); assertTrue(e.isFinished)
        for (i in 0 until list.childCount) assertEquals(0f, list.getChildAt(i).translationY, 0f)
    }
    @Test fun previewsMoveWithTheListWhenItIsPulledPastItsEnd() { pull(true) }
    @Test fun nothingStaysOutOfPlaceWithoutAnimations() { pull(false) }

    /** The dock's preview shows the bottom of a wallpaper that Mira has set. */
    @Test fun thePieceOfTheWallpaperIsTheRightOne() {
        val b = Bitmap.createBitmap(360, 720, Bitmap.Config.ARGB_8888); for (y in 0 until 720) for (x in 0 until 360) b.setPixel(x, y, if (y < 360) Color.RED else Color.BLUE)
        val look = Paper.Look(1, b, intArrayOf(0, 0)); val f = Paper::class.java.getDeclaredField("now").apply { isAccessible = true }; f.set(null, look)
        try {
            fun shot(at: Float) = Bitmap.createBitmap(300, 100, Bitmap.Config.ARGB_8888).also { android.graphics.Canvas(it).drawRect(0f, 0f, 300f, 100f, Paper.paint(300, 100, 360 to 720, at)) }.getPixel(150, 50)
            assertEquals(Color.RED, shot(0f)); assertEquals(Color.BLUE, shot(1f))
        } finally { f.set(null, null) }
    }
}
