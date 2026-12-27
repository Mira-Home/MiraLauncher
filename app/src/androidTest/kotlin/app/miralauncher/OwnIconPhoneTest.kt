package app.miralauncher

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Process
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.UiDevice
import app.miralauncher.icons.OwnIcon
import app.miralauncher.model.P
import app.miralauncher.settings.Page
import app.miralauncher.settings.SettingsScreen
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/** What Android does once Mira has another icon. From Android 10 on it closes what was opened with the old one. */
@RunWith(AndroidJUnit4::class)
class OwnIconPhoneTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(ins)
    private val app = App.of(ins.targetContext)
    private val told = Semaphore(0)
    private val hears = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { if (i.data?.schemeSpecificPart == app.packageName) told.release() }
    }

    private fun <T> onMain(f: () -> T): T { var r: Result<T>? = null; ins.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
    private fun open() = onMain { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<SettingsScreen>().singleOrNull() }
    private fun settings(not: SettingsScreen? = null): SettingsScreen { repeat(100) { open()?.takeIf { it !== not }?.let { return it }; Thread.sleep(100) }; throw AssertionError("the settings did not open") }
    private fun entries() = app.apps.launcherApps.getActivityList(app.packageName, Process.myUserHandle()).map { it.componentName }
    private fun tap(i: OwnIcon) = onMain { app.apps.launcherApps.startMainActivity(i.component(app), Process.myUserHandle(), null, null) }
    private fun windows() = app.getSystemService(ActivityManager::class.java).appTasks.filter { t -> try { t.taskInfo?.baseIntent?.component?.className?.contains("LauncherActivity") == false } catch (_: IllegalArgumentException) { false } }
    /** Until Android has told everyone, which it does ten seconds later up to Android 11, and has done what comes with it. */
    private fun wear(i: OwnIcon, a: SettingsScreen?) {
        told.drainPermits(); if (!onMain { app.prefs[P.ownIcon] = i.name; OwnIcon.wear(app, a) }) return
        assertTrue("Android did not notice", told.tryAcquire(30, TimeUnit.SECONDS)); Thread.sleep(3000); device.waitForIdle()
    }

    @Before fun start() {
        ContextCompat.registerReceiver(app, hears, IntentFilter(Intent.ACTION_PACKAGE_CHANGED).apply { addDataScheme("package") }, ContextCompat.RECEIVER_EXPORTED)
        device.wakeUp(); device.executeShellCommand("wm dismiss-keyguard"); device.executeShellCommand("cmd package set-home-activity ${app.packageName}/.ui.LauncherActivity")
        onMain { app.prefs[P.onboarded] = true; app.prefs[P.feed] = "" }; wear(OwnIcon.MIRA, null); device.pressHome(); device.waitForIdle()
    }
    @After fun end() { wear(OwnIcon.MIRA, null); windows().forEach { it.finishAndRemoveTask() }; app.unregisterReceiver(hears); device.pressHome() }

    /** Opens the page Icons on top of the list of pages, as a tap on it does. */
    private fun toIcons(a: SettingsScreen) {
        onMain { a.supportFragmentManager.beginTransaction().replace(android.R.id.content, Page().apply { arguments = Bundle().apply { putString("page", "icons") } }).addToBackStack("icons").commit() }
        device.waitForIdle(); assertEquals(app.getString(R.string.icons), onMain { a.title.toString() })
    }

    @Test fun theSettingsStayOpen() {
        assertEquals(listOf(OwnIcon.MIRA.component(app)), entries())
        tap(OwnIcon.MIRA); var a = settings(); toIcons(a)
        for (i in listOf(OwnIcon.NEON, OwnIcon.BLOSSOM)) {
            wear(i, a); assertEquals("$i", listOf(i.component(app)), entries())
            val now = open(); assertNotNull("closed, with $i", now); assertEquals("on the same page", app.getString(R.string.icons), onMain { now!!.title.toString() })
            assertEquals("a single window", 1, windows().size); assertTrue("the old one is gone", now === a || a.isDestroyed)
            // This is where the list of recent apps finds the icon.
            if (Build.VERSION.SDK_INT >= 29) assertEquals(i.component(app), windows().single().taskInfo!!.baseIntent.component) else assertSame("nothing to do there", a, now)
            a = now!!
        }
        // From the home screen, the new icon leads back to it, and from there Back leads to the list of pages.
        device.pressHome(); repeat(100) { if (open() != null) Thread.sleep(100) }; assertNull("at home", open())
        tap(OwnIcon.BLOSSOM); assertSame(a, settings()); device.waitForIdle(); device.pressBack(); device.waitForIdle(); Thread.sleep(500)
        assertEquals(app.getString(R.string.settings_name), onMain { a.title.toString() }); assertSame(a, open())
    }

    /** Such as when Mira's test notification was tapped while they were open. */
    @Test fun soTheyDoWithAnotherScreenBelow() {
        tap(OwnIcon.MIRA); val below = settings()
        onMain { below.startActivity(Intent(below, SettingsScreen::class.java)) }; val a = settings(not = below); toIcons(a)
        wear(OwnIcon.RETRO, a); val now = open(); assertNotNull("still open", now); assertEquals(app.getString(R.string.icons), onMain { now!!.title.toString() }); assertEquals(1, windows().size)
    }

    /** A screen that was opened from Mira's menu belongs to no icon. */
    @Test fun andWhenOpenedFromMira() {
        app.startActivity(Intent(app, SettingsScreen::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); val a = settings()
        wear(OwnIcon.LAGOON, a); assertSame(a, open()); assertEquals(listOf(OwnIcon.LAGOON.component(app)), entries())
    }
}
