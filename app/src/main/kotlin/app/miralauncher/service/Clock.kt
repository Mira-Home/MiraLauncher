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

    fun allowed(c: Context) = c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    fun command(c: Context) = "adb shell pm grant ${c.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}"

    /** [front] tells whether the home screen is showing. */
    fun update(c: Context, front: Boolean) {
        val p = App.of(c).prefs
        val hide = when (p[P.hideClock]) { "ALWAYS" -> true; "HOME" -> front; else -> false }
        if (hide == p[P.clockHidden] || !allowed(c)) return
        val now = Settings.Secure.getString(c.contentResolver, LIST).orEmpty().split(',').filter { it.isNotEmpty() }
        if (hide && "clock" in now) return
        val next = if (hide) now + "clock" else now - "clock"
        // Android tidies unknown settings away on some versions, and may refuse the change.
        if (try { Settings.Secure.putString(c.contentResolver, LIST, next.joinToString(",")) } catch (_: SecurityException) { false }) p[P.clockHidden] = hide
    }
}
