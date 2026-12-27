package app.miralauncher

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.miralauncher.backup.Choice
import app.miralauncher.backup.Themes
import app.miralauncher.backup.Wallpapers
import app.miralauncher.model.*
import app.miralauncher.settings.Paper
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/** Glass bends a copy of the wallpaper, which only looks right if Mira knows where Android has the real one. Android does not tell, so this looks at the screen. */
@RunWith(AndroidJUnit4::class)
class GlassTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(ins)
    private val app = App.of(ins.targetContext)
    private val dir = java.io.File(ins.targetContext.filesDir, "pictures").apply { mkdirs() }
    private fun <T> onMain(f: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }

    @Before fun start() {
        assumeTrue("glass bends nothing before Android 13", Build.VERSION.SDK_INT >= 33)
        device.wakeUp(); device.executeShellCommand("wm dismiss-keyguard"); device.executeShellCommand("cmd package set-home-activity ${ins.targetContext.packageName}/.ui.LauncherActivity")
        onMain { app.prefs.sp.edit().clear().commit(); app.prefs[P.onboarded] = true; app.prefs[P.feed] = ""; app.prefs[P.pageCount] = 2; app.store.items.toList().forEach(app.store::delete); app.changed() }
        device.pressHome(); assertTrue(device.wait(Until.hasObject(By.pkg("app.miralauncher").depth(0)), 30_000)); device.waitForIdle()
    }
    @After fun end() { device.pressHome() }

    private fun screen(name: String? = null): Bitmap = ins.uiAutomation.takeScreenshot()!!.copy(Bitmap.Config.ARGB_8888, false).also { b -> if (name != null) java.io.File(dir, "glass-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    /** A wallpaper on which each point says where it is: the redder, the further right, and the greener, the further down. Its blue tells whether Android dims it. */
    private fun chart(w: Int, h: Int) = createBitmap(w, h).apply { setPixels(IntArray(w * h) { Color.rgb(255 * (it % w) / w, 255 * (it / w) / h, 128) }, 0, w, 0, 0, w, h) }

    @Test fun theWallpaperIsWhereMiraTakesItToBe() {
        val real = screen(); val w = real.width; val h = real.height; val wrong = ArrayList<String>()
        for ((name, wide) in listOf("as wide as the screen" to 1f, "wider" to 1.6f)) {
            val pw = (w * wide).toInt(); assertTrue(Paper.hang(app, chart(pw, h)))
            for (page in 0..1) {
                // Whether Android dims the wallpaper only matters to glass, so Mira keeps an eye on it only while there is some.
                onMain { app.prefs[P.dockEnabled] = false; app.prefs[P.glass] = true; app.changed() }
                device.pressHome(); device.waitForIdle(); if (page == 1) device.swipe(w * 8 / 10, h / 2, w * 2 / 10, h / 2, 12); device.waitForIdle()
                val spots = (2..8).flatMap { x -> (3..7).map { y -> w * x / 10 to h * y / 10 } }
                fun off(b: Bitmap): Float = onMain { app.backdrop.place(w, h, pw, h)!! + app.backdrop.dim }.let { (k, x0, y0, dim) -> spots.maxOf { (x, y) ->
                    val c = b.getPixel(x, y); val light = 255 * (1 - dim); val sx = Color.red(c) / light * pw; val sy = Color.green(c) / light * h
                    if (abs(Color.blue(c) - 128 * (1 - dim)) > 4) 1f else maxOf(abs(x * k + x0 - sx), abs(y * k + y0 - sy)) / w
                } }
                var best = 1f; for (i in 1..20) { best = off(screen()); if (best < .02f) break; Thread.sleep(500) }
                val b = screen("chart-$wide-$page")
                if (best >= .02f) wrong += "$name, page $page: off by $best of the width; " + onMain { "${app.backdrop.place(w, h, pw, h)!!.toList()}, dimmed by ${app.backdrop.dim}, " } + spots.take(3).map { (x, y) -> b.getPixel(x, y).let { "$x,$y shows ${Color.red(it) / 255f * pw},${Color.green(it) / 255f * h},${Color.blue(it)}" } }
            }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    /** Pictures of it for people to look at, and that the graphics chip takes part at all. */
    @Test fun glassBendsWhatIsBehindIt() {
        val all = app.apps.all.take(9)
        onMain {
            val t = Themes(app); t.use(Choice(t.ready().first { it.id == "mira.glass" }, wallpaper = false, saveFirst = false))
            fun icon(i: Int, box: Long) = Item(title = all[i % all.size].label, target = Launchable.App(all[i % all.size].component), x = (i % 4).toFloat(), y = (i / 4 + 2).toFloat(), container = box)
            (0..6).forEach { app.store.save(icon(it, Box.DESKTOP)) }; (0..3).forEach { app.store.save(icon(it, Box.DOCK).copy(y = 0f)) }
            val f = Item(type = ItemType.FOLDER, title = "Folder", customTitle = true, x = 3f, y = 3f, container = Box.DESKTOP); app.store.save(f); (0..3).forEach { app.store.save(icon(it, f.id).copy(y = 0f)) }
            app.store.save(Item(type = ItemType.SEARCH_BAR, x = 0f, y = 0f, w = 4f, h = 1f, container = Box.DESKTOP)); app.changed()
        }
        for (name in listOf(Wallpapers.LAGOON, Wallpapers.AURORA, Wallpapers.GLASS, Wallpapers.RETRO)) {
            assertTrue(Paper.hang(app, Wallpapers.forScreen(app, name))); device.pressHome(); device.waitForIdle(); Thread.sleep(3000)
            val bent = screen(name.lowercase()); onMain { app.backdrop.away = true }; device.waitForIdle(); Thread.sleep(500); val plain = screen("$name-plain".lowercase()); onMain { app.backdrop.away = false }
            var differ = 0; for (y in 0 until bent.height step 6) for (x in 0 until bent.width step 6) { val a = bent.getPixel(x, y); val b = plain.getPixel(x, y); if (abs(Color.red(a) - Color.red(b)) + abs(Color.green(a) - Color.green(b)) + abs(Color.blue(a) - Color.blue(b)) > 12) differ++ }
            assertTrue("$name: glass changes $differ points", differ > 200)
        }
        // What comes out of an icon, with its shadow and everything else out of focus, and an open folder.
        for ((paper, at) in listOf(Wallpapers.GLASS to "", Wallpapers.AURORA to "-night", Wallpapers.RETRO to "-light")) {
            onMain { app.prefs[P.nightMode] = if (at == "-night") "ALWAYS" else "NEVER"; app.changed() }
            assertTrue(Paper.hang(app, Wallpapers.forScreen(app, paper))); device.pressHome(); device.waitForIdle(); Thread.sleep(3000)
            device.findObject(By.desc(all[5].label)).longClick(); Thread.sleep(1500); screen("held$at"); assertTrue("a menu", device.hasObject(By.text(app.getString(R.string.edit))))
            device.pressBack(); device.waitForIdle(); Thread.sleep(800); assertFalse("it is gone", device.hasObject(By.text(app.getString(R.string.edit)))); assertTrue("and the icon is back", device.hasObject(By.desc(all[5].label)))
            device.findObject(By.desc("Folder")).click(); Thread.sleep(1500); screen("opened$at"); device.pressBack(); device.waitForIdle()
        }
    }
}
