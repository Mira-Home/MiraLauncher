package app.miralauncher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import app.miralauncher.settings.SettingsActivity
import org.robolectric.RobolectricTestRunner
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.P
import app.miralauncher.ui.LauncherActivity
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAppWidgetHost

@RunWith(RobolectricTestRunner::class)
class WidgetTest {
    /** Why widgets are not built with the activity: it swaps in image views that widgets may not control. */
    @Test fun widgetsNeedAndroidsOwnViews() {
        ActivityScenario.launch(SettingsActivity::class.java).use { s ->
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
}
