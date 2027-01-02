package app.miralauncher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Looper
import android.view.MotionEvent
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.icons.Depth
import app.miralauncher.model.Box
import app.miralauncher.model.Item
import app.miralauncher.model.P
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import java.util.concurrent.TimeUnit

/** The two layers of an icon move against each other while it is dragged or pressed, and it is the flat icon again afterwards. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(minSdk = 36, qualifiers = "w360dp-h720dp-xhdpi")
class DepthTest {
    private val app get() = TestPhone.app
    /** Android gives everybody who asks for an icon a copy of their own; Robolectric gives all the same one, which two threads may then draw at once. */
    private class Own(make: () -> android.graphics.drawable.Drawable) : android.graphics.drawable.Drawable() {
        private val mine = ThreadLocal.withInitial(make)
        override fun setBounds(l: Int, t: Int, r: Int, b: Int) = mine.get()!!.setBounds(l, t, r, b)
        override fun draw(c: Canvas) = mine.get()!!.draw(c)
        override fun setAlpha(a: Int) {}
        override fun setColorFilter(f: android.graphics.ColorFilter?) {}
        @Deprecated("") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
    private val blue = 0xFF2040C0.toInt(); private val red = 0xFFD03020.toInt()
    private fun disc(inset: Int) = InsetDrawable(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(red) }, inset)
    private fun entry(n: String) = app.apps.all.single { it.label == n }

    /** One app with a red disc before blue, and one whose icon is a picture. */
    @Before fun phone() {
        TestPhone.install("t.a" to "Layers", "t.b" to "Picture"); app.store.items.toList().forEach(app.store::delete); app.prefs[P.onboarded] = true; app.prefs[P.dropTargets] = false; app.prefs[P.pageCount] = 1
        give("Layers", AdaptiveIconDrawable(Own { ColorDrawable(blue) }, Own { disc(55) })); give("Picture", ColorDrawable(red)); app.icons.forgetAll(); settle()
        for ((i, n) in listOf("Layers", "Picture").withIndex()) app.store.save(Item(title = n, target = entry(n).target, container = Box.DESKTOP, x = i.toFloat(), y = 1f + 2 * i))
    }
    @After fun calm() { ShadowChoreographer.setPaused(false) }
    private fun give(n: String, d: Drawable) { val e = entry(n); e.info.activityInfo.icon = 78; shadowOf(app.packageManager).addDrawableResolution(e.component.packageName, 78, d) }

    private fun draw(d: Depth, flat: Bitmap, x: Float = 0f, swell: Float = 0f) = flat.copy(Bitmap.Config.ARGB_8888, true).also { d.draw(Canvas(it), RectF(0f, 0f, it.width.toFloat(), it.width.toFloat()), x, 0f, swell) }
    /** Where the red disc begins and ends in the middle row. */
    private fun disc(b: Bitmap) = (0 until b.width).filter { x -> b.getPixel(x, b.height / 2).let { Color.red(it) > 150 && Color.blue(it) < 100 && Color.alpha(it) > 200 } }.let { it.first() to it.last() }

    @Test fun itsFrontMovesAndStandsOut() {
        for (shape in listOf("CIRCLE", "ROUNDED", "TEARDROP")) {
            app.prefs[P.iconShape] = shape; app.icons.forgetAll(); val flat = app.icons.of(entry("Layers")); val d = app.icons.depth(entry("Layers"), flat); assertNotNull(shape, d); d!!; val (l, r) = disc(flat)
            val still = disc(draw(d, flat)); assertTrue("$shape: $still, ${l to r}", kotlin.math.abs(still.first - l) <= 1 && kotlin.math.abs(still.second - r) <= 1)
            val (l2, r2) = disc(draw(d, flat, x = 1f)); assertTrue("$shape: $l to $l2", l2 > l + flat.width / 20 && r2 > r + flat.width / 20)
            val (l3, r3) = disc(draw(d, flat, swell = 1f)); assertTrue("$shape: $l..$r to $l3..$r3", r3 - l3 > r - l + flat.width / 30)
            System.getenv("PICTURES")?.let { p -> for ((n, b) in mapOf("rest" to flat, "moved" to draw(d, flat, x = 1f), "out" to draw(d, flat, swell = 1f))) java.io.File(p, "depth-$shape-$n.png").outputStream().use { o -> b.compress(Bitmap.CompressFormat.PNG, 100, o) } }
            // Its outline stays as it is, and is filled everywhere.
            for (b in listOf(draw(d, flat, x = 1f), draw(d, flat, x = -1f, swell = 1f))) for (y in 0 until flat.height step 3) for (x in 0 until flat.width step 3) {
                val a = Color.alpha(flat.getPixel(x, y)); val now = Color.alpha(b.getPixel(x, y)); assertTrue("$shape $x,$y: $a, $now", if (a == 0) now == 0 else now >= a) }
        }
    }

    @Test fun onlyWhatIsInLayers() {
        fun of(n: String) = app.icons.run { depth(entry(n), this.of(entry(n))) }
        assertNotNull(of("Layers")); assertNull("a picture", of("Picture"))
        app.prefs[P.iconStyle] = "GLASS"; app.icons.forgetAll(); assertNull("made over in a style", of("Layers")); app.prefs[P.iconStyle] = "NORMAL"
        assertNull("another icon than the app's", app.icons.forgetAll().let { app.icons.depth(entry("Layers"), app.icons.of(entry("Picture"))) })
        // A picture that ends where the icon does would leave a gap beside it.
        give("Layers", AdaptiveIconDrawable(Own { ColorDrawable(Color.WHITE) }, Own { InsetDrawable(ColorDrawable(red), .1667f) })); app.icons.forgetAll(); assertNull("a picture in front", of("Layers"))
        give("Layers", AdaptiveIconDrawable(Own { ColorDrawable(blue) }, Own { ColorDrawable(0) })); app.icons.forgetAll(); assertNull("nothing in front", of("Layers"))
    }

    private fun LauncherActivity.touch(what: Int, x: Float, y: Float) { val t = android.os.SystemClock.uptimeMillis(); MotionEvent.obtain(t, t, what, x, y, 0).let { root.dispatchTouchEvent(it); it.recycle() } }
    private fun LauncherActivity.view(n: String) = shown().filterIsInstance<IconView>().single { it.label == n }
    private fun frame() = shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
    private fun layersCome() { repeat(40) { Thread.sleep(5); frame() } }
    /** Everything on the screen, as it is seen now. */
    private fun LauncherActivity.seen() = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888).also { root.draw(Canvas(it)) }
    /** How far the middle of the red is from the middle of all that is the icon, around [x] and [y]. */
    private fun LauncherActivity.lag(x: Int, y: Int, around: Int): Float {
        val b = seen(); var reds = 0f; var n = 0; var all = 0f; var m = 0
        for (i in maxOf(0, x - around) until minOf(b.width, x + around)) b.getPixel(i, y).let { if (Color.red(it) > 2 * Color.blue(it) && Color.red(it) > 120) { reds += i; n++ }; if (Color.red(it) > 2 * Color.blue(it) && Color.red(it) > 120 || Color.blue(it) > 1.7f * Color.red(it) && Color.blue(it) > 100) { all += i; m++ } }
        return if (n == 0 || m == 0) 0f else reds / n - all / m
    }

    private fun drag(then: (LauncherActivity, List<Float>) -> Unit) = TestPhone.launcher { a ->
        val v = a.view("Layers"); val b = a.boundsInRoot(v); val y = b.top + v.iconBounds().centerY(); val cy = b.exactCenterY()
        a.touch(MotionEvent.ACTION_DOWN, b.exactCenterX(), cy); settle(); assertTrue(v.performLongClick()); settle(); ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        val lags = ArrayList<Float>(); var x = b.exactCenterX(); x += 60; repeat(2) { a.touch(MotionEvent.ACTION_MOVE, x, cy) }; assertTrue("it is being dragged", a.root.dragging); layersCome()
        // They are drawn in the background, which takes a while on a busy computer.
        if (app.prefs[P.iconParallax] && app.prefs[P.animSpeed] > 0) repeat(2000) { if (!a.root.sways) { Thread.sleep(10); frame() } }
        repeat(12) { x += 14; a.touch(MotionEvent.ACTION_MOVE, x, cy); frame(); lags += a.lag(x.toInt(), y.toInt(), b.width() * 2 / 3) }
        assertTrue(a.root.dragging); then(a, lags); a.touch(MotionEvent.ACTION_UP, x, cy); repeat(150) { frame() }
        val w = a.view("Layers"); assertNull("all is still", w.sway); ShadowChoreographer.setPaused(false); settle()
    }
    @Test fun itLagsBehindTheFinger() = drag { _, l -> println("LAGS $l"); assertTrue("$l", l.min() < -6f); assertTrue("it is never torn apart: $l", l.min() > -25f) }
    @Test fun notIfItIsTurnedOff() { app.prefs[P.iconParallax] = false; drag { _, l -> assertTrue("$l", l.all { it > -1.5f && it < 1.5f }) } }
    @Test fun notWithoutAnimations() { app.prefs[P.animSpeed] = 0; drag { _, l -> assertTrue("$l", l.all { it > -1.5f && it < 1.5f }) } }

    @Test fun itsFrontStandsOutWhilePressed() {
        for (on in listOf(true, false)) { app.prefs[P.iconPulse] = on; TestPhone.launcher { a ->
            val v = a.view("Layers"); ShadowChoreographer.setPaused(true); ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
            fun width(): Int { val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.drawToBitmap(b); val y = v.iconBounds().centerY().toInt(); return (0 until b.width).count { b.getPixel(it, y).let { c -> Color.red(c) > 150 && Color.blue(c) < 100 } } }
            val before = width(); v.isPressed = true; layersCome(); if (on) repeat(2000) { if (v.sway == null) { Thread.sleep(10); frame() } }; layersCome(); val held = width(); assertTrue("$on: $before, $held, ${v.sway}, ${v.pulses}, ${v.scaleX}", if (on) held > before else held < before)
            val layers = java.lang.ref.WeakReference(v.sway?.depth); assertEquals(on, layers.get() != null)
            v.isPressed = false; val after = (1..120).map { frame(); width() }; assertEquals(before, after.last()); assertNull(v.sway); ShadowChoreographer.setPaused(false)
            settle(); repeat(40) { if (layers.get() != null) { System.gc(); Thread.sleep(25) } }; assertNull("nothing is kept of them", layers.get())
        } }
    }
    private fun IconView.drawToBitmap(b: Bitmap) = draw(Canvas(b))
}
