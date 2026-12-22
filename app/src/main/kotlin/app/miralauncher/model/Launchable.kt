package app.miralauncher.model

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import app.miralauncher.R

enum class Action(@StringRes val label: Int, private val minSdk: Int = 0) {
    APP_DRAWER(R.string.action_app_drawer),
    APP_SEARCH(R.string.action_app_search),
    WEB_SEARCH(R.string.action_web_search),
    VOICE_SEARCH(R.string.action_voice_search),
    ASSISTANT(R.string.action_assistant),
    EXPAND_NOTIFICATIONS(R.string.action_notifications),
    EXPAND_QUICK_SETTINGS(R.string.action_quick_settings),
    LOCK_SCREEN(R.string.action_lock_screen, Support.ACCESSIBILITY_LOCK),
    RECENT_APPS(R.string.action_recent_apps),
    PREVIOUS_APP(R.string.action_previous_app),
    POWER_MENU(R.string.action_power_menu),
    SCREENSHOT(R.string.action_screenshot, Support.ACCESSIBILITY_LOCK),
    SHOW_PREVIEWS(R.string.action_previews),
    DEFAULT_PAGE(R.string.action_default_page),
    NEXT_PAGE(R.string.action_next_page),
    PREVIOUS_PAGE(R.string.action_previous_page),
    GO_TO_PAGE(R.string.action_go_to_page),
    FEED(R.string.action_feed),
    TOGGLE_DOCK(R.string.action_toggle_dock),
    TOGGLE_STATUS_BAR(R.string.action_toggle_status_bar),
    TOGGLE_NIGHT_MODE(R.string.action_toggle_night),
    TOGGLE_LOCK(R.string.action_toggle_lock),
    WIDGETS(R.string.action_add_widgets),
    WALLPAPER(R.string.action_change_wallpaper),
    SETTINGS(R.string.menu_settings),
    RESTART(R.string.action_restart);

    /** False if this device's Android is too old for it. It can still arrive in a backup from a newer device. */
    val works get() = android.os.Build.VERSION.SDK_INT >= minSdk
}

/** Anything a gesture, icon or swipe can open. Round-trips through [serialize]/[parse]. */
sealed class Launchable {
    data class Do(val action: Action, val arg: Int = 0) : Launchable()
    data class App(val component: ComponentName, val profile: Long = -1) : Launchable()
    /** [activity] is the screen of the app the shortcut belongs to, if known. */
    data class Shortcut(val pkg: String, val id: String, val profile: Long, val label: String, val activity: String? = null) : Launchable()
    data class Launch(val intent: Intent, val label: String) : Launchable()

    fun serialize(): String = when (this) {
        is Do -> if (arg == 0) "action:${action.name}" else "action:${action.name}:$arg"
        is App -> "app:${component.flattenToString()}#$profile"
        is Shortcut -> "shortcut:" + listOfNotNull(pkg, id, profile.toString(), label, activity).joinToString("|") { Uri.encode(it) }
        is Launch -> "intent:${Uri.encode(label)}|${intent.toUri(Intent.URI_INTENT_SCHEME)}"
    }

    companion object {
        fun parse(s: String?): Launchable? {
            if (s.isNullOrEmpty()) return null
            val body = s.substringAfter(':', "")
            return try {
                when (s.substringBefore(':')) {
                    "action" -> {
                        val a = Action.entries.find { it.name == body.substringBefore(':') } ?: return null
                        Do(a, body.substringAfter(':', "").toIntOrNull() ?: 0)
                    }
                    "app" -> ComponentName.unflattenFromString(body.substringBeforeLast('#'))
                        ?.let { App(it, body.substringAfterLast('#').toLongOrNull() ?: -1) }
                    "shortcut" -> body.split('|').map(Uri::decode)
                        .let { if (it.size in 4..5) Shortcut(it[0], it[1], it[2].toLongOrNull() ?: -1, it[3], it.getOrNull(4)) else null }
                    "intent" -> Launch(
                        Intent.parseUri(body.substringAfter('|'), Intent.URI_INTENT_SCHEME),
                        Uri.decode(body.substringBefore('|')),
                    )
                    else -> null
                }
            } catch (_: java.net.URISyntaxException) {
                null
            } catch (_: NumberFormatException) {
                null
            }
        }
    }
}
