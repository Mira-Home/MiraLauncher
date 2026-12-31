package app.miralauncher

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import app.miralauncher.model.*
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.SettingsScreen

/** What this Android version cannot do must not be offered, and what it can do must be. Looks at the real screens. */
@RunWith(AndroidJUnit4::class)
class SupportTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val sdk = Build.VERSION.SDK_INT

    private fun offered(what: String, since: Int, shown: Boolean) = assertEquals("$what on API $sdk (needs $since)", sdk >= since, shown)

    private fun <A : android.app.Activity> look(i: Intent, read: (A) -> Unit) {
        ActivityScenario.launch<A>(i).use { s -> s.onActivity { read(it) } }
    }

    private fun <T> page(id: String, read: PreferenceFragmentCompat.() -> T): T {
        var r: T? = null
        look<SettingsScreen>(Intent(ctx, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, id)) { a ->
            a.supportFragmentManager.executePendingTransactions(); r = (a.supportFragmentManager.findFragmentById(android.R.id.content) as PreferenceFragmentCompat).read()
        }
        return r!!
    }
    private fun choices(id: String, p: Pref<String>) = page(id) { findPreference<ListPreference>(p.key)!!.entryValues.map { it.toString() } }

    @Test fun themedIcons() = offered("themed icons", 33, "THEMED" in choices("icons", P.iconStyle))

    /** What else there is to choose about them comes with them. */
    @Test fun themedIconsForAllApps() {
        val p = App.of(ctx).prefs; fun shown() = page("icons") { listOf(P.themeAll, P.styleOwnIcons).map { findPreference<Preference>(it.key)?.isVisible == true } }
        try {
            assertEquals(listOf(false, false), shown()); p[P.monochrome] = true; assertEquals(listOf(sdk >= 33, sdk >= 33), shown())
            p[P.iconStyle] = "GLYPH"; assertEquals(listOf(false, true), shown())
        } finally { p[P.monochrome] = false; p[P.iconStyle] = "NORMAL" }
    }

    @Test fun automaticStatusBarIcons() = choices("bars", P.statusDarkIcons).let { offered("automatic status bar icons", 31, "AUTO" in it); assertTrue("ON" in it && "OFF" in it) }

    @Test fun nightModeFollowsTheSystem() = choices("themes", P.nightMode).let { offered("follow the system", 29, "SYSTEM" in it); assertTrue(it.containsAll(listOf("OFF", "ALWAYS", "TIME"))) }

    @Test fun actionsInThePicker() {
        var names = emptyList<String>()
        look<PickerActivity>(Intent(ctx, PickerActivity::class.java)) { a -> val l = a.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0) as app.miralauncher.ui.ChoiceList; names = (0 until l.list.adapter.count).map { l.list.adapter.getItem(it).toString() } }
        for (a in Action.entries) offered(a.name, if (a == Action.LOCK_SCREEN || a == Action.SCREENSHOT) 28 else 0, ctx.getString(a.label) in names)
    }

    /** Something newer versions of Android took away. */
    @Test fun closingApps() = assertEquals("Close app on API $sdk", sdk <= 33, page("menu") {
        fun all(g: PreferenceGroup): List<Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is PreferenceGroup) all(it) else listOf(it) }
        all(preferenceScreen).map { it.title?.toString() }.let { assertTrue("$it", ctx.getString(app.miralauncher.R.string.save_apk) in it); ctx.getString(app.miralauncher.R.string.close_app) in it }
    })

    @Test fun aChoiceFromANewerDeviceFallsBack() {
        val prefs = App.of(ctx).prefs
        prefs[P.nightMode] = "SYSTEM"
        choices("themes", P.nightMode)
        assertEquals(if (sdk >= 29) "SYSTEM" else "OFF", prefs[P.nightMode])
        prefs[P.nightMode] = "OFF"
    }

    @Test fun defaultsAreAlwaysAmongTheChoices() {
        for ((id, p) in listOf("bars" to P.statusDarkIcons, "themes" to P.nightMode, "icons" to P.iconShape, "bars" to P.orientation, "themes" to P.settingsColors)) assertTrue(p.key, p.default in choices(id, p))
    }

    /** The page says what the settings themselves offer, and marks this phone's version, once. */
    @Test fun thePageAboutVersions() = page("versions") {
        val all = (0 until preferenceScreen.preferenceCount).map { preferenceScreen.getPreference(it) as androidx.preference.PreferenceGroup }.map { g -> (0 until g.preferenceCount).map(g::getPreference) }
        fun line(name: Int) = all[0].single { it.title == ctx.getString(name) }.summary.toString()
        val works = ctx.getString(R.string.works_here)
        assertEquals(sdk >= 33, line(R.string.themed_icons) == works); assertEquals(sdk <= 33, line(R.string.close_app) == works); assertEquals(sdk >= 28, line(R.string.action_lock_screen) == works)
        assertEquals(1, all[1].count { it.title == ctx.getString(R.string.android_n_here, Support.version(sdk)) })
        assertEquals("every version once", all[1].size, all[1].map { it.title }.distinct().size)
        assertTrue(all[1].size >= 12)
    }

    /** American English is the base. Whoever has another English among their languages still reads British spelling, on every Android version. */
    @Test fun aSecondLanguageCounts() {
        // Below Android 9, Robolectric does not know which languages an app has. The emulators do.
        org.junit.Assume.assumeFalse(android.os.Build.FINGERPRINT == "robolectric" && android.os.Build.VERSION.SDK_INT < 28)
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        fun colour(tags: String) = c.createConfigurationContext(android.content.res.Configuration(c.resources.configuration).apply { setLocales(android.os.LocaleList.forLanguageTags(tags)) }).getString(R.string.colour)
        for ((tags, word) in listOf("nb-NO,en-AU" to "Colour", "en-AU" to "Colour", "en-US" to "Color", "nb-NO" to "Color", "nb-NO,de-DE" to "Farbe")) org.junit.Assert.assertEquals(tags, word, colour(tags))
    }
}
