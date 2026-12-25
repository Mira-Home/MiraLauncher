package app.miralauncher

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.settle
import app.miralauncher.model.Gesture
import app.miralauncher.model.P
import app.miralauncher.model.Launchable
import app.miralauncher.model.Action
import app.miralauncher.service.Shown
import app.miralauncher.service.Updated
import app.miralauncher.settings.Access
import app.miralauncher.ui.AppDrawer
import app.miralauncher.ui.LauncherActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** After an update Mira is on the screen again if it was there before. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class UpdatedTest {
    private val app get() = TestPhone.app

    /** Ends Mira without a word, as an update does, and starts it for the news. */
    private fun update() { Shown.settle(); app.unregisterActivityLifecycleCallbacks(Shown); Shown.watch(app); Updated().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED)) }
    private fun LauncherActivity.drawn() = window.decorView.all().filterIsInstance<AppDrawer>().single().isOpen
    private fun started(): Intent? = shadowOf(app).nextStartedActivity

    @Test fun itComesBack() {
        launcher { _ -> started(); update(); val i = started()!!
            assertEquals(Intent.ACTION_MAIN, i.action); assertTrue(i.hasCategory(Intent.CATEGORY_HOME)); assertEquals(app.packageName, i.`package`); assertNull("Android would not take it for a home screen", i.component) }
    }

    @Test fun onlyIfItWasThere() {
        launcher { }; started(); update(); assertNull("another app is in front", started())
    }

    @Test fun notIfAndroidHasBroughtItBack() {
        launcher { _ -> started(); Shown.settle(); Updated().onReceive(app, Intent(Intent.ACTION_MY_PACKAGE_REPLACED)); assertNull(started()) }
    }

    @Test fun onlyAsTheDefaultLauncher() {
        val other = ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = "t.home"; name = "t.home.Main" }; isDefault = true; preferredOrder = 9; priority = 9 }
        @Suppress("DEPRECATION") shadowOf(app.packageManager).setResolveInfosForIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), listOf(other)); assertFalse(Access.HOME.allowed(app))
        launcher { _ -> started(); update(); assertNull(started()) }
    }

    /** Android 10 and 11 refuse the first try. */
    @Test fun onceMoreWithTheAccessibilityService() {
        launcher { _ -> started(); update(); assertNotNull(started())
            Updated.connected(app); assertEquals(Intent.CATEGORY_HOME, started()!!.categories.single())
            org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(6)); Updated.connected(app); assertNull("much later is something else", started())
            Updated.forget(); Updated.connected(app); assertNull("no update", started()) }
    }

    /** It is no press of the Home button, which can do something of its own. */
    @Test fun nothingElseHappens() {
        app.prefs[P.gestures.getValue(Gesture.HOME)] = Launchable.Do(Action.APP_DRAWER).serialize()
        launcher { a ->
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME); val test = android.app.Instrumentation()
            test.callActivityOnNewIntent(a, Intent(i).putExtra(Updated.EXTRA_BACK, true)); settle(); assertFalse(a.drawn())
            test.callActivityOnNewIntent(a, i); settle(); assertTrue("as Home does", a.drawn())
        }
    }

    @Test fun androidTellsMira() {
        val r = app.packageManager.queryBroadcastReceivers(Intent(Intent.ACTION_MY_PACKAGE_REPLACED).setPackage(app.packageName), 0).single().activityInfo
        assertEquals(Updated::class.java.name, r.name); assertFalse(r.exported)
    }
}
