package app.miralauncher

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import app.miralauncher.model.*
import java.io.File
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/**
 * What a user can add to a bug report, which anyone may then read. It is put together from a list of harmless things. Nothing gets in
 * by default: a new setting that holds text shows up as "set" until it is added to [WORDS], and names, addresses and the text of
 * errors are never read in the first place. ReportTest guards this.
 */
object Report {
    private const val KEEP = 5
    private const val LINES = 24
    /** From here on, in milliseconds, coming home can be felt to take its time. */
    private const val SLOW = 300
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
        return chain.withIndex().joinToString("\n") { (i, x) -> (if (i == 0) "" else "caused by ") + x.javaClass.name + x.stackTrace.take(LINES / chain.size).joinToString("") { "\n  ${it.className}.${it.methodName}:${it.lineNumber}" } }
    }

    private fun crashes(c: Context) = file(c).takeIf { it.exists() }?.readText().orEmpty().split("\n\n").filter { it.isNotBlank() }

    // ---- The report -----------------------------------------------------------------------------------------------

    /** Settings with a fixed choice of words. The rest of those that hold text could name an app, a person or an address. */
    private val WORDS: Set<Pref<*>> by lazy {
        P.run { setOf(scrollEffect, wallpaperScroll, indicator, searchBar, searchBarLogo, searchBarButtons, searchBarAction, dockCorners, drawerStyle, drawerSearch, drawerTabStyle, drawerTabPosition, cardPlaces, cardMediaButtons,
            drawerPull, drawerMenu, drawerSort, drawerAnimation, drawerEffect, folderStyle, folderPreview, folderIconShape, folderTitleAt, folderScroll, folderAnimation, iconShape, missingShape, hideClock, iconStyle, appAnimation,
            orientation, nightMode, popupItems, nightTargets, searchProvider, searchTab, badgeStyle, badgePosition) + corners + gestures.values }
    }
    /** Even those only as long as they look like a word of Mira's own. */
    private val WORD = Regex("(action:)?[A-Z][A-Z0-9_]*(:\\d{1,3})?")

    private fun shown(x: Pref<*>, v: Any): String = when {
        v is Boolean || v is Float -> v.toString()
        v is Int -> if ("color" in x.key || x.key.endsWith("_background")) "#%08X".format(v) else v.toString()
        x !in WORDS -> "set"
        v is String && WORD.matches(v) -> v
        v is Set<*> && v.all { it is String && WORD.matches(it) } -> v.map { it.toString() }.sorted().toString()
        v == "" -> "none"
        else -> "set"
    }

    fun version(c: Context) = c.packageManager.getPackageInfo(c.packageName, 0).versionName.orEmpty()
    fun android() = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    fun phone() = "${Build.MANUFACTURER} ${Build.MODEL}"

    fun write(app: App, iconPack: Boolean = false): String = buildString {
        val p = app.prefs; val s = app.store; val r = app.resources; val m = r.displayMetrics
        fun part(name: String, lines: List<String>) { append(name).append('\n'); lines.forEach { append("  ").append(it.replace("\n", "\n  ")).append('\n') }; append('\n') }
        val home = app.packageManager.resolveActivity(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName == app.packageName
        part("Mira ${version(app)}", listOf("Android ${android()}", phone(), "Screen ${m.widthPixels} x ${m.heightPixels}, density ${m.densityDpi}, font size ${r.configuration.fontScale}",
            "Language ${r.configuration.locales[0].toLanguageTag()}", "Default launcher: ${if (home) "yes" else "no"}", "In the background: ${background(app)}"))

        val folders = s.items.filter { it.type == ItemType.FOLDER }; val n = { b: Boolean, w: String -> if (b) listOf(w) else emptyList() }
        part("Layout", listOf(
            "Pages: ${p[P.pageCount]}", "On the pages: ${s.items.count { it.container == Box.DESKTOP }}", "In the dock: ${s.items.count { it.container == Box.DOCK }}", "Widgets: ${s.items.count { it.type == ItemType.WIDGET }}",
            "Folders on the home screen: ${folders.size}", "Folders in the drawer: ${s.groups.count { it.type == GroupType.FOLDER }}", "Tabs in the drawer: ${s.groups.count { it.type != GroupType.FOLDER }}", "Levels of folders: ${deepest(s)}",
            "Hidden apps: ${s.hidden.size}", "Apps with a name or icon of their own: ${s.overrides.size}",
        ) + n(p[P.iconPack].isNotEmpty(), "Icon pack: ${if (iconPack) p[P.iconPack] else "yes"}"))

        val saved = p.snapshot()
        part("Settings that were changed", P.all.sortedBy { it.key }.mapNotNull { x -> saved[x.key]?.takeIf { it != x.default }?.let { "${x.key}: ${shown(x, it)}" } }.ifEmpty { listOf("none") })
        part("How long things took", synchronized(times) { times.toList() }.ifEmpty { listOf("nothing noted yet") })
        part("When coming home was slow", synchronized(times) { slow.toList() }.ifEmpty { listOf("not since Mira started") })
        if (Build.VERSION.SDK_INT >= 30) part("Why Mira ended", ended(app).ifEmpty { listOf("nothing noted") })
        part("Crashes", crashes(app).ifEmpty { listOf("none") })
    }.trimEnd() + "\n"

    /** Phones that save power by holding up what is not on the screen can make coming home slow. */
    private fun background(app: App): String = when {
        app.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName) -> "unrestricted"
        Build.VERSION.SDK_INT >= 28 && app.getSystemService(ActivityManager::class.java).isBackgroundRestricted -> "restricted"
        else -> "up to Android"
    }

    @androidx.annotation.RequiresApi(30)
    private fun ended(app: App): List<String> = app.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(app.packageName, 0, 20).groupingBy {
        when (it.reason) {
            ApplicationExitInfo.REASON_ANR -> "did not respond"
            ApplicationExitInfo.REASON_CRASH -> "crashed"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "crashed outside its own code"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "Android needed the memory"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "used too much"
            ApplicationExitInfo.REASON_USER_REQUESTED, ApplicationExitInfo.REASON_USER_STOPPED -> "closed by hand or updated"
            else -> "other reason ${it.reason}"
        }
    }.eachCount().map { (why, times) -> "$why: $times" }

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
        .appendQueryParameter("mira", version(c)).appendQueryParameter("android", android()).appendQueryParameter("phone", phone()).build()
}
