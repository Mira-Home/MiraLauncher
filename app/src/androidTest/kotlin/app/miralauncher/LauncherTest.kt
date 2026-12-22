package app.miralauncher

import android.content.Intent
import android.graphics.Point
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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import app.miralauncher.model.*
import app.miralauncher.settings.Page
import app.miralauncher.settings.SettingsActivity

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
    /** Finds and uses a view. If the home screen redraws in between, the view is a new one: look again. Nothing else is retried. */
    private fun <T> on(s: BySelector, use: (UiObject2) -> T): T {
        repeat(4) { try { return use(see(s)) } catch (_: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(300) } }
        return use(see(s))
    }
    private fun tap(s: BySelector) = on(s) { it.click() }
    private fun tap(name: String) = tap(By.desc(name))
    private fun centre(name: String): Point = on(By.desc(name)) { it.visibleCenter }
    private fun see(name: String) = see(By.desc(name))
    private fun gone(name: String) = assertTrue("$name is still on screen", device.wait(Until.gone(By.desc(name)), LONG))
    private fun text(id: Int) = ins.targetContext.getString(id)

    private fun drag(from: Point, to: Point) {
        device.drag(from.x, from.y, to.x, to.y, 60)
        device.waitForIdle(); Thread.sleep(700)
    }

    @Test fun drawerOpensAndCloses() {
        device.swipe(w / 2, h * 7 / 10, w / 2, h * 3 / 10, 15)
        see(By.text(text(R.string.search_apps)))
        see("Settings")
        device.swipe(w / 2, h * 4 / 10, w / 2, h * 8 / 10, 15)
        assertTrue("drawer did not close", device.wait(Until.gone(By.text(text(R.string.search_apps))), LONG))
    }

    @Test fun drawerHasATabForWidgets() {
        onMain { app.prefs[P.drawerWidgets] = true; app.changed() }
        device.swipe(w / 2, h * 7 / 10, w / 2, h * 3 / 10, 15)
        tap(By.text(text(R.string.menu_widgets)))
        see(By.textContains("${app.prefs[P.desktopCols]} × 1")) // the search bar, as wide as the grid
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
        assertTrue("in a folder", a.container > 0); assertEquals(a.container, b.container)
    }

    @Test fun pagesTurn() {
        layout(icon("First", 0, 1), icon("Second", 0, 1, screen = 1))
        see("First"); device.swipe(w * 9 / 10, h * 6 / 10, w / 10, h * 6 / 10, 12); see("Second")
        device.swipe(w / 10, h * 6 / 10, w * 9 / 10, h * 6 / 10, 12); see("First")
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

    @Test fun everySettingsPageOpens() {
        for (page in Page.TITLES.keys) {
            val i = Intent(ins.targetContext, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, page)
            ActivityScenario.launch<SettingsActivity>(i).use { s ->
                repeat(3) { device.swipe(w / 2, h * 8 / 10, w / 2, h * 2 / 10, 8) }
                assertEquals(page, Lifecycle.State.RESUMED, s.state)
            }
        }
    }

    private companion object { const val LONG = 15_000L }
}
