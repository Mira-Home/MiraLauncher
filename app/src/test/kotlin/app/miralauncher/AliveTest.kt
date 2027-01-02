package app.miralauncher

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.app
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.texts
import app.miralauncher.alive.Film
import app.miralauncher.alive.LiveTile
import app.miralauncher.alive.Scenery
import app.miralauncher.alive.MovingPaper
import app.miralauncher.backup.Wallpapers
import app.miralauncher.model.P
import app.miralauncher.settings.FitActivity
import app.miralauncher.settings.Paper
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.settings.UseAs
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Seam
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/** Wallpapers that move, and those that Mira does not know at first. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class AliveTest {
    @After fun forget() { Paper.trying = null }
    private fun wait(until: () -> Boolean) { for (i in 0 until 200) { settle(); if (until()) return; Thread.sleep(25) }; fail("nothing happened") }
    private fun android.view.View.said() = all().mapNotNull { (it as? android.widget.TextView)?.text?.toString()?.takeIf(String::isNotBlank) }
    private fun save(name: String, b: Bitmap) { System.getenv("PICTURES")?.let { d -> File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    private fun part(b: Bitmap, x: Int, w: Int, h: Int = b.height) = Bitmap.createBitmap(b, x, 0, w, h)
    private fun differ(a: Bitmap, b: Bitmap, step: Int = 6): Float { var n = 0; var all = 0; for (y in 0 until a.height step step) for (x in 0 until a.width step step) { all++; val p = a.getPixel(x, y); val q = b.getPixel(x, y); if (listOf(16, 8, 0).any { abs((p shr it and 255) - (q shr it and 255)) > 6 }) n++ }; return n / all.toFloat() }

    // ---- A picture of the screen ----

    @Test fun partsOfAWallpaperArePutTogether() {
        for (name in listOf(Wallpapers.AURORA, Wallpapers.DUNE, Wallpapers.RETRO)) for (wide in listOf(1f, 1.25f, 1.8f)) {
            val w = 500; val all = Wallpapers.paint(name, (w * wide).toInt(), 1000); val more = all.width - w; val a = part(all, 0, w); val b = part(all, more, w)
            val d = Seam.between(a, b); assertNotNull("$name ×$wide", d); assertTrue("$name ×$wide: $d instead of $more", abs(d!! - more) <= 1)
            val again = Seam.join(listOf(a to 0, b to d)); assertEquals(w + d, again.width); assertTrue("$name ×$wide", d != more || differ(all, again) == 0f)
        }
    }
    /** Hiding the phone's buttons for the picture would bring up a panel of Android's, so they are taken off it afterwards. */
    @Test fun theButtonsOfThePhoneAreTakenOff() {
        val w = 400; val h = 800; val bar = 48
        // Colours that change evenly come back as they were.
        val clear = Bitmap.createBitmap(IntArray(w * h) { Color.rgb(20 + 180 * (it % w) / w, 20 + 180 * (it / w) / h, 90) }, w, h, Bitmap.Config.ARGB_8888); val white = android.graphics.Paint().apply { color = Color.WHITE }
        fun with(draw: (android.graphics.Canvas) -> Unit) = clear.copy(Bitmap.Config.ARGB_8888, true).also { draw(android.graphics.Canvas(it)) }
        val below = with { c -> for (x in listOf(100f, 200f, 300f)) c.drawCircle(x, h - 24f, 12f, white) }; val line = with { c -> c.drawRect(140f, h - 14f, 260f, h - 10f, white) }
        val side = with { c -> for (y in listOf(200f, 400f, 600f)) c.drawCircle(w - 24f, y, 12f, white) }; val left = with { c -> for (y in listOf(200f, 400f, 600f)) c.drawCircle(24f, y, 12f, white) }
        fun most(a: Bitmap) = (0 until w * h).maxOf { i -> val p = a.getPixel(i % w, i / w); val q = clear.getPixel(i % w, i / w); listOf(16, 8, 0).maxOf { abs((p shr it and 255) - (q shr it and 255)) } }
        for ((name, x) in mapOf("below" to (below to Seam.clean(below, 0, 0, bar)), "a line" to (line to Seam.clean(line, 0, 0, 24)), "right" to (side to Seam.clean(side, 0, bar, 0)), "left" to (left to Seam.clean(left, bar, 0, 0)))) {
            assertTrue(name, most(x.first) > 150); assertTrue("$name: ${most(x.second)}", most(x.second) <= 2); assertEquals("$name: the rest stays", 0f, differ(part(clear, bar, w - 2 * bar, h - bar), part(x.second, bar, w - 2 * bar, h - bar)), 0f)
        }
        assertSame("nothing to take off", clear, Seam.clean(clear, 0, 0, 0))
    }
    @Test fun whatDoesNotBelongTogetherIsLeftAlone() {
        assertNull(Seam.between(Wallpapers.paint(Wallpapers.RETRO, 300, 600), Wallpapers.paint(Wallpapers.NEON, 300, 600)))
        val plain = Bitmap.createBitmap(300, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }; assertEquals("one colour does not move", 0, Seam.between(plain, plain.copy(Bitmap.Config.ARGB_8888, false)))
    }

    @Test @Config(sdk = [36]) fun aPictureOfTheScreenLiesWhereItWasTaken() {
        // Each point of the screen is the same point of the picture. As the wallpaper steps back, more of it comes in, evenly from all sides.
        val b = app.backdrop; b.back = 0f; b.moved = .5f; val still = b.place(1000, 2000, 1000, 2000, taken = true)!!
        assertEquals(1f, still[0], .001f); assertEquals(0f, still[1], .1f); assertEquals(0f, still[2], .1f)
        b.moved = 1f; assertEquals("the right of a wide one", 600f, b.place(1000, 2000, 1600, 2000, taken = true)!![1], .1f)
        b.moved = 0f; assertEquals(0f, b.place(1000, 2000, 1600, 2000, taken = true)!![1], .1f); b.moved = .5f
        assertNull("it says nothing about a phone on its side", b.place(2000, 1000, 1000, 2000, taken = true)); assertNotNull(b.place(2000, 1000, 1000, 2000))
    }

    @Test @Config(sdk = [36]) fun aPictureOfTheScreenIsNotTheWallpaper() {
        val m = WallpaperManager.getInstance(app); m.setBitmap(Wallpapers.paint(Wallpapers.DUNE, 90, 180)); val id = Paper.present(app); assumeTrue(id != null); id!!
        assertTrue(Paper.unseen(app, false)); val shot = Wallpapers.file(Wallpapers.paint(Wallpapers.DUNE, 90, 180), Bitmap.CompressFormat.PNG, 100)
        Paper.keep(app, id, shot, Paper.Seen.PART); assertFalse(Paper.unseen(app, false)); assertTrue("now it moves with the pages", Paper.unseen(app, true)); assertNull("themes only keep the real one", Paper.copy(app))
        var done = false; Paper.look(app) { done = true }; wait { done }; assertEquals(Paper.Seen.PART, Paper.now!!.seen); assertNotNull(Paper.now!!.picture)
        Paper.keep(app, id, shot, Paper.Seen.ALL); assertFalse(Paper.unseen(app, true)); done = false; Paper.look(app) { done = true }; wait { done }; assertEquals("it is looked at again", Paper.Seen.ALL, Paper.now!!.seen)
        Paper.keep(app, id, shot); assertNotNull(Paper.copy(app)); assertFalse(Paper.unseen(app, true))
    }

    // ---- From other apps ----

    @Test fun aPhotoAppSendsAPicture() {
        val f = File(app.cacheDir, "sent.png").apply { outputStream().use { Wallpapers.paint(Wallpapers.RETRO, 300, 400).compress(Bitmap.CompressFormat.PNG, 100, it) } }
        val i = Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(Uri.fromFile(f), "image/png")
        assertEquals("photo apps find it", listOf(UseAs::class.java.name), app.packageManager.queryIntentActivities(Intent(i).setPackage(app.packageName).addCategory(Intent.CATEGORY_DEFAULT), 0).map { it.activityInfo.name })
        val a = Robolectric.buildActivity(UseAs::class.java, i).setup().get(); wait { a.isFinishing }
        assertEquals(300 to 400, Paper.trying!!.picture.run { width to height }); assertTrue(Paper.trying!!.loose)
        val to = shadowOf(a).nextStartedActivity; assertEquals("it is placed first", FitActivity::class.java.name, to.component!!.className); app.prefs[P.onboarded] = true
        ActivityScenario.launch<LauncherActivity>(Intent(app, LauncherActivity::class.java).putExtras(to).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.PAPER)).use { s -> s.onActivity { l -> settle()
            val back = l.root.findViewById<android.widget.TextView>(R.id.way_back); assertEquals("there are no settings to go back to", l.getString(android.R.string.cancel), back.text.toString())
            back.performClick(); settle(); assertNull(Paper.trying); assertNull(l.root.findViewById(R.id.way_back)); assertNull(shadowOf(l).nextStartedActivity) } }
    }
    @Test fun whatIsNoPictureIsSaid() {
        val f = File(app.cacheDir, "sent.txt").apply { writeText("no") }; val a = Robolectric.buildActivity(UseAs::class.java, Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(Uri.fromFile(f), "image/png")).setup().get()
        wait { a.isFinishing }; assertNull(Paper.trying); assertEquals(app.getString(R.string.file_not_read), org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
    }

    // ---- Moving ones ----

    /** Each one begins as the picture that people know, moves, and never shows anything but itself at the edges. */
    @Test fun theyMove() {
        for (name in Scenery.ALL) { val (w, h) = 360 to 780; val m = Scenery(name, w, h); val still = Wallpapers.paint(name, w, h)
            fun at(t: Float, behind: Int = Color.MAGENTA) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(behind) }.also { m.draw(Canvas(it), t) }
            val shots = listOf(0f, 2f, 7f, 3599f).map { t -> at(t).also { save("moving-$name-${t.toInt()}", it) } }
            assertTrue("$name stands still", differ(shots[0], shots[1], 2) > .001f); assertTrue("$name is another picture: ${differ(shots[0], still)}", differ(shots[0], still) < .6f)
            assertEquals("$name can be seen through", 0f, differ(shots[2], at(7f, Color.GREEN)), 0f)
            for (b in shots) for (i in 0 until h step 5) for (x in listOf(0, w - 1)) assertNotEquals("$name has a gap", Color.MAGENTA, b.getPixel(x, i))
        }
    }

    /** What is laid on a net must not show its knots, nor may the net end where it can be seen. */
    @Test fun wavesHaveNoCorners() {
        for (name in listOf(Wallpapers.GLASS, Wallpapers.AURORA, Wallpapers.LAGOON)) for ((w, h) in listOf(1080 to 2340, 2340 to 1080)) { val m = Scenery(name, w, h); val to = Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)); val n = Scenery.ACROSS + 1
            fun x(i: Int, j: Int) = m.points[2 * (j * n + i)]
            fun y(i: Int, j: Int) = m.points[2 * (j * n + i) + 1]
            fun turn(ax: Float, ay: Float, bx: Float, by: Float) = Math.toDegrees(abs(kotlin.math.atan2(ax * by - ay * bx, ax * bx + ay * by)).toDouble())
            var most = 0.0
            for (t in 0..60) { m.draw(to, t * 1.7f)
                for (j in 0..Scenery.DOWN) for (i in 0..Scenery.ACROSS) {
                    if (i in 1 until Scenery.ACROSS) most = maxOf(most, turn(x(i, j) - x(i - 1, j), y(i, j) - y(i - 1, j), x(i + 1, j) - x(i, j), y(i + 1, j) - y(i, j)))
                    if (j in 1 until Scenery.DOWN) most = maxOf(most, turn(x(i, j) - x(i, j - 1), y(i, j) - y(i, j - 1), x(i, j + 1) - x(i, j), y(i, j + 1) - y(i, j)))
                    if (i == 0) assertTrue("$name left", x(i, j) <= 0); if (i == Scenery.ACROSS) assertTrue("$name right", x(i, j) >= w); if (j == 0) assertTrue("$name top", y(i, j) <= 0); if (j == Scenery.DOWN) assertTrue("$name bottom", y(i, j) >= h)
                } }
            assertTrue("$name $w: a corner of $most degrees", most < 4)
        }
    }
    /** For looking at: all of a phone, some seconds apart. */
    @Test fun moments() { val to = System.getenv("PICTURES") ?: return; for (name in listOf(Wallpapers.GLASS, Wallpapers.AURORA, Wallpapers.LAGOON)) { val m = Scenery(name, 1256, 2808); for (t in listOf(3f, 11f, 23f)) { val b = Bitmap.createBitmap(1256, 2808, Bitmap.Config.ARGB_8888); m.draw(Canvas(b), t); File(to, "moment-$name-${t.toInt()}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } } }

    private fun phone() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_LIVE_WALLPAPER, true)
        val i = ActivityInfo().apply { packageName = "w.picker"; name = "w.picker.Preview"; exported = true; applicationInfo = ApplicationInfo().apply { packageName = "w.picker"; flags = ApplicationInfo.FLAG_INSTALLED } }
        shadowOf(app.packageManager).addOrUpdateActivity(i); shadowOf(app.packageManager).addIntentFilterForActivity(ComponentName("w.picker", i.name), android.content.IntentFilter(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply { addCategory(Intent.CATEGORY_DEFAULT) })
    }
    /** As if the user had let Mira be the live wallpaper. */
    private fun inUse() {
        shadowOf(app).grantPermissions("android.permission.SET_WALLPAPER_COMPONENT")
        org.robolectric.util.ReflectionHelpers.callInstanceMethod<Any?>(WallpaperManager.getInstance(app), "setWallpaperComponent", org.robolectric.util.ReflectionHelpers.ClassParameter.from(ComponentName::class.java, ComponentName(app, MovingPaper::class.java)))
    }
    private fun page(f: (SettingsScreen) -> Unit) { ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "wallpaper")).use { s -> s.onActivity { settle(); f(it) } } }

    @Test fun aMovingOneIsChosen() {
        page { a -> assertFalse("not every phone has live wallpapers", a.getString(R.string.wallpaper_moving) in a.texts()) }
        phone(); page { a ->
            val list = a.window.decorView.all().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().single(); val names = ArrayList<List<String>>()
            fun shelf(title: Int): List<android.view.View> { for (n in 0 until list.adapter!!.itemCount) { list.scrollToPosition(n); settle(); if (list.findViewHolderForAdapterPosition(n)!!.itemView.said() == listOf(a.getString(title))) { list.scrollToPosition(n + 1); settle(); return list.findViewHolderForAdapterPosition(n + 1)!!.itemView.all().filter { it.id == R.id.theme_card } } }; return emptyList() }
            val cards = shelf(R.string.wallpaper_moving); assertEquals(Scenery.ALL.size, cards.size); a.picture("wallpaper-moving"); names += cards.map { it.said().first() }
            cards[names[0].indexOf("Aurora")].performClick(); assertEquals(Wallpapers.AURORA, Film.now(app).painted)
            val i = shadowOf(a).nextStartedActivity; assertEquals("Android asks", WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER, i.action)
            @Suppress("DEPRECATION") assertEquals(ComponentName(app, MovingPaper::class.java), i.getParcelableExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT))
        }
    }

    /** All that move in the list do so at once, unless nothing is to move on this phone, and only while they are seen. */
    @Test fun theyMoveInTheList() {
        phone(); val power = shadowOf(app.getSystemService(android.os.PowerManager::class.java)); var tiles = emptyList<LiveTile>()
        page { a ->
            val list = a.window.decorView.all().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().single()
            fun there() = list.all().filterIsInstance<LiveTile>().toList()
            for (n in 0 until list.adapter!!.itemCount) { if (there().isNotEmpty()) break; list.scrollToPosition(n); settle() }
            tiles = there(); assertEquals(Scenery.ALL.size, tiles.size)
            fun seen() = tiles.filter { it.getGlobalVisibleRect(android.graphics.Rect()) }
            fun shot(v: LiveTile) = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }
            wait { seen().all { it.time > 0 } }; assertTrue("${seen().size}", seen().size > 3); assertEquals("they began together", 1, seen().map { it.time }.toSet().size)
            val before = seen().map { it to shot(it) }; settle(); settle(); a.picture("wallpaper-tiles"); for ((v, b) in before) assertTrue("one stands still", differ(b, shot(v), 2) > .001f)
            power.setIsPowerSaveMode(true); settle(); settle(); val was = tiles.map { it.time }; settle(); settle(); assertEquals("they spare the battery", was, tiles.map { it.time })
            power.setIsPowerSaveMode(false); settle(); settle(); assertTrue("and go on after that", seen().first().time > was[tiles.indexOf(seen().first())])
        }
        val was = tiles.map { it.time }; settle(); settle(); assertEquals("nobody is there to see them", was, tiles.map { it.time })
    }

    /** Only the outline goes to the one that is picked. None of them starts over, not even if the page is built anew. */
    @Test fun pickingOneDoesNotStartThemOver() {
        phone(); inUse(); Film.choose(app, Film.What(Scenery.ALL[0], null))
        ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "wallpaper")).use { s ->
            fun there(a: SettingsScreen): List<LiveTile> {
                val list = a.window.decorView.all().filterIsInstance<androidx.recyclerview.widget.RecyclerView>().single(); fun now() = list.all().filterIsInstance<LiveTile>().toList()
                for (n in 0 until list.adapter!!.itemCount) { if (now().isNotEmpty()) break; list.scrollToPosition(n); settle() }; return now()
            }
            fun card(v: android.view.View): android.view.View { var x = v; while (x.id != R.id.theme_card) x = x.parent as android.view.View; return x }
            var far = 0f; settle()
            s.onActivity { a ->
                val tiles = there(a); wait { tiles.any { it.time > 1 } }; val was = tiles.map { it.time }; val old = tiles.indices.single { card(tiles[it]).isSelected }; val k = (old + 2) % tiles.size
                card(tiles[k]).performClick(); settle(); settle(); a.picture("wallpaper-picked"); assertNotEquals(Scenery.ALL[0], Film.now(app).painted)
                val now = there(a); assertEquals("the same ones", tiles, now); assertEquals(listOf(k), now.indices.filter { card(now[it]).isSelected })
                for ((i, v) in now.withIndex()) assertTrue("$i: ${was[i]} ${v.time}", v.time >= was[i]); far = now.maxOf { it.time }; assertTrue(far > was.max())
            }
            s.recreate(); settle(); s.onActivity { a -> assertTrue("after the page is built anew", there(a).all { it.time >= far }) }
        }
    }

    /** The small one is the same picture as on the whole screen. */
    @Test fun aSmallOneLooksTheSame() {
        for (name in Scenery.ALL) for (t in listOf(0f, 5f)) {
            fun at(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Scenery(name, w, h).draw(Canvas(it), t) }
            val small = at(208, 370).also { save("small-$name-${t.toInt()}", it) }; val large = Bitmap.createScaledBitmap(at(832, 1480), 208, 370, true)
            var sum = 0L; for (y in 0 until 370 step 3) for (x in 0 until 208 step 3) { val p = small.getPixel(x, y); val q = large.getPixel(x, y); for (s in listOf(16, 8, 0)) sum += abs((p shr s and 255) - (q shr s and 255)) }
            val off = sum / (124 * 70 * 3f); assertTrue("$name at $t: $off", off < 6)
        }
    }

    /** Android first takes away what a service listens to, and then ends what it has on the screen. */
    @Test fun aWallpaperCanEndAfterItsService() {
        val service = Robolectric.buildService(MovingPaper::class.java).create(); val e = service.get().onCreateEngine() as MovingPaper.Moving; fun ears() = shadowOf(app as android.app.Application).registeredReceivers.filter { it.intentFilter.hasAction(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) && "MovingPaper" in it.broadcastReceiver.javaClass.name }
        e.onCreate(e.surfaceHolder); val all = ears(); assertEquals(1, all.size); assertTrue("not the service's", all.single().context !is android.app.Service); service.destroy(); e.onDestroy(); assertEquals(0, ears().size)
    }

    /** Whoever hangs one after the other quickly can have Android end one that has not begun. */
    @Test fun oneThatNeverBeganCanEnd() {
        val s = Robolectric.buildService(MovingPaper::class.java).create().get(); s.onCreateEngine().onDestroy()
    }

    @Test fun whatDoesNotMoveIsNoFilm() {
        val f = File(app.cacheDir, "still.png").apply { outputStream().use { Wallpapers.paint(Wallpapers.RETRO, 30, 40).compress(Bitmap.CompressFormat.PNG, 100, it) } }
        assertThrows(java.io.IOException::class.java) { Film.take(app, Uri.fromFile(f)) }
        assertNull(Film.mine(app)); assertEquals("nothing is left behind", emptyList<String>(), File(app.noBackupFilesDir, "alive").list()!!.toList()); assertEquals("until one is chosen", Wallpapers.MIRA, Film.now(app).painted)
    }

    /** Glass knows what Mira paints, even while it moves. */
    @Test fun miraKnowsItsOwn() {
        assertEquals(app.getString(R.string.app_name), app.packageManager.getServiceInfo(ComponentName(app, MovingPaper::class.java), 0).loadLabel(app.packageManager).toString())
        assertEquals("nobody but Android may hold on to it", android.Manifest.permission.BIND_WALLPAPER, app.packageManager.getServiceInfo(ComponentName(app, MovingPaper::class.java), 0).permission)
    }
}
