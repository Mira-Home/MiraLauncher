package app.miralauncher

import android.view.View
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.ListView
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.key
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.apps.Names
import app.miralauncher.model.*
import app.miralauncher.settings.Pickers
import app.miralauncher.ui.FolderWindow
import app.miralauncher.ui.IconView
import app.miralauncher.ui.LauncherActivity
import app.miralauncher.ui.Match
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** The drawer, its folders, and search, with made-up apps. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class DrawerTest {
    private val app get() = TestPhone.app
    private fun LauncherActivity.labels() = shown().filterIsInstance<IconView>().map { it.label }
    private fun LauncherActivity.icon(name: String) = shown().filterIsInstance<IconView>().last { it.label == name }
    private fun dialogList() = ShadowDialog.getLatestDialog().window!!.decorView.all().filterIsInstance<ListView>().first()
    private fun ListView.ticks() = all().filterIsInstance<CheckedTextView>().associate { it.text.toString() to it.isChecked }
    private fun ListView.tap(name: String) { val i = (0 until count).first { (getItemAtPosition(it) as Group).title == name }; performItemClick(getChildAt(i), i, i.toLong()); settle() }
    private fun ok() { (ShadowDialog.getLatestDialog() as android.app.AlertDialog).getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick(); settle() }

    @Test fun searchKnowsBothNamesAndShowsTheOriginal() {
        install("t.fox" to "Firefox", "t.maps" to "Maps")
        app.store.setOverride(AppOverride(key("t.fox"), "Internet", null)); app.apps.reload()
        assertEquals("Internet", app.apps[key("t.fox")]!!.label)
        for (q in listOf("firef", "inter")) assertEquals(q, listOf("t.fox"), Match.apps(app.apps.searchable(), q).map { it.component.packageName })
        launcher { a ->
            a.openSearch(); settle()
            for (q in listOf("firefox", "internet")) {
                a.shown().filterIsInstance<EditText>().first().setText(q); settle(); a.picture("search-$q")
                assertTrue("$q: ${a.labels()}", "Firefox" in a.labels() && "Internet" !in a.labels())
            }
        }
    }

    @Test fun onlyTheInnermostFolderShows() {
        install("t.a" to "Aa", "t.b" to "Bb", "t.c" to "Cc")
        app.store.save(Group(1, "Outer", GroupType.FOLDER, 1, apps = listOf(key("t.a"), Group.ref(2)))); app.store.save(Group(2, "Inner", GroupType.FOLDER, 2, apps = listOf(key("t.b"), key("t.c"))))
        launcher { a ->
            a.openDrawer(); settle(); a.icon("Outer").performClick(); settle(); a.picture("folder-menu"); a.icon("Inner").performClick(); settle(); a.picture("folder-inner")
            fun open() = a.shown().filterIsInstance<FolderWindow>()
            assertEquals(1, open().size); assertTrue("Bb" in a.labels())
            a.findViewById<View>(R.id.folder_menu); a.shown().last { it.id == R.id.folder_menu }.performClick(); settle(); a.picture("folder-menu-open")
            assertTrue("${a.texts()}", listOf(R.string.edit_folder, R.string.show_in_folders).all { a.getString(it) in a.texts() })
            @Suppress("DEPRECATION") a.onBackPressed(); settle(); @Suppress("DEPRECATION") a.onBackPressed(); settle()
            assertEquals("back to the one it is in", 1, open().size); assertTrue("${a.labels()}", "Inner" in a.labels())
        }
    }

    @Test fun theMainTabCanBeTicked() {
        install("t.a" to "Aa", "t.b" to "Bb")
        app.store.save(Group(1, "Money", GroupType.FOLDER, 1, hideFromAll = true)); app.store.save(Group(2, "Open", GroupType.FOLDER, 2, hideFromAll = false))
        launcher { a ->
            fun choose() {
                a.openDrawer(); settle(); a.icon("Aa").performLongClick(); settle()
                a.press(R.string.menu_folders)
            }
            choose()
            val apps = a.getString(R.string.apps)
            assertEquals(mapOf(apps to true, "Money" to false, "Open" to false), dialogList().ticks()); dialogList().let { it.rootView.picture("choose-groups") }
            dialogList().tap("Open"); assertEquals("a folder that hides nothing", true, dialogList().ticks()[apps])
            dialogList().tap("Money"); assertEquals("the main list lets go", false, dialogList().ticks()[apps])
            dialogList().tap(apps); ok()
            assertTrue("in both, as asked", a.labels().containsAll(listOf("Aa", "Bb", "Money"))); assertTrue(key("t.a") in app.store.groups.first { it.id == 1L }.apps)
            choose(); assertEquals(true, dialogList().ticks()[apps]); dialogList().tap(apps); ok()
            assertFalse("${a.labels()}", "Aa" in a.labels()); assertTrue("not hidden, just elsewhere", app.store.hidden.isEmpty())
        }
    }

    @Test fun appsThatAreNotInstalledOfferToBe() {
        install("t.a" to "Aa")
        val gone = "com.quantum.android/com.quantum.android.Main#-1"
        app.store.save(Group(1, "Learn", GroupType.FOLDER, 1, apps = listOf(key("t.a"), gone, "not a component#-1")))
        launcher { a ->
            a.openDrawer(); settle(); a.icon("Learn").performClick(); settle(); a.picture("missing")
            assertEquals(1, a.labels().count { it == "Quantum" })
            while (shadowOf(a).nextStartedActivity != null) Unit
            a.icon("Quantum").performClick(); settle()
            assertEquals("market://details?id=com.quantum.android", shadowOf(a).nextStartedActivity.dataString)
            app.apps.dismiss("com.quantum.android", true); a.rebuild(); settle(); a.closeFolders(); settle(); a.icon("Learn").performClick(); settle()
            assertFalse("turned down", "Quantum" in a.labels()); assertTrue("Aa" in a.labels())
            assertTrue("the folder still has it, for when it is installed", gone in app.store.groups.first().apps)
        }
    }

    @Test fun namesFromPackages() {
        for ((p, n) in listOf("com.udemy.android" to "Udemy", "com.duolingo" to "Duolingo", "org.mozilla.fire_fox" to "Fire fox", "au.com.bank.mobile" to "Bank", "com.android" to "Android", "x" to "X"))
            assertEquals(p, n, Names.guess(p))
    }

    @Test fun hiddenAppsAreListedByTheirOwnNames() {
        install("t.fox" to "Firefox", "t.maps" to "Maps")
        app.store.setOverride(AppOverride(key("t.fox"), "Zebra", null)); app.apps.reload()
        launcher { a ->
            Pickers.apps(androidx.appcompat.view.ContextThemeWrapper(a, androidx.appcompat.R.style.Theme_AppCompat), "Hide", emptySet(), original = true) {}; settle()
            val list = dialogList(); assertEquals(listOf("Firefox", "Maps"), (0 until list.count).map { list.getItemAtPosition(it) })
        }
    }
}
