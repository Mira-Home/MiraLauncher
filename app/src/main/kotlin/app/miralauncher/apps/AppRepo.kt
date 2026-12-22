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
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import java.text.Collator

class AppEntry(val info: LauncherActivityInfo, val profile: Long, val label: String) {
    val component: ComponentName get() = info.componentName
    val key = "${component.flattenToString()}#$profile"
    val target get() = Launchable.App(component, profile)
    val installed: Long get() = info.firstInstallTime
}

/** Installed launchable apps across all profiles. Changed on the main thread only; an import looks things up from another one. */
class AppRepo(private val app: App) {
    val launcherApps: LauncherApps = app.getSystemService(LauncherApps::class.java)
    private val users: UserManager = app.getSystemService(UserManager::class.java)
    private val collator = Collator.getInstance()

    /** The list and its indexes, always replaced together, so that no thread sees half of an update. */
    private class Listing(val all: List<AppEntry>) {
        val byKey = all.associateBy { it.key }
        val byPackage = all.groupBy { "${it.component.packageName}#${it.profile}" }
        fun find(key: String) = byKey[key] ?: byPackage["${key.substringBefore('/')}#${key.substringAfter('#', "-1")}"]?.singleOrNull()
    }
    @Volatile private var now = Listing(emptyList())
    val all get() = now.all

    init {
        reload()
        launcherApps.registerCallback(object : LauncherApps.Callback() {
            override fun onPackageRemoved(p: String, u: UserHandle) = refresh(p)
            override fun onPackageAdded(p: String, u: UserHandle) { refresh(p); all.filter { it.component.packageName == p && user(it.profile) == u }.forEach { a -> onInstalled?.invoke(a) } }
            override fun onPackageChanged(p: String, u: UserHandle) = refresh(p)
            override fun onPackagesAvailable(ps: Array<out String>, u: UserHandle, r: Boolean) = refresh(null)
            override fun onPackagesUnavailable(ps: Array<out String>, u: UserHandle, r: Boolean) = refresh(null)
        }, Handler(Looper.getMainLooper()))
    }

    var onInstalled: ((AppEntry) -> Unit)? = null

    private fun refresh(pkg: String?) { app.icons.forget(pkg); reload(); app.changed() }

    /** Main user is -1, as in backups. Other profiles use their stable serial number. */
    fun profileOf(u: UserHandle): Long = if (u == Process.myUserHandle()) -1 else users.getSerialNumberForUser(u)
    fun user(profile: Long): UserHandle = if (profile <= 0) Process.myUserHandle() else users.getUserForSerialNumber(profile) ?: Process.myUserHandle()

    fun reload() {
        now = Listing(launcherApps.profiles.flatMap { u ->
            val p = profileOf(u)
            launcherApps.getActivityList(null, u).map { i ->
                val key = "${i.componentName.flattenToString()}#$p"
                AppEntry(i, p, app.store.overrides[key]?.title ?: i.label.toString())
            }
        }.sortedWith { a, b -> collator.compare(a.label, b.label) })
    }

    operator fun get(key: String) = now.byKey[key]
    /** The activity may have been renamed since a backup was made; one launcher activity is unambiguous. */
    fun find(t: Launchable.App): AppEntry? = now.find("${t.component.flattenToString()}#${t.profile}")
    /** The same for a key as groups store them. */
    fun find(key: String): AppEntry? = now.find(key)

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

    fun visible() = all.filter { it.key !in app.store.hidden }
    /** What typing in a search box looks through. Hiding an app tidies the drawer; it should still be possible to find it. */
    fun searchable() = if (app.prefs[P.searchHidden]) all else visible()
    fun frequent(n: Int) = visible().filter { it.key in app.store.usage }.sortedByDescending { app.store.usage[it.key]!!.count }.take(n)
    fun recent(n: Int) = visible().filter { it.key in app.store.usage }.sortedByDescending { app.store.usage[it.key]!!.last }.take(n)
    fun newest(n: Int) = visible().sortedByDescending { it.installed }.take(n)

    fun shortcuts(pkg: String?, profile: Long, ids: List<String>? = null): List<ShortcutInfo> {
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
