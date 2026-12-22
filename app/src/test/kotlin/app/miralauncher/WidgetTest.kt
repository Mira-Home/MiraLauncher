package app.miralauncher

import android.content.Context
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import app.miralauncher.settings.SettingsActivity
import org.robolectric.RobolectricTestRunner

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
}
