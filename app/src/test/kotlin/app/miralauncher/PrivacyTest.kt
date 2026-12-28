package app.miralauncher

import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.app
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.all
import app.miralauncher.online.Online
import app.miralauncher.model.P

import app.miralauncher.settings.Access
import app.miralauncher.settings.SettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

/** The README lists every permission that Android asks the user about, and what it is for. A new one belongs there first. */
@RunWith(RobolectricTestRunner::class)
class PermissionTest {
    @Test fun onlyWhatTheReadmeExplains() {
        val asked = RuntimeEnvironment.getApplication().run { packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS) }.requestedPermissions.orEmpty().toSet()
        val explained = mapOf("Contacts" to "READ_CONTACTS", "Calendar" to "READ_CALENDAR", "Phone" to "CALL_PHONE", "Notifications (Android 13 and newer)" to "POST_NOTIFICATIONS")
        val readme = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.map { java.io.File(it, "README.md") }.first { it.exists() }.readText()
        for ((name, p) in explained) { assertTrue(p, "android.permission.$p" in asked); assertTrue(name, "  - $name: " in readme) }
        val own = "${RuntimeEnvironment.getApplication().packageName}."
        assertEquals("the page about permissions names them all", asked.filterNot { it.startsWith(own) }.toSet(), Access.entries.mapNotNull { it.permission }.toSet() + Access.GIVEN.keys.flatten().filter { it in asked || "KILL_BACKGROUND" !in it })
        val sensitive = listOf("CONTACTS", "CALENDAR", "PHONE", "CALL_LOG", "SMS", "CAMERA", "STORAGE", "MEDIA", "SENSORS", "BLUETOOTH", "NOTIFICATIONS", "ACTIVITY_RECOGNITION", "NEARBY")
        assertEquals(explained.values.map { "android.permission.$it" }.toSet(), asked.filter { p -> sensitive.any { it in p } }.toSet())
    }
}

/** The README lists what Mira goes online for. A library could add a permission unnoticed, so look at the finished app. */
@RunWith(RobolectricTestRunner::class)
class PrivacyTest {
    private fun up(name: String) = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.map { java.io.File(it, name) }.first { it.exists() }

    @Test fun noLocationAndNoMicrophone() {
        val c = RuntimeEnvironment.getApplication()
        val asked = c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertEquals(setOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE"), asked.filter { p -> listOf("INTERNET", "NETWORK", "LOCATION", "AD_ID", "RECORD_AUDIO").any { it in p } }.toSet())
        assertEquals("nothing unencrypted", 0, c.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC)
    }

    /** Nothing in Mira is a form to fill in. Android would otherwise hand all that is on the screen to the app that keeps the passwords, each time a search opens. */
    @Test fun nothingOnTheScreenIsHandedOutToBeFilledIn() {
        val p = app.prefs; p[P.onboarded] = true; TestPhone.install("t.a" to "A")
        fun fields(v: android.view.View, where: String) = v.all().filterIsInstance<android.widget.EditText>().toList().also { f -> assertTrue("a field in $where", f.isNotEmpty()); for (x in f) { assertEquals(where, false, x.isImportantForAutofill); if (!where.startsWith("Theme")) assertEquals("newer versions only heed this", android.view.View.AUTOFILL_TYPE_NONE, x.autofillType) } }
        TestPhone.launcher { a ->
            a.openSearch("a"); settle(); fields(a.window.decorView, "search"); a.closeSearch(false); settle()
            a.openDrawer(); settle(); fields(a.window.decorView, "the drawer"); a.closeDrawer(); settle()
        }
        val c = RuntimeEnvironment.getApplication()
        for (page in listOf(R.style.Theme_Mira, R.style.Theme_Mira_Home, R.style.Theme_Mira_Dialog)) for (over in listOf(0, R.style.Theme_Mira_Alert, R.style.Theme_Mira_Card, R.style.Theme_Mira_Card_Night)) {
            var x: android.content.Context = android.view.ContextThemeWrapper(c, page); if (over != 0) x = android.view.ContextThemeWrapper(x, over)
            fields(android.widget.FrameLayout(x).apply { addView(android.widget.EditText(x)) }, c.resources.getResourceEntryName(page) + " " + over)
        }
    }

    /** A text field of any other kind would be handed out, see [app.miralauncher.ui.TextField]. Only the search in the icon picker comes from a library, and on that page there is nothing but icons. */
    @Test fun allTextFieldsAreOfTheSameKind() {
        val odd = up("app/src/main/kotlin").walk().filter { it.extension == "kt" && it.name != "TextField.kt" }.filter { Regex("""(?<!import android\.widget\.)\b(EditText|AutoCompleteTextView|TextInputEditText)\(""").containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(emptyList<String>(), odd)
    }

    /** The table in the README and the servers that Mira may speak to are the same. */
    @Test fun theReadmeNamesEveryServer() {
        val part = up("README.md").readText().substringAfter("## Internet access").substringBefore("\n## ")
        val told = Regex("`([a-z0-9-]+(?:\\.[a-z0-9-]+)+)`").findAll(part).map { it.groupValues[1] }.toSet()
        assertEquals(Online.entries.flatMap { it.hosts }.toSet(), told)
    }

    /** Once Mira could not go online at all, and said so. */
    @Test fun nothingClaimsThereIsNoInternet() {
        val names = setOf(R.string.about_text, R.string.feed_about, R.string.why_internet, R.string.online_about).map { app.getString(it) }
        val claims = Regex("no internet|not? (have|need|ask for) (the )?internet|Mira has none|never goes? online|without internet", RegexOption.IGNORE_CASE)
        assertEquals(emptyList<String>(), (names + up("app/src/main/res/values/strings.xml").readLines() + up("README.md").readLines()).filter { claims.containsMatchIn(it) })
    }

    /** Whoever wants to go online has to pass [app.miralauncher.online.Net], which asks whether the user agreed. */
    @Test fun oneWayOut() {
        val ways = Regex("openConnection|openStream|java\\.net\\.(?!URISyntax|URI\\b)|javax\\.net|android\\.net\\.http|android\\.webkit|WebView|\\bSocket|DownloadManager|okhttp")
        val out = up("app/src/main/kotlin").walk().filter { it.extension == "kt" && ways.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(listOf("Online.kt"), out)
    }

    /** Android's own switches do not say what Mira does with these two. */
    @Test fun whatMiraDoesComesBeforeTheSwitch(): Unit = ActivityScenario.launch<SettingsScreen>(Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "permissions")).use { s -> s.onActivity { a ->
        fun next() = shadowOf(app).nextStartedActivity ?: shadowOf(a).nextStartedActivity
        fun button(which: Int) { (ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog).getButton(which).performClick(); settle() }
        settle(); while (next() != null) Unit
        for ((name, tells) in listOf(R.string.access_actions to R.string.agree_actions, R.string.access_notifications to R.string.agree_notifications)) {
            a.press(name); assertNull("nothing opens yet", next())
            val d = ShadowDialog.getLatestDialog(); d.window!!.decorView.picture("agree-${a.resources.getResourceEntryName(name)}")
            assertTrue(a.getString(tells) in d.window!!.decorView.all().filterIsInstance<android.widget.TextView>().map { it.text.toString() })
            button(android.app.AlertDialog.BUTTON_NEGATIVE); assertNull("no means no", next())
            a.press(name); ShadowDialog.getLatestDialog().cancel(); settle(); assertNull("nor does leaving mean yes", next())
            a.press(name); button(android.app.AlertDialog.BUTTON_POSITIVE); assertNotNull(next())
        }
    } }
}
