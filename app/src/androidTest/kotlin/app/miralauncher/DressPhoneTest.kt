package app.miralauncher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ListView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.miralauncher.backup.Choice
import app.miralauncher.backup.Themes
import app.miralauncher.backup.Wallpapers
import app.miralauncher.model.*
import app.miralauncher.settings.Paper
import app.miralauncher.ui.Dress
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Look
import app.miralauncher.ui.Wall
import app.miralauncher.ui.Widgets
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import app.miralauncher.test.R as T

/** The widget of another app. What it shows comes from the test itself. */
class TestWidget : AppWidgetProvider()
/** Its settings, which are empty. */
class TestSettings : android.app.Activity() { override fun onCreate(s: android.os.Bundle?) { super.onCreate(s); setResult(RESULT_OK) } }

/** Widgets as Android really delivers them, from other apps, and what Mira makes of them. */
@RunWith(AndroidJUnit4::class)
class DressPhoneTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val device = UiDevice.getInstance(ins); private val app = App.of(ins.targetContext)
    private val dir = java.io.File(app.filesDir, "pictures").apply { mkdirs() }
    private val manager = AppWidgetManager.getInstance(app); private val host = AppWidgetHost(app, Widgets.HOST_ID); private val ids = ArrayList<Int>()
    private fun <T> onMain(f: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }

    @Before fun start() {
        device.wakeUp(); device.executeShellCommand("wm dismiss-keyguard"); device.executeShellCommand("cmd package set-home-activity ${app.packageName}/.ui.LauncherActivity"); device.executeShellCommand("appwidget grantbind --package ${app.packageName} --user 0")
        onMain { app.prefs.sp.edit().clear().commit(); app.prefs[P.onboarded] = true; app.prefs[P.feed] = ""; app.prefs[P.desktopRows] = 8; app.prefs[P.desktopCols] = 4; app.store.items.toList().forEach(app.store::delete); app.changed() }
        device.pressHome(); assertTrue(device.wait(Until.hasObject(By.pkg("app.miralauncher").depth(0)), 30_000)); device.waitForIdle()
    }
    @After fun end() {
        onMain { Themes(app).undo(); app.store.items.toList().forEach(app.store::delete); app.changed() }; ids.forEach(host::deleteAppWidgetId); device.executeShellCommand("appwidget revokebind --package ${app.packageName} --user 0")
    }

    private fun screen(name: String) = ins.uiAutomation.takeScreenshot()!!.copy(Bitmap.Config.ARGB_8888, false).let { b -> java.io.File(dir, "dress-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; Unit }
    /** Android 8 to 10 fail any look at Mira while it has a number without a widget, so all of this goes in one. */
    private fun put(p: AppWidgetProviderInfo, y: Int, h: Int): Int = onMain {
        val id = host.allocateAppWidgetId(); ids += id; assertTrue("${p.provider}", manager.bindAppWidgetIdIfAllowed(id, p.profile, p.provider, null))
        app.store.save(Item(type = ItemType.WIDGET, x = 0f, y = y.toFloat(), w = 4f, h = h.toFloat(), widgetId = id, provider = p.provider)); app.changed(); id
    }
    private fun use(id: String, widgets: Boolean = true) { onMain { val t = Themes(app); t.use(Choice(t.ready().first { it.id == "mira.$id" }, mine = if (widgets) emptyList() else listOf(P.widgetStyle))) }; device.pressHome(); device.waitForIdle(); Thread.sleep(1500) }
    private fun home() = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<LauncherActivity>().first()
    private fun View.all(): Sequence<View> = sequenceOf(this) + if (this is ViewGroup) (0 until childCount).asSequence().flatMap { getChildAt(it).all() } else emptySequence()
    private fun widget(id: Int) = home().root.all().filterIsInstance<AppWidgetHostView>().first { it.appWidgetId == id }

    @Test fun whatAnAppShowsGoesWithTheTheme() {
        val me = ins.context.packageName; val p = manager.installedProviders.first { it.provider == ComponentName(me, TestWidget::class.java.name) }
        val new = put(p, 0, 4); val old = put(p, 4, 3); val plain = put(p, 7, 1); fun sky() = widget(plain).findViewById<ImageView>(T.id.test_sky)
        fun show(title: String) = onMain {
            manager.updateAppWidget(new, RemoteViews(me, T.layout.test_widget).apply {
                setTextViewText(T.id.test_title, title); setTextColor(T.id.test_title, Color.BLACK)
                if (Build.VERSION.SDK_INT >= 31) setRemoteAdapter(T.id.test_list, RemoteViews.RemoteCollectionItems.Builder().apply { for (i in 1L..3) addItem(i, RemoteViews(me, T.layout.test_line).apply { setTextViewText(T.id.test_line, "Line $i") }) }.build())
            }); manager.updateAppWidget(old, RemoteViews(me, T.layout.test_widget_old).apply { setTextViewText(T.id.test_title, title) })
            manager.updateAppWidget(plain, RemoteViews(me, T.layout.test_widget_plain).apply { setTextViewText(T.id.test_title, title) })
        }
        show("As it was"); use("mira", widgets = false); screen("own")
        onMain { widget(new).findViewById<TextView>(T.id.test_title).let { assertEquals("As it was", "${it.text}"); assertEquals("nobody asked", Color.BLACK, it.currentTextColor) } }

        for (theme in listOf("mira", "chalk", "glass")) {
            if (theme == "glass") onMain { Paper.hang(app, Wallpapers.forScreen(app, "GLASS")) }
            use(theme); show(theme); device.waitForIdle(); Thread.sleep(1500); screen("test-$theme")
            // Right on the wallpaper, whatever that is: with Chalk it is not the one that the theme was made for.
            onMain { val h = home(); val l = Look(h, app.prefs); Wall.main(h)?.let { w -> for (c in listOf(widget(plain).findViewById<TextView>(T.id.test_title).currentTextColor, l.desktop(h).color, l.dots)) ColorUtils.calculateContrast(c or Color.BLACK, w or Color.BLACK).let { r -> assertTrue("$theme: ${Integer.toHexString(c)} on ${Integer.toHexString(w)} is $r", r >= 1.8) } } }
            onMain {
                val on = Look(app, app.prefs).run { seen(thick(folder)) }; fun reads(c: Int) = ColorUtils.calculateContrast(ColorUtils.compositeColors(c, on or Color.BLACK), on or Color.BLACK)
                for (id in listOf(new, old)) { val v = widget(id); v.findViewById<TextView>(T.id.test_title).let { t -> assertEquals(theme, "${t.text}"); assertTrue("$theme, $id: ${Integer.toHexString(t.currentTextColor)} on ${Integer.toHexString(on)}", reads(t.currentTextColor) >= 4.5) } }
                val v = widget(new); assertEquals("a coloured button stays", Color.WHITE, v.findViewById<TextView>(T.id.test_button).currentTextColor); assertNotNull(v.findViewById<ImageView>(T.id.test_sign).imageTintList); assertTrue(reads(v.findViewById<TextView>(T.id.test_clock).currentTextColor) >= 3)
                if (Build.VERSION.SDK_INT >= 31) v.findViewById<ListView>(T.id.test_list).let { l -> assertTrue("a list has its lines", l.childCount > 0); l.all().filterIsInstance<TextView>().forEach { assertTrue("$theme: ${it.text}", reads(it.currentTextColor) >= 4.5) } }
            }
        }
        // A drawing of the weather is made of glass, as the icons are, and nothing is put behind a widget that had nothing there.
        onMain { assertTrue(sky().drawable is Dress.Piece); assertTrue(widget(plain).all().all { it.background == null }); app.store.items.first { it.widgetId == plain }.let { it.look = Dress.GLASS_COLOR; app.store.save(it) }; app.changed() }
        device.waitForIdle(); Thread.sleep(1500); screen("test-glass-color"); onMain { assertTrue(sky().drawable is Dress.Piece) }
        // What the app changes later is restyled as well, without anything else going on.
        onMain { manager.partiallyUpdateAppWidget(new, RemoteViews(me, T.layout.test_widget).apply { setTextColor(T.id.test_title, Color.BLACK); setTextViewText(T.id.test_title, "Later") }) }
        var ink = 0; for (i in 0..20) { Thread.sleep(300); onMain { widget(new).findViewById<TextView>(T.id.test_title).let { ink = if ("${it.text}" == "Later") it.currentTextColor else 0 } }; if (ink != 0 && ink != Color.BLACK) break }
        assertTrue(Integer.toHexString(ink), ink != 0 && ink != Color.BLACK)
    }

    /** An app can say that the settings of its widget may be opened again. Then they are in the widget's menu, and the widget is still there afterwards. */
    @Test fun theSettingsOfAWidget() {
        val me = ins.context.packageName; val id = put(manager.installedProviders.first { it.provider == ComponentName(me, TestWidget::class.java.name) }, 0, 4); device.waitForIdle(); Thread.sleep(1500)
        val at = IntArray(2); val v = onMain { widget(id).also { it.getLocationOnScreen(at) } }; device.swipe(at[0] + v.width / 2, at[1] + v.height / 2, at[0] + v.width / 2, at[1] + v.height / 2, 200)
        val name = By.pkg(app.packageName).text(app.str(R.string.menu_widget_style)); assertTrue("it has no menu", device.wait(Until.hasObject(name), 10_000)); Thread.sleep(500); screen("menu-settings")
        val row = device.findObject(By.pkg(app.packageName).text(app.str(R.string.settings))); if (Build.VERSION.SDK_INT < 28) { assertNull("nobody can know before Android 9", row); device.pressBack(); return }
        assertNotNull("not in the menu", row); row.click(); assertTrue("they do not open", device.wait(Until.hasObject(By.pkg(me).depth(0)), 15_000))
        device.pressBack(); assertTrue(device.wait(Until.hasObject(By.pkg(app.packageName).depth(0)), 15_000)); device.waitForIdle(); onMain { assertEquals(id, app.store.items.single { it.type == ItemType.WIDGET }.widgetId); widget(id); Unit }
    }

    /** The settings that come first when a widget is connected. */
    @Test fun aWidgetAsksWhatItIsToShow() {
        val me = ins.context.packageName; val w = Item(type = ItemType.WIDGET, x = 0f, y = 0f, w = 4f, h = 4f, widgetId = -1, provider = ComponentName(me, TestWidget::class.java.name)); onMain { app.store.save(w); app.changed() }; device.waitForIdle()
        val name = app.str(R.string.tap_to_connect, "").trim(); Thread.sleep(1500)
        val (x, y) = onMain { val v = home().root.all().filterIsInstance<android.widget.TextView>().first { name in it.text }; val at = IntArray(2).also(v::getLocationOnScreen); at[0] + v.width / 2 to at[1] + v.height / 2 }; device.click(x, y)
        // Until it is connected, it is a number without a widget.
        Thread.sleep(2000)
        assertTrue("it does not ask", device.wait(Until.hasObject(By.pkg(me).depth(0)), 15_000)); device.pressBack(); assertTrue(device.wait(Until.hasObject(By.pkg(app.packageName).depth(0)), 15_000)); device.waitForIdle()
        val id = onMain { app.store.items.single { it.type == ItemType.WIDGET }.widgetId.also { ids += it } }; assertTrue("it is not connected", id >= 0); onMain { widget(id); Unit }
    }

    /** Pictures of the widgets that this device comes with, for people to look at. */
    @Test fun theWidgetsOfThisDevice() {
        val error = android.content.res.Resources.getSystem().run { @Suppress("DiscouragedApi") getString(getIdentifier("gadget_host_error_inflating", "string", "android")) }
        val all = manager.installedProviders.filter { it.configure == null && it.provider.packageName != ins.context.packageName }.distinctBy { it.provider.packageName }.take(4); all.forEachIndexed { i, p -> put(p, i * 2, 2) }
        for ((name, widgets) in listOf("mira" to false, "mira" to true, "chalk" to true, "glass" to true)) {
            onMain { Paper.hang(app, Wallpapers.forScreen(app, name.uppercase())) }; use(name, widgets); Thread.sleep(1500); screen("device-$name" + if (widgets) "" else "-own"); assertFalse(name, device.hasObject(By.text(error)))
        }
    }
}
