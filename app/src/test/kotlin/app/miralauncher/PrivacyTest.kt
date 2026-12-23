package app.miralauncher

import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** The README lists what Mira goes online for: nothing, so far. A library could add the permission unnoticed, so look at the finished app. */
@RunWith(RobolectricTestRunner::class)
class PrivacyTest {
    @Test fun noInternet() {
        val c = RuntimeEnvironment.getApplication()
        val asked = c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertEquals(emptyList<String>(), asked.filter { p -> listOf("INTERNET", "NETWORK", "LOCATION", "AD_ID", "RECORD_AUDIO").any { it in p } })
    }
}
