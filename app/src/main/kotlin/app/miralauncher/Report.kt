package app.miralauncher

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import app.miralauncher.model.*
import app.miralauncher.service.BadgeService
import app.miralauncher.settings.Access
import java.io.File
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * What a user can add to a bug report, which anyone may then read. It is put together from a list of harmless things. Nothing gets in
 * by default: a new setting that holds text shows up as "set" until it is added to [WORDS], and names, addresses and the text of
 * errors are never read in the first place. The one app it names is the icon pack, as most trouble with icons depends on it. ReportTest guards this.
 */
object Report {
    private const val KEEP = 5
    private const val LINES = 24
    /** From here on, in milliseconds, coming home can be felt to take its time. */
    private const val SLOW = 300
    /** [ApplicationExitInfo.REASON_PACKAGE_UPDATED], which only newer versions of Android tell apart. */
    private const val UPDATED = 16
    /** How Android 17 tells of it from its second update on. Before that, it is another reason, and only its words say so. */
    private const val MEMORY_LIMIT = 17
    private const val ENDS = 8
    const val FORM = "https://github.com/Mira-Home/MiraLauncher/issues/new"

    // ---- What Mira notes as it runs -------------------------------------------------------------------------------

    private val times = ArrayDeque<String>()
    /** The last things that kept Mira busy: what, from when and until when. */
    private val busy = ArrayDeque<Triple<String, Long, Long>>()
    private val slow = ArrayDeque<String>()

    /** Notes how long something took. Forgotten when Mira ends. */
    fun took(what: String, since: Long) = synchronized(times) {
        val now = SystemClock.uptimeMillis()
        times.addLast("$what ${now - since} ms"); while (times.size > 12) times.removeFirst()
        busy.addLast(Triple(what, since, now)); while (busy.size > 12) busy.removeFirst()
    }

    /**
     * Notes how long it took to come home, from [since] on. Slow ones are kept apart, with when they were and what Mira was doing
     * meanwhile or just before, as they are too rare to be found among the rest.
     */
    fun cameHome(since: Long) = synchronized(times) {
        val now = SystemClock.uptimeMillis()
        val doing = busy.filter { it.third > since - 60 }
        val from = minOf(since, doing.minOfOrNull { it.second } ?: since)
        took("Coming home, once Android says so", since); busy.removeLast()
        if (now - from >= SLOW) { slow.addLast("${LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS)}: ${now - from} ms" + doing.joinToString("") { ", ${it.first} ${it.third - it.second} ms" }); while (slow.size > 8) slow.removeFirst() }
    }

    /** Notes how long Mira took to start, until something showed. If it was [ready] long before a home screen was wanted [at], it was there for something else, such as after an update, and only what came then counts. */
    fun started(ready: Long, at: Long, began: Long = android.os.Process.getStartUptimeMillis()) = if (at - ready > 1000) took("Starting, until something shows, with Mira there already", at) else took("Starting, until something shows", began)

    /** For tests, whose clocks start over. */
    internal fun forget() = synchronized(times) { times.clear(); busy.clear(); slow.clear() }

    private fun file(c: Context) = File(c.filesDir, "crashes.txt")

    /** Keeps the last few crashes on the phone, without the words that came with them: those can hold names and addresses. */
    fun watch(c: Context) {
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { keep(c, e) } catch (_: Throwable) { /* the crash itself matters more */ }
            next?.uncaughtException(t, e)
        }
    }

    internal fun keep(c: Context, e: Throwable) {
        val old = crashes(c)
        file(c).writeText((listOf("${LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)}, Mira ${version(c)}\n${outline(e)}") + old).take(KEEP).joinToString("\n\n"))
    }

    private fun outline(e: Throwable): String {
        val chain = generateSequence(e) { it.cause }.take(4).toList()
        return chain.withIndex().joinToString("\n") { (i, x) -> (if (i == 0) "" else "caused by ") + x.javaClass.name + room(x) + x.stackTrace.take(LINES / chain.size).joinToString("") { "\n  ${it.className}.${it.methodName}:${it.lineNumber}" } }
    }

    /** How much memory there was when it ran out. Android's own words for that hold nothing but numbers. */
    private fun room(x: Throwable) = if (x is OutOfMemoryError) ", ${used()}${x.message?.filter { it.code in 32..126 }?.take(300)?.let { "\n  $it" }.orEmpty()}" else ""
    private fun used() = Runtime.getRuntime().run { "${totalMemory() - freeMemory() shr 20} of ${maxMemory() shr 20} MB in use" }

    private fun crashes(c: Context) = file(c).takeIf { it.exists() }?.readText().orEmpty().split("\n\n").filter { it.isNotBlank() }

    // ---- The report -----------------------------------------------------------------------------------------------

    /** Settings with a fixed choice of words. The rest of those that hold text could name an app, a person or an address. */
    private val WORDS: Set<Pref<*>> by lazy {
        P.run { setOf(scrollEffect, wallpaperScroll, indicator, searchBar, searchBarLogo, searchBarButtons, searchBarAction, dockCorners, drawerStyle, drawerSearch, drawerTabStyle, drawerTabPosition, cardPlaces, cardMediaButtons, feedParts, feedTheme,
            drawerPull, drawerMenu, drawerSort, drawerAnimation, drawerEffect, folderStyle, folderPreview, folderIconShape, folderTitleAt, folderScroll, folderAnimation, iconShape, iconFrames, fillBorder, fillGrain, fillPaper, missingShape, hideClock, iconStyle, appAnimation,
            orientation, nightMode, settingsColors, popupItems, popupItemsDrawer, swipeVibrate, drawerSearchButtons, nightTargets, searchProvider, searchTab, badgeStyle, badgePosition, studioTile, studioInk, studioRelief, studioEdge, studioTexture, studioTextureOn, studioFilter, studioFilterOn, glassAll.kind) + glassOf.values.map { it.kind } + corners + gestures.values }
    }
    /** Even those only as long as they look like a word of Mira's own. */
    private val WORD = Regex("(action:)?[A-Z][A-Z0-9_]*(:\\d{1,3})?")

    private fun shown(x: Pref<*>, v: Any): String = when {
        v is Boolean || v is Float -> v.toString()
        v is Int -> if ("color" in x.key || x.key.endsWith("_background")) "#%08X".format(v) else v.toString()
        // How many there are says something, too, but not what they are.
        x !in WORDS -> if (v is Set<*>) "set, ${v.size}" else "set"
        v is String && WORD.matches(v) -> v
        v is Set<*> && v.all { it is String && WORD.matches(it) } -> v.map { it.toString() }.sorted().toString()
        v == "" -> "none"
        else -> "set"
    }

    fun version(c: Context) = c.packageManager.getPackageInfo(c.packageName, 0).versionName.orEmpty()
    fun android() = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    fun phone() = "${Build.MANUFACTURER} ${Build.MODEL}"

    fun write(app: App): String = buildString {
        val p = app.prefs; val s = app.store; val r = app.resources; val m = r.displayMetrics
        fun part(name: String, lines: List<String>) { append(name).append('\n'); lines.forEach { append("  ").append(it.replace("\n", "\n  ")).append('\n') }; append('\n') }
        val home = app.packageManager.resolveActivity(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName == app.packageName
        part("Mira ${version(app)}", listOf("Android ${android()}", phone(), "Screen ${m.widthPixels} x ${m.heightPixels}, density ${m.densityDpi}, font size ${r.configuration.fontScale}",
            "Language ${r.configuration.locales[0].toLanguageTag()}", "Default launcher: ${if (home) "yes" else "no"}", "In the background: ${background(app)}") + device(app))
        part("Permissions", Access.entries.map { "${it.name.lowercase()}: ${if (it.allowed(app)) "yes" else "no"}" })

        part("Notifications", BadgeService.report())
        val folders = s.items.filter { it.type == ItemType.FOLDER }
        part("Layout", listOf(
            "Pages: ${p[P.pageCount]}", "On the pages: ${s.items.count { it.container == Box.DESKTOP }}", "In the dock: ${s.items.count { it.container == Box.DOCK }}", "Widgets: ${s.items.count { it.type == ItemType.WIDGET }}",
            "Folders on the home screen: ${folders.size}", "Folders in the drawer: ${s.groups.count { it.type == GroupType.FOLDER }}", "Tabs in the drawer: ${s.groups.count { it.type != GroupType.FOLDER }}", "Levels of folders: ${deepest(s)}",
            "Apps: ${app.apps.all.size}, of those in other profiles: ${app.apps.all.count { it.profile != -1L }}", "Hidden apps: ${s.hidden.size}", "Apps with a name or icon of their own: ${s.overrides.size}",
        ) + (app.icons.aboutPack() ?: listOf("Icon pack: none")) + app.icons.aboutPhone())

        val saved = p.snapshot()
        part("Settings that were changed", P.all.sortedBy { it.key }.mapNotNull { x -> saved[x.key]?.takeIf { it != x.default }?.let { "${x.key}: ${shown(x, it)}" } }.ifEmpty { listOf("none") })
        part("How long things took", synchronized(times) { times.toList() }.ifEmpty { listOf("nothing noted yet") })
        part("When coming home was slow", synchronized(times) { slow.toList() }.ifEmpty { listOf("not since Mira started") })
        if (Build.VERSION.SDK_INT >= 30) { part("Why Mira ended", ended(app).ifEmpty { listOf("nothing noted") }); part("The last times that Mira ended", lately(app).ifEmpty { listOf("nothing noted") }) }
        part("Crashes", crashes(app).ifEmpty { listOf("none") })
    }.trimEnd() + "\n"

    /** Things about the phone that change how Mira looks or how fast it is. Which apps they belong to is left out. */
    private fun device(app: App): List<String> {
        fun number(name: String) = android.provider.Settings.Global.getFloat(app.contentResolver, name, 1f)
        val memory = ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val info = app.packageManager.getPackageInfo(app.packageName, 0); val night = app.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        fun day(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        return listOf(
            "System: ${Build.DISPLAY}", "Memory: ${memory.totalMem shr 20} MB${if (app.getSystemService(ActivityManager::class.java).isLowRamDevice) ", a phone with little" else ""}", "Of that for Mira at most: ${Runtime.getRuntime().maxMemory() shr 20} MB",
            "Screen updates: ${app.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(android.view.Display.DEFAULT_DISPLAY)?.refreshRate?.toInt()} per second",
            "Navigation: ${when (android.provider.Settings.Secure.getInt(app.contentResolver, "navigation_mode", -1)) { 0 -> "three buttons"; 1 -> "two buttons"; 2 -> "gestures"; else -> "unknown" }}",
            "Dark mode: ${if (night == android.content.res.Configuration.UI_MODE_NIGHT_YES) "yes" else "no"}", "Battery saver: ${if (app.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode) "yes" else "no"}",
            "Android's animations: windows ${number("window_animation_scale")}, changes ${number("transition_animation_scale")}, others ${number("animator_duration_scale")}",
            "Screen reader: ${if (app.getSystemService(android.view.accessibility.AccessibilityManager::class.java).isTouchExplorationEnabled) "yes" else "no"}",
            "Live wallpaper: ${if (android.app.WallpaperManager.getInstance(app).wallpaperInfo != null) "yes" else "no"}", "Mira installed ${day(info.firstInstallTime)}, updated ${day(info.lastUpdateTime)}")
    }

    /** Phones that save power by holding up what is not on the screen can make coming home slow. */
    private fun background(app: App): String = when {
        app.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName) -> "unrestricted"
        Build.VERSION.SDK_INT >= 28 && app.getSystemService(ActivityManager::class.java).isBackgroundRestricted -> "restricted"
        else -> "up to Android"
    }

    @androidx.annotation.RequiresApi(30)
    private fun ends(app: App) = app.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(app.packageName, 0, 20)
    @androidx.annotation.RequiresApi(30)
    private fun ended(app: App): List<String> = ends(app).groupingBy(::why).eachCount().map { (why, times) -> "$why: $times" }
    @androidx.annotation.RequiresApi(30)
    private fun why(x: ApplicationExitInfo) = when (x.reason) {
        ApplicationExitInfo.REASON_ANR -> "did not respond"
        ApplicationExitInfo.REASON_CRASH -> "crashed"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "crashed outside its own code"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Android needed the memory"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "used too much"
        ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> "closed by hand or updated"
        ApplicationExitInfo.REASON_EXIT_SELF -> "started anew for another language"
        UPDATED -> "updated"
        MEMORY_LIMIT -> "went over Android's limit for memory"
        else -> if (x.description?.contains("MemoryLimiter") == true) "went over Android's limit for memory" else "other reason ${x.reason}"
    }

    /**
     * When it was, whether Mira was on the screen, how much memory it had, and what Android says about it, the newest first. Android's words on a crash can hold
     * names and addresses, so those are left out, and so is any other app that it mentions.
     */
    @androidx.annotation.RequiresApi(30)
    private fun lately(app: App): List<String> = ends(app).take(ENDS).map { x ->
        val at = java.time.Instant.ofEpochMilli(x.timestamp).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().truncatedTo(ChronoUnit.SECONDS)
        // A closer reason is only found in the words that Android makes of all of it.
        val closer = Regex("""subreason=(\d+(?: \([A-Z _-]+\))?)""").find(x.toString())?.groupValues?.get(1)?.takeIf { !it.startsWith("0") }
        val said = x.description?.takeIf { x.reason != ApplicationExitInfo.REASON_CRASH }?.filter { it.code in 32..126 }?.replace(Regex("""[A-Za-z_]\w*(?:\.\w+)+(?:/[\w.$]+)?""")) { if (it.value.startsWith(app.packageName)) "Mira" else "another app" }?.take(200)
        val part = x.processName?.substringAfter(':', "")?.takeIf { it.isNotEmpty() }
        listOfNotNull("$at, ${why(x)}", closer?.let { "closer reason $it" }, part?.let { "only its part $it" }, if (x.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) "on the screen" else "not on the screen",
            (x.rss shr 10).takeIf { it > 0 }?.let { "$it MB in memory" }, said?.takeIf { it.isNotBlank() }?.let { "Android says: $it" }).joinToString(", ")
    }

    /** How many levels of folders there are, 0 without any. */
    private fun deepest(s: Store): Int {
        fun down(g: Group, seen: Set<Long>): Int = 1 + (g.apps.mapNotNull(Group::refId).mapNotNull { id -> s.groups.firstOrNull { it.id == id && it.id !in seen } }.maxOfOrNull { down(it, seen + it.id) } ?: 0)
        fun down(f: Item, seen: Set<Long>): Int {
            if (f.link < 0) return s.groups.firstOrNull { it.id == -f.link }?.let { down(it, setOf(it.id)) } ?: 1
            val o = s.owner(f); if (o.id in seen) return 0
            return 1 + (s.folderItems(o).filter { it.type == ItemType.FOLDER }.maxOfOrNull { down(it, seen + o.id) } ?: 0)
        }
        return maxOf(s.items.filter { it.type == ItemType.FOLDER }.maxOfOrNull { down(it, emptySet()) } ?: 0, s.groups.filter { it.type == GroupType.FOLDER }.maxOfOrNull { down(it, setOf(it.id)) } ?: 0)
    }

    /** The bug form with the first questions answered. The report itself is too long for an address, so it has to be pasted. */
    fun form(c: Context): Uri = Uri.parse(FORM).buildUpon().appendQueryParameter("template", "bug.yml")
        .appendQueryParameter("mira", version(c)).appendQueryParameter("android", android()).appendQueryParameter("phone", phone())
        .appendQueryParameter("icons", App.of(c).icons.aboutPack()?.first()?.substringAfter(": ") ?: "None").build()
}
