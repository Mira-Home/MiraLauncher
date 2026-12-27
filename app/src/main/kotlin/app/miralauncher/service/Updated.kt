package app.miralauncher.service

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import app.miralauncher.settings.Access
import java.io.File
import java.util.concurrent.Executors

/**
 * An update ends Mira, and Android then shows the launcher that was used before it, if that still runs, until Home is pressed. If Mira was
 * on the screen, it comes back by itself. Most versions of Android let the default launcher start its home screen for that. Android 10,
 * 11 and 12 refuse it, unless Mira's accessibility service is on: so Mira tries again as soon as that is connected.
 */
class Updated : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_MY_PACKAGE_REPLACED) { at = SystemClock.elapsedRealtime(); back(c) } }

    companion object {
        /** Not a press of the Home button. */
        const val EXTRA_BACK = "back"
        private const val SOON = 5000L
        /** When Android told of an update. */
        private var at: Long? = null

        /** Mira's accessibility service is connected, which also happens without an update. */
        fun connected(c: Context) { at?.let { if (SystemClock.elapsedRealtime() - it < SOON) back(c) } }

        private fun back(c: Context) {
            val home = Access.HOME.allowed(c); Log.i("Mira", "After an update: on the screen before it ${Shown.before}, now ${Shown.now}, default launcher $home")
            if (Shown.now || !Shown.before || !home) return
            // Without a component, as Android takes it for a home screen only then.
            c.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(c.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(EXTRA_BACK, true))
        }
        /** For tests: as in a new process. */
        @androidx.annotation.VisibleForTesting internal fun forget() { at = null }
    }
}

/** Whether any of Mira's screens can be seen. That is noted in a file, as nothing can be written any more once Mira is ended. */
object Shown : Application.ActivityLifecycleCallbacks {
    private val writer = Executors.newSingleThreadExecutor()
    private lateinit var file: File
    private var screens = 0
    val now get() = screens > 0
    /** Whether that was so when Mira was last ended. */
    var before = false
        private set

    fun watch(app: Application) { main.removeCallbacks(afresh); old = false; file = File(app.noBackupFilesDir, "shown"); before = file.exists(); screens = 0; app.registerActivityLifecycleCallbacks(this) }
    private fun note(on: Boolean) = writer.execute { if (on) try { file.createNewFile() } catch (_: java.io.IOException) { } else file.delete() }
    /** For tests: waits until the file is up to date. */
    @androidx.annotation.VisibleForTesting internal fun settle() { writer.submit { }.get() }

    /**
     * Mira has another language. Android 13 and newer keep from one such change to the next what kind of screen the process had last. A home screen is one
     * kind and its settings are another, and if it is not the same again, Android fails and the language stays as it is. A new process has nothing of that,
     * so Mira starts anew as soon as nobody sees it. With its accessibility service on, Android does not keep it, and would take a restart for a crash.
     */
    fun renew() { if (Build.VERSION.SDK_INT < 33) return; old = true; if (!now) soon() }
    private var old = false
    private val main = Handler(Looper.getMainLooper())
    private val afresh = Runnable { if (old && !now && ActionService.instance == null) end() }
    private fun soon() { main.removeCallbacks(afresh); main.postDelayed(afresh, REST) }
    /** Android starts Mira again when it is needed. */
    @androidx.annotation.VisibleForTesting internal var end: () -> Unit = { Log.i("Mira", "Starts anew after a change of language"); kotlin.system.exitProcess(0) }
    /** By then everything is stored that was changed last. */
    private const val REST = 3000L

    override fun onActivityStarted(a: Activity) { main.removeCallbacks(afresh); if (screens++ == 0) note(true) }
    override fun onActivityStopped(a: Activity) { if (--screens == 0) { note(false); if (old) soon() } }
    override fun onActivityCreated(a: Activity, s: Bundle?) = Unit
    override fun onActivityResumed(a: Activity) = Tongue.check(a)
    override fun onActivityPaused(a: Activity) = Unit
    override fun onActivitySaveInstanceState(a: Activity, s: Bundle) = Unit
    override fun onActivityDestroyed(a: Activity) = Unit
}
