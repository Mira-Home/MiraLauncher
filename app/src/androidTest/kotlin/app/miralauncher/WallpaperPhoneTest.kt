package app.miralauncher

import android.app.Instrumentation
import android.app.UiAutomation
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.graphics.createBitmap
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.miralauncher.alive.Film
import app.miralauncher.alive.MovingPaper
import app.miralauncher.backup.Themes
import app.miralauncher.backup.Wallpapers
import app.miralauncher.model.P
import app.miralauncher.service.ActionService
import app.miralauncher.settings.PickActivity
import app.miralauncher.settings.ImportActivity
import app.miralauncher.settings.Paper
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.LauncherActivity
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import kotlin.concurrent.thread
import kotlin.math.abs

/** What only a real wallpaper behind real windows can show: the picture that Mira takes of one it does not know, and its own that moves. */
@RunWith(AndroidJUnit4::class)
class WallpaperPhoneTest {
    private val ins: Instrumentation = InstrumentationRegistry.getInstrumentation()
    // Otherwise Android turns off all accessibility services while a test looks at the screen.
    private val before = Configurator.getInstance().uiAutomationFlags
    private val device = UiDevice.getInstance(ins)
    private val eyes get() = ins.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val app = App.of(ins.targetContext)
    private val dir = File(ins.targetContext.filesDir, "pictures").apply { mkdirs() }
    private val m get() = WallpaperManager.getInstance(app)
    private fun <T> onMain(f: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
    private fun wait(what: String, seconds: Int = 30, until: () -> Boolean) { for (i in 0 until seconds * 5) { if (until()) return; Thread.sleep(200) }; screen("failed-${what.filter(Char::isLetter)}"); fail(what) }
    private fun screen(name: String? = null): Bitmap = eyes.takeScreenshot()!!.copy(Bitmap.Config.ARGB_8888, false).also { b -> if (name != null) File(dir, "wallpaper-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }

    /**
     * Looking at the screen in another way gives each window a new number. Android 8 and 9 can go on asking for a window by its old one, and get no answer, until
     * something on the screen moves. So another app comes in between.
     */
    private fun look(flags: Int) {
        Configurator.getInstance().uiAutomationFlags = flags; device.wakeUp(); device.executeShellCommand("am start -a android.settings.SETTINGS")
        device.wait(Until.hasObject(By.pkg("com.android.settings").depth(0)), 10_000)
    }

    @Before fun start() {
        look(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES); device.executeShellCommand("wm dismiss-keyguard"); device.executeShellCommand("cmd package set-home-activity ${app.packageName}/.ui.LauncherActivity")
        onMain { app.prefs.sp.edit().clear().commit(); app.prefs[P.onboarded] = true; app.prefs[P.feed] = ""; app.prefs[P.pageCount] = 2; app.prefs[P.dockEnabled] = false; app.store.items.toList().forEach(app.store::delete); app.changed() }
        home()
    }
    @After fun end() {
        device.executeShellCommand("settings delete secure enabled_accessibility_services"); m.clear(); look(before); device.pressHome()
    }
    private fun home() { device.pressHome(); assertTrue(device.wait(Until.hasObject(By.pkg("app.miralauncher").depth(0)), 30_000)); device.waitForIdle() }

    /** Another app has set a wallpaper that is wider than the screen. Mira takes pictures of it, and then knows where each point of it is. */
    @Test fun glassSeesAWallpaperThatMiraDoesNotKnow() {
        assumeTrue("glass bends nothing before Android 13", Build.VERSION.SDK_INT >= 33)
        val first = screen(); val w = first.width; val h = first.height; val pw = w * 3 / 2
        // The redder, the further right, and the greener, the further down. The blue comes and goes, so that parts can be told apart.
        val chart = createBitmap(pw, h).apply { setPixels(IntArray(pw * h) { val x = it % pw; val y = it / pw; Color.rgb(40 + 180 * x / pw, 40 + 180 * y / h, if ((x / 60 + y / 90) % 2 == 0) 60 else 160) }, 0, pw, 0, 0, pw, h) }
        m.setBitmap(chart); assertTrue(Paper.unseen(app, true))
        onMain { app.prefs[P.glass] = true; app.changed() }; home(); Thread.sleep(4000); assertTrue("the user has not agreed", Paper.unseen(app, true))
        val s = "${app.packageName}/${ActionService::class.java.name}"; device.executeShellCommand("settings put secure enabled_accessibility_services $s"); device.executeShellCommand("settings put secure accessibility_enabled 1")
        wait("the service does not begin") { ActionService.instance != null }
        onMain { app.prefs[P.wallpaperSeen] = true; app.changed() }; device.executeShellCommand("am start -a android.settings.SETTINGS"); device.waitForIdle(); Thread.sleep(1000); home()
        wait("there is no picture") { !Paper.unseen(app, true) }; device.waitForIdle(); Thread.sleep(1500)
        var done = false; onMain { Paper.look(app) { done = true } }; wait("it cannot be read") { done }; val b = Paper.now!!.picture!!
        File(dir, "wallpaper-taken.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertEquals(Paper.Seen.ALL, Paper.now!!.seen); assertEquals(h, b.height); assertTrue("${b.width} for a wallpaper of $pw", abs(b.width - pw) <= w / 10)
        // The red and the green of it change evenly, so a button of the phone would stand out.
        for (y in h * 92 / 100 until h step 3) for (x in 0 until b.width step 5) b.getPixel(x, y).let { p -> assertTrue("$x $y ${Integer.toHexString(p)}", abs(Color.red(p) - 40 - 180 * x / pw) < 22 && abs(Color.green(p) - 40 - 180 * y / h) < 22) }
        // On both pages, the picture is where the wallpaper is.
        for (page in 0..1) {
            home(); if (page == 1) device.swipe(w * 8 / 10, h / 2, w * 2 / 10, h / 2, 12); device.waitForIdle(); Thread.sleep(1000); val now = screen("known-$page"); val at = onMain { app.backdrop.place(w, h, b.width, b.height, true)!! }
            val off = (2..8).flatMap { x -> (3..7).map { y -> w * x / 10 to h * y / 10 } }.map { (x, y) -> val p = now.getPixel(x, y); val q = b.getPixel((x * at[0] + at[1]).toInt().coerceIn(0, b.width - 1), (y * at[0] + at[2]).toInt().coerceIn(0, b.height - 1)); maxOf(abs(Color.red(p) - Color.red(q)), abs(Color.green(p) - Color.green(q))) }
            assertTrue("page $page: $off", off.sorted()[off.size * 9 / 10] <= 6)
        }
        // Everything is back where it was.
        assertTrue(device.hasObject(By.pkg("app.miralauncher")))
    }

    /** Makes Mira's own live wallpaper the present one. */
    private fun hang() {
        if (Build.VERSION.SDK_INT < 29) app.startActivity(Film.ask(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        confirm(); home(); Thread.sleep(3000)
    }
    /** What the button on Android's own screen does. */
    private fun confirm() {
        // Only Android's own screen may do this, or the shell, which lends that to nobody before Android 10. There, the screen is used as by hand.
        val it = ComponentName(app, MovingPaper::class.java)
        if (Build.VERSION.SDK_INT >= 29) {
            eyes.adoptShellPermissionIdentity("android.permission.SET_WALLPAPER_COMPONENT")
            try { WallpaperManager::class.java.getMethod("setWallpaperComponent", ComponentName::class.java).invoke(m, it) } finally { eyes.dropShellPermissionIdentity() }
        } else {
            fun button(name: String) = By.text(Pattern.compile("$name.*", Pattern.CASE_INSENSITIVE))
            val set = device.wait(Until.findObject(button("set wallpaper")), 15_000); if (set == null) screen("failed-chooser"); assertNotNull("Android's screen has no button", set); set.click()
            // Some ask where to.
            device.wait(Until.findObject(button("home screen")), 4_000)?.click()
        }
        wait("it is not the wallpaper") { Film.on(app) }
    }
    /** Android turns this down by itself while tests run. */
    private fun moving(f: () -> Unit) {
        val scale = device.executeShellCommand("settings get global animator_duration_scale").trim(); device.executeShellCommand("settings put global animator_duration_scale 1")
        try { f() } finally { device.executeShellCommand(if (scale == "null") "settings delete global animator_duration_scale" else "settings put global animator_duration_scale $scale") }
    }

    /**
     * While nobody takes the frames of the wallpaper, everything else is still drawn, and it can end. This is not the hang of Android 15 itself, where Android
     * kept them while the home screen began anew: that only came about once in some hundred times, and never on a surface like the one here.
     */
    @Test fun aWallpaperThatWaitsStopsNothingElse() {
        assumeTrue("the drawing thread is only spared since Android 13", Build.VERSION.SDK_INT >= 33)
        moving { FullScreen.check() }
    }

    /** Glass on Mira's own live wallpaper shows what is behind it at that moment, and goes on with it. */
    @Test fun glassShowsHowTheWallpaperMoves() {
        assumeTrue("glass bends nothing before Android 13", Build.VERSION.SDK_INT >= 33); assumeTrue(app.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LIVE_WALLPAPER))
        moving {
            Film.choose(app, Film.What(Wallpapers.GLASS, null)); hang(); onMain { app.prefs[P.dockEnabled] = true; app.prefs[P.dockColor] = 0x30FFFFFF; app.prefs[P.dockRadius] = 24; app.prefs[P.dockPadH] = 24; app.prefs[P.glass] = true; app.changed() }; home()
            fun behind(): Bitmap? = onMain { app.backdrop.javaClass.getDeclaredField("live").apply { isAccessible = true }.get(app.backdrop)?.let { x -> (x.javaClass.getDeclaredField("sharp").apply { isAccessible = true }.get(x) as Bitmap).copy(Bitmap.Config.ARGB_8888, false) } }
            wait("the glass does not see it") { behind() != null }; Thread.sleep(2000)
            // What the glass knows is what the screen shows where there is no glass, but for how much Android dims that. It moves on a little between the two.
            val b = behind()!!; val s = screen("under-glass"); val k = b.width / s.width.toFloat(); val light = 1 - onMain { app.backdrop.dim }
            val off = (1..9).flatMap { x -> (4..11).map { y -> s.width * x / 10 to s.height * y / 20 } }.map { (x, y) -> val p = s.getPixel(x, y); val q = b.getPixel((x * k).toInt(), (y * k).toInt()); listOf(16, 8, 0).maxOf { abs((p shr it and 255) - (q shr it and 255) * light).toInt() } }.sorted()
            File(dir, "wallpaper-mirror.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; assertTrue("dimmed by ${1 - light}: $off", off[off.size / 2] <= 6 && off[off.size * 9 / 10] <= 24)
            // The dock is empty, so nothing but the glass can change there. These waves are slow.
            val at = onMain { val l = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<LauncherActivity>().single(); val v = l.javaClass.getDeclaredField("dock").apply { isAccessible = true }.get(l) as android.view.View; val o = IntArray(2).also(v::getLocationOnScreen); android.graphics.Rect(o[0], o[1], o[0] + v.width, o[1] + v.height) }
            fun glass() = screen().let { x -> (1..19).flatMap { i -> (2..8).map { j -> x.getPixel(at.left + at.width() * i / 20, at.top + at.height() * j / 10) } } }
            val was = glass(); Thread.sleep(6000); val now = glass(); val n = was.indices.count { i -> listOf(16, 8, 0).any { abs((was[i] shr it and 255) - (now[i] shr it and 255)) > 3 } }; screen("under-glass-later")
            assertTrue("the glass stands still: $n of ${was.size}", n > was.size / 10)
            onMain { app.prefs[P.glass] = false; app.changed() }; wait("it looks although there is no glass") { !app.backdrop.watches && behind() == null }
        }
    }

    /** A theme brings its wallpaper moving. Android asks about that once, on its own screen, and whoever says no there gets the same as a picture. */
    @Test fun aThemeBringsItsWallpaperMoving() {
        assumeTrue(app.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LIVE_WALLPAPER))
        val asked = File(app.filesDir, "asked-wallpaper"); val themes = Themes(app)
        fun inMira() = onMain { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).any { it is ImportActivity } }
        fun use(id: String) {
            app.startActivity(Intent(app, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_READY, "${themes.ready().indexOfFirst { it.id == id }}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            val button = By.text(app.str(R.string.theme_apply)); assertTrue(device.wait(Until.hasObject(By.text(app.str(R.string.page_themes))), 15_000)); device.waitForIdle()
            for (i in 0 until 8) { if (device.hasObject(button)) break; device.swipe(device.displayWidth / 2, device.displayHeight * 8 / 10, device.displayWidth / 2, device.displayHeight * 4 / 10, 40); device.waitForIdle() }
            if (!device.hasObject(button)) screen("failed-theme-$id"); device.findObject(button).click()
        }
        fun back() { for (i in 0 until 4) { device.pressBack(); for (n in 0 until 15) { if (inMira()) return; Thread.sleep(200) } }; screen("failed-back"); fail("not back in Mira") }
        try {
            val was = m.getWallpaperId(WallpaperManager.FLAG_SYSTEM)
            use("mira.glass"); wait("Android does not ask") { asked.exists() && !inMira() }; Thread.sleep(4000); screen("asked"); assertEquals("nothing is hung before the answer", was, m.getWallpaperId(WallpaperManager.FLAG_SYSTEM))
            back(); wait("no picture although the answer was no") { !asked.exists() && m.getWallpaperId(WallpaperManager.FLAG_SYSTEM) != was }; assertFalse(Film.on(app))
            use("mira.glass"); wait("Android does not ask again") { asked.exists() && !inMira() }; Thread.sleep(2000); confirm()
            // Its own button closes that screen by itself.
            for (i in 0 until 25) { if (inMira()) break; Thread.sleep(200) }; if (!inMira()) back()
            wait("it has not noticed") { !asked.exists() }; Thread.sleep(4000); assertEquals("it moves, and stays", Wallpapers.GLASS, Film.shown(app))
            use("mira.lagoon"); wait("the next one does not come by itself") { Film.shown(app) == Wallpapers.LAGOON }; assertTrue("Android asks once more", inMira()); assertFalse(asked.exists())
            home(); Thread.sleep(3000); val still = Wallpapers.forScreen(app, Wallpapers.LAGOON); val b = screen("theme-lagoon"); val p = still.getPixel(still.width / 2, still.height / 8); val q = b.getPixel(b.width / 2, b.height / 8)
            assertTrue("${Integer.toHexString(p)} ${Integer.toHexString(q)}", listOf(16, 8, 0).all { abs((p shr it and 255) - (q shr it and 255)) < 60 })
        } finally { onMain { themes.undo() } }
    }

    private fun moved(a: Bitmap, b: Bitmap, from: Int = a.height / 5, to: Int = a.height / 2): Float { var n = 0; var all = 0; for (y in from until to step 7) for (x in 0 until a.width step 7) { all++; val p = a.getPixel(x, y); val q = b.getPixel(x, y); if (listOf(16, 8, 0).any { abs((p shr it and 255) - (q shr it and 255)) > 8 }) n++ }; return n / all.toFloat() }
    private fun withAnimations(f: () -> Unit) {
        val scale = device.executeShellCommand("settings get global animator_duration_scale").trim(); device.executeShellCommand("settings put global animator_duration_scale 1")
        try { f() } finally { device.executeShellCommand(if (scale == "null") "settings delete global animator_duration_scale" else "settings put global animator_duration_scale $scale") }
    }

    /** A theme that is tried on shows its wallpaper moving behind the icons, and the real one stays what it is. */
    @Test fun aThemeMovesWhileItIsTriedOn() = withAnimations {
        assumeTrue(app.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LIVE_WALLPAPER)); val was = m.getWallpaperId(WallpaperManager.FLAG_SYSTEM); val themes = Themes(app)
        app.startActivity(Intent(app, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_READY, "${themes.ready().indexOfFirst { it.id == "mira.lagoon" }}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val button = By.text(app.str(R.string.theme_try)); assertTrue(device.wait(Until.hasObject(By.text(app.str(R.string.page_themes))), 15_000)); device.waitForIdle()
        for (i in 0 until 8) { if (device.hasObject(button)) break; device.swipe(device.displayWidth / 2, device.displayHeight * 8 / 10, device.displayWidth / 2, device.displayHeight * 4 / 10, 40); device.waitForIdle() }
        if (!device.hasObject(button)) screen("failed-try"); device.findObject(button).click()
        assertTrue(device.wait(Until.hasObject(By.text(app.str(R.string.theme_apply)).pkg(app.packageName)), 15_000)); Thread.sleep(4000)
        val a = screen("tried"); Thread.sleep(1500); val runs = moved(a, screen("tried-later")); assertTrue("it does not move: $runs", runs > .03f)
        val still = Wallpapers.forScreen(app, Wallpapers.LAGOON); val p = still.getPixel(still.width / 2, still.height / 4); val q = a.getPixel(a.width / 2, a.height / 4); assertTrue("${Integer.toHexString(p)} ${Integer.toHexString(q)}", listOf(16, 8, 0).all { abs((p shr it and 255) - (q shr it and 255)) < 70 })
        device.findObject(By.text(app.str(android.R.string.cancel)).pkg(app.packageName))?.click() ?: device.findObject(By.text(app.str(R.string.back_to_settings))).click(); device.waitForIdle(); Thread.sleep(1500)
        assertEquals("nothing is hung for that", was, m.getWallpaperId(WallpaperManager.FLAG_SYSTEM)); assertFalse(Film.on(app))
    }

    /** The one that is looked at moves before it is put on. */
    @Test fun theOneInTheMiddleMoves() = withAnimations {
        assumeTrue(app.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LIVE_WALLPAPER))
        app.startActivity(PickActivity.intent(app, walls = true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        assertTrue(device.wait(Until.hasObject(By.res(app.packageName, "pick_moves")), 15_000)); device.waitForIdle()
        fun name() = device.findObject(By.res(app.packageName, "pick_name"))?.text
        val first = name()
        device.findObject(By.res(app.packageName, "pick_table")).swipe(androidx.test.uiautomator.Direction.LEFT, .5f); device.waitForIdle(); Thread.sleep(1000); assertNotEquals("swiping leads on", first, name())
        // A quick swipe passes several. A tap on the next one brings just that. On a small screen there is another one beyond it, which a tap at the very edge would bring.
        fun next(r: android.graphics.Rect) = minOf((r.height() - 12 * app.resources.displayMetrics.density) * device.displayWidth / device.displayHeight, r.width() * .48f).toInt()
        for (side in listOf(1, -1)) for (i in 0 until 30) { val was = name(); if (was == app.str(R.string.theme_lagoon)) break; device.findObject(By.res(app.packageName, "pick_table")).visibleBounds.let { device.click(it.centerX() + side * next(it), it.centerY()) }; 
            // A slow phone may take a while to draw it. At the end, nothing follows.
            val end = System.currentTimeMillis() + 3000; while (name() == was && System.currentTimeMillis() < end) Thread.sleep(50); if (name() == was) break; device.waitForIdle() }
        assertEquals("tapping leads there", app.str(R.string.theme_lagoon), device.findObject(By.res(app.packageName, "pick_name")).text); Thread.sleep(3000)
        fun part(a: Bitmap, b: Bitmap) = moved(a, b, a.height / 6, a.height / 2)
        val a = screen("tiles"); Thread.sleep(1500); val runs = part(a, screen("tiles-later")); assertTrue("it does not move: $runs", runs > .01f)
        device.executeShellCommand("settings put global animator_duration_scale 0"); Thread.sleep(2500); val b = screen("tiles-calm"); Thread.sleep(1500); val calm = part(b, screen("tiles-calm-later")); assertTrue("it moves although animations are off: $calm", calm < .003f)
    }

    /** Mira's own live wallpaper moves, stands still in battery saver, and shows another as soon as it is chosen. */
    @Test fun mirasOwnWallpaperMoves() {
        assumeTrue(app.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LIVE_WALLPAPER))
        Film.choose(app, Film.What(Wallpapers.LAGOON, null)); val scale = device.executeShellCommand("settings get global animator_duration_scale").trim(); device.executeShellCommand("settings put global animator_duration_scale 1")
        hang()
        fun twice(name: String): Float { val a = screen(name); Thread.sleep(1500); return moved(a, screen("$name-later")) }
        val runs = twice("moving"); assertTrue("it does not move: $runs", runs > .03f)
        val still = Wallpapers.forScreen(app, Wallpapers.LAGOON); val b = screen(); val p = still.getPixel(still.width / 2, still.height / 4); val q = b.getPixel(b.width / 2, b.height / 4); assertTrue("${Integer.toHexString(p)} ${Integer.toHexString(q)}", listOf(16, 8, 0).all { abs((p shr it and 255) - (q shr it and 255)) < 70 })
        device.executeShellCommand("settings put global animator_duration_scale 0"); device.executeShellCommand("am start -a android.settings.SETTINGS"); device.waitForIdle(); Thread.sleep(1000); home(); Thread.sleep(2000)
        val calm = twice("calm"); assertTrue("it moves although animations are off: $calm", calm < .005f); device.executeShellCommand("settings put global animator_duration_scale 1")
        onMain { Film.choose(app, Film.What(Wallpapers.BLOSSOM, null)) }; Thread.sleep(3000); val c = screen("blossom"); assertTrue("it is still the other one", Color.red(c.getPixel(c.width / 10, c.height * 6 / 10)) > 200)
        device.executeShellCommand(if (scale == "null") "settings delete global animator_duration_scale" else "settings put global animator_duration_scale $scale")
    }
}

/** Not part of the test itself: Android 8 and 9 cannot even look at a class whose methods speak of the drawing that came later. */
private object FullScreen {
    private fun reader() = ImageReader.newInstance(90, 160, PixelFormat.RGBA_8888, 2, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
    fun check() {
        // Nobody ever takes a frame from this one.
        val full = reader(); val play = MovingPaper.play(Film.What(Wallpapers.MIRA, null), full.surface, 90, 160, null); play.run(true, true); Thread.sleep(3000)
        val other = reader(); val chip = HardwareRenderer().apply { setSurface(other.surface); setContentRoot(RenderNode("other").apply { setPosition(0, 0, 90, 160); beginRecording().drawColor(Color.RED); endRecording() }) }
        val done = CountDownLatch(6); val began = SystemClock.uptimeMillis()
        thread(isDaemon = true) { repeat(6) { chip.createRenderRequest().setWaitForPresent(true).syncAndDraw(); other.acquireLatestImage()?.close(); done.countDown(); Thread.sleep(50) } }
        val all = done.await(60, TimeUnit.SECONDS); val took = SystemClock.uptimeMillis() - began
        val ends = SystemClock.uptimeMillis(); play.end(); val ended = SystemClock.uptimeMillis() - ends
        assertTrue("others are drawn after $took ms", all && took < 4000); assertTrue("it took $ended ms to end", ended < 2000)
        assertNotNull("it has drawn nothing", full.acquireLatestImage()); chip.destroy(); other.close(); full.close()
    }
}
