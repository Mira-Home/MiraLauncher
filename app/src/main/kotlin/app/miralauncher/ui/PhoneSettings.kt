package app.miralauncher.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import app.miralauncher.R
import app.miralauncher.str

/** Pages of the phone's own settings that search can find. Only those that the phone has are offered. */
enum class PhoneSettings(private val label: Int, private val action: String, private val needs: String? = null) {
    WIFI(R.string.phone_wifi, Settings.ACTION_WIFI_SETTINGS), BLUETOOTH(R.string.phone_bluetooth, Settings.ACTION_BLUETOOTH_SETTINGS, PackageManager.FEATURE_BLUETOOTH),
    NETWORK(R.string.phone_network, Settings.ACTION_WIRELESS_SETTINGS), DATA(R.string.phone_data, "android.settings.DATA_USAGE_SETTINGS"),
    AIRPLANE(R.string.phone_airplane, Settings.ACTION_AIRPLANE_MODE_SETTINGS), NFC(R.string.phone_nfc, Settings.ACTION_NFC_SETTINGS, PackageManager.FEATURE_NFC),
    CAST(R.string.phone_cast, Settings.ACTION_CAST_SETTINGS), VPN(R.string.phone_vpn, Settings.ACTION_VPN_SETTINGS),
    DISPLAY(R.string.phone_display, Settings.ACTION_DISPLAY_SETTINGS), SOUND(R.string.phone_sound, Settings.ACTION_SOUND_SETTINGS),
    BATTERY(R.string.phone_battery, Intent.ACTION_POWER_USAGE_SUMMARY), SAVER(R.string.phone_saver, Settings.ACTION_BATTERY_SAVER_SETTINGS),
    STORAGE(R.string.phone_storage, Settings.ACTION_INTERNAL_STORAGE_SETTINGS), APPS(R.string.phone_apps, Settings.ACTION_APPLICATION_SETTINGS),
    LOCATION(R.string.phone_location, Settings.ACTION_LOCATION_SOURCE_SETTINGS), SECURITY(R.string.phone_security, Settings.ACTION_SECURITY_SETTINGS),
    ACCESSIBILITY(R.string.phone_accessibility, Settings.ACTION_ACCESSIBILITY_SETTINGS), DATE(R.string.phone_date, Settings.ACTION_DATE_SETTINGS),
    LANGUAGE(R.string.phone_language, Settings.ACTION_LOCALE_SETTINGS), KEYBOARD(R.string.phone_keyboard, Settings.ACTION_INPUT_METHOD_SETTINGS),
    DEVELOPER(R.string.phone_developer, Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), ABOUT(R.string.phone_about, Settings.ACTION_DEVICE_INFO_SETTINGS);

    fun name(c: Context) = c.str(label)
    fun intent() = Intent(action)
    fun here(c: Context) = (needs == null || c.packageManager.hasSystemFeature(needs)) && intent().resolveActivity(c.packageManager) != null

    companion object {
        fun find(c: Context, q: String) = entries.map { it to Match.score(it.name(c), q) }.filter { it.second >= 70 && it.first.here(c) }.sortedByDescending { it.second }.map { it.first }
    }
}
