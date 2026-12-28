package app.miralauncher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import app.miralauncher.settings.SettingsScreen
import org.robolectric.RobolectricTestRunner
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.P
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.WidgetView
import app.miralauncher.ui.widgetFrame
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAppWidgetHost

@RunWith(RobolectricTestRunner::class)
class WidgetTest {
    /** Why widgets are not built with the activity: it swaps in image views that widgets may not control. */
    @Test fun widgetsNeedAndroidsOwnViews() {
        ActivityScenario.launch(SettingsScreen::class.java).use { s ->
            s.onActivity { a ->
                fun build(c: Context) = RemoteViews("android", android.R.layout.activity_list_item).apply { setImageViewResource(android.R.id.icon, android.R.drawable.ic_menu_add) }.apply(c, FrameLayout(c))
                assertThrows(RuntimeException::class.java) { build(a) }
                assertEquals(ImageView::class.java, build(a.applicationContext).findViewById<ImageView>(android.R.id.icon).javaClass)
            }
        }
    }

    /** Android delivers what widgets changed meanwhile in one parcel, which can be too large. */
    @Implements(AppWidgetHost::class)
    class Overflowing : ShadowAppWidgetHost() {
        @Implementation public override fun startListening() { if (full) throw RuntimeException("system server dead?", android.os.TransactionTooLargeException()) }
        companion object { var full = false }
    }

    /** The app that a widget comes from looks at the context it is shown in to find out whether to be dark. */
    private fun darkWidget(mode: String): Boolean {
        val app = App.of(ApplicationProvider.getApplicationContext()); app.prefs[P.onboarded] = true; app.prefs[P.nightMode] = mode
        val info = AppWidgetProviderInfo().apply { provider = ComponentName("a.b", "a.b.Clock") }; var dark = false
        shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(7, info); app.store.items.toList().forEach(app.store::delete)
        app.store.save(Item(type = ItemType.WIDGET, provider = info.provider, widgetId = 7, w = 2f, h = 2f))
        TestPhone.launcher { a ->
            val c = a.window.decorView.let { v -> TestPhone.run { v.all() } }.filterIsInstance<WidgetView>().single().context; dark = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            assertEquals("nothing else changes", app.resources.configuration.run { listOf(orientation, densityDpi, locales, fontScale) }, c.resources.configuration.run { listOf(orientation, densityDpi, locales, fontScale) }); assertEquals(app.packageName, c.packageName)
        }
        return dark
    }
    @Config(qualifiers = "notnight") @Test fun widgetsAreDarkWhenMiraIs() = assertEquals(listOf(true, false, false), listOf("ALWAYS", "OFF", "SYSTEM").map(::darkWidget))
    @Config(qualifiers = "night") @Test fun widgetsAreDarkWhenThePhoneIs() = assertEquals(listOf(true, true, false), listOf("ALWAYS", "SYSTEM", "OFF").map(::darkWidget))

    @Config(shadows = [Overflowing::class])
    @Test fun widgetsAreFetchedAnewWhenTheirChangesWereLost() {
        val app = App.of(ApplicationProvider.getApplicationContext()); app.prefs[P.onboarded] = true
        val info = AppWidgetProviderInfo().apply { provider = ComponentName("a.b", "a.b.Clock") }
        shadowOf(AppWidgetManager.getInstance(app)).addBoundWidget(7, info)
        app.store.save(Item(type = ItemType.WIDGET, provider = info.provider, widgetId = 7, w = 2f, h = 2f))
        fun View.widget(): AppWidgetHostView? = this as? AppWidgetHostView ?: (this as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { g.getChildAt(it).widget() } }
        try {
            ActivityScenario.launch(LauncherActivity::class.java).use { s ->
                var before: View? = null
                fun awayAndBack(check: (View) -> Unit) { s.moveToState(Lifecycle.State.CREATED); s.moveToState(Lifecycle.State.RESUMED); s.onActivity { check(it.window.decorView.widget()!!) } }
                s.onActivity { before = it.window.decorView.widget() }
                assertNotNull(before); awayAndBack { assertSame(before, it) }
                Overflowing.full = true; awayAndBack { assertNotSame(before, it) }
            }
        } finally { Overflowing.full = false }
    }

    /** An app can be there without the widget, as after an import from another phone, or when it no longer has it. */
    @Test fun aMissingWidgetHasTheNameOfItsApp() {
        TestPhone.install("t.radio" to "Radio"); val app = TestPhone.app; shadowOf(app.packageManager).getInternalMutablePackageInfo("t.radio").applicationInfo!!.nonLocalizedLabel = "Radio"; app.prefs[P.onboarded] = true
        app.store.save(Item(type = ItemType.WIDGET, provider = ComponentName("t.radio", "t.radio.Gone"), w = 2f, h = 2f)); app.store.save(Item(type = ItemType.WIDGET, provider = ComponentName("t.other", "t.other.Gone"), y = 2f, w = 2f, h = 2f))
        TestPhone.launcher { a ->
            val said = a.window.decorView.all().filterIsInstance<android.widget.TextView>().map { it.text.toString() }
            for (n in listOf("Radio", "t.other")) assertTrue("$n: $said", app.getString(R.string.widget_missing, n) in said)
        }
    }

    /** Android 12 looks for the size of a widget's outermost view in the launcher. Only the widget's app knows it, so the widget became an error message. */
    @Config(minSdk = 31)
    @Test fun aWidgetsSizesAreLookedUpInItsApp() {
        val app = ApplicationProvider.getApplicationContext<Context>(); val sizes = android.content.res.Resources.getSystem()
        // Android 12L to 15 look for where the app's file is, which every phone knows of every app.
        org.robolectric.util.ReflectionHelpers.setField(app.applicationInfo, "scanSourceDir", "/data/app/mira")
        // To this launcher, the resources of Mira are those of another app.
        val launcher = object : android.content.ContextWrapper(app) {
            override fun getPackageName() = "a.launcher"; override fun getApplicationContext() = this
            override fun getResources() = sizes; override fun getTheme() = sizes.newTheme(); override fun getAssets() = sizes.assets
        }
        val info = AppWidgetProviderInfo().apply { provider = ComponentName(app, "Widget"); org.robolectric.util.ReflectionHelpers.setField(this, "providerInfo", android.content.pm.ActivityInfo().apply { packageName = app.packageName; applicationInfo = app.applicationInfo }) }
        val views = RemoteViews(app.packageName, androidx.core.R.layout.notification_template_icon_group)
        val wide = app.resources.getDimensionPixelSize(androidx.core.R.dimen.notification_large_icon_width)
        val missing = assertThrows("the layout has such a size", RuntimeException::class.java) { views.apply(launcher, FrameLayout(launcher)) }
        assertTrue("$missing", "You must supply a layout_width" in "$missing")
        assertEquals(wide, views.apply(launcher, widgetFrame(launcher, info)).layoutParams.width)
        val v = WidgetView(launcher); v.setAppWidget(5, info); v.updateAppWidget(views)
        assertEquals("the widget and no error", androidx.core.R.id.icon_group, v.getChildAt(0).id); if (Build.VERSION.SDK_INT == 31) assertEquals(wide, views.apply(launcher, v).layoutParams.width)
    }
}
