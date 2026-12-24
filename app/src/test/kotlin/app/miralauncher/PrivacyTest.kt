package app.miralauncher

import android.content.pm.PackageManager
import app.miralauncher.settings.Access
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The README lists every permission that Android asks the user about, and what it is for. A new one belongs there first. */
@RunWith(RobolectricTestRunner::class)
class PermissionTest {
    @Test fun onlyWhatTheReadmeExplains() {
        val asked = RuntimeEnvironment.getApplication().run { packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS) }.requestedPermissions.orEmpty().toSet()
        val explained = mapOf("Contacts" to "READ_CONTACTS", "Calendar" to "READ_CALENDAR", "Phone" to "CALL_PHONE")
        val readme = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.map { java.io.File(it, "README.md") }.first { it.exists() }.readText()
        for ((name, p) in explained) { assertTrue(p, "android.permission.$p" in asked); assertTrue(name, "  - $name: " in readme) }
        val own = "${RuntimeEnvironment.getApplication().packageName}."
        assertEquals("the page about permissions names them all", asked.filterNot { it.startsWith(own) }.toSet(), Access.entries.mapNotNull { it.permission }.toSet() + Access.GIVEN.keys.flatten().filter { it in asked || "KILL_BACKGROUND" !in it })
        val sensitive = listOf("CONTACTS", "CALENDAR", "PHONE", "CALL_LOG", "SMS", "CAMERA", "STORAGE", "MEDIA", "SENSORS", "BLUETOOTH", "NOTIFICATIONS", "ACTIVITY_RECOGNITION", "NEARBY")
        assertEquals(explained.values.map { "android.permission.$it" }.toSet(), asked.filter { p -> sensitive.any { it in p } }.toSet())
    }
}

/** The README lists what Mira goes online for: nothing, so far. A library could add the permission unnoticed, so look at the finished app. */
@RunWith(RobolectricTestRunner::class)
class PrivacyTest {
    @Test fun noInternet() {
        val c = RuntimeEnvironment.getApplication()
        val asked = c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertEquals(emptyList<String>(), asked.filter { p -> listOf("INTERNET", "NETWORK", "LOCATION", "AD_ID", "RECORD_AUDIO").any { it in p } })
    }
}
