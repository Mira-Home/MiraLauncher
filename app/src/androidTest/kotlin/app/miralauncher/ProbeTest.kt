package app.miralauncher

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.miralauncher.model.P
import app.miralauncher.settings.GroupsActivity
import app.miralauncher.settings.SettingsActivity
import app.miralauncher.ui.LauncherActivity
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Opens and closes screens as fast as they go, to find out what makes Android 12 crash. */
@RunWith(AndroidJUnit4::class)
class ProbeTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val app = App.of(ins.targetContext)
    private val main = Handler(Looper.getMainLooper())
    private val rounds = 80
    private fun round(i: Int) = Log.i("PROBE", "round $i")

    @Before fun start() { ins.runOnMainSync { app.prefs[P.onboarded] = true } }

    private fun <A : Activity> scenario(c: Class<A>) = repeat(rounds) { i -> round(i); ActivityScenario.launch<A>(Intent(app, c)).onActivity { it.finish() } }
    @Test fun scenarioSettings() = scenario(SettingsActivity::class.java)
    @Test fun scenarioGroups() = scenario(GroupsActivity::class.java)

    private open class Watch : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(a: Activity, b: Bundle?) {}
        override fun onActivityStarted(a: Activity) {}
        override fun onActivityResumed(a: Activity) {}
        override fun onActivityPaused(a: Activity) {}
        override fun onActivityStopped(a: Activity) {}
        override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
        override fun onActivityDestroyed(a: Activity) {}
    }
    private fun home() { UiDevice.getInstance(ins).pressHome(); Thread.sleep(4000) }

    /** What a person does, only far faster: home is there, a screen opens from it and closes, and the next opens the moment it is gone. */
    private fun fromHome(c: Class<out Activity>) {
        home(); val done = CountDownLatch(1); var n = 0; var launcher: LauncherActivity? = null
        val w = object : Watch() {
            override fun onActivityResumed(a: Activity) { if (a is LauncherActivity) { launcher = a; if (n == 0) next() } else if (c.isInstance(a)) main.post { a.finish() } }
            override fun onActivityDestroyed(a: Activity) { if (c.isInstance(a)) main.post { next() } }
            fun next() { if (n >= rounds) return done.countDown(); round(n++); launcher!!.startActivity(Intent(launcher, c)) }
        }
        app.registerActivityLifecycleCallbacks(w); ins.runOnMainSync { app.startActivity(Intent(app, LauncherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        val ok = done.await(90, TimeUnit.SECONDS); app.unregisterActivityLifecycleCallbacks(w); Log.i("PROBE", "ended after $n, all: $ok")
    }
    @Test fun fromHomeSettings() = fromHome(SettingsActivity::class.java)
    @Test fun fromHomeGroups() = fromHome(GroupsActivity::class.java)

    /** The home screen was closed, so nothing is below the settings when they close and open again. */
    private fun homeGone(c: Class<out Activity>, close: (LauncherActivity) -> Unit) {
        val end = SystemClock.uptimeMillis() + 150_000; var l: LauncherActivity? = null
        val w = object : Watch() { override fun onActivityResumed(a: Activity) { if (a is LauncherActivity) l = a }; override fun onActivityDestroyed(a: Activity) { if (l === a) l = null } }
        app.registerActivityLifecycleCallbacks(w); var i = 0
        while (i < 60 && SystemClock.uptimeMillis() < end) {
            UiDevice.getInstance(ins).pressHome(); var n = 0; while (l == null && n++ < 100) Thread.sleep(50)
            Thread.sleep(400); round(i++); ins.runOnMainSync { l?.let(close) }; Thread.sleep(200)
            repeat(4) { ActivityScenario.launch<Activity>(Intent(app, c)).onActivity { it.finish() } }
        }
        app.unregisterActivityLifecycleCallbacks(w); Log.i("PROBE", "ended after $i")
    }
    @Test fun homeGoneSettings() = homeGone(SettingsActivity::class.java) { it.finish() }
    @Test fun homeGoneGroups() = homeGone(GroupsActivity::class.java) { it.finish() }
    @Test fun homeKeptSettings() = homeGone(SettingsActivity::class.java) { }

    private fun View.all(): Sequence<View> = sequence { yield(this@all); if (this@all is ViewGroup) for (i in 0 until childCount) yieldAll(getChildAt(i).all()) }

    /** The eye in the settings, and "Back to settings" on the home screen, as soon as each can be tapped. */
    @Test fun previewThereAndBack() {
        home(); val end = SystemClock.uptimeMillis() + 90_000; var n = 0; var top: Activity? = null
        val eye = app.resources.getIdentifier("full_preview", "string", app.packageName); val back = app.resources.getIdentifier("way_back", "id", app.packageName)
        if (eye == 0) return
        val w = object : Watch() { override fun onActivityResumed(a: Activity) { top = a }; override fun onActivityPaused(a: Activity) { if (top === a) top = null } }
        app.registerActivityLifecycleCallbacks(w)
        ins.runOnMainSync { app.startActivity(Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, "home").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        while (n < rounds * 2 && SystemClock.uptimeMillis() < end) {
            ins.runOnMainSync {
                val a = top ?: return@runOnMainSync
                val v = if (a is SettingsActivity) a.window.decorView.all().firstOrNull { it.contentDescription == app.getString(eye) && it.isShown } else a.findViewById(back)
                if (v != null) { round(n++); top = null; v.performClick() }
            }
            Thread.sleep(8)
        }
        app.unregisterActivityLifecycleCallbacks(w); Log.i("PROBE", "ended after $n, all: ${n >= rounds * 2}")
    }
}
