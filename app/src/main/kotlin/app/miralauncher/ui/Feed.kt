package app.miralauncher.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.os.Process
import android.os.RemoteException
import app.miralauncher.model.P
import com.google.android.libraries.launcherclient.ILauncherOverlay
import com.google.android.libraries.launcherclient.ILauncherOverlayCallback

/**
 * The page before the first home page, drawn by another app: Google Discover, or any app offering the same service.
 * That app draws a window of its own over the launcher; this class only tells it how far to slide in.
 * Google's app accepts system launchers and debuggable builds only, and is not offered to others.
 */
class Feed(private val l: LauncherActivity, private val pkg: String, private val onProgress: (Float) -> Unit) : FeedPage {
    private var overlay: ILauncherOverlay? = null
    private var bound = false
    private var state = 0
    private var version = 1
    private var attached = false
    override var progress = 0f; private set
    override var ready = false; private set

    private val callback = object : ILauncherOverlayCallback.Stub() {
        override fun overlayScrollChanged(p: Float) = l.runOnUiThread { if (bound) { progress = p.coerceIn(0f, 1f); onProgress(progress) } }
        override fun overlayStatusChanged(status: Int) = l.runOnUiThread { ready = bound && status and 1 != 0; if (!ready) reset() }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName, b: IBinder) { overlay = ILauncherOverlay.Stub.asInterface(b); attach() }
        override fun onServiceDisconnected(n: ComponentName) = lost()
        // Without this, an update of the feed app would leave the page dead until the launcher restarts.
        override fun onBindingDied(n: ComponentName) { disconnect(); connect() }
        override fun onNullBinding(n: ComponentName) = disconnect()
    }

    private fun lost() { overlay = null; ready = false; attached = false; reset() }
    private fun reset() { if (progress != 0f) { progress = 0f; onProgress(0f) } }

    private inline fun call(f: ILauncherOverlay.() -> Unit) { try { overlay?.f() } catch (_: RemoteException) { lost() } }

    private fun connect() {
        if (bound) return
        val i = intent(l).setPackage(pkg)
        val info = l.packageManager.resolveService(i, PackageManager.GET_META_DATA)?.serviceInfo ?: return
        version = info.metaData?.getInt("service.api.version", 1) ?: 1
        bound = try { l.bindService(i, connection, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT) } catch (_: SecurityException) { false }
    }

    private fun disconnect() {
        if (bound) l.unbindService(connection)
        bound = false; lost()
    }

    private var told = false
    private fun night() = when (l.app.prefs[P.feedTheme]) { "LIGHT" -> false; "DARK" -> true; else -> l.look.night }

    /** Hands over the launcher's window, which the feed's own window is attached to. */
    override fun attach() {
        // The window hears of it before what is in it does, and this is not asked again.
        if (overlay == null || !l.window.decorView.isAttachedToWindow) return
        val params = l.window.attributes
        call {
            if (version < 3) windowAttached(params, callback, 1)
            else windowAttached2(Bundle().apply {
                putParcelable("layout_params", params); putParcelable("configuration", android.content.res.Configuration(l.resources.configuration).apply { uiMode = uiMode and MODE.inv() or if (night()) android.content.res.Configuration.UI_MODE_NIGHT_YES else android.content.res.Configuration.UI_MODE_NIGHT_NO }); putInt("client_options", 1)
            }, callback)
        }
        attached = true; told = night()
        tellState()
    }

    private fun tellState() {
        if (attached) call { if (version >= 4) setActivityState(state) else if (state and RESUMED != 0) onResume() else onPause() }
    }

    /** Tries again after an update of the feed app: while it is being replaced, Android says it does not exist. */
    override fun retry() { if (state and STARTED != 0) connect(); if (attached && told != night()) attach() }

    override fun onStart() { state = state or STARTED; connect(); tellState() }
    override fun onResume() { state = state or RESUMED; tellState() }
    override fun onPause() { state = state and RESUMED.inv(); tellState() }
    override fun onStop() { state = state and STARTED.inv(); tellState() }
    override fun destroy() { if (attached) call { windowDetached(l.isChangingConfigurations) }; disconnect() }

    override fun start() = call { startScroll() }
    override fun scroll(progress: Float) = call { onScroll(progress) }
    override fun end() = call { endScroll() }

    override fun open() = call { openOverlay(1) }
    override fun close(): Boolean { if (progress <= 0f) return false; call { closeOverlay(1) }; return true }

    companion object {
        const val GOOGLE = "com.google.android.googlequicksearchbox"
        private const val TRUSTED = android.content.pm.ApplicationInfo.FLAG_SYSTEM or android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE
        private const val MODE = android.content.res.Configuration.UI_MODE_NIGHT_MASK
        private const val STARTED = 1
        private const val RESUMED = 2

        private fun intent(c: Context) = Intent("com.android.launcher3.WINDOW_OVERLAY")
            .setData(Uri.parse("app://${c.packageName}:${Process.myUid()}?v=7&cv=9"))

        /** Installed apps that offer such a page: package to name. */
        fun providers(c: Context): Map<String, String> = c.packageManager.queryIntentServices(intent(c), 0)
            .filter { it.serviceInfo.packageName != GOOGLE || c.applicationInfo.flags and TRUSTED != 0 }
            .associate { it.serviceInfo.packageName to it.serviceInfo.applicationInfo.loadLabel(c.packageManager).toString() }
    }
}
