package app.miralauncher

import android.content.Intent
import android.graphics.Point
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import app.miralauncher.backup.ThemeFile
import app.miralauncher.backup.Themes
import app.miralauncher.model.*
import app.miralauncher.service.BadgeService
import app.miralauncher.settings.Page
import app.miralauncher.settings.Paper
import app.miralauncher.settings.GroupsActivity
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Widgets
import app.miralauncher.ui.Zoomer

/** Drives the real app on a device or emulator. This replaces the app's layout and settings, so do not run it on your own phone. */
@RunWith(AndroidJUnit4::class)
class LauncherTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(ins)
    private val app = App.of(ins.targetContext)
    private val w get() = device.displayWidth
    private val h get() = device.displayHeight

    private fun <T> onMain(f: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }

    @Before fun start() {
        device.wakeUp(); device.executeShellCommand("wm dismiss-keyguard")
        device.executeShellCommand("cmd package set-home-activity ${ins.targetContext.packageName}/.ui.LauncherActivity")
        onMain { app.prefs.sp.edit().clear().commit() } // other tests import settings
        layout()
        device.pressHome()
        assertTrue("home screen did not appear", device.wait(Until.hasObject(By.pkg("app.miralauncher").depth(0)), LONG))
        device.waitForIdle()
    }

    @After fun end() { device.pressHome() }

    private fun layout(vararg items: Item) = onMain {
        app.prefs[P.onboarded] = true; app.prefs[P.feed] = ""; app.prefs[P.pageCount] = 2; app.prefs[P.drawerWidgets] = false
        app.store.items.toList().forEach(app.store::delete)
        items.forEach(app.store::save)
        app.changed()
    }

    private fun icon(name: String, x: Int, y: Int, box: Long = Box.DESKTOP, screen: Int = 0) =
        Item(title = name, customTitle = true, target = Launchable.Do(Action.DEFAULT_PAGE), x = x.toFloat(), y = y.toFloat(), container = box, screen = screen)
    private fun folder(id: Long, name: String, x: Int, y: Int, box: Long = Box.DESKTOP) =
        Item(id = id, type = ItemType.FOLDER, title = name, customTitle = true, x = x.toFloat(), y = y.toFloat(), container = box)

    private fun see(s: BySelector): UiObject2 = device.wait(Until.findObject(s), LONG) ?: throw AssertionError("not on screen: $s\n${screen()}")
    /** What a failed test was looking at, for the report; the picture goes with the others. */
    private fun screen(): String {
        val dir = java.io.File(ins.targetContext.filesDir, "pictures").apply { mkdirs() }
        device.takeScreenshot(java.io.File(dir, "failed-${System.currentTimeMillis()}.png"))
        return device.findObjects(By.pkg("app.miralauncher")).mapNotNull { runCatching { it.text ?: it.contentDescription }.getOrNull() }.joinToString(" | ", "on screen: ")
    }
    private fun <T> on(s: BySelector, use: (UiObject2) -> T): T = use(see(s))
    private fun tap(s: BySelector) = on(s) { it.click() }
    private fun tap(name: String) = tap(By.desc(name))
    private fun centre(name: String): Point = on(By.desc(name)) { it.visibleCenter }
    private fun see(name: String) = see(By.desc(name))
    /** For what may be further down a list, which is as long as the apps of the phone make it. */
    private fun further(s: BySelector): BySelector {
        device.wait(Until.findObject(s), 3000)
        repeat(12) { if (device.hasObject(s)) return s; device.swipe(w / 2, h * 8 / 10, w / 2, h * 5 / 10, 80); device.waitForIdle() }
        return s
    }
    private fun gone(name: String) = assertTrue("$name is still on screen", device.wait(Until.gone(By.desc(name)), LONG))
    private fun text(id: Int) = ins.targetContext.getString(id)

    private fun drag(from: Point, to: Point, steps: Int = 60, pause: Long = 5) {
        val began = android.os.SystemClock.uptimeMillis()
        fun touch(action: Int, x: Float, y: Float) = android.view.MotionEvent.obtain(began, android.os.SystemClock.uptimeMillis(), action, x, y, 0).let { e ->
            e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            assertTrue("touch not accepted", ins.uiAutomation.injectInputEvent(e, true)); e.recycle()
        }
        touch(android.view.MotionEvent.ACTION_DOWN, from.x.toFloat(), from.y.toFloat())
        // Moving before the long press is over is a swipe, not a drag. Whoever waits that long must be able to drag at once.
        Thread.sleep(android.view.ViewConfiguration.getLongPressTimeout() + 50L)
        for (i in 1..steps) { touch(android.view.MotionEvent.ACTION_MOVE, from.x + (to.x - from.x) * i / steps.toFloat(), from.y + (to.y - from.y) * i / steps.toFloat()); Thread.sleep(pause) }
        touch(android.view.MotionEvent.ACTION_UP, to.x.toFloat(), to.y.toFloat())
        device.waitForIdle(); Thread.sleep(700)
    }

    /** Whatever tries to close the home screen: it stays, and other screens can come and go on top of it, however fast. */
    /** On the real system, as the simulated Android 8 cannot choose among several languages. */
    @Test fun everyoneGetsTheNearestLanguage() {
        fun off(tags: String) = app.createConfigurationContext(android.content.res.Configuration(app.resources.configuration).apply { setLocales(android.os.LocaleList.forLanguageTags(tags)) }).getString(R.string.off)
        for ((tags, off) in listOf("nb-NO,de-DE" to "Aus", "es-MX" to "Desactivado", "pt-PT" to "Desativado", "zh-HK" to "關閉", "zh-SG" to "关闭", "eo" to "Malŝaltita", "nb-NO" to "Off", "en-AU" to "Off")) assertEquals(tags, off, off(tags))
    }

    @Test fun theHomeScreenCannotBeClosed() {
        device.executeShellCommand("am force-stop com.android.launcher3") // Mira is the only launcher that runs
        val seen = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
        fun home() = seen.getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<LauncherActivity>()
        onMain { home().forEach { it.finish() } }
        repeat(30) { i ->
            val c = if (i % 2 == 0) SettingsScreen::class.java else GroupsActivity::class.java
            androidx.test.core.app.ActivityScenario.launch<android.app.Activity>(Intent(ins.targetContext, c)).onActivity { it.finish() }
        }
        assertTrue(device.wait(Until.hasObject(By.pkg("app.miralauncher").depth(0)), LONG)); device.waitForIdle()
        onMain { assertEquals(1, home().size) }
    }

    @Test fun drawerOpensAndCloses() {
        device.swipe(w / 2, h * 7 / 10, w / 2, h * 3 / 10, 15)
        see(By.text(text(R.string.search_apps)))
        see("Settings")
        device.swipe(w / 2, h * 4 / 10, w / 2, h * 8 / 10, 15)
        assertTrue("drawer did not close", device.wait(Until.gone(By.text(text(R.string.search_apps))), LONG))
    }

    /** Asks Android itself, as nothing in Mira can see what became of it. */
    @Test fun theWallpaperStepsBack() {
        org.junit.Assume.assumeTrue(Zoomer.works)
        fun zoom() = Regex("mWallpaperZoomOut=([\\d.]+)").findAll(device.executeShellCommand("dumpsys window")).map { it.groupValues[1].toFloat() }.maxOrNull() ?: 0f
        fun until(what: String, good: (Float) -> Boolean) { val end = System.currentTimeMillis() + LONG; while (!good(zoom())) { assertTrue("$what: ${zoom()}", System.currentTimeMillis() < end); Thread.sleep(200) } }
        until("at first") { it == 0f }
        device.swipe(w / 2, h * 7 / 10, w / 2, h * 3 / 10, 15); until("with the drawer open") { it > .9f }
        device.pressHome(); until("back home") { it == 0f }
        device.swipe(w / 2, h * 6 / 10, w / 2, h * 6 / 10, 200); until("while editing") { it > .9f }
        device.pressHome(); until("back home again") { it == 0f }
        assertTrue("Android let it", Zoomer.works)
    }

    /** The previews in the settings have a hole in them, for the real wallpaper to be seen through. Only a real screen can tell. */
    @Test fun previewsShowTheWallpaper() {
        val green = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF10B040.toInt()) }
        android.app.WallpaperManager.getInstance(ins.targetContext).setBitmap(green)
        onMain { app.prefs[P.dockColor] = 0 }
        val dir = java.io.File(ins.targetContext.filesDir, "pictures").apply { mkdirs() }
        // Small enough for the picture to be on screen without scrolling, on every Android.
        val normal = Regex("\\d+").findAll(device.executeShellCommand("wm density")).last().value.toInt(); device.executeShellCommand("wm density ${normal * 3 / 4}")
        try {
        for (page in listOf("dock")) {
            ins.targetContext.startActivity(Intent(ins.targetContext, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            see(By.text(text(Page.TITLES.getValue(page)))); device.waitForIdle()
            val hole = on(By.res(ins.targetContext.packageName, "sample")) { it.visibleBounds }
            fun share(name: String): Float {
                val b = ins.uiAutomation.takeScreenshot()!!.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                java.io.File(dir, "wallpaper-$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                val all = (hole.left until hole.right step 4).flatMap { x -> (hole.top until hole.bottom step 4).map { y -> b.getPixel(x, y) } }
                return all.count(::green) / all.size.toFloat()
            }
            var still = 0f
            // A new wallpaper fades in.
            for (i in 1..20) { still = share(page); if (still > .15f) break; Thread.sleep(500) }
            assertTrue("$page at rest shows $still of the wallpaper", still > .15f)
            // Pulled down past the start of the list, which Android 12 and newer stretch then, drawing it on its own. The finger stays down.
            val at = android.os.SystemClock.uptimeMillis(); fun touch(what: Int, y: Int) = ins.uiAutomation.injectInputEvent(android.view.MotionEvent.obtain(at, android.os.SystemClock.uptimeMillis(), what, w / 2f, y.toFloat(), 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }, true)
            val from = h * 45 / 100
            touch(android.view.MotionEvent.ACTION_DOWN, from); for (i in 1..20) { touch(android.view.MotionEvent.ACTION_MOVE, from + h * i / 50); Thread.sleep(16) }
            try { val now = share("$page-stretched"); assertTrue("$page while stretched shows $now of the wallpaper", now > .1f) } finally { touch(android.view.MotionEvent.ACTION_UP, from + h * 2 / 5) }
        }
        } finally { device.executeShellCommand("wm density reset"); device.waitForIdle() }
    }
    private fun green(c: Int) = android.graphics.Color.green(c).let { g -> g > 60 && g > 2 * android.graphics.Color.red(c) && g > 1.5 * android.graphics.Color.blue(c) }

    /** How much of the screen has a colour in which red, green or blue is the strongest. */
    private fun share(name: String): List<Float> {
        val b = ins.uiAutomation.takeScreenshot()!!.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        java.io.File(ins.targetContext.filesDir, "pictures").apply { mkdirs() }.let { d -> java.io.File(d, "$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        val all = (0 until b.width step 8).flatMap { x -> (b.height / 4 until b.height * 3 / 4 step 8).map { y -> b.getPixel(x, y) } }
        return listOf(16, 8, 0).map { k -> all.count { c -> val v = c shr k and 255; v > 100 && listOf(16, 8, 0).all { it == k || (c shr it and 255) * 2 < v } } / all.size.toFloat() }
    }
    private fun shows(name: String, colour: Int, least: Float = .85f) { var now = emptyList<Float>(); for (i in 1..30) { now = share(name); if (now[colour] >= least) return; Thread.sleep(500) }; throw AssertionError("$name: red, green and blue are $now of the screen") }

    /** What is chosen of a photo behind the icons is what Android then shows on that page, and the next page shows what is beside it. */
    @Test fun aPhotoBecomesTheWallpaper() {
        // Four screens side by side: red, red, green and blue. At first, half of the third is seen.
        val photo = android.graphics.Bitmap.createBitmap(w * 4, h, android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(photo); val p = android.graphics.Paint()
        for ((i, k) in listOf(0xFFD02020, 0xFFD02020, 0xFF20C040, 0xFF2030D0).withIndex()) { p.color = k.toInt(); c.drawRect(w * i.toFloat(), 0f, w * (i + 1f), h.toFloat(), p) }
        onMain { Paper.trying = Paper.Trial(photo, true) }
        fun id() = android.app.WallpaperManager.getInstance(ins.targetContext).getWallpaperId(android.app.WallpaperManager.FLAG_SYSTEM)
        val was = id()
        ins.targetContext.startActivity(Intent(ins.targetContext, LauncherActivity::class.java).putExtra(LauncherActivity.EXTRA_PREVIEW, LauncherActivity.PAPER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        see(By.text(text(R.string.wallpaper_set))); shows("photo-first", 1, .4f)
        device.swipe(w * 3 / 4, h / 2, w / 4, h / 2, 60); shows("photo-moved", 1)
        tap(By.text(text(R.string.wallpaper_set))); tap(By.text(text(R.string.page_home)))
        assertTrue("the look did not end", device.wait(Until.gone(By.text(text(R.string.wallpaper_set))), LONG)); assertNotEquals(was, id())
        shows("photo-set", 1); device.swipe(w * 8 / 10, h / 2, w * 2 / 10, h / 2, 15); device.waitForIdle(); shows("photo-next-page", 2)
    }

    /** Only Android itself tells the wallpaper of the lock screen from that of the home screen. */
    @Test fun aWallpaperForTheLockScreenToo() {
        val m = android.app.WallpaperManager.getInstance(ins.targetContext)
        fun home() = m.getWallpaperId(android.app.WallpaperManager.FLAG_SYSTEM)
        fun lock() = m.getWallpaperId(android.app.WallpaperManager.FLAG_LOCK)
        fun set(where: Int) {
            ins.targetContext.startActivity(Intent(ins.targetContext, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, LauncherActivity.PAPER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            see(By.text(text(R.string.wallpaper_set))); device.waitForIdle(); val was = home() to lock()
            // One that moves is put on by Android itself.
            device.findObject(By.res(ins.targetContext.packageName, "pick_moves"))?.let { if (it.isChecked) { it.click(); device.waitForIdle() } }
            tap(By.text(text(R.string.wallpaper_set))); tap(By.text(text(where))); for (i in 1..60) { if (home() to lock() != was) break; Thread.sleep(500) }; Thread.sleep(1000)
        }
        var h0 = home(); var l0 = lock(); set(R.string.wallpaper_lock); assertEquals("the home screen keeps its own", h0, home()); assertNotEquals(l0, lock())
        h0 = home(); l0 = lock(); set(R.string.page_home); assertNotEquals(h0, home()); assertEquals("the lock screen keeps its own", l0, lock())
        h0 = home(); set(R.string.wallpaper_both); assertNotEquals(h0, home()); assertTrue("both the same: ${home()} ${lock()}", lock() == home() || lock() < 0)
    }

    /** Headings are between the main search engine and the others. A finger takes an engine past them. */
    @Test fun aFingerMakesAnotherEngineTheMainOne() {
        ins.targetContext.startActivity(Intent(ins.targetContext, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "search_engines").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        see(By.text("Google")); device.waitForIdle(); val x = on(By.res(ins.targetContext.packageName, "sort_handle")) { it.visibleCenter.x }
        fun y(name: String) = on(By.text(name)) { it.visibleCenter.y }
        for ((from, to) in listOf("Google" to "DuckDuckGo", "Google" to "DuckDuckGo", "Wikipedia" to "DuckDuckGo")) {
            drag(Point(x, y(from)), Point(x, y(to))); device.waitForIdle(); Thread.sleep(700)
            device.takeScreenshot(java.io.File(java.io.File(ins.targetContext.filesDir, "pictures").apply { mkdirs() }, "engines-$from-${app.prefs[P.searchProvider]}.png"))
            val main = app.prefs[P.searchProvider]; val high = y(text(R.string.suggestions)); val names = listOf("Google", "DuckDuckGo", "Wikipedia"); val top = names.filter { y(it) < high }
            assertEquals("$from to the place of $to: one engine is above the others", listOf(main), top.map { it.uppercase() })
            assertEquals(if (from == "Wikipedia") "WIKIPEDIA" else if (main == "GOOGLE") "GOOGLE" else "DUCKDUCKGO", main)
        }
        assertEquals("the others stay in order", listOf("WIKIPEDIA", "DUCKDUCKGO", "GOOGLE"), app.prefs[P.searchOrder].lines().filter { it in setOf("WIKIPEDIA", "DUCKDUCKGO", "GOOGLE") })
    }

    /** The finger is there before the list has made room, and goes further than the list does. */
    @Test fun aFastFingerTakesTheRowAlong() {
        ins.targetContext.startActivity(Intent(ins.targetContext, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "search_engines").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        see(By.text("Google")); device.waitForIdle(); val x = on(By.res(ins.targetContext.packageName, "sort_handle")) { it.visibleCenter.x }
        fun y(name: String) = on(By.text(name)) { it.visibleCenter.y }
        val end = y("DuckDuckGo") - h / 12 // That is the main one at first.
        for (steps in listOf(1, 2, 3, 5, 8)) for (name in listOf("Wikipedia", "DuckDuckGo", "Google")) {
            drag(Point(x, y(name)), Point(x, end), steps, 8); device.waitForIdle()
            assertEquals("$name in $steps steps\n${screen()}", name.uppercase(), app.prefs[P.searchProvider])
            val high = y(text(R.string.suggestions)); assertEquals("only one is above the others", listOf(name), listOf("Google", "DuckDuckGo", "Wikipedia").filter { y(it) < high })
        }
    }

    @Test fun fromSettingsToTheRealThingAndBack() {
        ins.targetContext.startActivity(Intent(ins.targetContext, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "drawer").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        see(By.text(text(Page.TITLES.getValue("drawer"))))
        tap(By.desc(text(R.string.full_preview))); see(By.text(text(R.string.search_apps)))
        tap(By.text(text(R.string.back_to_settings))); see(By.text(text(Page.TITLES.getValue("drawer"))))
        device.pressHome(); assertTrue("the button stayed", device.wait(Until.gone(By.text(text(R.string.back_to_settings))), LONG))
    }

    @Test fun drawerHasATabForWidgets() {
        onMain { app.prefs[P.drawerWidgets] = true; app.changed() }
        device.swipe(w / 2, h * 7 / 10, w / 2, h * 3 / 10, 15)
        tap(By.text(text(R.string.menu_widgets)))
        tap(further(By.descStartsWith("Mira Launcher, ")))
        see(By.text("${app.prefs[P.desktopCols]} × 1")) // the search bar, as wide as the grid
    }

    @Test fun widgetsAreListedByApp() {
        device.swipe(w / 2, h / 2, w / 2, h / 2, 200) // hold
        tap(By.text(text(R.string.menu_widgets)))
        see(By.text(text(R.string.widgets_about)))
        assertFalse("widgets show before their app is opened", device.hasObject(By.text(text(R.string.search_bar))))
        tap(further(By.descStartsWith("Mira Launcher, "))); tap(By.descStartsWith(text(R.string.search_bar) + ", "))
        assertTrue("the panel stayed open", device.wait(Until.gone(By.text(text(R.string.widgets_about))), LONG))
        assertEquals(ItemType.SEARCH_BAR, onMain { app.store.items.single().type })
        device.swipe(w / 2, h / 2, w / 2, h / 2, 200); tap(By.text(text(R.string.menu_widgets))); see(By.text(text(R.string.widgets_about)))
        device.pressBack(); see(By.text(text(R.string.search)))
    }

    /** Android shows an error in place of a widget that the home screen cannot draw. */
    @Test fun realWidgetsCanBeDrawn() {
        val ctx = ins.targetContext; val pkg = ctx.packageName
        device.executeShellCommand("appwidget grantbind --package $pkg --user 0")
        try {
            val manager = android.appwidget.AppWidgetManager.getInstance(ctx); val host = android.appwidget.AppWidgetHost(ctx, Widgets.HOST_ID)
            val error = android.content.res.Resources.getSystem().run { getString(getIdentifier("gadget_host_error_inflating", "string", "android")) }
            val all = manager.installedProviders.filter { it.configure == null }.distinctBy { it.provider.packageName }.take(6)
            assertTrue("this device has no widgets to try", all.isNotEmpty())
            for (p in all) {
                // Android 8 to 10 fail any look at Mira while it has a number without a widget. UiAutomator looks from the main thread whenever
                // the screen changes, so both calls are made there in one go, as Mira does.
                var id = -1
                onMain { id = host.allocateAppWidgetId(); assertTrue(manager.bindAppWidgetIdIfAllowed(id, p.profile, p.provider, null)) }
                layout(Item(type = ItemType.WIDGET, w = 4f, h = 3f, widgetId = id, provider = p.provider), icon("Below", 0, 4))
                see("Below"); Thread.sleep(1500)
                assertFalse("${p.provider} cannot be drawn", device.hasObject(By.text(error)))
                layout(); host.deleteAppWidgetId(id)
            }
        } finally { device.executeShellCommand("appwidget revokebind --package $pkg --user 0") }
    }

    @Test fun foldersOpenInsideFolders() {
        layout(folder(1, "Outer", 1, 2), icon("One", 0, 0, 1), folder(2, "Inner", 0, 0, 1).apply { rank = 1 }, icon("Two", 0, 0, 2), icon("Three", 0, 0, 2).apply { rank = 1 })
        tap("Outer"); tap("Inner"); see("Three")
        device.pressBack(); gone("Three"); see("Inner")
        device.pressBack(); gone("Inner"); see("Outer")
    }

    @Test fun oneFolderShownInTwoPlacesHasTheSameContents() {
        layout(folder(1, "Shared", 0, 2), icon("One", 0, 0, 1), icon("Two", 0, 0, 1).apply { rank = 1 }, folder(2, "Shared too", 2, 2).apply { link = 1 })
        for (i in 0..1) {
            // Both carry the name of the folder they show.
            on(By.desc("Shared")) { device.findObjects(By.desc("Shared")).sortedBy { it.visibleCenter.x }[i].click() }
            see("Two"); device.pressBack(); gone("Two")
        }
    }

    /** An icon that was just picked is there when the window comes back, before it is closed. */
    @Test fun aPickedIconIsSeenAtOnce() {
        // Not one whose icon tells the time or the date, as that is another picture a minute later. The app with the tests has such a clock.
        val e = onMain { app.apps.visible().filter { x -> x.component.packageName.let { it != ins.context.packageName && "clock" !in it && "calendar" !in it } }.minByOrNull { it.label.lowercase() }!! }
        fun seen(): List<Int> {
            val r = on(By.res(ins.targetContext.packageName, "edit_icon")) { it.visibleBounds }; val b = ins.uiAutomation.takeScreenshot()!!.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
            return (r.left + r.width() / 4 until r.right - r.width() / 4 step 2).flatMap { x -> (r.top + r.height() / 4 until r.bottom - r.height() / 4 step 2).map { y -> b.getPixel(x, y) } }
        }
        fun same(a: List<Int>, b: List<Int>) = a.size == b.size && a.indices.count { i -> listOf(16, 8, 0).any { k -> kotlin.math.abs((a[i] shr k and 255) - (b[i] shr k and 255)) > 24 } } < a.size / 20
        fun wait(what: String, until: () -> Boolean) { for (i in 1..20) { if (until()) return; Thread.sleep(500) }; throw AssertionError("$what\n${screen()}") }
        fun edit() {
            device.pressHome(); device.waitForIdle(); device.swipe(w / 2, h * 7 / 10, w / 2, h * 3 / 10, 15)
            on(By.desc(e.label)) { it.longClick() }; tap(By.text(text(R.string.edit))); see(By.res(ins.targetContext.packageName, "edit_icon")); device.waitForIdle()
        }
        try {
            edit(); val usual = seen()
            tap(By.text(text(R.string.change_icon))); tap(By.text(text(R.string.moving_icons))); tap(By.text(text(R.string.face_calendar))); tap(By.text(text(R.string.use_icon))); wait("the calendar is not in the window") { !same(usual, seen()) }
            val picked = seen(); tap(By.text(text(R.string.done))); edit(); wait("another one the next time") { same(picked, seen()) }
            tap(By.text(text(R.string.change_icon))); tap(By.text(text(R.string.default_icon))); wait("the usual one is not in the window") { same(usual, seen()) }
        } finally { device.pressBack(); onMain { app.store.setOverride(AppOverride(e.key, null, null)); app.icons.forgetAll(); app.apps.reload() } }
    }

    @Test fun iconsStepAside() {
        val a = icon("Aa", 0, 1); val b = icon("Bb", 1, 1); layout(a, b)
        val from = centre("Aa"); val over = centre("Bb")
        drag(from, Point(over.x + (over.x - from.x) * 4 / 10, over.y))
        assertEquals("Aa took the cell", 1f to 1f, a.x to a.y)
        assertNotEquals("Bb moved away", 1f to 1f, b.x to b.y); assertEquals(Box.DESKTOP, b.container)
    }

    @Test fun droppingOnAnIconMakesAFolder() {
        val a = icon("Aa", 0, 1); val b = icon("Bb", 2, 1); layout(a, b)
        drag(centre("Aa"), centre("Bb"))
        assertTrue("in a folder, but at ${a.container} ${a.x},${a.y}, and the other at ${b.container} ${b.x},${b.y}\n${screen()}", a.container > 0); assertEquals(a.container, b.container)
    }

    @Test fun pagesTurn() {
        layout(icon("First", 0, 1), icon("Second", 0, 1, screen = 1))
        see("First"); device.swipe(w * 9 / 10, h * 6 / 10, w / 10, h * 6 / 10, 12); see("Second")
        device.swipe(w / 10, h * 6 / 10, w * 9 / 10, h * 6 / 10, 12); see("First")
    }

    /** With an event in the phone's own calendar. */
    @Test fun searchFindsEvents() {
        val pkg = ins.targetContext.packageName; val calendars = "content://com.android.calendar/calendars?caller_is_syncadapter=true&account_name=mira.test&account_type=LOCAL"
        try {
            device.executeShellCommand("content insert --uri $calendars --bind account_name:s:mira.test --bind account_type:s:LOCAL --bind name:s:Mira --bind calendar_displayName:s:Mira --bind calendar_color:i:255 --bind calendar_access_level:i:700 --bind ownerAccount:s:mira.test --bind visible:i:1 --bind sync_events:i:1")
            val id = Regex("_id=(\\d+), account_name=mira.test").find(device.executeShellCommand("content query --uri content://com.android.calendar/calendars --projection _id:account_name"))!!.groupValues[1]
            val at = System.currentTimeMillis()
            fun event(name: String, days: Int) = (at + days * 86_400_000L).let { device.executeShellCommand("content insert --uri content://com.android.calendar/events --bind calendar_id:i:$id --bind title:s:$name --bind dtstart:l:$it --bind dtend:l:${it + 3_600_000} --bind eventTimezone:s:UTC") }
            event("Zebrapicnic", 3); event("Zebrabygone", -3)
            device.executeShellCommand("pm grant $pkg android.permission.READ_CALENDAR")
            onMain { app.prefs[P.searchCalendar] = true }
            layout(Item(type = ItemType.SEARCH_BAR, w = 4f)); tap(By.text(text(R.string.search)))
            on(By.clazz("android.widget.EditText")) { it.text = "zebra" }
            see(By.text("Zebrapicnic")); assertFalse("over already", device.hasObject(By.text("Zebrabygone")))
        } finally { device.executeShellCommand("content delete --uri $calendars") }
    }

    /** With people in the phone's own contacts. Android keeps a small photo in another place than a large one. Before Android 10, a test cannot put one there. */
    @Test fun searchShowsPhotosOfPeople() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 29); val raw = android.provider.ContactsContract.RawContacts.CONTENT_URI; val data = android.provider.ContactsContract.Data.CONTENT_URI
        fun <T> asShell(f: (android.content.ContentResolver) -> T): T { ins.uiAutomation.adoptShellPermissionIdentity(); try { return f(app.contentResolver) } finally { ins.uiAutomation.dropShellPermissionIdentity() } }
        fun values(vararg all: Pair<String, Any?>) = android.content.ContentValues().apply { for ((k, v) in all) when (v) { is ByteArray -> put(k, v); is Long -> put(k, v); else -> put(k, v as String?) } }
        fun person(name: String, size: Int, color: Int): Long = asShell { c ->
            val id = android.content.ContentUris.parseId(c.insert(raw, values("account_type" to null, "account_name" to null))!!)
            c.insert(data, values("raw_contact_id" to id, "mimetype" to "vnd.android.cursor.item/name", "data1" to name))
            val photo = java.io.ByteArrayOutputStream().also { android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(color) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
            c.insert(data, values("raw_contact_id" to id, "mimetype" to "vnd.android.cursor.item/photo", "data15" to photo)); id
        }
        val people = ArrayList<Long>(); val red = 0xFFC02020.toInt(); val blue = 0xFF2040C0.toInt()
        try {
            people += person("Zebulon Large", 600, red); people += person("Zebulon Small", 64, blue)
            device.executeShellCommand("pm grant ${ins.targetContext.packageName} android.permission.READ_CONTACTS")
            onMain { app.prefs[P.searchContacts] = true }
            layout(Item(type = ItemType.SEARCH_BAR, w = 4f)); tap(By.text(text(R.string.search)))
            on(By.clazz("android.widget.EditText")) { it.text = "zebulon" }
            val dp = ins.targetContext.resources.displayMetrics.density
            for ((name, color) in listOf("Zebulon Large" to red, "Zebulon Small" to blue)) {
                val r = on(By.text(name)) { it.visibleBounds }; fun seen() = ins.uiAutomation.takeScreenshot()!!.copy(android.graphics.Bitmap.Config.ARGB_8888, false).getPixel(r.left - (34 * dp).toInt(), r.bottom)
                val end = System.currentTimeMillis() + LONG; var c = seen(); while (ColorUtils.calculateContrast(c or (0xFF shl 24), color) > 1.25 && System.currentTimeMillis() < end) { Thread.sleep(200); c = seen() }
                assertTrue("$name: ${Integer.toHexString(c)}\n${screen()}", listOf(16, 8, 0).all { kotlin.math.abs((c shr it and 255) - (color shr it and 255)) < 40 })
            }
            device.takeScreenshot(java.io.File(java.io.File(ins.targetContext.filesDir, "pictures").apply { mkdirs() }, "people.png"))
        } finally { asShell { c -> for (id in people) c.delete(android.content.ContentUris.withAppendedId(raw, id).buildUpon().appendQueryParameter("caller_is_syncadapter", "true").build(), null, null) } }
    }

    /** With shortcuts of Mira's own. Android keeps those that a launcher has pinned, even if their app has taken them back. */
    @Test fun shortcutsThatAreUsedStayAndLeftoversDoNot() {
        val c = ins.targetContext; val pkg = c.packageName; val mine = c.getSystemService(android.content.pm.ShortcutManager::class.java); val me = android.os.Process.myUserHandle()
        fun made(id: String, name: String) = android.content.pm.ShortcutInfo.Builder(c, id).setShortLabel(name).setIntent(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.org"))).build()
        fun pinned() = mine.pinnedShortcuts.map { it.id }.toSet()
        fun found() = app.apps.readQuicks().filter { it.pkg == pkg }.map { it.label }.toSet()
        fun wait(what: String, f: () -> Boolean) { val end = System.currentTimeMillis() + LONG; while (!f() && System.currentTimeMillis() < end) Thread.sleep(100); assertTrue("$what: pinned ${pinned()}, found ${found()}", f()) }
        try {
            assertTrue(app.apps.launcherApps.hasShortcutHostPermission()); assertTrue(mine.setDynamicShortcuts(listOf(made("kept", "Zebra kept"), made("left", "Zebra left"), made("again", "Zebra again"))))
            fun item(id: String, x: Int) = Item(title = id, target = Launchable.Shortcut(pkg, id, -1, id), x = x.toFloat(), y = 0f)
            layout(item("kept", 0), item("left", 1), item("again", 2)); wait("all are used") { pinned() == setOf("kept", "left", "again") }
            layout(item("kept", 0)); mine.removeAllDynamicShortcuts(); assertTrue(mine.setDynamicShortcuts(listOf(made("newer", "Zebra again"))))
            assertEquals("Android still has them", setOf("kept", "left", "again"), pinned())
            wait("what is used, and what is offered") { found() == setOf("Zebra kept", "Zebra again") }
            onMain { app.apps.launcherApps.startShortcut(pkg, "kept", null, null, me) } // It would be an error if it was gone.
        } finally { mine.removeAllDynamicShortcuts(); app.apps.launcherApps.pinShortcuts(pkg, emptyList(), me); layout(); device.pressHome() }
    }

    /** With notifications of the tests' own app. While it is paused, Android hides them, but does not take them away. */
    @Test fun badgesGoWithTheirNotifications() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 28); val other = ins.context.packageName; val me = android.content.ComponentName(ins.targetContext, BadgeService::class.java).flattenToString()
        fun home() = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<LauncherActivity>().firstOrNull()
        fun all(v: android.view.View): List<android.view.View> = listOf(v) + ((v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).flatMap { all(g.getChildAt(it)) } }.orEmpty())
        fun badge() = onMain { home()?.window?.decorView?.let(::all)?.filterIsInstance<IconView>()?.firstOrNull { it.label == "Zebra" }?.badge }
        var said = ""; fun sh(c: String) { said += "\n$c: ${device.executeShellCommand(c).trim()}" }
        fun wait(what: String, n: Int) { val end = System.currentTimeMillis() + LONG; while (badge() != n && System.currentTimeMillis() < end) Thread.sleep(100); assertEquals("$what$said", n, badge()); device.waitForIdle(); device.takeScreenshot(java.io.File(java.io.File(ins.targetContext.filesDir, "pictures").apply { mkdirs() }, "badge-${what.replace(' ', '-')}.png")) }
        try {
            sh("cmd notification allow_listener $me"); onMain { app.prefs[P.badgeStyle] = "COUNT" }
            layout(folder(50, "Zebra", 1, 1), Item(title = "Other", customTitle = true, target = Launchable.App(android.content.ComponentName(other, "x")), container = 50)); wait("before", 0)
            if (android.os.Build.VERSION.SDK_INT >= 33) sh("pm grant $other android.permission.POST_NOTIFICATIONS")
            sh("am broadcast -n $other/app.miralauncher.TestNotifier --ei count 2"); wait("two", 2)
            // Before Android 10, the shell may not pause any app.
            if (android.os.Build.VERSION.SDK_INT >= 29) { sh("pm suspend $other"); assertTrue("Android pauses it$said", said.endsWith("state: true")); wait("paused", 0); sh("pm unsuspend $other"); wait("going on", 2) }
            onMain { BadgeService.instance!!.run { activeNotifications.filter { it.packageName == other }.forEach { cancelNotification(it.key) } } }; wait("gone", 0)
        } finally { sh("pm unsuspend $other"); sh("cmd notification disallow_listener $me"); layout() }
    }

    @Test fun searchFindsFolders() {
        layout(Item(type = ItemType.SEARCH_BAR, w = 4f), folder(50, "Zebra", 0, 2), icon("One", 0, 0, 50), icon("Two", 0, 0, 50)) // the bar gets the first free id
        tap(By.text(text(R.string.search)))
        on(By.clazz("android.widget.EditText")) { it.text = "zeb" }
        tap("Zebra"); see("Two")
    }

    @Test fun removedIconsCanComeBack() {
        layout(icon("Aa", 1, 2))
        on(By.desc("Aa")) { it.longClick() }
        tap(By.text(text(R.string.remove))); gone("Aa")
        tap(By.text(text(R.string.undo))); see("Aa")
        assertEquals(1f to 2f, app.store.items.single().let { it.x to it.y })
    }

    @Test fun drawerTabsHaveAMenu() {
        onMain { app.prefs[P.drawerWidgets] = true; app.changed() }
        device.swipe(w / 2, h * 7 / 10, w / 2, h * 3 / 10, 15)
        on(By.text(text(R.string.menu_widgets))) { it.longClick() }
        see(By.text(text(R.string.drawer_settings)))
    }

    @Test fun hiddenAppsCanBeSearchedFor() {
        val settings = onMain { app.apps.all.first { it.label == "Settings" } }
        try {
            onMain { app.store.setHidden(settings.key, true) }
            layout(Item(type = ItemType.SEARCH_BAR, w = 4f))
            tap(By.text(text(R.string.search))); on(By.clazz("android.widget.EditText")) { it.text = "sett" }; see("Settings")
            onMain { app.prefs[P.searchHidden] = false }
            on(By.clazz("android.widget.EditText")) { it.text = "settin" }; gone("Settings")
        } finally { onMain { app.store.setHidden(settings.key, false) } }
    }

    @Test fun searchConvertsUnits() {
        layout(Item(type = ItemType.SEARCH_BAR, w = 4f))
        tap(By.text(text(R.string.search)))
        on(By.clazz("android.widget.EditText")) { it.text = "5 ft to cm" }
        see(By.textContains("152.4 cm"))
    }

    @Test fun homeScreenDrawsWithItsNewOptions() {
        onMain { app.prefs[P.statusBarClear] = false; app.prefs[P.navBarClear] = false; app.prefs[P.edgeShadow] = true; app.prefs[P.indicator] = "CIRCLE" }
        layout(icon("Aa", 1, 2)); see("Aa"); screen()
    }

    /** Android 10 only has its own settings turn it on and off, so that is where this goes then, as anybody would. */
    private fun darkMode(on: Boolean) {
        val to = if (on) "yes" else "no"; if (to in device.executeShellCommand("cmd uimode night $to")) return
        device.executeShellCommand("am start -W -a android.settings.DISPLAY_SETTINGS"); val name = "Dark theme"
        assertTrue("its settings\n${screen()}", device.wait(Until.hasObject(By.pkg("com.android.settings").depth(0)), LONG))
        // Where everything fits on the screen there is nothing to scroll.
        if (!device.wait(Until.hasObject(By.text(name)), 3_000)) androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().scrollable(true)).scrollTextIntoView(name)
        see(By.text(name)).click(); val end = System.currentTimeMillis() + LONG
        // It explains itself the first time.
        device.wait(Until.findObject(By.res("android:id/button1")), 2_000)?.click()
        while (to !in device.executeShellCommand("cmd uimode night")) { assertTrue("dark mode: $on\n${screen()}", System.currentTimeMillis() < end); Thread.sleep(200) }
        device.pressBack(); assertTrue("back again\n${screen()}", device.wait(Until.hasObject(By.pkg(ins.targetContext.packageName).depth(0)), LONG))
    }

    /** Open settings go along when the phone goes from dark to light, and not only when they are opened. */
    @Test fun settingsFollowThePhonesDarkMode() {
        assumeTrue("the phone has a dark mode of its own", Support.systemNight)
        try {
            darkMode(false)
            ActivityScenario.launch(SettingsScreen::class.java).use {
                for (dark in listOf(false, true, false)) {
                    darkMode(dark); val end = System.currentTimeMillis() + LONG
                    // Next to the edge, halfway down, there is nothing but the page.
                    while (ins.uiAutomation.takeScreenshot()!!.copy(android.graphics.Bitmap.Config.ARGB_8888, false).getPixel(2, h / 2).let { c -> ColorUtils.calculateLuminance(c) < .4 } != dark) {
                        assertTrue("dark: $dark\n${screen()}", System.currentTimeMillis() < end); Thread.sleep(200)
                    }
                }
            }
        } finally { darkMode(false) }
    }

    @Test fun everySettingsPageOpens() {
        for (tab in 0..6) ActivityScenario.launch<app.miralauncher.settings.IconStudio>(app.miralauncher.settings.IconStudio.intent(ins.targetContext, tab)).use { s ->
            repeat(2) { device.swipe(w / 2, h * 9 / 10, w / 2, h * 7 / 10, 8) }; assertEquals("icon studio, tab $tab", Lifecycle.State.RESUMED, s.state)
        }
        for (page in Page.TITLES.keys - Page.APART) {
            val i = Intent(ins.targetContext, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, page)
            ActivityScenario.launch<SettingsScreen>(i).use { s ->
                repeat(3) { device.swipe(w / 2, h * 8 / 10, w / 2, h * 2 / 10, 8) }
                assertEquals(page, Lifecycle.State.RESUMED, s.state)
            }
        }
    }

    private companion object { const val LONG = 15_000L }
}
