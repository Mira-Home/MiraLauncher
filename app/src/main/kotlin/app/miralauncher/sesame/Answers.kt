package app.miralauncher.sesame

import android.app.Activity
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import app.miralauncher.R
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.BundleCompat
import app.miralauncher.App
import app.miralauncher.LongScreenshots
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.settings.SettingsActivity
import app.miralauncher.str
import java.io.FileNotFoundException
import java.io.IOException

/** What Sesame asks of the launcher it works with. Everyone else is turned away, and Sesame too until the user wants it. */
class SesameProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val c = context ?: return null; if (callingPackage != Sesame.PACKAGE) return null
        val app = App.of(c); val s = app.sesame; val out = Bundle()
        if (method == "getIntegrationEnabled") return out.apply { putBoolean(Sesame.ANSWER, s.wanted) }
        if (method == "setIntegrationEnabled") {
            val on = extras?.getBoolean(Sesame.ANSWER) == true
            // To begin is up to the user, in Mira's own settings; to end is always fine.
            if (on && !s.wanted) SesameActivity.settings(c) else if (!on) { app.prefs[P.sesame] = false }
            return out.apply { putBoolean(Sesame.ANSWER, on && s.wanted) }
        }
        out.putBoolean("isConnected", s.connected)
        if (method == "isConnected") return out.apply { putInt("versionCode", 10200); putString("versionName", "1.2.0"); putString("versionString", "1.2.0"); putString("buildType", "release"); putInt("buildNumber", 0) }
        var done = s.connected
        if (done) when (method) {
            "startShortcutInfoUpdate" -> if (arg.isNullOrEmpty()) done = false else s.tellSoon(arg)
            "getShortcutInfos" -> s.theirs(arg)?.let(out::putAll) ?: run { done = false }
            "updateConfigPackages" -> s.lookUp()
            "notifyLookFeelUpdated" -> Unit
            "pinShortcut" -> done = extras?.let { BundleCompat.getParcelable(it, "pinItemRequest", LauncherApps.PinItemRequest::class.java) }?.let { it.isValid && it.accept() } == true
            "unpinShortcut" -> done = unpin(app, extras?.getString("package").orEmpty(), extras?.getString("shortcutId").orEmpty())
            else -> done = false
        }
        return out.apply { putBoolean("success", done) }
    }

    /** One that is on the home screen, or used by a gesture there, stays. */
    private fun unpin(app: App, pkg: String, id: String): Boolean {
        if (pkg.isEmpty() || id.isEmpty()) return false
        fun used(t: Launchable?) = t is Launchable.Shortcut && t.pkg == pkg && t.id == id
        if (app.store.items.any { used(it.target) || used(it.swipeUp) || used(it.swipeDown) } || P.gestures.values.any { used(Launchable.parse(app.prefs[it])) }) return false
        val la = app.getSystemService(LauncherApps::class.java); val me = Process.myUserHandle()
        return try {
            val now = la.getShortcuts(LauncherApps.ShortcutQuery().setPackage(pkg).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED), me).orEmpty().map { it.id }
            la.pinShortcuts(pkg, now - id, me); true
        } catch (_: IllegalStateException) { false } catch (_: SecurityException) { false }
    }

    /** The picture of an app's own shortcut. */
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val app = App.of(context ?: throw FileNotFoundException()); val (pkg, id) = uri.pathSegments.takeIf { it.size == 3 }?.drop(1) ?: throw FileNotFoundException()
        if (callingPackage != Sesame.PACKAGE || !app.sesame.wanted || mode != "r") throw FileNotFoundException()
        val la = app.getSystemService(LauncherApps::class.java)
        val icon = try {
            la.getShortcuts(LauncherApps.ShortcutQuery().setPackage(pkg).setShortcutIds(listOf(id)).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST), Process.myUserHandle())
                ?.firstOrNull()?.let { la.getShortcutIconDrawable(it, 0) }
        } catch (_: IllegalStateException) { null } catch (_: SecurityException) { null } ?: throw FileNotFoundException()
        val side = (48 * app.resources.displayMetrics.density).toInt()
        return openPipeHelper(uri, "image/png", null, icon.toBitmap(side, side)) { to, _, _, _, b ->
            // Whoever reads may stop before the end.
            try { ParcelFileDescriptor.AutoCloseOutputStream(to).use { b!!.compress(Bitmap.CompressFormat.PNG, 100, it) } } catch (_: IOException) {}
        }
    }

    override fun getType(uri: Uri) = "image/png"
    override fun query(uri: Uri, a: Array<String>?, b: String?, c: Array<String>?, d: String?): Cursor? = null
    override fun insert(uri: Uri, v: ContentValues?): Uri? = null
    override fun delete(uri: Uri, a: String?, b: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, a: String?, b: Array<String>?) = 0

    companion object {
        /** The time of its last change is part of it, for a changed picture to be fetched again. */
        fun icon(c: Context, s: ShortcutInfo): Uri = Uri.Builder().scheme("content").authority("${c.packageName}.sesame-lib.icons").appendPath("shortcut_icon").appendPath(s.`package`).appendPath(s.id).appendQueryParameter("t", s.lastChangedTimestamp.toString()).build()
    }
}

/** Shows nothing. Sesame looks for this to find out whether a launcher knows it, and opens apps' own shortcuts through it. */
class SesameActivity : Activity() {
    @androidx.annotation.RequiresApi(28) override fun getMainExecutor() = LongScreenshots.guard(super.getMainExecutor())
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val s = App.of(this).sesame; val i = intent; val from = callingPackage
        if (from == Sesame.PACKAGE || from == packageName) when (i?.action) {
            Sesame.BEACON -> setResult(RESULT_OK, Intent(Sesame.BEACON).putExtra("isConnected", s.connected))
            CONFIRM -> settings(this)
            Sesame.RELAY -> if (s.wanted) Sesame.relayed(i, "")?.let { t ->
                try { getSystemService(LauncherApps::class.java).startShortcut(t.pkg, t.id, i.sourceBounds, null, Process.myUserHandle()) }
                catch (_: android.content.ActivityNotFoundException) {} catch (_: IllegalStateException) {} catch (_: SecurityException) {}
            }
        }
        finish()
    }

    companion object {
        private const val CONFIRM = "ninja.sesame.lib.bridge.v1.action.CONFIRM_INTEGRATION"
        fun settings(c: Context) = c.startActivity(Intent(c, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, "search").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** Asks whether Mira may show what Sesame has. Sesame's setup leads here, and learns of the answer. */
class SesameConsent : AppCompatActivity() {
    @androidx.annotation.RequiresApi(28) override fun getMainExecutor() = LongScreenshots.guard(super.getMainExecutor())
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); val app = App.of(this)
        if (callingPackage != Sesame.PACKAGE) { finish(); return }
        fun answer(on: Boolean) {
            app.prefs[P.sesame] = on; if (on) app.sesame.start() else app.sesame.stop()
            setResult(RESULT_OK, Intent().putExtra("package", packageName).putExtra(Sesame.ANSWER, on)); finish()
        }
        if (app.prefs[P.sesame]) return answer(true)
        AlertDialog.Builder(this).setTitle(str(R.string.sesame)).setMessage(str(R.string.sesame_ask))
            .setPositiveButton(str(R.string.sesame_allow)) { _, _ -> answer(true) }.setNegativeButton(android.R.string.cancel) { _, _ -> answer(false) }
            .setOnCancelListener { answer(false) }.show()
    }
}
