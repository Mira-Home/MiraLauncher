package app.miralauncher

import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import app.miralauncher.model.*
import app.miralauncher.ui.AppDrawer
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class PressTest {
    private fun settle(ms: Long = 600) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
    private fun View.all(): List<View> = listOf(this) + if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).all() } else emptyList()

    /** Android tells a home screen that is in front about the home button in this order. */
    private fun LauncherActivity.homeButton() {
        val i = android.app.Instrumentation(); val home = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
        i.callActivityOnPause(this); i.callActivityOnNewIntent(this, home); i.callActivityOnResume(this); settle()
    }

    @Test fun theHomeButtonAtHomeIsAGesture() {
        val app = TestPhone.app
        TestPhone.install("t.a" to "One", "t.b" to "Two")
        app.prefs[P.gestures.getValue(Gesture.HOME)] = "action:APP_DRAWER"; app.prefs[P.pageCount] = 2
        TestPhone.launcher { a ->
            fun open() = a.window.decorView.all().filterIsInstance<AppDrawer>().single().isOpen
            a.homeButton(); assertTrue("opens the drawer", open())
            a.homeButton(); assertFalse("closes it", open())
            a.homeButton(); assertTrue("and opens it again", open())
            a.homeButton(); a.workspace.jumpTo(1); a.homeButton(); assertFalse("the way back to the first page comes first", open()); assertEquals(0, a.workspace.page)
            app.prefs[P.homeOnlyOnDefault] = false; a.workspace.jumpTo(1); a.homeButton(); assertTrue("unless it is for every page", open())
        }
    }

    /** The list of apps can finish loading, or an app be updated, at the moment an icon is held. */
    @Test fun aRedrawDoesNotEndAPress() {
        assumeTrue(Build.VERSION.SDK_INT >= 36) // older simulated versions stop at the wallpaper service
        ActivityScenario.launch(LauncherActivity::class.java).use { s ->
            s.onActivity { a ->
                val app = App.of(a); val root = a.window.decorView
                app.prefs[P.onboarded] = true; app.store.items.toList().forEach(app.store::delete)
                app.store.save(Item(title = "Held", customTitle = true, target = Launchable.Do(Action.DEFAULT_PAGE), x = 1f, y = 1f)); app.changed(); settle()
                fun held() = root.all().filterIsInstance<IconView>().filter { it.label == "Held" }
                val at = IntArray(2).also(held().single()::getLocationInWindow); val x = at[0] + held()[0].width / 2f; val y = at[1] + held()[0].height / 3f
                val began = SystemClock.uptimeMillis()
                fun touch(action: Int, dx: Float) = MotionEvent.obtain(began, SystemClock.uptimeMillis(), action, x + dx, y, 0).let { it.source = InputDevice.SOURCE_TOUCHSCREEN; root.dispatchTouchEvent(it); it.recycle() }

                touch(MotionEvent.ACTION_DOWN, 0f); settle(100)
                app.store.save(Item(title = "New", customTitle = true, target = Launchable.Do(Action.DEFAULT_PAGE), x = 3f, y = 3f)); app.changed()
                settle(); touch(MotionEvent.ACTION_MOVE, 60f); touch(MotionEvent.ACTION_MOVE, 140f)
                assertTrue("the hold became a drag", a.isDragging)
                touch(MotionEvent.ACTION_CANCEL, 140f); settle()
                assertEquals("redrawn once the finger is gone", 1, root.all().filterIsInstance<IconView>().count { it.label == "New" })

                // The same without moving away: a tap or a press that ends quietly must also be followed by the redraw.
                touch(MotionEvent.ACTION_DOWN, 0f); app.store.items.first { it.title == "New" }.let(app.store::delete); app.changed(); touch(MotionEvent.ACTION_CANCEL, 0f); settle()
                assertEquals(0, root.all().filterIsInstance<IconView>().count { it.label == "New" })
            }
        }
    }
}
