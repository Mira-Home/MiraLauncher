package app.miralauncher

import android.content.ComponentName
import android.content.Intent
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.backup.Themes
import app.miralauncher.model.Box
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.settings.GroupsActivity
import app.miralauncher.settings.IconStudio
import app.miralauncher.settings.ImportActivity
import app.miralauncher.settings.Hole
import app.miralauncher.settings.Page
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.settings.SetupActivity
import app.miralauncher.ui.CellLayout
import app.miralauncher.ui.GestureLayer
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.ResizeFrame
import app.miralauncher.ui.WidgetList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs

/** Every screen of Mira by name, for tests that look at all of them: opens it with something on it and hands over its window. */
object Screens {
    /** Fills every place of the dock and the first row, and gives the folder more than one page. */
    var crowded = false
    /** What the bars of Android and a camera take from each side, in pixels. */
    var bars = Insets.NONE

    private fun home(f: (LauncherActivity) -> Unit): ((View) -> Unit) -> Unit = { look ->
        TestPhone.launcher { a ->
            val app = TestPhone.app; app.store.items.toList().forEach(app.store::delete)
            app.store.save(icon("Mail", 0f, 3f)); app.store.save(icon("Maps", 3f, 2f))
            val f = Item(id = 900, type = ItemType.FOLDER, title = "Games", customTitle = true, x = 1f, y = 1f, container = Box.DESKTOP); app.store.save(f)
            for (i in 0..4) app.store.save(icon("App $i", 0f, 0f).copy(container = 900, rank = i))
            if (crowded) {
                for (i in 0 until app.prefs[P.dockCols]) app.store.save(icon("Dock $i", i.toFloat(), 0f).copy(container = Box.DOCK))
                for (i in 0 until app.prefs[P.desktopCols]) app.store.save(icon("Row $i", i.toFloat(), 0f)); for (i in 5..29) app.store.save(icon("App $i", 0f, 0f).copy(container = 900, rank = i))
            }
            bars(a); app.changed(); settle(); f(a); settle(); look(a.window.decorView)
        }
    }
    private fun icon(name: String, x: Float, y: Float) = Item(title = name, customTitle = true, target = Launchable.App(ComponentName("t.a", "t.a.Main"), -1), x = x, y = y)
    private fun studio(tab: Int): ((View) -> Unit) -> Unit = { look -> ActivityScenario.launch<IconStudio>(IconStudio.intent(TestPhone.app, tab)).use { s -> s.onActivity { settle(); look(it.window.decorView) } } }
    private fun window(c: Class<out android.app.Activity>, page: String? = null): ((View) -> Unit) -> Unit = { look ->
        ActivityScenario.launch<android.app.Activity>(Intent(TestPhone.app, c).putExtra(SettingsScreen.EXTRA_PAGE, page)).use { s -> s.onActivity { settle(); whole(it.window.decorView); look(it.window.decorView) } }
    }
    /** The two screens that show one phone after the other. Their pictures are made while one looks. */
    private fun picks(walls: Boolean): ((View) -> Unit) -> Unit = { look ->
        ActivityScenario.launch<android.app.Activity>(app.miralauncher.settings.PickActivity.intent(TestPhone.app, walls)).use { s -> repeat(20) { s.onActivity { settle() }; Thread.sleep(20) }; s.onActivity { look(it.window.decorView) } }
    }
    /** The page of one of Mira's own themes. It starts anew for the colours of the theme. */
    private fun theme(id: String): ((View) -> Unit) -> Unit = { look ->
        val at = Themes(TestPhone.app).ready().indexOfFirst { it.id == id }
        ActivityScenario.launch<ImportActivity>(Intent(TestPhone.app, ImportActivity::class.java).putExtra(ImportActivity.EXTRA_READY, "$at")).use { s -> repeat(3) { s.onActivity { settle() } }; s.onActivity { look(it.window.decorView) } }
    }
    /** One page looks through all icons before it says what it found, and that is a part of it. */
    private fun whole(v: View) { val end = System.currentTimeMillis() + 10_000; while (v.findViewById<android.widget.TextView>(R.id.fill_time)?.text?.isEmpty() == true && System.currentTimeMillis() < end) { Thread.sleep(20); settle() } }
    private val cardWidgets: ((View) -> Unit) -> Unit = { look ->
        val (one, two) = TestPhone.app.apps.all.map { it.component.packageName }.distinct().let { it.first() to it.last() }
        TestPhone.widget(one, "Clock", 40); TestPhone.widget(one, "A month at a glance, with all that is planned", 200); TestPhone.widget(two, "News", 110)
        ActivityScenario.launch<PickerActivity>(Intent(TestPhone.app, PickerActivity::class.java).putExtra(PickerActivity.EXTRA_MODE, PickerActivity.WIDGET).putExtra(PickerActivity.EXTRA_NOW, "$one/$one.Clock"))
            .use { s -> s.onActivity { drawn(); look(it.window.decorView) } }
    }
    /** Pictures of widgets are read in the background, one after another. */
    private fun drawn() { settle(); WidgetList.loader.submit { }.get(); settle() }
    private fun LauncherActivity.hold(name: String) = shown().filterIsInstance<IconView>().first { it.label == name }.performLongClick()

    fun bars(a: LauncherActivity) { if (bars != Insets.NONE) ViewCompat.dispatchApplyWindowInsets(a.root, WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.systemBars(), bars).build()) }

    val all =     mapOf(
        "home" to home {}, "drawer" to home { it.openDrawer() }, "search" to home { it.openSearch("a") }, "empty search" to home { it.openSearch() }, "widgets" to home { it.openWidgets(); drawn() }, "page previews" to home { it.openPreviews() },
        "editor" to home { a -> a.shown().filterIsInstance<GestureLayer>().first().onLongPress!!() }, "menu at the edge" to home { it.hold("Mail") }, "menu" to home { it.hold("Maps") }, "folder" to home { a -> a.openFolder(TestPhone.app.store.items.first { it.id == 900L }, a.shown().filterIsInstance<IconView>().first { it.label == "Games" }) },
        "widgets of a card" to cardWidgets, "setup" to window(SetupActivity::class.java), "groups" to window(GroupsActivity::class.java), "settings" to window(SettingsScreen::class.java),
        "theme, light and dark" to theme("mira.glass"), "theme with variants" to theme("mira.neon"),
    ) + mapOf("choosing a theme" to picks(false), "choosing a wallpaper" to picks(true)) + (Page.TITLES.keys - Page.APART).associate { "settings $it" to window(SettingsScreen::class.java, it) } + (0..6).associate { "icon studio $it" to studio(it) }
}
