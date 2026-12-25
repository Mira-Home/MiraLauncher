package app.miralauncher

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import app.miralauncher.model.*
import app.miralauncher.settings.SettingsActivity
import java.io.File

/** Takes pictures of the main screens, kept with each GitHub run, so a person can compare Android versions. */
@RunWith(AndroidJUnit4::class)
class PicturesTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(ins)
    private val ctx = ins.targetContext
    private val app = App.of(ctx)
    private val dir = File(ctx.filesDir, "pictures").apply { mkdirs() }

    private fun take(name: String) { device.waitForIdle(); Thread.sleep(800); device.takeScreenshot(File(dir, "$name.png")) }
    private fun setUp(night: String) = ins.runOnMainSync {
        val s = app.store; val p = app.prefs; p.sp.edit().clear().commit() // other tests import settings
        p[P.onboarded] = true; p[P.nightMode] = night; p[P.orientation] = "SENSOR"
        s.items.toList().forEach(s::delete)
        val apps = app.apps.all.take(8)
        s.save(Item(type = ItemType.SEARCH_BAR, w = p[P.desktopCols].toFloat()))
        s.save(Item(id = 50, type = ItemType.FOLDER, title = "Folder", x = 1f, y = 2f))
        s.save(Item(id = 51, type = ItemType.FOLDER, title = "Inside", container = 50, rank = 9))
        apps.forEachIndexed { i, a -> s.save(Item(target = a.target, title = a.label, container = if (i < 4) Box.DOCK else if (i < 6) 50 else 51, x = (i % 4).toFloat(), rank = i)) }
        app.changed()
    }

    @After fun end() { device.setOrientationNatural(); device.unfreezeRotation(); setUp("OFF"); ins.runOnMainSync { app.prefs[P.orientation] = "NOSENSOR" } }

    /** The edge of glass gets brighter and darker along the way, but slowly. Only a real graphics chip shows whether a dot of it is wrong. */
    @Test fun theEdgeOfGlassIsWhole() {
        device.wakeUp(); device.executeShellCommand("wm dismiss-keyguard"); device.executeShellCommand("cmd package set-home-activity ${ctx.packageName}/.ui.LauncherActivity")
        // One plain colour behind it, as it can be seen through.
        android.app.WallpaperManager.getInstance(ctx).setBitmap(android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF10A83C.toInt()) })
        setUp("ALWAYS"); ins.runOnMainSync { app.prefs[P.glass] = true; app.changed() }; device.pressHome()
        try {
            val r = device.wait(Until.findObject(By.desc(ctx.getString(R.string.search))), 15_000).visibleBounds; device.waitForIdle(); Thread.sleep(1500)
            val b = ins.uiAutomation.takeScreenshot()!!.copy(android.graphics.Bitmap.Config.ARGB_8888, false); val h = r.height()
            fun light(x: Int, y: Int) = b.getPixel(x, y).let { (android.graphics.Color.red(it) + android.graphics.Color.green(it) + android.graphics.Color.blue(it)) / 3 }
            val rows = (r.top..r.top + h / 8) + (r.bottom - h / 8 until r.bottom); val across = r.left + h until r.right - h
            assertTrue("there is an edge at $r", across.any { x -> (r.top - h / 8..r.top + h / 8).any { y -> kotlin.math.abs(light(x, y) - light(x, y + 1)) > 30 } })
            assertEquals(emptyList<String>(), rows.flatMap { y -> across.filter { x -> kotlin.math.abs(light(x, y) - light(x + 1, y)) > 40 }.map { x -> "$x, $y: ${light(x, y)}, ${light(x + 1, y)}" } })
        } finally { ins.runOnMainSync { app.prefs[P.glass] = false; app.changed() } }
    }

    @Test fun pictures() {
        device.wakeUp(); device.executeShellCommand("wm dismiss-keyguard")
        device.executeShellCommand("cmd package set-home-activity ${ctx.packageName}/.ui.LauncherActivity")
        for (night in listOf("OFF", "ALWAYS")) {
            val n = if (night == "OFF") "light" else "dark"
            setUp(night); device.pressHome(); device.wait(Until.hasObject(By.desc("Folder")), 15_000)
            take("$n-1-home")
            device.findObject(By.desc("Folder"))?.click(); take("$n-2-folder"); device.pressBack()
            device.wait(Until.findObject(By.desc("Folder")), 5_000)?.longClick(); take("$n-2-folder-menu"); device.pressBack()
            val w = device.displayWidth; val h = device.displayHeight
            device.swipe(w / 2, h * 7 / 10, w / 2, h * 3 / 10, 15); take("$n-3-drawer"); device.pressHome()
            device.waitForIdle(); device.swipe(w / 2, h * 6 / 10, w / 2, h * 6 / 10, 200)
            val widgets = device.wait(Until.findObject(By.text(ctx.getString(R.string.menu_widgets))), 5_000); take("$n-6-editor"); widgets?.click(); take("$n-4-widgets")
            device.findObjects(By.textContains("widget")).drop(2).firstOrNull()?.click(); take("$n-5-widget-previews"); device.pressHome()
        }
        ins.runOnMainSync { app.prefs[P.glass] = true; app.changed() }
        device.wait(Until.findObject(By.desc("Folder")), 5_000)?.longClick(); take("glass-folder-menu"); device.pressBack()
        device.wait(Until.findObject(By.desc("Folder")), 5_000)?.click(); take("glass-folder"); device.pressBack()
        ins.runOnMainSync { app.prefs[P.glass] = false; app.changed() }
        device.setOrientationLeft(); take("landscape-home"); device.setOrientationNatural()
        ctx.startActivity(Intent(ctx, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); take("settings")
        ctx.startActivity(Intent(ctx, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, "drawer").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); take("settings-drawer"); device.pressHome()
        // The menu of a real app, held in the drawer.
        val w = device.displayWidth; val h = device.displayHeight
        device.swipe(w / 2, h * 7 / 10, w / 2, h * 3 / 10, 15)
        device.wait(Until.findObject(By.desc("Settings")), 5_000)?.longClick(); take("icon-menu"); device.pressHome()
    }
}
