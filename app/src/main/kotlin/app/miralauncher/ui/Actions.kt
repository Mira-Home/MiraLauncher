package app.miralauncher.ui

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.View
import android.widget.Toast
import app.miralauncher.R
import app.miralauncher.model.Engine
import app.miralauncher.model.Engines
import app.miralauncher.model.Action
import app.miralauncher.apps.AppRepo
import app.miralauncher.icons.Icons
import app.miralauncher.model.Item
import app.miralauncher.model.Kagi
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.overwrite
import app.miralauncher.service.ActionService
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.str
import app.miralauncher.weather.WeatherFrom
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread

/** Runs launcher actions and opens apps, shortcuts and intents. */
class Actions(private val l: LauncherActivity) {
    private val prefs get() = l.app.prefs

    /** What was typed is being looked for elsewhere. Words that only led to an app are not worth keeping. */
    private fun searched() { l.search?.used() }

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
                if (!l.app.apps.launcherApps.hasShortcutHostPermission()) return toast(l.str(R.string.shortcuts_need_default))
                try { l.app.apps.launcherApps.startShortcut(t.pkg, t.id, null, options(from), l.app.apps.user(t.profile)); l.app.store.recordLaunch(t.serialize()) }
                catch (_: ActivityNotFoundException) { insteadOf(t, from) }
            }
            is Launchable.Launch -> guard {
                val i = Intent(t.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                // Many come from other apps or from a file. They may open only what those could open themselves, and get at none of Mira's own files.
                i.removeFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                if (i.resolveActivityInfo(l.packageManager, 0)?.let { it.packageName == l.packageName && !it.exported } == true) throw SecurityException("not for others")
                if (i.action == Intent.ACTION_CALL && l.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED)
                    return l.requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), 0)
                l.startActivity(i, options(from))
            }
        }
    }

    /**
     * Android opens a shortcut only for the launcher it was pinned to, unless the app offers it to all of them. One that came
     * from a backup may belong to the old launcher, so open the app behind it, or say how to get it back.
     */
    internal fun insteadOf(t: Launchable.Shortcut, from: View?) {
        val app = l.app.apps.all.firstOrNull { it.component.packageName == t.pkg && it.profile == t.profile }
        fun opens(f: () -> Unit) = try { f(); true } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
        val done = t.activity != null && t.profile <= 0 && opens { l.startActivity(Intent(Intent.ACTION_MAIN).setClassName(t.pkg, t.activity).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), options(from)) } ||
            app != null && opens { l.app.apps.launcherApps.startMainActivity(app.component, l.app.apps.user(app.profile), null, options(from)) }
        if (done) return
        if (l.app.apps.whyMissing(t.pkg) == AppRepo.Missing.NOT_INSTALLED) return missing(t.pkg)
        Card(l).setTitle(t.label).setMessage(l.str(R.string.shortcut_elsewhere)).setPositiveButton(android.R.string.ok, null).show()
    }

    private inline fun guard(f: () -> Unit) {
        try { f() } catch (_: ActivityNotFoundException) { toast(l.str(R.string.no_app_opens)) }
        catch (_: SecurityException) { toast(l.str(R.string.not_allowed)) }
        catch (_: IllegalStateException) { toast(l.str(R.string.profile_locked)) }
    }

    private fun missing(pkg: String) {
        Card(l).setTitle(l.str(R.string.not_installed_title)).setMessage(l.str(R.string.not_installed_text, l.app.store.nameOf(pkg)))
            .setPositiveButton(l.str(R.string.find_in_store)) { _, _ -> install(pkg) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    /** The app's page in whatever app store is installed. */
    fun install(pkg: String) = guard { l.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    private fun toast(s: String) = Toast.makeText(l, s, Toast.LENGTH_SHORT).show()

    private fun options(v: View?): Bundle? = when (prefs[P.appAnimation]) {
        "NONE" -> ActivityOptions.makeCustomAnimation(l, 0, 0)
        "SLIDE_LEFT" -> ActivityOptions.makeCustomAnimation(l, R.anim.slide_left, R.anim.stay)
        "SLIDE_UP" -> ActivityOptions.makeCustomAnimation(l, R.anim.slide_up, R.anim.stay)
        "FADE" -> ActivityOptions.makeCustomAnimation(l, android.R.anim.fade_in, android.R.anim.fade_out)
        "REVEAL" -> v?.let { ActivityOptions.makeClipRevealAnimation(it, 0, 0, it.width, it.height) }
        "CIRCLE" -> v?.let { ActivityOptions.makeClipRevealAnimation(it, it.width / 2, it.height / 2, 0, 0) }
        "BLINK" -> ActivityOptions.makeCustomAnimation(l, R.anim.blink, R.anim.blink_away)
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
            Action.LOCK_SCREEN -> if (Build.VERSION.SDK_INT >= 28) system(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) else toast(l.str(R.string.needs_android_9))
            Action.RECENT_APPS -> system(AccessibilityService.GLOBAL_ACTION_RECENTS)
            Action.PREVIOUS_APP -> if (system(AccessibilityService.GLOBAL_ACTION_RECENTS))
                l.root.postDelayed({ ActionService.instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS) }, 350)
            Action.POWER_MENU -> system(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
            Action.SCREENSHOT -> if (Build.VERSION.SDK_INT >= 28) system(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) else toast(l.str(R.string.needs_android_9))
            Action.SHOW_PREVIEWS -> l.openPreviews()
            Action.DEFAULT_PAGE -> l.goHomePage()
            Action.NEXT_PAGE -> l.workspace.next()
            Action.PREVIOUS_PAGE -> l.workspace.previous()
            Action.GO_TO_PAGE -> if (t.arg > 0) l.workspace.goTo(t.arg - 1) else l.goHomePage()
            Action.FEED -> l.openFeed()
            Action.TOGGLE_DOCK -> { prefs[P.dockEnabled] = !prefs[P.dockEnabled]; l.rebuild() }
            Action.TOGGLE_STATUS_BAR -> { prefs[P.hideStatusBar] = !prefs[P.hideStatusBar]; l.applyBars() }
            Action.TOGGLE_NIGHT_MODE -> { prefs[P.nightMode] = if (l.look.night) "OFF" else "ALWAYS"; app.miralauncher.App.of(l).turn(); l.rebuild() }
            Action.TOGGLE_LOCK -> { prefs[P.desktopLock] = !prefs[P.desktopLock]; toast(if (prefs[P.desktopLock]) l.str(R.string.desktop_locked) else l.str(R.string.desktop_unlocked)) }
            Action.WIDGETS -> l.openWidgets()
            Action.WALLPAPER -> if (app.miralauncher.settings.Paper.settable(l)) l.openSettings(LauncherActivity.PAPER) else guard { l.startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), l.str(R.string.menu_wallpaper))) }
            Action.SETTINGS -> l.startActivity(Intent(l, SettingsScreen::class.java))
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
        Card(l).setTitle(l.str(R.string.permission_title))
            .setMessage(l.str(R.string.agree_actions))
            .setPositiveButton(l.str(R.string.agree)) { _, _ -> guard { l.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
            .setNegativeButton(l.str(R.string.no_thanks), null).show()
        return false
    }

    /** Looks for [q] in the app [pkg] itself, such as a music player. Not every app can be asked. The web is next. */
    fun searchIn(pkg: String, q: String) {
        val ways = listOf(Intent(Intent.ACTION_SEARCH), Intent(MediaStore.INTENT_ACTION_MEDIA_SEARCH)).map { it.putExtra(SearchManager.QUERY, q) } +
            listOfNotNull(PLAYERS[pkg]).map { Intent(Intent.ACTION_VIEW, Uri.parse(it + Uri.encode(q))) }
        for (i in ways) {
            val to = l.packageManager.resolveActivity(i.setPackage(pkg), 0)?.activityInfo ?: continue
            if (to.exported && to.permission == null) try { return l.startActivity(i.setClassName(pkg, to.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) { } catch (_: SecurityException) { }
        }
        webSearch(q)
    }

    fun webSearch(q: String) = search(Engines.main(l, prefs), q)

    /** Looks for [q] at one of the [Engines]. With nothing to look for, it opens what one can type it into. */
    fun search(where: String, q: String) {
        searched()
        if (where == QUICK && quick(l)) return quickSearch(q)
        if (where == Engines.STORE) return if (q.isEmpty()) openStore() else storeSearch(q)
        if (q.isEmpty()) return if (where == Engines.SYSTEM) guard { l.startActivity(Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } else l.openSearch()
        val url = Engine.of(prefs, where)?.url ?: (Engines.KNOWN[where] ?: Engines.KNOWN.getValue(P.searchProvider.default)).second.let { if (where == Engines.KAGI) Kagi.address(l, prefs, it) else it }
        guard {
            l.startActivity(
                if (where == Engines.SYSTEM) Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                else if (where == "CLAUDE" && chat("").resolveActivity(l.packageManager) != null) chat(q)
                else Intent(Intent.ACTION_VIEW, Uri.parse(url.replace("%s", Uri.encode(q)))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private fun chat(q: String) = Intent(Intent.ACTION_VIEW, Uri.parse(CLAUDE_CHAT + Uri.encode(q))).setPackage(CLAUDE_APP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** With [ask] Android asks which store, even if one is set to open always. */
    fun storeSearch(q: String, ask: Boolean = false) = guard { searched(); l.startActivity(store(q).let { if (ask) Intent.createChooser(it, null) else it }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    fun store(q: String) = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q)))

    /** Quick Search is an app of its own, which takes what was typed and shows what it finds itself. */
    private fun quickSearch(q: String) = guard { l.startActivity(Intent(if (q.isEmpty()) "$QUICK_APP.action.OPEN_OVERLAY" else Intent.ACTION_SEARCH).setPackage(QUICK_APP).apply { if (q.isNotEmpty()) putExtra(SearchManager.QUERY, q) }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    fun openStore() = guard { l.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MARKET).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    /** The app that says what the weather is or, if that is none, a search for it. */
    fun weather() {
        val app = WeatherFrom.app(l) ?: return webSearch(l.str(R.string.weather_in, WeatherFrom.place(l)))
        guard { l.packageManager.getLaunchIntentForPackage(app)?.let { l.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    fun calendar() = guard { l.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    fun notificationSettings(pkg: String) = guard { l.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    fun openNotice(n: app.miralauncher.service.Notice) {
        try { n.open?.send(l, 0, null, null, null, null, opens()) } catch (_: android.app.PendingIntent.CanceledException) { return toast(l.str(R.string.no_app_opens)) }
        if (n.leaves) app.miralauncher.service.BadgeService.instance?.cancelNotification(n.key)
    }

    /** Opens an app at its first screen, whatever it was showing before. */
    fun relaunch(t: Launchable.App) = guard { l.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(t.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) }

    /** Stops an app that is not in use. Android leaves alone what plays music or otherwise runs on purpose. */
    @android.annotation.SuppressLint("MissingPermission") // asked for only where it works, see Support.closeApps
    fun close(t: Launchable.App) { l.getSystemService(android.app.ActivityManager::class.java).killBackgroundProcesses(t.component.packageName); toast(l.str(R.string.app_closed)) }

    /** Saves the app's own file, or all of them together if it is made of several. */
    fun saveApk(t: Launchable.App) {
        val e = l.app.apps.find(t) ?: return
        val i = e.info.applicationInfo
        val files = (listOf(i.sourceDir) + i.splitSourceDirs.orEmpty()).map(::File)
        val version = try { l.packageManager.getPackageInfo(i.packageName, 0).versionName.orEmpty() } catch (_: PackageManager.NameNotFoundException) { "" }
        val name = "${e.original}-$version".replace(Regex("[^\\p{L}\\p{N}._ -]"), "") + if (files.size == 1) ".apk" else ".apks"
        val ask = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, name).setType(if (files.size == 1) "application/vnd.android.package-archive" else "application/octet-stream")
        guard { l.startForResult(ask) { code, d ->
            val to = d?.data
            if (code == android.app.Activity.RESULT_OK && to != null) thread {
                val said = try { l.contentResolver.overwrite(to) { copyApk(files, it) }; R.string.apk_saved } catch (_: IOException) { R.string.apk_failed }
                l.runOnUiThread { toast(l.str(said)) }
            }
        } }
    }

    fun appInfo(t: Launchable.App) = guard { l.app.apps.launcherApps.startAppDetailsActivity(t.component, l.app.apps.user(t.profile), null, null) }
    fun uninstall(t: Launchable.App) = guard {
        l.startActivity(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", t.component.packageName, null)).putExtra(Intent.EXTRA_USER, l.app.apps.user(t.profile)))
    }

    companion object {
        /** Players that open their own search for an address of theirs. */
        private val PLAYERS = mapOf("com.google.android.apps.youtube.music" to "https://music.youtube.com/search?q=", "com.spotify.music" to "https://open.spotify.com/search/")
        /** One file as it is; several as a zip, which is what an .apks file is. */
        internal fun copyApk(files: List<File>, out: java.io.OutputStream) {
            if (files.size == 1) { files[0].inputStream().use { it.copyTo(out) }; return }
            java.util.zip.ZipOutputStream(out).use { z -> for (f in files) { z.putNextEntry(java.util.zip.ZipEntry(f.name)); f.inputStream().use { it.copyTo(z) }; z.closeEntry() } }
        }

        /** Further places to search. Each opens the matching app if there is one, else the browser. */
        const val QUICK = "QUICK_SEARCH"
        const val QUICK_APP = "com.tk.quicksearch"
        fun quick(c: android.content.Context) = try { c.packageManager.getApplicationInfo(QUICK_APP, 0).enabled } catch (_: android.content.pm.PackageManager.NameNotFoundException) { false }
        /** Offered only where the app is there. */
        fun quickly(c: android.content.Context): Map<String, String> = if (quick(c)) mapOf(QUICK to "Quick Search") else emptyMap()

        val MORE = linkedMapOf(
            "GOOGLE" to ("Google" to "https://www.google.com/search?q=%s"),
            "WIKIPEDIA" to ("Wikipedia" to "https://www.wikipedia.org/w/index.php?search=%s"),
            "MAPS" to ("Maps" to "geo:0,0?q=%s"),
            "YOUTUBE" to ("YouTube" to "https://www.youtube.com/results?search_query=%s"),
            "SPOTIFY" to ("Spotify" to "https://open.spotify.com/search/%s"),
            // A new chat with what was typed. Perplexity answers at once, and the others wait for the user to send it.
            "CLAUDE" to ("Claude" to "https://claude.ai/new?q=%s"),
            "CHATGPT" to ("ChatGPT" to "https://chatgpt.com/?q=%s"),
            "PERPLEXITY" to ("Perplexity" to "https://www.perplexity.ai/search?q=%s"),
        )

        /** The app of Claude has an address of its own for a new chat. */
        private const val CLAUDE_APP = "com.anthropic.claude"
        private const val CLAUDE_CHAT = "claude://claude.ai/new?q="

        /** Logos of places to search, with their colour. Bing and ChatGPT have none that is free to use. */
        val LOGOS = mapOf("DUCKDUCKGO" to (R.drawable.logo_duckduckgo to 0xFFDE5833.toInt()), "GOOGLE" to (R.drawable.logo_google to 0xFF4285F4.toInt()), "STARTPAGE" to (R.drawable.logo_startpage to 0xFF6563FF.toInt()),
            "BRAVE" to (R.drawable.logo_brave to 0xFFFB542B.toInt()), "ECOSIA" to (R.drawable.logo_ecosia to 0xFF008009.toInt()), "WIKIPEDIA" to (R.drawable.logo_wikipedia to 0),
            "MAPS" to (R.drawable.logo_googlemaps to 0xFF4285F4.toInt()), "YOUTUBE" to (R.drawable.logo_youtube to 0xFFFF0000.toInt()), "SPOTIFY" to (R.drawable.logo_spotify to 0xFF1ED760.toInt()),
            "CLAUDE" to (R.drawable.logo_claude to 0xFFD97757.toInt()), "CHATGPT" to (R.drawable.ic_chat to 0), "PERPLEXITY" to (R.drawable.logo_perplexity to 0xFF1FB8CD.toInt()), "KAGI" to (R.drawable.logo_kagi to 0xFFFFB319.toInt()))

        val PROVIDERS = linkedMapOf(
            "SYSTEM" to ("" to ""),
            "DUCKDUCKGO" to ("DuckDuckGo" to "https://duckduckgo.com/?q=%s"),
            "GOOGLE" to ("Google" to "https://www.google.com/search?q=%s"),
            "BING" to ("Bing" to "https://www.bing.com/search?q=%s"),
            "STARTPAGE" to ("Startpage" to "https://www.startpage.com/do/search?q=%s"),
            "BRAVE" to ("Brave" to "https://search.brave.com/search?q=%s"),
            "ECOSIA" to ("Ecosia" to "https://www.ecosia.org/search?q=%s"),
            "KAGI" to ("Kagi" to "https://kagi.com/search?q=%s"),
        )
    }
}

/** For a screen that another app, or Android on its behalf, asks Mira to open. Since Android 14 nothing opens unless Mira says that it means to. */
internal fun opens(): android.os.Bundle = ActivityOptions.makeBasic().also {
    @Suppress("DEPRECATION") // since Android 16 there is a narrower one, which says that Mira has to be on the screen
    if (Build.VERSION.SDK_INT >= 34) it.setPendingIntentBackgroundActivityStartMode(if (Build.VERSION.SDK_INT >= 36) ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE else ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
}.toBundle()

/** A drawing in one colour that stands for an action. */
internal val Action.sign get() = when (this) {
    Action.APP_DRAWER -> R.drawable.ic_page_drawer; Action.APP_SEARCH -> R.drawable.ic_search; Action.WEB_SEARCH -> R.drawable.ic_globe
    Action.VOICE_SEARCH -> R.drawable.ic_mic; Action.ASSISTANT -> R.drawable.ic_assistant
    Action.EXPAND_NOTIFICATIONS -> R.drawable.ic_bell; Action.EXPAND_QUICK_SETTINGS -> R.drawable.ic_sliders; Action.LOCK_SCREEN -> R.drawable.ic_lock
    Action.RECENT_APPS -> R.drawable.ic_recents; Action.PREVIOUS_APP -> R.drawable.ic_back; Action.POWER_MENU -> R.drawable.ic_power; Action.SCREENSHOT -> R.drawable.ic_screenshot
    Action.SHOW_PREVIEWS -> R.drawable.ic_pages; Action.DEFAULT_PAGE -> R.drawable.ic_page_home; Action.NEXT_PAGE -> R.drawable.ic_chevron; Action.PREVIOUS_PAGE -> R.drawable.ic_left
    Action.GO_TO_PAGE -> R.drawable.ic_hash; Action.FEED -> R.drawable.ic_page_cards; Action.TOGGLE_DOCK -> R.drawable.ic_page_dock; Action.TOGGLE_STATUS_BAR -> R.drawable.ic_topbar
    Action.TOGGLE_NIGHT_MODE -> R.drawable.ic_page_night; Action.TOGGLE_LOCK -> R.drawable.ic_unlock; Action.WIDGETS -> R.drawable.ic_widgets; Action.WALLPAPER -> R.drawable.ic_wallpaper
    Action.SETTINGS -> R.drawable.ic_settings; Action.RESTART -> R.drawable.ic_restart
}
