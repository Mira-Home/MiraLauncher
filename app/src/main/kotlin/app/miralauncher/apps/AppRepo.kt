package app.miralauncher.apps

import android.content.ComponentName
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import app.miralauncher.App
import app.miralauncher.Report
import app.miralauncher.backup.Themes
import app.miralauncher.model.GroupTree
import app.miralauncher.model.GroupType
import app.miralauncher.model.ItemType
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.model.shownGroups
import app.miralauncher.ui.Match
import java.text.Collator

/** [label] is what the user calls the app, [original] what it calls itself. */
class AppEntry(val info: LauncherActivityInfo, val profile: Long, val label: String, val original: String = label) {
    val component: ComponentName get() = info.componentName
    /** What search calls it: the name it came with, or the one that the user gave it. */
    fun inSearch(prefs: app.miralauncher.model.Prefs) = if (prefs[P.searchOriginal]) original.ifEmpty { label } else label
    val key = "${component.flattenToString()}#$profile"
    val target get() = Launchable.App(component, profile)
    val installed: Long get() = info.firstInstallTime
    /** What it is found by: the name the user gave it, and its own. */
    val names by lazy(LazyThreadSafetyMode.PUBLICATION) { listOf(label, original).distinct().map(Match::Name) }
}

/** A shortcut of an app, with what search finds it by. */
class Quick(val info: ShortcutInfo, val profile: Long) {
    val pkg: String get() = info.`package`
    val label = (info.shortLabel ?: info.id).toString()
    val name = Match.Name(label)
    val target get() = Launchable.Shortcut(pkg, info.id, profile, label)
    val key = listOf(pkg, info.id, profile, label)
}

/** Installed launchable apps across all profiles. Changed on the main thread only; an import looks things up from another one. */
class AppRepo(private val app: App) {
    val launcherApps: LauncherApps = app.getSystemService(LauncherApps::class.java)
    private val users: UserManager = app.getSystemService(UserManager::class.java)
    private var collator = Collator.getInstance()
    /** Names in the order of a dictionary in the user's language. */
    val byName: Comparator<String> get() = Comparator(collator::compare)

    /** The list and its indexes, always replaced together, so that no thread sees half of an update. */
    private class Listing(val all: List<AppEntry>) {
        val byKey = all.associateBy { it.key }
        val byPackage = all.groupBy { "${it.component.packageName}#${it.profile}" }
        fun find(key: String) = byKey[key] ?: byPackage["${key.substringBefore('/')}#${key.substringAfter('#', "-1")}"]?.singleOrNull()
    }
    @Volatile private var now = Listing(emptyList())
    val all get() = now.all
    private val offered = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    init {
        reload()
        launcherApps.registerCallback(object : LauncherApps.Callback() {
            override fun onPackageRemoved(p: String, u: UserHandle) { if (profileOf(u) == -1L) dismiss(p, true); refresh(p, u) }
            override fun onPackageAdded(p: String, u: UserHandle) { dismiss(p, false); refresh(p, u); Themes(this@AppRepo.app).arrived(); all.filter { it.component.packageName == p && user(it.profile) == u }.forEach { a -> onInstalled?.invoke(a) } }
            override fun onPackageChanged(p: String, u: UserHandle) = refreshIfSeen(listOf(p), u)
            override fun onPackagesAvailable(ps: Array<out String>, u: UserHandle, r: Boolean) = refreshIfSeen(ps.toList(), u)
            override fun onPackagesUnavailable(ps: Array<out String>, u: UserHandle, r: Boolean) = refreshIfSeen(ps.toList(), u)
        }, Handler(Looper.getMainLooper()))
    }

    /** The user gave an app another name. Android has nothing new to say, and reading every app again can take long. */
    fun renamed(key: String) = show(all.map { if (it.key == key) entry(it.info, it.profile) else it })

    var onInstalled: ((AppEntry) -> Unit)? = null

    /** Mira has changed something about an app that Android will only report in a while. */
    fun again(pkg: String) = refresh(pkg, Process.myUserHandle())
    private fun refresh(pkg: String, u: UserHandle) { app.icons.forget(pkg); reload(listOf(pkg), u); app.changed() }

    /** Everything about an app that can be seen in Mira. An updated app lies in a new folder. */
    private fun looks(pkg: String, profile: Long) = now.byPackage["$pkg#$profile"].orEmpty().map { listOf(it.component, it.original, it.info.applicationInfo.sourceDir, it.info.applicationInfo.enabled) }

    /**
     * Android reports every part of an app that is switched on or off, dozens of them after the phone has started. Few of those can be
     * seen, and drawing the home screen anew for each would get in the way of whoever is using it.
     */
    private fun refreshIfSeen(pkgs: List<String>, u: UserHandle) {
        val p = profileOf(u); val before = pkgs.map { looks(it, p) }
        reload(pkgs, u)
        val seen = pkgs.filterIndexed { i, pkg -> val w = widgetsChanged(pkg); looks(pkg, p) != before[i] || w }
        val pack = app.prefs[P.iconPack].let { it.isNotEmpty() && it in pkgs }
        if (pack) app.icons.changePack(updated = true) else seen.forEach(app.icons::forget)
        if (pack || seen.isNotEmpty()) app.changed()
    }

    /** What the widgets in use looked like to Android when their app last reported a change. */
    private val widgets = HashMap<String, List<Any?>>()
    /** Whether something happened to the widgets of an app that are on the home screen: it was updated, or they were switched on or off. */
    private fun widgetsChanged(pkg: String): Boolean {
        val used = app.store.items.mapNotNull { it.provider }.filter { it.packageName == pkg }.distinct().ifEmpty { return false }
        val now = used.map { c -> try { app.packageManager.getReceiverInfo(c, 0).applicationInfo.sourceDir } catch (_: PackageManager.NameNotFoundException) { null } }
        return widgets.put(pkg, listOf(used, now)) != listOf(used, now)
    }

    /** Main user is -1, as in backups. Other profiles use their stable serial number. */
    fun profileOf(u: UserHandle): Long = if (u == Process.myUserHandle()) -1 else users.getSerialNumberForUser(u)
    fun user(profile: Long): UserHandle = if (profile <= 0) Process.myUserHandle() else users.getUserForSerialNumber(profile) ?: Process.myUserHandle()

    private fun entry(i: LauncherActivityInfo, profile: Long): AppEntry {
        val own = i.label.toString()
        return AppEntry(i, profile, app.store.overrides["${i.componentName.flattenToString()}#$profile"]?.title ?: own, own)
    }
    /**
     * An app changes its own icon, for a holiday or to get attention, by switching to another start screen. What the user chose for the
     * app stays with it: its icon and name, whether it is hidden, and how often it is used.
     */
    private fun follow(read: List<Pair<LauncherActivityInfo, Long>>) {
        fun owner(key: String) = "${key.substringBefore('/')}#${key.substringAfterLast('#')}"
        val s = app.store; val lists = listOf(P.drawerKeep, P.cardMediaSkip)
        val kept = (s.overrides.keys + s.hidden + s.usage.keys + lists.flatMap { app.prefs[it] }).filter { '/' in it && '#' in it }.groupBy(::owner).ifEmpty { return }
        for ((who, there) in read.map { (i, p) -> "${i.componentName.flattenToString()}#$p" }.groupBy(::owner)) {
            val old = now.byPackage[who].orEmpty().mapTo(HashSet()) { it.key }
            for ((to, from) in moved(kept[who]?.toSet() ?: continue, old, there.toSet()).entries.groupBy({ it.value }, { it.key })) {
                s.move(from, to)
                for (l in lists) app.prefs[l].let { if (from.any(it::contains)) app.prefs[l] = it - from.toSet() + to }
            }
        }
    }
    private fun show(l: List<AppEntry>) { now = Listing(l.sortedWith { a, b -> collator.compare(a.label, b.label) }) }

    /** Reads every app and its name, which takes a while with many of them. */
    fun reload() {
        val began = android.os.SystemClock.uptimeMillis()
        offered.clear(); collator = Collator.getInstance()
        val read = launcherApps.profiles.flatMap { u -> val p = profileOf(u); launcherApps.getActivityList(null, u).map { it to p } }
        follow(read); show(read.map { (i, p) -> entry(i, p) })
        Report.took("Reading all apps", began)
    }

    /**
     * Reads only these apps again. Android reports changes at any time and in great number, whatever app is in use, and the thread this
     * runs on is the one that answers the Home button.
     */
    private fun reload(pkgs: List<String>, u: UserHandle) {
        val began = android.os.SystemClock.uptimeMillis()
        val p = profileOf(u)
        offered.keys.removeAll { it.substringBefore('/') in pkgs }
        val read = if (u in launcherApps.profiles) pkgs.flatMap { launcherApps.getActivityList(it, u) }.map { it to p } else emptyList()
        follow(read)
        show(all.filterNot { it.profile == p && it.component.packageName in pkgs } + read.map { (i, q) -> entry(i, q) })
        Report.took("Reading an app that changed", began)
    }

    operator fun get(key: String) = now.byKey[key]
    /** Whether an app has only this one start screen. */
    fun alone(e: AppEntry) = now.byPackage["${e.component.packageName}#${e.profile}"]?.size == 1
    /** The activity may have been renamed since a backup was made; one launcher activity is unambiguous. */
    fun find(t: Launchable.App): AppEntry? = now.find("${t.component.flattenToString()}#${t.profile}")
    /** The same for a key as groups store them. */
    fun find(key: String): AppEntry? = now.find(key)

    /** Whether a drawer folder or tab offers to install this app: it came with a backup, is not here, and the user has not turned it down. */
    fun offers(key: String): Boolean = app.prefs[P.drawerMissing] && find(key) == null && offered.getOrPut(key) {
        val pkg = key.substringBefore('/')
        key.endsWith("#-1") && android.content.ComponentName.unflattenFromString(key.substringBefore('#')) != null &&
            pkg !in app.prefs[P.drawerDismissed] && whyMissing(pkg).let { it == Missing.NOT_INSTALLED || it == Missing.ARCHIVED }
    }
    /** An app the user uninstalled or turned down is not offered again, until it has been installed once more. */
    fun dismiss(pkg: String, gone: Boolean) {
        val now = app.prefs[P.drawerDismissed]
        if (gone != pkg in now) app.prefs[P.drawerDismissed] = if (gone) now + pkg else now - pkg
        offered.clear()
    }

    companion object {
        /** A shortcut that is kept in a setting, alone or among others. */
        private val SHORTCUT = Regex("shortcut:[^\"\\\\]+")
        /** Which start screens of an app went where, of those that something is [kept] for. Left alone if that is not certain. */
        fun moved(kept: Set<String>, before: Set<String>, now: Set<String>): Map<String, String> {
            val lost = kept - now
            if (now.size == 1) return lost.associateWith { now.single() }
            val from = (before - now).singleOrNull(); val to = (now - before).singleOrNull()
            return if (from != null && to != null && from in lost) mapOf(from to to) else emptyMap()
        }
    }

    enum class Missing { NOT_INSTALLED, ARCHIVED, DISABLED, NO_ICON }

    /** Why an app from a backup is not in the list. */
    fun whyMissing(pkg: String): Missing {
        val pm = app.packageManager
        val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
        val i = try {
            if (android.os.Build.VERSION.SDK_INT >= 35) pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(flags.toLong() or PackageManager.MATCH_ARCHIVED_PACKAGES))
            else pm.getApplicationInfo(pkg, flags)
        } catch (_: PackageManager.NameNotFoundException) { return Missing.NOT_INSTALLED }
        return when {
            android.os.Build.VERSION.SDK_INT >= 35 && i.isArchived -> Missing.ARCHIVED
            i.flags and android.content.pm.ApplicationInfo.FLAG_INSTALLED == 0 -> Missing.NOT_INSTALLED
            !i.enabled -> Missing.DISABLED
            else -> Missing.NO_ICON
        }
    }

    /** Whether a profile is a work profile, as opposed to a second copy of an app or a private space. Only Android 15 can tell. */
    fun isWork(profile: Long): Boolean = profile > 0 && (android.os.Build.VERSION.SDK_INT < 35 ||
        launcherApps.getLauncherUserInfo(user(profile))?.userType.let { it == null || it == UserManager.USER_TYPE_PROFILE_MANAGED })

    /** The apps of the main list. */
    fun visible() = all.filter { it.key !in app.store.hidden }
    /** All but the apps that are really hidden: taken off the main list, and in no folder or tab either. Those in one were only put away. */
    fun known(): List<AppEntry> {
        val s = app.store; val p = app.prefs; if (s.hidden.isEmpty()) return all
        val shown = app.shownGroups(); val tree = GroupTree(shown); val tabs = shown.filter { p[P.drawerTabs] && it.type != GroupType.FOLDER }
        val put = (tree.top(p[P.drawerKeep], p[P.drawerAway]) + tabs).flatMap { tree.appsIn(it.id) }.mapNotNullTo(HashSet()) { find(it)?.key }
        val home = s.items.filter { it.type == ItemType.FOLDER }.mapTo(HashSet()) { it.id }
        s.items.filter { it.container in home }.mapNotNullTo(put) { (it.target as? Launchable.App)?.let(::find)?.key }
        return all.filter { it.key !in s.hidden || it.key in put }
    }
    /** What typing in a search box looks through. Hiding an app tidies the drawer; it should still be possible to find it. */
    fun searchable() = if (app.prefs[P.searchHidden]) all else known()
    /** What typing [q] finds, best first. */
    fun matching(q: String) = Match.apps(searchable(), q) { app.store.usage[it.key]?.count ?: 0 }
    fun frequent(n: Int) = known().filter { it.key in app.store.usage }.sortedByDescending { app.store.usage[it.key]!!.count }.take(n)
    /** Shortcuts of apps, opened from anywhere in Mira, that are used the most. */
    fun frequentShortcuts(n: Int): List<Launchable.Shortcut> = app.store.usage.entries.filter { it.key.startsWith("shortcut:") }.sortedByDescending { it.value.count }
        .mapNotNull { Launchable.parse(it.key) as? Launchable.Shortcut }.filter { s -> all.any { it.component.packageName == s.pkg && it.profile == s.profile } }.distinctBy { it.pkg to it.id }.take(n)
    fun recent(n: Int) = known().filter { it.key in app.store.usage }.sortedByDescending { app.store.usage[it.key]!!.last }.take(n)
    fun newest(n: Int) = known().sortedByDescending { it.installed }.take(n)

    /** The shortcuts of all apps, as they were when they were last read. Those of other profiles are not kept, as such a profile may be locked by now. */
    @Volatile var quicks = emptyList<Quick>(); private set
    /** Reads the shortcuts of all apps. There can be hundreds, and Android may take its time, so this is not for the main thread. */
    fun readQuicks(): List<Quick> = hold().run { launcherApps.profiles.flatMap { u -> profileOf(u).let { p -> shortcuts(null, p).map { Quick(it, p) } } }.also { all -> quicks = all.filter { it.profile == -1L } } }

    /** The shortcuts that the user has put somewhere in Mira: on the home screen, in a folder or on a gesture. Null until that has been looked up. */
    @Volatile private var used: Set<Triple<String, String, Long>>? = null
    private val main = Handler(Looper.getMainLooper())
    private val look = Runnable {
        val all = app.store.items.flatMap { listOf(it.target, it.swipeUp, it.swipeDown) } + P.all.flatMap { p -> (app.prefs[p] as? String)?.let { SHORTCUT.findAll(it) }.orEmpty().map { Launchable.parse(it.value) } }
        all.filterIsInstance<Launchable.Shortcut>().mapTo(HashSet()) { Triple(it.pkg, it.id, it.profile) }.let { if (it != used) { used = it; if (it.isNotEmpty()) pins.execute(::hold) } }
    }
    private val pins = java.util.concurrent.Executors.newSingleThreadExecutor()
    /** The layout or a setting has changed. That comes in bursts. */
    private val edited: () -> Unit = { main.removeCallbacks(look); main.postDelayed(look, 500) }
    init { app.editListeners += edited; edited() }

    /** Has Android keep the shortcuts that the user has put somewhere. Otherwise, they are gone as soon as their app offers others. Not for the main thread. */
    private fun hold() {
        for ((where, mine) in used.orEmpty().groupBy { it.first to it.third }) {
            val there = ask(where.first, where.second, null); val (kept, others) = there.partition { it.isPinned }
            val more = mine.map { it.second }.filter { id -> others.any { it.id == id } }.ifEmpty { continue }
            try { launcherApps.pinShortcuts(where.first, kept.map { it.id } + more, user(where.second)) } catch (_: IllegalStateException) { } catch (_: SecurityException) { } // The profile is locked, or Mira is not the home app any more.
        }
    }

    /**
     * The shortcuts of [pkg], or of all apps. Android also keeps those that were on the home screen once, whether or not they still lead anywhere. If their
     * app does not offer them any more, only those that the user still has somewhere are among these, and none that the app offers under the same name again.
     */
    fun shortcuts(pkg: String?, profile: Long, ids: List<String>? = null): List<ShortcutInfo> {
        val all = ask(pkg, profile, ids); if (ids != null) return all
        val (old, now) = all.partition { it.isPinned && !it.isDynamic && !it.isDeclaredInManifest }; if (old.isEmpty()) return all
        fun name(s: ShortcutInfo) = s.`package` to s.shortLabel?.toString()
        val names = now.mapTo(HashSet(), ::name); val out = old.filterTo(HashSet()) { name(it) in names || used?.contains(Triple(it.`package`, it.id, profile)) == false }
        return all.filter { it !in out }
    }

    private fun ask(pkg: String?, profile: Long, ids: List<String>?): List<ShortcutInfo> {
        if (!launcherApps.hasShortcutHostPermission()) return emptyList()
        val q = LauncherApps.ShortcutQuery().setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
        )
        if (pkg != null) q.setPackage(pkg)
        if (ids != null) q.setShortcutIds(ids)
        return try {
            launcherApps.getShortcuts(q, user(profile)).orEmpty().filter { it.isEnabled }.sortedBy { it.rank }
        } catch (_: IllegalStateException) { // profile is locked
            emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }
    }
}
