package app.miralauncher

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import app.miralauncher.model.*
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.SettingsActivity

/** What this Android version cannot do must not be offered, and what it can do must be. Looks at the real screens. */
@RunWith(AndroidJUnit4::class)
class SupportTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val sdk = Build.VERSION.SDK_INT

    private fun offered(what: String, since: Int, shown: Boolean) = assertEquals("$what on API $sdk (needs $since)", sdk >= since, shown)

    /**
     * Opens a screen, looks at it and closes it. ActivityScenario.close() is avoided: it first opens an empty screen in the test library's
     * own process, where Android 10 gets stuck now and then, and which Android 12 can crash.
     */
    private fun <A : android.app.Activity> look(i: Intent, read: (A) -> Unit) {
        ActivityScenario.launch<A>(i).onActivity { a -> try { read(a) } finally { a.finish() } }
        // Android 12 can crash by itself if the next screen opens in the very moment that one closes. Not needed without a device.
        if (Build.FINGERPRINT != "robolectric") { androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().waitForIdleSync(); Thread.sleep(500) }
    }

    private fun <T> page(id: String, read: PreferenceFragmentCompat.() -> T): T {
        var r: T? = null
        look<SettingsActivity>(Intent(ctx, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, id)) { a ->
            a.supportFragmentManager.executePendingTransactions(); r = (a.supportFragmentManager.findFragmentById(android.R.id.content) as PreferenceFragmentCompat).read()
        }
        return r!!
    }
    private fun choices(id: String, p: Pref<String>) = page(id) { findPreference<ListPreference>(p.key)!!.entryValues.map { it.toString() } }

    @Test fun themedIcons() = offered("themed icons", 33, page("look") { findPreference<Preference>(P.monochrome.key) != null })

    @Test fun automaticStatusBarIcons() = choices("look", P.statusDarkIcons).let { offered("automatic status bar icons", 31, "AUTO" in it); assertTrue("ON" in it && "OFF" in it) }

    @Test fun nightModeFollowsTheSystem() = choices("night", P.nightMode).let { offered("follow the system", 29, "SYSTEM" in it); assertTrue(it.containsAll(listOf("OFF", "ALWAYS", "TIME"))) }

    @Test fun actionsInThePicker() {
        var names = emptyList<String>()
        look<PickerActivity>(Intent(ctx, PickerActivity::class.java)) { a -> val l = a.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0) as app.miralauncher.ui.ChoiceList; names = (0 until l.list.adapter.count).map { l.list.adapter.getItem(it).toString() } }
        for (a in Action.entries) offered(a.name, if (a == Action.LOCK_SCREEN || a == Action.SCREENSHOT) 28 else 0, ctx.getString(a.label) in names)
    }

    @Test fun aChoiceFromANewerDeviceFallsBack() {
        val prefs = App.of(ctx).prefs
        prefs[P.nightMode] = "SYSTEM"
        choices("night", P.nightMode)
        assertEquals(if (sdk >= 29) "SYSTEM" else "OFF", prefs[P.nightMode])
        prefs[P.nightMode] = "OFF"
    }

    @Test fun defaultsAreAlwaysAmongTheChoices() {
        for ((id, p) in listOf("look" to P.statusDarkIcons, "night" to P.nightMode, "look" to P.iconShape, "look" to P.orientation)) assertTrue(p.key, p.default in choices(id, p))
    }
}
