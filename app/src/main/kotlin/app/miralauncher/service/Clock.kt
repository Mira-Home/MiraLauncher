package app.miralauncher.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import app.miralauncher.App
import app.miralauncher.model.P

/** Takes the clock off the status bar. Android allows it only after a command from a computer. */
object Clock {
    private const val LIST = "icon_blacklist"
    private const val SYSTEM_UI = "com.android.systemui"

    fun allowed(c: Context) = c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    fun command(c: Context) = "adb shell pm grant ${c.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}"

    /** What Android leaves out as long as nobody has chosen anything. A list with only the clock on it would bring all of that up. */
    private fun usual(c: Context): List<String> = try {
        c.packageManager.getResourcesForApplication(SYSTEM_UI).run {
            listOf("config_statusBarIconsToExclude", "config_statusBarIconBlackList").map { getIdentifier(it, "array", SYSTEM_UI) }.firstOrNull { it != 0 }?.let { getStringArray(it).toList() }
        }
    } catch (_: PackageManager.NameNotFoundException) { null } catch (_: android.content.res.Resources.NotFoundException) { null } ?: listOf("rotate", "headset")

    /** [front] tells whether the home screen is showing, [drawer] whether the app drawer covers it, and [main] whether that is the default page. */
    fun update(c: Context, front: Boolean, drawer: Boolean = false, main: Boolean = true) {
        val p = App.of(c).prefs
        val hide = when (p[P.hideClock]) { "ALWAYS" -> true; "HOME" -> front; "DESK" -> front && !drawer; "PAGE" -> front && !drawer && main; else -> false }
        if (hide == p[P.clockHidden] || !allowed(c)) return
        val now = Settings.Secure.getString(c.contentResolver, LIST); val list = now?.split(',') ?: usual(c)
        if (hide && "clock" in list) return
        val left = list - "clock"
        val next = when {
            hide -> (list + "clock").joinToString(",")
            // Nothing was chosen before, or an older Mira, which noted the clock alone, has made it look so.
            left.isEmpty() || left.toSet() == usual(c).toSet() -> null
            else -> left.joinToString(",")
        }
        // Android tidies unknown settings away on some versions, and may refuse the change.
        if (try { Settings.Secure.putString(c.contentResolver, LIST, next) } catch (_: SecurityException) { false }) p[P.clockHidden] = hide
    }
}
