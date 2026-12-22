package org.quoinlauncher.model

import android.content.ComponentName
import android.content.Intent
import android.net.Uri

enum class Action(val label: String) {
    APP_DRAWER("App drawer"),
    APP_SEARCH("App search"),
    WEB_SEARCH("Web search"),
    VOICE_SEARCH("Voice search"),
    ASSISTANT("Assistant"),
    EXPAND_NOTIFICATIONS("Expand notifications"),
    EXPAND_QUICK_SETTINGS("Expand quick settings"),
    LOCK_SCREEN("Lock screen"),
    RECENT_APPS("Recent apps"),
    PREVIOUS_APP("Previous app"),
    POWER_MENU("Power menu"),
    SCREENSHOT("Take screenshot"),
    SHOW_PREVIEWS("Page previews"),
    DEFAULT_PAGE("Go to default page"),
    NEXT_PAGE("Next page"),
    PREVIOUS_PAGE("Previous page"),
    GO_TO_PAGE("Go to page…"),
    TOGGLE_DOCK("Toggle dock"),
    TOGGLE_STATUS_BAR("Toggle notification bar"),
    TOGGLE_NIGHT_MODE("Toggle night mode"),
    TOGGLE_LOCK("Lock or unlock desktop"),
    WIDGETS("Add widgets"),
    WALLPAPER("Change wallpaper"),
    SETTINGS("Launcher settings"),
    RESTART("Restart launcher"),
}

/** Anything a gesture, icon or swipe can open. Round-trips through [serialize]/[parse]. */
sealed class Launchable {
    data class Do(val action: Action, val arg: Int = 0) : Launchable()
    data class App(val component: ComponentName, val profile: Long = -1) : Launchable()
    data class Shortcut(val pkg: String, val id: String, val profile: Long, val label: String) : Launchable()
    data class Launch(val intent: Intent, val label: String) : Launchable()

    fun serialize(): String = when (this) {
        is Do -> if (arg == 0) "action:${action.name}" else "action:${action.name}:$arg"
        is App -> "app:${component.flattenToString()}#$profile"
        is Shortcut -> "shortcut:" + listOf(pkg, id, profile.toString(), label).joinToString("|") { Uri.encode(it) }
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
                        .let { if (it.size == 4) Shortcut(it[0], it[1], it[2].toLongOrNull() ?: -1, it[3]) else null }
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
