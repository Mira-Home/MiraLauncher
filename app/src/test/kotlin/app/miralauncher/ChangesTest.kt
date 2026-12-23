package app.miralauncher

import android.app.Activity
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Process
import android.util.Pair
import android.view.View
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.app
import app.miralauncher.model.Card as ModelCard
import app.miralauncher.model.P
import app.miralauncher.settings.GroupsActivity
import app.miralauncher.settings.Page
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.SettingsActivity
import app.miralauncher.settings.SetupActivity
import app.miralauncher.ui.Card
import app.miralauncher.ui.LauncherActivity
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLauncherApps
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter.from

/** What Android tells Mira, or asks of it, while it is on screen. */
@RunWith(RobolectricTestRunner::class)
class ChangesTest {
    private fun changed(pkg: String) {
        ReflectionHelpers.getStaticField<List<Pair<LauncherApps.Callback, *>>>(ShadowLauncherApps::class.java, "callbacks").toList().forEach { it.first.onPackageChanged(pkg, Process.myUserHandle()) }
    }

    @Test fun onlyChangesThatCanBeSeenRedrawTheHomeScreen() {
        TestPhone.install("a.clock" to "Clock")
        TestPhone.launcher { l ->
            fun page() = l.workspace.getChildAt(0)
            val before = page()
            changed("a.service"); changed("a.clock"); TestPhone.settle()
            assertSame("nothing to be seen has changed", before, page())
            TestPhone.app.apps[TestPhone.key("a.clock")]!!.info.applicationInfo.let { it.sourceDir = "/data/app/new"; it.enabled = false }
            // The simulated phone hands out the very same description again, so Mira has to be told of an app it did not know.
            TestPhone.install("a.mail" to "Mail"); app.apps.all.size.let { n -> assertTrue(n >= 2) }
            app.changed(); TestPhone.settle()
            assertNotSame(before, page())
        }
    }

    /** Android 12 to 15 can crash an app while they take a long screenshot of it, so nothing in Mira may be offered for one there. */
    @Test fun longScreenshotsOnlyWhereTheyAreSafe() {
        if (Build.VERSION.SDK_INT < 31) return
        app.prefs[P.onboarded] = true
        val want = if (Build.VERSION.SDK_INT < 36) View.SCROLL_CAPTURE_HINT_EXCLUDE or View.SCROLL_CAPTURE_HINT_EXCLUDE_DESCENDANTS else View.SCROLL_CAPTURE_HINT_AUTO
        fun check(what: String, root: View) = assertEquals(what, want, root.scrollCaptureHint)
        for (c in listOf(LauncherActivity::class.java, SettingsActivity::class.java, PickerActivity::class.java, GroupsActivity::class.java, SetupActivity::class.java))
            ActivityScenario.launch<Activity>(Intent(app, c)).use { s -> s.onActivity { a ->
                TestPhone.settle(); check(c.simpleName, a.window.decorView)
                val asked = (if (a is LauncherActivity) Card(a).setItems(arrayOf("one"), null).show().window else androidx.appcompat.app.AlertDialog.Builder(a).setItems(arrayOf("one"), null).show().window)!!.decorView
                a.window.decorView.viewTreeObserver.run { ReflectionHelpers.callInstanceMethod<Unit>(this, "dispatchOnWindowFocusChange", from(Boolean::class.java, false)) }
                check("a question in ${c.simpleName}", asked)
            } }
    }

    /** A tap can still arrive when the page it was meant for has just closed. */
    @Test fun answersThatComeAfterThePageHasClosed() {
        app.prefs[P.onboarded] = true
        var questions = 0
        for (id in Page.TITLES.keys + "card:0" + "none") ActivityScenario.launch<SettingsActivity>(Intent(app, SettingsActivity::class.java)).use { s -> s.onActivity { a ->
            if (id == "card:0") app.prefs[P.cards] = ModelCard.write(listOf(ModelCard(title = "one")))
            val page = Page().apply { arguments = android.os.Bundle().apply { if (id != "none") putString("page", id) } }
            a.supportFragmentManager.beginTransaction().replace(android.R.id.content, page).commitNow()
            fun all(g: PreferenceGroup): List<Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is PreferenceGroup) all(it) else listOf(it) }
            val lines = all(page.preferenceScreen).filter { it.onPreferenceClickListener != null }
            val asked = lines.mapNotNull { x -> ShadowDialog.reset(); x.onPreferenceClickListener!!.onPreferenceClick(x); ShadowDialog.getLatestDialog() }
            a.supportFragmentManager.executePendingTransactions(); a.supportFragmentManager.popBackStackImmediate(null, androidx.fragment.app.FragmentManager.POP_BACK_STACK_INCLUSIVE)
            a.supportFragmentManager.beginTransaction().replace(android.R.id.content, androidx.fragment.app.Fragment()).commitNow()
            assertNull(id, page.context)
            for (d in asked.filterIsInstance<AlertDialog>()) {
                questions++
                val list = d.listView
                if (list != null && list.adapter.count > 0) (list.adapter.count - 1).let { list.performItemClick(null, it, 0) }
                d.getButton(AlertDialog.BUTTON_POSITIVE)?.performClick()
                TestPhone.settle()
            }
            for (x in lines) x.onPreferenceClickListener!!.onPreferenceClick(x)
            TestPhone.settle()
        } }
        assertTrue("$questions questions", questions > 5)
        assertEquals("the answer still counts", ModelCard.CHARGING, ModelCard.read(app.prefs[P.cards]).first().shown)
    }
}
