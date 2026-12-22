package org.quoinlauncher.ui

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.AlertDialog
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import org.quoinlauncher.R
import org.quoinlauncher.model.Action
import org.quoinlauncher.model.Launchable
import org.quoinlauncher.model.P
import org.quoinlauncher.service.ActionService
import org.quoinlauncher.settings.SettingsActivity

/** Runs launcher actions and opens apps, shortcuts and intents. */
class Actions(private val l: LauncherActivity) {
    private val prefs get() = l.app.prefs

    fun open(t: Launchable?, from: View? = null) {
        when (t) {
            null -> return
            is Launchable.Do -> run(t)
            is Launchable.App -> {
                val e = l.app.apps.find(t) ?: return missing(t.component.packageName)
                guard {
                    l.app.apps.launcherApps.startMainActivity(e.component, l.app.apps.user(e.profile), null, options(from))
                    l.app.store.recordLaunch(e.key)
                }
            }
            is Launchable.Shortcut -> guard {
                if (!l.app.apps.launcherApps.hasShortcutHostPermission()) return toast("Set Quoin as your default home app to use shortcuts.")
                l.app.apps.launcherApps.startShortcut(t.pkg, t.id, null, options(from), l.app.apps.user(t.profile))
            }
            is Launchable.Launch -> guard {
                val i = Intent(t.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (i.action == Intent.ACTION_CALL && l.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED)
                    return l.requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), 0)
                l.startActivity(i, options(from))
            }
        }
    }

    private inline fun guard(f: () -> Unit) {
        try { f() } catch (_: ActivityNotFoundException) { toast("No app can open this.") }
        catch (_: SecurityException) { toast("Android did not allow this to be opened.") }
        catch (_: IllegalStateException) { toast("That profile is locked or switched off.") }
    }

    private fun missing(pkg: String) {
        AlertDialog.Builder(l).setTitle("App not installed").setMessage("$pkg is not on this device.")
            .setPositiveButton("Find in store") { _, _ -> guard { l.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun toast(s: String) = Toast.makeText(l, s, Toast.LENGTH_SHORT).show()

    private fun options(v: View?): Bundle? = when (prefs[P.appAnimation]) {
        "NONE" -> ActivityOptions.makeCustomAnimation(l, 0, 0)
        "SLIDE_UP" -> ActivityOptions.makeCustomAnimation(l, R.anim.slide_up, R.anim.stay)
        "FADE" -> ActivityOptions.makeCustomAnimation(l, android.R.anim.fade_in, android.R.anim.fade_out)
        "REVEAL" -> v?.let { ActivityOptions.makeClipRevealAnimation(it, 0, 0, it.width, it.height) }
        "SCALE" -> v?.let { ActivityOptions.makeScaleUpAnimation(it, 0, 0, it.width, it.height) }
        else -> null
    }?.toBundle()

    fun run(t: Launchable.Do) {
        when (t.action) {
            Action.APP_DRAWER -> l.openDrawer()
            Action.APP_SEARCH -> l.openSearch()
            Action.WEB_SEARCH -> webSearch("")
            Action.VOICE_SEARCH -> guard { l.startActivity(Intent(android.speech.RecognizerIntent.ACTION_WEB_SEARCH).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            Action.ASSISTANT -> guard { l.startActivity(Intent(Intent.ACTION_VOICE_COMMAND).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            Action.EXPAND_NOTIFICATIONS -> if (!expand("expandNotificationsPanel")) system(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            Action.EXPAND_QUICK_SETTINGS -> if (!expand("expandSettingsPanel")) system(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            Action.LOCK_SCREEN -> if (Build.VERSION.SDK_INT >= 28) system(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) else toast("Needs Android 9 or later.")
            Action.RECENT_APPS -> system(AccessibilityService.GLOBAL_ACTION_RECENTS)
            Action.PREVIOUS_APP -> if (system(AccessibilityService.GLOBAL_ACTION_RECENTS))
                l.root.postDelayed({ ActionService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS) }, 350)
            Action.POWER_MENU -> system(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
            Action.SCREENSHOT -> if (Build.VERSION.SDK_INT >= 28) system(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) else toast("Needs Android 9 or later.")
            Action.SHOW_PREVIEWS -> l.openPreviews()
            Action.DEFAULT_PAGE -> l.goHomePage()
            Action.NEXT_PAGE -> l.workspace.next()
            Action.PREVIOUS_PAGE -> l.workspace.previous()
            Action.GO_TO_PAGE -> if (t.arg > 0) l.workspace.goTo(t.arg - 1) else l.goHomePage()
            Action.TOGGLE_DOCK -> { prefs[P.dockEnabled] = !prefs[P.dockEnabled]; l.rebuild() }
            Action.TOGGLE_STATUS_BAR -> { prefs[P.hideStatusBar] = !prefs[P.hideStatusBar]; l.applyBars() }
            Action.TOGGLE_NIGHT_MODE -> { prefs[P.nightMode] = if (l.look.night) "OFF" else "ALWAYS"; l.rebuild() }
            Action.TOGGLE_LOCK -> { prefs[P.desktopLock] = !prefs[P.desktopLock]; toast(if (prefs[P.desktopLock]) "Desktop locked" else "Desktop unlocked") }
            Action.WIDGETS -> l.widgets.pick()
            Action.WALLPAPER -> guard { l.startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper")) }
            Action.SETTINGS -> l.startActivity(Intent(l, SettingsActivity::class.java))
            Action.RESTART -> l.recreate()
        }
    }

    /** Works without any permission on current Android versions, but is not public API, so it may fail. */
    @SuppressLint("WrongConstant", "PrivateApi")
    private fun expand(method: String): Boolean = try {
        Class.forName("android.app.StatusBarManager").getMethod(method).invoke(l.getSystemService("statusbar")); true
    } catch (_: ReflectiveOperationException) { false }

    private fun system(a: Int): Boolean {
        ActionService.instance?.let { return it.performGlobalAction(a) }
        AlertDialog.Builder(l).setTitle("Permission needed")
            .setMessage("Android only lets an accessibility service do this. Quoin's service performs these actions and nothing else: it cannot read your screen.")
            .setPositiveButton("Open settings") { _, _ -> guard { l.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
            .setNegativeButton(android.R.string.cancel, null).show()
        return false
    }

    fun webSearch(q: String) {
        val url = PROVIDERS[prefs[P.searchProvider]]?.second ?: prefs[P.searchProviderUrl]
        if (q.isEmpty() && prefs[P.searchProvider] == "SYSTEM") return guard { l.startActivity(Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        if (q.isEmpty()) return l.openSearch()
        guard {
            l.startActivity(
                if (prefs[P.searchProvider] == "SYSTEM") Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                else Intent(Intent.ACTION_VIEW, Uri.parse(url.replace("%s", Uri.encode(q)))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun storeSearch(q: String) = guard { l.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    fun appInfo(t: Launchable.App) = guard { l.app.apps.launcherApps.startAppDetailsActivity(t.component, l.app.apps.user(t.profile), null, null) }
    fun uninstall(t: Launchable.App) = guard {
        l.startActivity(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", t.component.packageName, null)).putExtra(Intent.EXTRA_USER, l.app.apps.user(t.profile)))
    }

    companion object {
        val PROVIDERS = linkedMapOf(
            "SYSTEM" to ("System default" to ""),
            "DUCKDUCKGO" to ("DuckDuckGo" to "https://duckduckgo.com/?q=%s"),
            "GOOGLE" to ("Google" to "https://www.google.com/search?q=%s"),
            "BING" to ("Bing" to "https://www.bing.com/search?q=%s"),
            "STARTPAGE" to ("Startpage" to "https://www.startpage.com/do/search?q=%s"),
            "BRAVE" to ("Brave" to "https://search.brave.com/search?q=%s"),
            "ECOSIA" to ("Ecosia" to "https://www.ecosia.org/search?q=%s"),
        )
    }
}
