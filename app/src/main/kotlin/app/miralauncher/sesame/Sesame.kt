package app.miralauncher.sesame

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.Parcelable
import android.os.Process
import android.os.UserManager
import app.miralauncher.App
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import java.net.URISyntaxException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Something Sesame offers: a chat, a playlist, a page of settings, or whatever else its user has made a shortcut for. */
class SesameShortcut(val id: String, val type: String, val pkg: String, val activity: String, val label: String, val html: String, val icon: Uri?, val actions: List<Act>) {
    class Act(val id: String, val rank: Int, val category: String, val type: Int, val label: String, val icon: String, val intent: String, val search: Boolean)
}

/**
 * Sesame is an app of its own that finds shortcuts within other apps, and lets its user make more. It answers launchers through a
 * service. What is said is laid down here, in the order in which Sesame expects it; none of its own code is part of Mira.
 */
class Sesame(private val app: App) {
    @Volatile private var service: IBinder? = null
    private var bound = false
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "sesame").apply { isDaemon = true } }
    private val ui = Handler(Looper.getMainLooper())
    /** The apps that Sesame's user can make shortcuts for. */
    @Volatile private var makes = emptySet<String>()

    val installed get() = try { app.packageManager.getApplicationInfo(PACKAGE, 0).enabled } catch (_: PackageManager.NameNotFoundException) { false }
    val wanted get() = app.prefs[P.sesame]
    val connected get() = wanted && service?.isBinderAlive == true

    private val line = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName, b: IBinder) { service = b; worker.execute { lookUp(); note("connected, takes new shortcuts for ${makes.size} apps"); tell(null) } }
        // Android restores the connection by itself in this case, but not in the two below.
        override fun onServiceDisconnected(n: ComponentName) { service = null }
        override fun onBindingDied(n: ComponentName) = stop()
        override fun onNullBinding(n: ComponentName) = stop()
    }

    /** Connects if the user wants that, and does nothing if that has been done. */
    fun start() {
        if (bound || !wanted || !installed) return
        bound = try { app.bindService(Intent().setClassName(PACKAGE, SERVICE), line, Context.BIND_AUTO_CREATE) } catch (_: SecurityException) { false }
        // Android keeps even a connection that came to nothing until it is given up.
        if (!bound) try { app.unbindService(line) } catch (_: IllegalArgumentException) {}
    }

    fun stop() { service = null; makes = emptySet(); if (bound) { bound = false; app.unbindService(line) } }

    // ---- What Mira asks -------------------------------------------------------------------------------------------

    /** Shortcuts and contacts that fit what is typed. Tells [then] on the main thread, or never if there is no answer. */
    fun search(q: String, n: Int, then: (List<SesameShortcut>) -> Unit) {
        if (!connected || q.isBlank()) return
        worker.execute { list(SEARCH) { writeString(q); writeInt(n); writeStringArray(KINDS) }?.let { found -> ui.post { then(found) } } }
    }

    /** What Sesame has for one app, the most used first. Waited for only briefly, so that a menu opens at once whatever Sesame is up to. */
    fun of(pkg: String, n: Int): List<SesameShortcut> {
        if (!connected) return emptyList()
        val answer = worker.submit<List<SesameShortcut>?> { list(OF_APP) { writeString(pkg); writeInt(n); writeStringArray(KINDS) } }
        return try { answer.get(200, TimeUnit.MILLISECONDS) } catch (_: TimeoutException) { null } catch (_: ExecutionException) { null }.orEmpty()
    }

    /** The place in Sesame for making shortcuts for an app, if it has one. */
    fun maker(pkg: String): Intent? = if (!connected || pkg !in makes) null else open().putExtra("package", pkg)
    fun open(): Intent = signed(Intent("ninja.sesame.app.action.OPEN_SETTINGS").setPackage(PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    /** What to open for a shortcut, in a form that works from the home screen too. */
    fun target(s: SesameShortcut): Launchable? {
        val act = s.actions.minByOrNull { it.rank }
        val i = act?.let { ask(ACTION, { writeInt(1); write(it) }) { if (readInt() == 0) null else Intent.CREATOR.createFromParcel(this) } ?: it.intent.toIntent() }
        if (i != null && i.getStringExtra("relay_type") == "shortcutInfo") return relayed(i, s.label)
        return i?.let { Launchable.Launch(if (it.`package` == PACKAGE || it.component?.packageName == PACKAGE) signed(it) else it, s.label) }
    }

    /** Lets Sesame know what was opened, for it to put that first another time. */
    fun opened(s: SesameShortcut) { val act = s.actions.minByOrNull { it.rank } ?: return; worker.execute { ask(OPENED, { writeInt(1); write(act) }) {} } }

    /** Asks Sesame whether its user has agreed to Mira. Not for the main thread. */
    fun agreed(): Boolean = try {
        app.contentResolver.query(Uri.parse("content://ninja.sesame.app.provider.config/integration").buildUpon().appendQueryParameter("package", app.packageName).build(), null, null, null, null)
            ?.use { c -> c.moveToNext() && c.getColumnIndex("enabled").let { it >= 0 && c.getString(it).toBoolean() } } ?: false
    } catch (_: RuntimeException) { false }

    /** Sesame asks its user, and answers with [ANSWER]. */
    fun question(on: Boolean): Intent = Intent("ninja.sesame.app.action.ENABLE_INTEGRATION").setPackage(PACKAGE).putExtra("package", app.packageName).putExtra(ANSWER, on)

    fun lookUp() { makes = ask(MAKES, {}) { createStringArrayList() }.orEmpty().toSet() }

    /** Android shows the shortcuts of apps only to the launcher, so Sesame has them from here. */
    fun tell(pkg: String?) {
        val b = theirs(pkg) ?: return
        ask(TAKE, { writeString(pkg); writeInt(1); b.writeToParcel(this, 0) }) {}
    }
    fun tellSoon(pkg: String) { if (connected) worker.execute { tell(pkg) } }

    fun theirs(pkg: String?): Bundle? {
        val la = app.getSystemService(LauncherApps::class.java)
        val all = try {
            if (!la.hasShortcutHostPermission()) return null
            la.getShortcuts(LauncherApps.ShortcutQuery().setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST).apply { if (!pkg.isNullOrEmpty()) setPackage(pkg) }, Process.myUserHandle()).orEmpty()
        } catch (_: IllegalStateException) { return null } catch (_: SecurityException) { return null }
        val me = app.getSystemService(UserManager::class.java).getSerialNumberForUser(Process.myUserHandle())
        return Bundle().apply {
            putParcelableArray("shortcuts", all.toTypedArray<Parcelable>())
            putStringArray("icons", all.map { SesameProvider.icon(app, it).toString() }.toTypedArray())
            putStringArray("intents", all.map { relay(it, me).toUri(Intent.URI_INTENT_SCHEME) }.toTypedArray())
        }
    }

    private fun relay(s: ShortcutInfo, user: Long) = Intent(RELAY).setClass(app, SesameActivity::class.java).putExtra("relay_type", "shortcutInfo").putExtra("package", s.`package`).putExtra("shortcut_id", s.id).putExtra("user_serial", user)

    /** Says who is asking, which Sesame cannot tell otherwise. */
    private fun signed(i: Intent) = i.putExtra("packageAuth", PendingIntent.getActivity(app, 0, Intent().setPackage(app.packageName), PendingIntent.FLAG_IMMUTABLE))

    // ---- How it is said -------------------------------------------------------------------------------------------

    private fun list(code: Int, say: Parcel.() -> Unit) = ask(code, say) { val n = readInt(); note("answers request $code with $n"); if (n < 0) emptyList() else (0 until n).mapNotNull { if (readInt() == 0) null else shortcut() } }

    /** Null if Sesame is gone or did not understand. */
    private fun <T> ask(code: Int, say: Parcel.() -> Unit, hear: Parcel.() -> T): T? {
        val to = service ?: return null
        val out = Parcel.obtain(); val back = Parcel.obtain()
        return try {
            out.writeInterfaceToken(NAME); out.say()
            if (!to.transact(code, out, back, 0)) { note("does not know request $code"); return null }
            back.readException(); back.hear()
        } catch (e: android.os.RemoteException) { note("is gone, at request $code: $e"); null } catch (e: RuntimeException) { note("turned down request $code: $e"); null } finally { out.recycle(); back.recycle() }
    }

    /** Into Android's log. Says nothing of what was typed or found. */
    private fun note(what: String) = android.util.Log.w("Sesame", what)

    companion object {
        const val PACKAGE = "ninja.sesame.app.edge"
        const val SERVICE = "ninja.sesame.lib.bridge.v1_1.SesameConnect"
        const val ANSWER = "isIntegrationEnabled"
        const val RELAY = "ninja.sesame.lib.bridge.v1.action.RELAY"
        const val BEACON = "ninja.sesame.lib.bridge.v1.action.BEACON"
        const val NAME = "ninja.sesame.lib.bridge.v1_1.ISesameConnect"
        const val OF_APP = 1; const val SEARCH = 3; const val MAKES = 6; const val ACTION = 7; const val OPENED = 8; const val TAKE = 13
        /** Shortcuts made by Sesame or its user, what apps offer just now, and people. */
        private val KINDS = arrayOf("deepLink", "tempDeepLink", "contact")

        fun String.toIntent(): Intent? = if (isEmpty()) null else try { Intent.parseUri(this, Intent.URI_INTENT_SCHEME) } catch (_: URISyntaxException) { null }

        /** One of an app's own shortcuts, which only the launcher can open. */
        fun relayed(i: Intent, label: String): Launchable.Shortcut? {
            val pkg = i.getStringExtra("package"); val id = i.getStringExtra("shortcut_id")
            return if (pkg.isNullOrEmpty() || id.isNullOrEmpty()) null else Launchable.Shortcut(pkg, id, -1, label)
        }

        fun Parcel.write(a: SesameShortcut.Act) { writeString(a.id); writeInt(a.rank); writeString(a.category); writeInt(a.type); writeString(a.label); writeString(a.icon); writeString(a.intent); writeInt(if (a.search) 1 else 0) }
        private fun Parcel.act() = SesameShortcut.Act(text(), readInt(), text(), readInt(), text(), text(), text(), readInt() != 0)
        private fun Parcel.text() = readString().orEmpty()
        fun Parcel.write(s: SesameShortcut) {
            writeString(s.id); writeString(s.type); writeString(s.pkg); writeString(s.activity); writeString(s.label); writeString(s.html); writeString(s.icon?.toString())
            writeInt(s.actions.size); s.actions.forEach { writeInt(1); write(it) }
        }
        fun Parcel.shortcut(): SesameShortcut {
            val t = List(6) { text() }; val icon = text()
            val n = readInt(); val acts = if (n < 0) emptyList() else (0 until n).mapNotNull { if (readInt() == 0) null else act() }
            return SesameShortcut(t[0], t[1], t[2], t[3], t[4].ifEmpty { t[0] }, t[5], icon.takeIf { it.isNotEmpty() }?.let(Uri::parse), acts)
        }
    }
}
