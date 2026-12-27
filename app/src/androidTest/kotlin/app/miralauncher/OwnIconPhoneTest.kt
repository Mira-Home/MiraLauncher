package app.miralauncher

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Process
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.miralauncher.icons.OwnIcon
import app.miralauncher.model.P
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
    private fun settings(): SettingsScreen { repeat(100) { open()?.let { return it }; Thread.sleep(100) }; throw AssertionError("the settings did not open") }
    private fun entries() = app.apps.launcherApps.getActivityList(app.packageName, Process.myUserHandle()).map { it.componentName }
    private fun tap(i: OwnIcon) = onMain { app.apps.launcherApps.startMainActivity(i.component(app), Process.myUserHandle(), null, null) }
    /** Until Android has told everyone, which it does ten seconds later up to Android 11, and has done what comes with it. */
    private fun wear(i: OwnIcon, a: SettingsScreen?) {
        told.drainPermits(); onMain { app.prefs[P.ownIcon] = i.name; assertTrue(OwnIcon.wear(app, a)) }
        assertTrue("Android did not notice", told.tryAcquire(30, TimeUnit.SECONDS)); Thread.sleep(3000); device.waitForIdle()
    }

    @Before fun start() {
        ContextCompat.registerReceiver(app, hears, IntentFilter(Intent.ACTION_PACKAGE_CHANGED).apply { addDataScheme("package") }, ContextCompat.RECEIVER_EXPORTED)
        device.wakeUp(); device.executeShellCommand("wm dismiss-keyguard"); device.executeShellCommand("cmd package set-home-activity ${app.packageName}/.ui.LauncherActivity")
        onMain { app.prefs[P.onboarded] = true; app.prefs[P.feed] = ""; app.prefs[P.ownIcon] = "MIRA"; OwnIcon.wear(app) }; device.pressHome(); device.waitForIdle()
    }
    @After fun end() { onMain { app.prefs[P.ownIcon] = "MIRA"; OwnIcon.wear(app, open()) }; app.unregisterReceiver(hears); device.pressHome() }

    @Test fun theSettingsStayOpen() {
        assertEquals(listOf(OwnIcon.MIRA.component(app)), entries())
        tap(OwnIcon.MIRA); val a = settings()
        for (i in listOf(OwnIcon.NEON, OwnIcon.BLOSSOM)) {
            wear(i, a); assertEquals("$i", listOf(i.component(app)), entries()); assertSame("still the same screen, with $i", a, open())
            // This is where the list of recent apps finds the icon.
            if (Build.VERSION.SDK_INT >= 29) assertEquals(i.component(app), a.getSystemService(ActivityManager::class.java).appTasks.mapNotNull { it.taskInfo }.first { it.taskId == a.taskId }.baseIntent.component)
        }
        // From the home screen, the new icon leads back to it.
        device.pressHome(); assertTrue(device.wait(Until.hasObject(By.desc(app.getString(R.string.search))), 10_000) || device.currentPackageName == app.packageName)
        tap(OwnIcon.BLOSSOM); assertSame(a, settings())
    }

    /** Such as when Mira's test notification was tapped while they were open. */
    @Test fun soTheyDoWithAnotherScreenBelow() {
        tap(OwnIcon.MIRA); val below = settings()
        onMain { below.startActivity(Intent(below, SettingsScreen::class.java)) }
        var a = settings(); repeat(50) { if (a === below) { Thread.sleep(100); open()?.let { a = it } } }; assertNotSame(below, a)
        wear(OwnIcon.RETRO, a); assertEquals(app.getString(R.string.icons), if (Build.VERSION.SDK_INT >= 29) onMain { settings().title.toString() } else app.getString(R.string.icons)); assertNotNull("still open", open())
    }

    /** A screen that was opened from Mira's menu belongs to no icon. */
    @Test fun andWhenOpenedFromMira() {
        app.startActivity(Intent(app, SettingsScreen::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); val a = settings()
        wear(OwnIcon.LAGOON, a); assertSame(a, open()); assertEquals(listOf(OwnIcon.LAGOON.component(app)), entries())
    }
}
