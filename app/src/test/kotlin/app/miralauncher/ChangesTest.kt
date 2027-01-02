package app.miralauncher

import app.miralauncher.TestPhone.texts
import app.miralauncher.TestPhone.shown
import app.miralauncher.ui.IconView
import android.app.Activity
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Process
import android.util.Pair
import android.view.View
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.app
import app.miralauncher.model.Item
import app.miralauncher.model.ItemType
import app.miralauncher.model.Card as ModelCard
import app.miralauncher.model.P
import app.miralauncher.settings.GroupsActivity
import app.miralauncher.settings.ImportActivity
import app.miralauncher.TestPhone.all
import app.miralauncher.settings.Page
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.SettingsScreen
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

    @Test fun onlyWhatHasChangedIsDrawnAgain() {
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
            assertSame("the page has nothing to do with it", before, page())
            l.openDrawer(); TestPhone.settle(); assertTrue("and the drawer has the new app", "Mail" in l.texts() || l.shown().any { it is IconView && it.label == "Mail" })
        }
    }

    /** Reading the names of all apps takes long, and changes are reported at any time, such as when the Home button is pressed. */
    @Test fun aChangeToOneAppLeavesTheOthersAlone() {
        TestPhone.install("a.clock" to "Clock", "a.mail" to "Mail", "a.maps" to "Maps")
        app.store.save(Item(type = ItemType.WIDGET, provider = android.content.ComponentName("a.widget", "a.widget.W"), y = 3f))
        TestPhone.launcher { l ->
            val names = app.apps.all.map { it.label }; val clock = app.apps[TestPhone.key("a.clock")]; val mail = app.apps[TestPhone.key("a.mail")]
            changed("a.clock"); TestPhone.settle()
            assertNotSame("read again", clock, app.apps[TestPhone.key("a.clock")]); assertSame("not touched", mail, app.apps[TestPhone.key("a.mail")]); assertEquals("still in order", names, app.apps.all.map { it.label })
            changed("a.widget"); TestPhone.settle(); val page = l.workspace.getChildAt(0)
            changed("a.widget"); TestPhone.settle(); assertSame("its widget is as it was", page, l.workspace.getChildAt(0))
        }
    }

    /** Android 12 to 15 run a long screenshot's next step even if it was cancelled meanwhile, and crash the app on it. */
    @Test fun cancelledLongScreenshotsDoNotCrash() {
        if (Build.VERSION.SDK_INT < 31) return
        app.prefs[P.onboarded] = true
        val screens = app.packageManager.getPackageInfo(app.packageName, android.content.pm.PackageManager.GET_ACTIVITIES).activities!!.map { it.targetActivity ?: it.name }.distinct().filter { it.startsWith("app.miralauncher.") }
        assertTrue(screens.size > 4)
        for (n in screens) assertTrue(n, Class.forName(n).getMethod("getMainExecutor").declaringClass.name.startsWith("app.miralauncher.")) // questions on top of a screen use its own
        val connection = Class.forName("android.view.ScrollCaptureConnection"); val remote = Class.forName("android.view.IScrollCaptureCallbacks")
        for (c in listOf(LauncherActivity::class.java, SettingsScreen::class.java, PickerActivity::class.java)) ActivityScenario.launch<Activity>(Intent(app, c)).use { s -> s.onActivity { a ->
            TestPhone.settle()
            val question = AlertDialog.Builder(a).setTitle("one").show()
            for (root in listOf(a.window.decorView, question.window!!.decorView)) {
                assertEquals("offered", View.SCROLL_CAPTURE_HINT_AUTO, root.scrollCaptureHint)
                for (cancelled in listOf(true, false)) {
                    val seen = mutableListOf<String>()
                    val callback = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(android.view.ScrollCaptureCallback::class.java)) { _, m, _ -> seen += m.name; null } as android.view.ScrollCaptureCallback
                    val target = android.view.ScrollCaptureTarget(root, android.graphics.Rect(0, 0, 9, 9), android.graphics.Point(), callback).apply { scrollBounds = android.graphics.Rect(0, 0, 9, 9) }
                    val x = connection.getConstructor(java.util.concurrent.Executor::class.java, android.view.ScrollCaptureTarget::class.java).newInstance(root.context.mainExecutor, target)
                    val listener = java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(remote)) { _, m, _ -> if (m.name == "asBinder") android.os.Binder() else null }
                    connection.getMethod("startCapture", android.view.Surface::class.java, remote).invoke(x, object : android.view.Surface(android.graphics.SurfaceTexture(0)) { override fun isValid() = true }, listener)
                    if (cancelled) connection.getMethod("close").invoke(x)
                    TestPhone.settle()
                    assertEquals(if (cancelled) emptyList<String>() else listOf("onScrollCaptureStart"), seen)
                }
                assertThrows("other faults still show", NullPointerException::class.java) { root.context.mainExecutor.execute { throw NullPointerException("Mira's own") }; TestPhone.settle() }
            }
            question.dismiss()
        } }
    }

    /** Phones and emulators with few apps lack a file picker, or pages of the settings. */
    @Test fun nothingClosesMiraOnAPhoneWithoutOtherApps() {
        app.prefs[P.onboarded] = true; org.robolectric.Shadows.shadowOf(app).checkActivities(true)
        fun all(g: PreferenceGroup): List<Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is PreferenceGroup) all(it) else listOf(it) }
        val pm = org.robolectric.Shadows.shadowOf(app.packageManager)
        val said = mutableSetOf<String>()
        for (id in Page.TITLES.keys) ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java)).use { s -> s.onActivity { a ->
            val page = Page().apply { arguments = android.os.Bundle().apply { putString("page", id) } }
            a.supportFragmentManager.beginTransaction().replace(android.R.id.content, page).commitNow()
            for (x in all(page.preferenceScreen).filter { it.onPreferenceClickListener != null }) {
                ShadowDialog.reset(); org.robolectric.shadows.ShadowToast.reset()
                try { x.onPreferenceClickListener!!.onPreferenceClick(x) } catch (e: android.content.ActivityNotFoundException) {
                    // Every Android can ask about a permission; only Robolectric lacks that screen.
                    if ("REQUEST_PERMISSIONS" !in e.message.orEmpty()) throw AssertionError("$id: ${x.title}", e)
                }
                org.robolectric.shadows.ShadowToast.getTextOfLatestToast()?.let { said += it }; ShadowDialog.getLatestDialog()?.dismiss()
            }
        } }
        val files = app.getString(R.string.no_app_for_files)
        assertTrue("$said", files in said && app.getString(R.string.no_such_settings) in said)
        // The page that opens a backup asks for the file by itself, and stays when that cannot be done.
        org.robolectric.shadows.ShadowToast.reset()
        ActivityScenario.launch<ImportActivity>(Intent(app, ImportActivity::class.java)).use { s -> s.onActivity { a ->
            assertEquals(files, org.robolectric.shadows.ShadowToast.getTextOfLatestToast()); assertFalse(a.isFinishing)
            val again = a.window.decorView.all().filterIsInstance<android.widget.Button>().single { it.text == a.getString(R.string.choose_file) }
            // With a file manager, it is asked instead.
            val files2 = android.content.ComponentName("t.files", "t.files.Pick")
            pm.addActivityIfNotPresent(files2); pm.addIntentFilterForActivity(files2, android.content.IntentFilter(Intent.ACTION_GET_CONTENT).apply { addCategory(Intent.CATEGORY_OPENABLE); addCategory(Intent.CATEGORY_DEFAULT); addDataType("*/*") })
            again.performClick(); assertEquals(Intent.ACTION_GET_CONTENT, org.robolectric.Shadows.shadowOf(a).nextStartedActivityForResult.intent.action)
        } }
    }

    /** A tap can still arrive when the page it was meant for has just closed. */
    @Test fun answersThatComeAfterThePageHasClosed() {
        app.prefs[P.onboarded] = true
        var questions = 0
        for (id in Page.TITLES.keys + "card:0" + "none") ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java)).use { s -> s.onActivity { a ->
            if (id == "card:0") app.prefs[P.cards] = ModelCard.write(listOf(ModelCard(title = "one")))
            val page = Page().apply { arguments = android.os.Bundle().apply { if (id != "none") putString("page", id) } }
            a.supportFragmentManager.beginTransaction().replace(android.R.id.content, page).commitNow()
            fun all(g: PreferenceGroup): List<Preference> = (0 until g.preferenceCount).map(g::getPreference).flatMap { if (it is PreferenceGroup) all(it) else listOf(it) }
            val lines = all(page.preferenceScreen).filter { it.onPreferenceClickListener != null }
                // A card that was deleted stays so, whatever is answered after that.
                .filter { it.title != app.getString(R.string.remove_card) }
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
