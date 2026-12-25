package app.miralauncher.service

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import app.miralauncher.settings.Access
import java.io.File
import java.util.concurrent.Executors

/**
 * An update ends Mira, and Android then sometimes shows the launcher that was used before it, until Home is pressed. If Mira was on the
 * screen, it comes back by itself. Newer versions of Android let the default launcher start its home screen for that. Android 10 and 11
 * refuse it while the other launcher runs, unless Mira's accessibility service is on: so Mira tries again as soon as that is connected.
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

/** Notes in a file whether any of Mira's screens can be seen, as nothing can be written any more once Mira is ended. */
object Shown : Application.ActivityLifecycleCallbacks {
    private val writer = Executors.newSingleThreadExecutor()
    private lateinit var file: File
    private var screens = 0
    val now get() = screens > 0
    /** Whether that was so when Mira was last ended. */
    var before = false
        private set

    fun watch(app: Application) { file = File(app.noBackupFilesDir, "shown"); before = file.exists(); screens = 0; app.registerActivityLifecycleCallbacks(this) }
    private fun note(on: Boolean) = writer.execute { if (on) try { file.createNewFile() } catch (_: java.io.IOException) { } else file.delete() }
    /** For tests: waits until the file is up to date. */
    @androidx.annotation.VisibleForTesting internal fun settle() { writer.submit { }.get() }

    override fun onActivityStarted(a: Activity) { if (screens++ == 0) note(true) }
    override fun onActivityStopped(a: Activity) { if (--screens == 0) note(false) }
    override fun onActivityCreated(a: Activity, s: Bundle?) = Unit
    override fun onActivityResumed(a: Activity) = Unit
    override fun onActivityPaused(a: Activity) = Unit
    override fun onActivitySaveInstanceState(a: Activity, s: Bundle) = Unit
    override fun onActivityDestroyed(a: Activity) = Unit
}
