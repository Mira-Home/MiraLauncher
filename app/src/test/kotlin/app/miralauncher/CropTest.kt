package app.miralauncher

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import android.widget.CompoundButton
import android.widget.SeekBar
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.backup.Wallpapers
import app.miralauncher.icons.Depth
import app.miralauncher.icons.Fit
import app.miralauncher.model.AppOverride
import app.miralauncher.model.P
import app.miralauncher.settings.PickActivity
import app.miralauncher.settings.Mine
import app.miralauncher.settings.FitActivity
import app.miralauncher.settings.Paper
import app.miralauncher.settings.PickerActivity
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.PaperView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** What is in the frame is what the user gets, for an icon and for a wallpaper. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class CropTest {
    private val app get() = TestPhone.app
    @After fun forget() { Paper.trying = null }

    /** Red, green, blue and yellow, a quarter each. */
    private fun quarters(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> val c = Canvas(b); val p = Paint()
        for ((i, k) in COLOURS.withIndex()) { p.color = k; c.drawRect(i % 2 * w / 2f, i / 2 * h / 2f, (i % 2 + 1) * w / 2f, (i / 2 + 1) * h / 2f, p) } }
    private fun near(a: Int, b: Int) = abs(Color.red(a) - Color.red(b)) < 24 && abs(Color.green(a) - Color.green(b)) < 24 && abs(Color.blue(a) - Color.blue(b)) < 24 && Color.alpha(a) > 240
    /** Which colour is at each of the four corners, or a little within. */
    private fun Bitmap.corners(at: Float = .1f) = listOf(at to at, 1 - at to at, at to 1 - at, 1 - at to 1 - at).map { (x, y) -> getPixel((width * x).toInt(), (height * y).toInt()).let { c -> COLOURS.indexOfFirst { near(c, it) } } }

    @Test fun theFrameIsAlwaysFull() {
        for ((w, h) in listOf(300 to 200, 200 to 300, 64 to 64)) for (tall in listOf(1f, 2f)) { val f = Fit(quarters(w, h), tall)
            fun full(what: String) = assertTrue("$w x $h, $tall, $what", f.cut(60).let { b -> (0 until b.width step 5).all { x -> (0 until b.height step 5).all { y -> Color.alpha(b.getPixel(x, y)) > 250 } } })
            full("at first"); f.move(9f, -9f); full("far off"); f.zoom(99f); assertEquals(f.most, f.size, 1e-5f); f.move(-9f, 9f); full("large"); f.turn(); full("turned"); f.zoom(0f); assertEquals(f.least, f.size, 1e-5f); full("small"); f.deep = true; full("with an edge"); f.turn(); full("both")
            f.reset(); f.deep = false; assertFalse(f.changed) }
    }

    @Test fun whatIsFramedIsWhatComes() {
        val f = Fit(quarters(400, 400)); assertEquals(listOf(0, 1, 2, 3), f.cut(80).corners()); assertEquals(80, f.cut(80).width)
        f.turn(); assertEquals("a quarter to the right", listOf(2, 0, 3, 1), f.cut(80).corners()); f.reset()
        f.zoom(f.least * 2); f.move(9f, 9f); assertEquals("the corner above to the left", listOf(0, 0, 0, 0), f.cut(80).corners())
        // It goes with the picture, and not back to where it came from.
        f.turn(); assertEquals(listOf(0, 0, 0, 0), f.cut(80).corners()); f.turn(); assertEquals(listOf(0, 0, 0, 0), f.cut(80).corners())
        f.reset(); f.zoom(f.size * 2, .5f, .5f); assertEquals("what is under the fingers stays", 3, f.cut(80).corners()[3]); assertEquals(listOf(3, 3, 3, 3), f.cut(80).corners())
        val n = f.now(); f.reset(); assertEquals("a copy stays as it was", listOf(3, 3, 3, 3), n.cut(80).corners())
    }

    @Test fun aWallpaperIsThatPart() {
        for (turns in 0..3) { val f = Fit(quarters(600, 400), 2f); repeat(turns) { f.turn() }; f.zoom(f.least * 1.7f); f.move(.3f, -.2f); val (b, seen) = f.turned(); val cut = f.cut(50)
            val same = Bitmap.createBitmap(50, 100, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(b, android.graphics.Matrix().apply { setRectToRect(seen, RectF(0f, 0f, 50f, 100f), android.graphics.Matrix.ScaleToFit.FILL) }, Paint(Paint.FILTER_BITMAP_FLAG)) }
            assertEquals("$turns", cut.corners(), same.corners()); assertEquals("$turns", cut.corners(.3f), same.corners(.3f)) }
    }

    @Test fun anIconFillsItsShape() {
        for (deep in listOf(false, true)) { val f = Fit(quarters(500, 500)); f.deep = deep; val b = f.icon(); assertEquals(deep, Fit.hasEdge(b)); assertTrue(Fit.isOne(b))
            val i = app.icons.unstyled(b, "SQUARE")!!; assertEquals("edge: $deep", listOf(0, 1, 2, 3), i.corners(.15f))
            val round = app.icons.unstyled(b, "CIRCLE")!!; assertEquals(0, Color.alpha(round.getPixel(round.width / 8, round.width / 8))); assertTrue(Color.alpha(round.getPixel(round.width / 2, round.width / 9)) > 200) }
    }

    /** The edge is not seen until the icon moves, and then it is the picture that goes on. */
    @Test fun theEdgeIsThereToMoveBy() {
        TestPhone.install("t.a" to "Aa"); val e = app.apps.all.single { it.label == "Aa" }; val p = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also { b -> b.eraseColor(COLOURS[2]); Canvas(b).drawRect(0f, 0f, 62f, 300f, Paint().apply { color = COLOURS[0] }) }
        app.prefs[P.iconShape] = "SQUARE"
        fun own(deep: Boolean) = Fit(p).also { it.deep = deep }.icon().also { app.store.setOverride(AppOverride(e.key, null, it)); app.icons.forgetAll() }
        own(false); assertNull("nothing to move by", app.icons.depth(e, app.icons.of(e)))
        own(true); val flat = app.icons.of(e); val d = app.icons.depth(e, flat); assertNotNull(d); d!!
        fun reds(b: Bitmap) = (0 until b.width).count { near(b.getPixel(it, b.height / 2), COLOURS[0]) }
        fun moved(x: Float) = flat.copy(Bitmap.Config.ARGB_8888, true).also { d.draw(Canvas(it), RectF(0f, 0f, it.width.toFloat(), it.width.toFloat()), x, 0f, 0f) }
        assertTrue("${reds(flat)}", reds(flat) <= flat.width / 12); assertEquals(reds(flat).toFloat(), reds(moved(0f)).toFloat(), 2f)
        assertTrue("${reds(flat)} to ${reds(moved(-1f))}", reds(moved(-1f)) > reds(flat) + flat.width / 15); assertTrue("full everywhere", (0 until flat.width).all { Color.alpha(moved(1f).getPixel(it, flat.width / 2)) >= Color.alpha(flat.getPixel(it, flat.width / 2)) })
        app.prefs[P.iconStyle] = "GLASS"; app.icons.forgetAll(); assertNull("made over in a style", app.icons.depth(e, app.icons.of(e)))
        app.prefs[P.styleOwnIcons] = false; app.icons.forgetAll(); assertNotNull("own ones stay as they are", app.icons.depth(e, app.icons.of(e)))
    }

    @Test fun aLogoStaysWhole() {
        val b = Bitmap.createBitmap(300, 150, Bitmap.Config.ARGB_8888).also { Canvas(it).drawCircle(150f, 75f, 60f, Paint().apply { color = COLOURS[0] }) }; val f = Fit(b); assertTrue(f.open); f.deep = true; assertFalse(f.deep)
        val c = f.cut(100); assertEquals(0, Color.alpha(c.getPixel(50, 5))); assertTrue(near(c.getPixel(50, 50), COLOURS[0]))
        f.zoom(f.least * 2); f.move(5f, 0f); assertTrue("it can go to a side, but not away", f.cut(100).let { x -> (0 until 100).any { near(x.getPixel(it, 50), COLOURS[0]) } })
    }

    // ---- The pages ----

    private fun file(b: Bitmap) = File(app.cacheDir, "photo.png").apply { outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun Activity.drag(v: View, dx: Float, dy: Float) { val t = android.os.SystemClock.uptimeMillis(); var x = v.width / 2f; var y = v.height / 2f
        fun send(what: Int) = MotionEvent.obtain(t, t, what, x, y, 0).let { v.dispatchTouchEvent(it); it.recycle() }
        send(MotionEvent.ACTION_DOWN); repeat(8) { x += dx / 8; y += dy / 8; send(MotionEvent.ACTION_MOVE) }; send(MotionEvent.ACTION_UP); settle() }
    private fun Activity.menu(name: Int) { val bar = window.decorView.all().filterIsInstance<androidx.appcompat.widget.Toolbar>().single(); val i = (0 until bar.menu.size()).map { bar.menu.getItem(it) }.single { it.title.toString() == getString(name) }; assertTrue(bar.menu.performIdentifierAction(i.itemId, 0) || shadowOf(this) == null || run { onMenuItemSelected(0, i) }); settle() }

    /** The picture is read while the page goes on. */
    private fun come(a: Activity) { for (i in 0 until 500) { settle(); if (a.findViewById<View>(R.id.fit_stage) != null) return; Thread.sleep(20) } }

    /** The page that asked may be gone by the time a large picture has been read. */
    @Test fun aPhotoIsNotLostIfThePhoneIsTurnedMeanwhile() {
        val c = Robolectric.buildActivity(PickerActivity::class.java, PickerActivity.icon(app)).setup(); var a = c.get(); settle(); val l = a.window.decorView.all().filterIsInstance<android.widget.ListView>().first()
        val n = (0 until l.count).first { l.getItemAtPosition(it) == a.getString(R.string.image_from_device) }; l.performItemClick(null, n, n.toLong()); settle()
        shadowOf(a).receiveResult(shadowOf(a).nextStartedActivityForResult.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file(quarters(900, 600))))); c.recreate(); a = c.get(); come(a)
        assertNotNull(a.findViewById(R.id.fit_stage)); a.onBackPressedDispatcher.onBackPressed(); settle(); assertNull(a.findViewById(R.id.fit_stage)); assertFalse(a.isFinishing); c.close()
    }

    @Test fun anIconFromAPhoto() {
        TestPhone.install("t.a" to "Aa"); app.prefs[P.iconShape] = "SQUIRCLE"; val c = Robolectric.buildActivity(PickerActivity::class.java, PickerActivity.icon(app)).setup(); var a = c.get(); settle()
        val l = a.window.decorView.all().filterIsInstance<android.widget.ListView>().first(); val n = (0 until l.count).first { l.getItemAtPosition(it) == a.getString(R.string.image_from_device) }; l.performItemClick(null, n, n.toLong()); settle()
        val asked = shadowOf(a).nextStartedActivityForResult; shadowOf(a).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file(quarters(900, 600))))); come(a); Thread.sleep(300); settle()
        assertEquals(a.getString(R.string.fit_picture), a.title.toString()); a.picture("crop-icon"); val stage = a.findViewById<View>(R.id.fit_stage)
        a.findViewById<SeekBar>(R.id.fit_zoom).let { s -> assertEquals(0, s.progress); touch(s, s.max) }; a.drag(stage, 3000f, 3000f); Thread.sleep(200); settle(); a.picture("crop-icon-near")
        // It is all there after the phone was turned.
        c.recreate(); a = c.get(); settle(); assertEquals(a.getString(R.string.fit_picture), a.title.toString()); assertEquals(1000, a.findViewById<SeekBar>(R.id.fit_zoom).progress)
        a.findViewById<CompoundButton>(R.id.fit_edge).let { assertFalse(it.isChecked); it.performClick() }; settle(); a.findViewById<View>(R.id.fit_use).performClick(); settle(); assertTrue(a.isFinishing)
        val b = shadowOf(a).resultIntent.getByteArrayExtra(PickerActivity.RESULT_ICON)!!; assertTrue(Fit.hasEdge(b)); assertTrue("${b.size}", b.size < 200_000); assertEquals(listOf(0, 0, 0, 0), app.icons.unstyled(b, "SQUARE")!!.corners(.15f)); c.close()
    }
    /** As if a finger had put it there. */
    private fun touch(s: SeekBar, to: Int) { val t = android.os.SystemClock.uptimeMillis(); val x = s.paddingLeft + (s.width - s.paddingLeft - s.paddingRight) * to / s.max.toFloat(); for (w in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP)) MotionEvent.obtain(t, t, w, x, s.height / 2f, 0).let { s.dispatchTouchEvent(it); it.recycle() }; settle() }

    @Test fun backLeadsToTheList() {
        val c = Robolectric.buildActivity(PickerActivity::class.java, PickerActivity.icon(app)).setup(); val a = c.get(); settle(); val l = a.window.decorView.all().filterIsInstance<android.widget.ListView>().first()
        val n = (0 until l.count).first { l.getItemAtPosition(it) == a.getString(R.string.image_from_device) }; l.performItemClick(null, n, n.toLong()); settle()
        shadowOf(a).receiveResult(shadowOf(a).nextStartedActivityForResult.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file(quarters(300, 300))))); come(a); assertNotNull(a.findViewById(R.id.fit_stage))
        a.onBackPressedDispatcher.onBackPressed(); settle(); assertNull(a.findViewById(R.id.fit_stage)); assertFalse(a.isFinishing); assertTrue(a.window.decorView.all().any { it is android.widget.ListView })
        a.onBackPressedDispatcher.onBackPressed(); settle(); assertTrue(a.isFinishing); c.close()
    }

    @Test fun aWallpaperIsPlacedAndThenSeen() {
        TestPhone.install("t.a" to "Aa"); app.prefs[P.onboarded] = true; val (w, h) = Wallpapers.upright(app)
        Paper.trying = Paper.Trial(quarters(900, 900), true); val c = Robolectric.buildActivity(FitActivity::class.java, Intent(app, FitActivity::class.java).putExtra(LauncherActivity.EXTRA_AT, LauncherActivity.ELSEWHERE)).setup(); val a = c.get(); settle(); Thread.sleep(500); settle()
        assertNull(Paper.trying); a.picture("crop-wallpaper"); a.window.decorView.all().filterIsInstance<android.widget.TextView>().single { it.text.toString() == a.getString(R.string.wallpaper_lock) }.performClick(); settle(); a.picture("crop-lock")
        a.drag(a.findViewById(R.id.fit_stage), 2000f, 0f); a.findViewById<View>(R.id.fit_use).performClick(); repeat(40) { if (Paper.trying == null) { Thread.sleep(50); settle() } }
        val t = Paper.trying!!; assertTrue(t.loose); assertEquals(0f, t.seen!!.left, 2f); assertEquals(h / w.toFloat(), t.seen!!.height() / t.seen!!.width(), .01f)
        val to = shadowOf(a).nextStartedActivity; assertEquals(LauncherActivity.PAPER, to.getStringExtra(LauncherActivity.EXTRA_PREVIEW)); assertEquals(LauncherActivity.ELSEWHERE, to.getIntExtra(LauncherActivity.EXTRA_AT, 0)); c.close()
        ActivityScenario.launch<LauncherActivity>(Intent(app, LauncherActivity::class.java).putExtras(to)).use { s -> s.onActivity { l -> settle(); val v = l.window.decorView.all().filterIsInstance<PaperView>().single(); assertEquals("the same part behind the icons", t.seen!!.left, v.seen.left, 2f); assertEquals(t.seen!!.width(), v.seen.width(), t.seen!!.width() * .06f) } }
    }

    @Test fun aPhotoIsAddedToTheUsersOwn() {
        Paper.trying = Paper.Trial(quarters(900, 900), true); val c = Robolectric.buildActivity(FitActivity::class.java, Intent(app, FitActivity::class.java).putExtra(LauncherActivity.EXTRA_AT, FitActivity.MINE)).setup(); val a = c.get(); settle(); Thread.sleep(500); settle()
        assertTrue(a.window.decorView.all().filterIsInstance<android.widget.TextView>().any { it.text.toString() == a.getString(R.string.fit_add) }); a.findViewById<View>(R.id.fit_use).performClick(); repeat(40) { if (!a.isFinishing) { Thread.sleep(50); settle() } }
        assertTrue(a.isFinishing); assertNull("straight back to the others", shadowOf(a).nextStartedActivity); val own = Mine.all(app).single(); assertEquals("photo:" + own.file.name, PickActivity.want); PickActivity.want = null; c.close()
    }

    private companion object { val COLOURS = listOf(0xFFD02020.toInt(), 0xFF20B040.toInt(), 0xFF2040D0.toInt(), 0xFFE0D020.toInt()) }
}
