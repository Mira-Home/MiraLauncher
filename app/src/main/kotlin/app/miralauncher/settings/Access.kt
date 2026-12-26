package app.miralauncher.settings

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.service.ActionService
import app.miralauncher.service.BadgeService
import app.miralauncher.service.Clock
import app.miralauncher.weather.Breezy

private fun has(p: String): (Context) -> Boolean = { it.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED }

/**
 * Everything Mira may do on the phone, and what for. Whatever is added to AndroidManifest.xml belongs in here, which a test makes sure of.
 * [turnsOn] is the setting that is of use only with this permission.
 */
enum class Access(val label: Int, val why: Int, val permission: String? = null, val turnsOn: Pref<Boolean>? = null, val allowed: (Context) -> Boolean) {
    HOME(R.string.access_home, R.string.why_home, allowed = { c -> c.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName == c.packageName }),
    NOTIFICATIONS(R.string.access_notifications, R.string.allow_notifications_about, allowed = BadgeService::enabled),
    ACTIONS(R.string.access_actions, R.string.why_actions, allowed = ActionService::enabled),
    CONTACTS(R.string.access_contacts, R.string.why_contacts, Manifest.permission.READ_CONTACTS, P.searchContacts, has(Manifest.permission.READ_CONTACTS)),
    CALENDAR(R.string.access_calendar, R.string.why_calendar, Manifest.permission.READ_CALENDAR, P.searchCalendar, has(Manifest.permission.READ_CALENDAR)),
    PHONE(R.string.access_phone, R.string.why_phone, Manifest.permission.CALL_PHONE, null, has(Manifest.permission.CALL_PHONE)),
    SEND(R.string.access_send, R.string.why_send, "android.permission.POST_NOTIFICATIONS", null, { Build.VERSION.SDK_INT < 33 || has("android.permission.POST_NOTIFICATIONS")(it) }),
    /** A permission that comes with the app Breezy Weather, so without that there is nothing to ask for. */
    BREEZY(R.string.breezy, R.string.why_breezy, Breezy.PERMISSION, null, { App.of(it).breezy.allowed() }),
    CLOCK(R.string.access_clock, R.string.why_clock, Manifest.permission.WRITE_SECURE_SETTINGS, null, Clock::allowed);

    companion object {
        /** Android gives these to every app that lists them, without a question. */
        val GIVEN: Map<List<String>, Int> = mapOf(
            listOf("android.permission.INTERNET") to R.string.why_internet,
            listOf("android.permission.ACCESS_NETWORK_STATE") to R.string.why_network,
            listOf("android.permission.QUERY_ALL_PACKAGES") to R.string.why_all_apps,
            listOf("android.permission.REQUEST_DELETE_PACKAGES") to R.string.why_uninstall,
            listOf("android.permission.EXPAND_STATUS_BAR") to R.string.why_status_bar,
            listOf("android.permission.SET_WALLPAPER") to R.string.why_wallpaper,
            listOf("android.permission.VIBRATE") to R.string.why_vibrate,
            listOf("android.permission.KILL_BACKGROUND_PROCESSES") to R.string.why_close,
            listOf("com.android.launcher.permission.READ_SETTINGS", "com.android.launcher3.permission.READ_SETTINGS", "com.teslacoilsw.launcher.permission.READ_SETTINGS") to R.string.why_launchers)

        fun state(c: Context) = entries.map { it.allowed(c) }

        /** Mira's page in Android's settings, where everything can be taken back. */
        fun appInfo(c: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.packageName, null))

        /** Straight to Mira where Android can do that, otherwise to the list it is in. */
        fun notifications(c: Context): List<Intent> = listOfNotNull(
            if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(c, BadgeService::class.java).flattenToString()) else null,
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }
}
