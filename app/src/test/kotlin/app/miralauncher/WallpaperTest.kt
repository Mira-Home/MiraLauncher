package app.miralauncher

import android.app.WallpaperManager
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.app
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.texts
import app.miralauncher.backup.Themes
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.Wallpapers
import app.miralauncher.model.Action
import app.miralauncher.model.Item
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.settings.PickActivity
import app.miralauncher.settings.FitActivity
import app.miralauncher.settings.Paper
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.PaperView
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.io.File
import kotlin.math.abs

/** Choosing a wallpaper: the page, the look at it behind the icons, and what is set in the end. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class WallpaperTest {
    @After fun forget() { Paper.trying = null }

    private fun page(f: PickTest.Page.() -> Unit) { ActivityScenario.launch<PickActivity>(PickActivity.intent(app, walls = true)).use { PickTest.Page(it).run { rest(); f() } } }
    private fun preview(f: (LauncherActivity) -> Unit) { ActivityScenario.launch<LauncherActivity>(Intent(app, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.PAPER)).use { s -> s.onActivity { settle(); f(it) } } }
    private fun wait(until: () -> Boolean) { for (i in 0 until 200) { settle(); if (until()) return; Thread.sleep(25) }; fail("nothing happened") }
    private val manager get() = WallpaperManager.getInstance(app)

    /** Across, red tells how far to the right a point is, and green how far down. */
    private fun chart(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> val row = IntArray(w); for (y in 0 until h) { for (x in 0 until w) row[x] = Color.rgb(x * 255 / w, y * 255 / h, 128); b.setPixels(row, 0, w, 0, y, w, 1) } }
    private fun file(b: Bitmap) = File(app.cacheDir, "photo.png").apply { outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    private fun other(pkg: String, name: String, action: String, open: Boolean = true, part: String = "$pkg.${name.filter(Char::isLetter)}") {
        val i = ActivityInfo().apply { packageName = pkg; this.name = part; nonLocalizedLabel = name; exported = open; applicationInfo = ApplicationInfo().apply { packageName = pkg; flags = ApplicationInfo.FLAG_INSTALLED } }
        shadowOf(app.packageManager).addOrUpdateActivity(i); shadowOf(app.packageManager).addIntentFilterForActivity(android.content.ComponentName(pkg, i.name), IntentFilter(action).apply { addCategory(Intent.CATEGORY_DEFAULT) })
    }

    @Test fun thePageHasThemAll() {
        other("w.photos", "Pictures", Intent.ACTION_SET_WALLPAPER); other("w.live", "Moving ones", WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)
        other("w.photos", "Twice", WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER); other("w.shut", "Locked", Intent.ACTION_SET_WALLPAPER, open = false)
        // One app with two ways in that have the same name, two apps that are the same, and two that only happen to be called the same.
        other("w.photos", "Pictures", Intent.ACTION_SET_WALLPAPER, part = "w.Second"); for (from in listOf("w.android", "w.google")) other(from, "Style", Intent.ACTION_SET_WALLPAPER, part = "w.Style")
        for (n in 1..2) other("w.space$n", "Space", Intent.ACTION_SET_WALLPAPER)
        Themes(app).run { keep(ThemeFile.current(app, "Mine").copy(wallpaper = Wallpapers.file(chart(90, 180), Bitmap.CompressFormat.PNG, 100))); keep(ThemeFile.current(app, "Bare")) }
        page {
            assertEquals(a.getString(R.string.menu_wallpaper), a.title.toString()); menu(R.string.see_all); rest(); a.picture("wallpaper-page")
            assertEquals("the user's own, a place for more, and each of Mira's once", listOf("Mine", s(R.string.wallpaper_add_own)) + Themes(app).ready().map { it.first }.distinctBy { it.painted }.map { it.name }, cards().map { it.second })
            a.onBackPressedDispatcher.onBackPressed(); settle(); assertFalse("back to the one in the middle", a.isFinishing)
            menu(R.string.wallpaper_add); assertEquals(listOf(R.string.wallpaper_photo, R.string.wallpaper_from_app).map(::s), asked()); pick(1)
            assertEquals("each once, and not those that are not for others", listOf("Moving ones", "Pictures", "Space", "Space", "Style"), ask.listView.run { (0 until adapter.count).map { (adapter.getView(it, null, this) as TextView).text.toString() } }); ask.window!!.decorView.picture("wallpaper-apps")
            pick(0); val i = shadowOf(a).nextStartedActivity; assertEquals(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER, i.action); assertEquals("w.live", i.component!!.packageName)
        }
    }
    private fun s(id: Int) = app.getString(id)

    @Test fun oneOfMirasIsSeenFirst(): Unit = page {
        to(s(R.string.theme_neon)); table.performClick(); wait { Paper.trying != null }
        val i = shadowOf(a).nextStartedActivity; assertEquals(LauncherActivity.PAPER, i.getStringExtra(LauncherActivity.EXTRA_PREVIEW)); assertTrue(a.isFinishing)
        val t = Paper.trying!!; assertFalse("it was made for this screen", t.loose); assertEquals(Wallpapers.upright(app), t.picture.width to t.picture.height)
    }

    /** As if the user had chosen that file. */
    private fun PickTest.Page.choose(f: File) { to(s(R.string.wallpaper_add_own)); use.performClick(); settle(); pick(0); val asked = shadowOf(a).nextStartedActivityForResult; assertEquals("image/*", asked.intent.type); shadowOf(a).receiveResult(asked.intent, android.app.Activity.RESULT_OK, Intent().setData(Uri.fromFile(f))) }

    @Test fun aPhotoIsReadAndPlaced(): Unit = page {
        choose(file(chart(400, 300))); wait { Paper.trying != null }
        assertTrue(Paper.trying!!.loose); assertEquals(400 to 300, Paper.trying!!.picture.run { width to height })
        val i = shadowOf(a).nextStartedActivity; assertEquals("it is placed first", FitActivity::class.java.name, i.component!!.className); assertEquals(FitActivity.MINE, i.getIntExtra(LauncherActivity.EXTRA_AT, 0))
    }

    @Test fun whatIsNoPhotoIsSaid(): Unit = page {
        choose(File(app.cacheDir, "x.png").apply { writeText("no picture") }); wait { ShadowToast.getTextOfLatestToast() != null }
        assertEquals(app.getString(R.string.file_not_read), ShadowToast.getTextOfLatestToast()); assertNull(Paper.trying); assertFalse(a.isFinishing)
    }

    /** What Android shows of a wallpaper on a screen of [w] by [h] when it has moved by [at]. */
    private fun hung(paper: Bitmap, w: Int, h: Int, at: Float): Bitmap {
        val s = maxOf(w / paper.width.toFloat(), h / paper.height.toFloat()); val x = -(paper.width * s - w) * at; val y = -(paper.height * s - h) / 2
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).drawBitmap(paper, null, RectF(x, y, x + paper.width * s, y + paper.height * s), Paint(Paint.FILTER_BITMAP_FLAG)) }
    }
    private fun alike(what: String, a: Bitmap, b: Bitmap, off: Int = 5) {
        assertEquals(what, a.width to a.height, b.width to b.height)
        for (fy in listOf(.02f, .3f, .5f, .8f, .98f)) for (fx in listOf(.02f, .3f, .5f, .8f, .98f)) { val x = (a.width * fx).toInt(); val y = (a.height * fy).toInt(); val p = a.getPixel(x, y); val q = b.getPixel(x, y)
            assertTrue("$what at $fx $fy: ${Integer.toHexString(p)} ${Integer.toHexString(q)}", listOf(16, 8, 0).all { abs((p shr it and 255) - (q shr it and 255)) <= off }) }
    }

    /** Whatever part of a photo was chosen on whichever page, that part is what the wallpaper shows there. */
    @Test fun whatWasSeenIsWhatIsSet() {
        for ((w, h) in listOf(1200 to 900, 900 to 1200, 400 to 1600, 500 to 1000, 3000 to 500)) { val photo = chart(w, h)
            for ((sw, sh) in listOf(360 to 720, 720 to 360)) for (at in listOf(null, 0f, .5f, 1f, .25f)) for (moved in listOf(0f to 0f, 300f to 200f, -900f to -900f)) for (zoom in listOf(1f, 1.7f)) {
                val v = PaperView(app, photo).apply { layout(0, 0, sw, sh); zoom(zoom, sw * .3f, sh * .6f); move(moved.first, moved.second) }
                val s = v.seen; assertTrue("$s", s.left > -.01f && s.top > -.01f && s.right < w + .01f && s.bottom < h + .01f)
                val shown = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
                val part = Wallpapers.part(w, h, s, at, 2f); val paper = Wallpapers.cut(photo, part, 720).let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                assertTrue(paper.height <= 720); alike("$w×$h on $sw×$sh, page $at, $moved, ×$zoom: $s $part", shown, hung(paper, sw, sh, at ?: .5f), 8)
                if (at == null && sw < sh) assertEquals("nothing left to move", sw / sh.toFloat(), part.width() / part.height().toFloat(), .02f)
            } }
        // It moves by as much as the photo has at its sides, up to a screen.
        assertEquals(Rect(0, 0, 900, 900), Wallpapers.part(1200, 900, RectF(0f, 0f, 450f, 900f), 0f, 2f)); assertEquals(Rect(150, 0, 1050, 900), Wallpapers.part(1200, 900, RectF(375f, 0f, 825f, 900f), .5f, 2f))
        assertEquals("turned on its side, what is above and below comes along", Rect(0, 0, 900, 1200), Wallpapers.part(900, 1200, RectF(0f, 375f, 900f, 825f), null, 2f))
    }

    @Test fun photosAreReadNoLargerThanNeeded() {
        fun size(w: Int, h: Int, exact: Boolean) = Wallpapers.skip(w, h, 1080, 2400, exact).let { w / it to h / it }
        assertEquals("small ones as they are", 800 to 600, size(800, 600, true)); assertEquals(3000 to 4000, size(3000, 4000, true)); assertEquals("sharp enough to make it larger", 3000 to 4000, size(9000, 12000, true))
        for (exact in listOf(true, false)) for ((w, h) in listOf(9000 to 12000, 12000 to 9000, 16000 to 3000, 6000 to 8000, 20000 to 20000)) {
            val n = Wallpapers.skip(w, h, 1080, 2400, exact); assertTrue("$w×$h: $n", (w / n).toLong() * (h / n) <= 24_000_000); if (!exact) assertEquals("a power of two", 1, Integer.bitCount(n))
        }
    }

    private fun askedWhere() = ShadowDialog.getLatestDialog() as android.app.AlertDialog
    private fun choose(a: LauncherActivity, n: Int) {
        a.findViewById<View>(R.id.way_on).performClick(); settle(); val d = askedWhere(); assertEquals(3, d.listView.count); shadowOf(d.listView).performItemClick(n)
    }

    @Test fun behindTheIcons() {
        TestPhone.install("t.a" to "Aa", "t.b" to "Bb"); app.prefs[P.onboarded] = true
        for ((x, i) in app.apps.visible().withIndex()) app.store.save(Item(x = x.toFloat(), y = 1f, target = i.target))
        Paper.trying = Paper.Trial(chart(1200, 900), true)
        preview { a ->
            a.picture("wallpaper-photo"); assertTrue(a.getString(R.string.wallpaper_move) in a.texts()); val v = a.window.decorView.all().filterIsInstance<PaperView>().single(); val h = a.window.decorView.all().filterIsInstance<PaperView.Handle>().single()
            val was = v.seen; val t0 = android.os.SystemClock.uptimeMillis(); fun touch(what: Int, x: Float, t: Long) = MotionEvent.obtain(t0, t0 + t, what, x, 600f, 0).let { h.dispatchTouchEvent(it); it.recycle() }
            touch(MotionEvent.ACTION_DOWN, 400f, 0); touch(MotionEvent.ACTION_MOVE, 340f, 20); touch(MotionEvent.ACTION_MOVE, 300f, 40); touch(MotionEvent.ACTION_UP, 300f, 60)
            assertTrue("the photo went to the left with the finger", v.seen.left > was.left); assertEquals(was.width(), v.seen.width(), .01f)
            a.findViewById<View>(R.id.way_on).performClick(); settle(); askedWhere().window!!.decorView.picture("wallpaper-where"); askedWhere().dismiss(); settle(); assertNotNull(a.findViewById(R.id.way_on))
            choose(a, 0); wait { ShadowToast.getTextOfLatestToast() != null }; settle()
            assertEquals(app.getString(R.string.wallpaper_done), ShadowToast.getTextOfLatestToast()); assertNull("done", a.findViewById(R.id.way_on)); assertNull(Paper.trying); assertTrue(a.window.decorView.all().none { it is PaperView || it is PaperView.Handle })
            assertNotNull("kept for the previews", Paper.copy(app))
        }
    }

    @Test fun homeOrLockScreenOrBoth() {
        TestPhone.install("t.a" to "Aa"); app.prefs[P.onboarded] = true; val lock = WallpaperManager.FLAG_LOCK; val home = WallpaperManager.FLAG_SYSTEM
        fun ids() = manager.getWallpaperId(home) to manager.getWallpaperId(lock)
        for ((n, name) in listOf("home", "lock", "both").withIndex()) {
            val before = ids(); Paper.trying = Paper.Trial(Wallpapers.forScreen(app, Wallpapers.AURORA), false)
            preview { a -> if (n == 0) { a.picture("wallpaper-ready"); assertFalse(a.getString(R.string.wallpaper_move) in a.texts()) }; ShadowToast.reset(); choose(a, n); wait { ShadowToast.getTextOfLatestToast() != null }; assertEquals(app.getString(R.string.wallpaper_done), ShadowToast.getTextOfLatestToast()) }
            val now = ids(); assertEquals("$name: home", n != 1, now.first != before.first); assertEquals("$name: lock", n != 0, now.second != before.second)
        }
    }

    @Test fun backWithoutIt() {
        TestPhone.install("t.a" to "Aa"); app.prefs[P.onboarded] = true; Paper.trying = Paper.Trial(chart(300, 300), true)
        preview { a ->
            val before = manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM); a.onBackPressedDispatcher.onBackPressed(); settle()
            val i = shadowOf(a).nextStartedActivity; assertEquals("wallpaper", i.getStringExtra(SettingsScreen.EXTRA_PAGE)); assertNull(Paper.trying); assertEquals(before, manager.getWallpaperId(WallpaperManager.FLAG_SYSTEM)); assertTrue(a.window.decorView.all().none { it is PaperView })
        }
    }

    @Test fun turningThePhoneKeepsThePhoto() {
        TestPhone.install("t.a" to "Aa"); app.prefs[P.onboarded] = true; Paper.trying = Paper.Trial(chart(1200, 900), true)
        preview { a ->
            fun view() = a.window.decorView.all().filterIsInstance<PaperView>().single()
            val was = view(); TestPhone.turn(a, "w720dp-h360dp-land-xhdpi"); settle(); settle()
            assertNotSame(was, view()); assertTrue(view().width > view().height); assertSame(was.picture, view().picture); a.picture("wallpaper-side")
            assertTrue(a.findViewById<View>(R.id.way_on).isShown); assertEquals(1, a.window.decorView.all().count { it is PaperView.Handle })
        }
    }

    @Test fun whereTheMenuLeads(): Unit = TestPhone.launcher { a ->
        a.actions.run(Launchable.Do(Action.WALLPAPER)); settle(); assertEquals("wallpaper", shadowOf(a).nextStartedActivity.getStringExtra(SettingsScreen.EXTRA_PAGE))
        shadowOf(manager).setIsSetWallpaperAllowed(false); a.actions.run(Launchable.Do(Action.WALLPAPER)); settle()
        assertEquals("where Mira may not set one, the phone's own apps", Intent.ACTION_CHOOSER, shadowOf(a).nextStartedActivity.action)
        ActivityScenario.launch(SettingsScreen::class.java).use { s -> s.onActivity { settle(); assertFalse(it.getString(R.string.page_wallpaper_about) in it.texts()) } }
    }

    @Test fun oneThatIsRefused() {
        shadowOf(manager).setIsSetWallpaperAllowed(false); assertFalse(Paper.hang(app, chart(10, 10))); assertNull(Paper.copy(app))
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 36); TestPhone.install("t.a" to "Aa"); app.prefs[P.onboarded] = true; Paper.trying = Paper.Trial(chart(300, 300), true)
        preview { a -> choose(a, 0); wait { ShadowToast.getTextOfLatestToast() != null }; assertEquals(app.getString(R.string.theme_wallpaper_failed), ShadowToast.getTextOfLatestToast()); assertTrue("it can be tried again", a.findViewById<View>(R.id.way_on).isShown) }
    }
}
