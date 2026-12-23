package app.miralauncher

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.inspector.WindowInspector
import androidx.annotation.RequiresApi

/**
 * From Android 12 to 15, Android itself can crash an app while it takes a long screenshot of it: ScrollCaptureConnection, which runs
 * within the app, clears what a request that is still waiting is about to use. Android 16 checks for that. Until then, no window of
 * Mira is offered for a long screenshot. Ordinary ones are not affected.
 */
object LongScreenshots {
    fun refuse(app: Application) { if (Build.VERSION.SDK_INT in 31..35) app.registerActivityLifecycleCallbacks(Watch) }

    /** Dialogs and menus are windows of their own. One that opens takes the focus from the one before it. */
    @RequiresApi(31)
    private fun mark(root: View) {
        if (root.scrollCaptureHint == NONE) return
        root.scrollCaptureHint = NONE
        root.viewTreeObserver.addOnWindowFocusChangeListener { focused -> if (!focused) WindowInspector.getGlobalWindowViews().forEach(::mark) }
    }
    @RequiresApi(31) private const val NONE = View.SCROLL_CAPTURE_HINT_EXCLUDE or View.SCROLL_CAPTURE_HINT_EXCLUDE_DESCENDANTS

    @RequiresApi(31)
    private object Watch : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(a: Activity, state: Bundle?) = mark(a.window.decorView)
        override fun onActivityStarted(a: Activity) {}
        override fun onActivityResumed(a: Activity) {}
        override fun onActivityPaused(a: Activity) {}
        override fun onActivityStopped(a: Activity) {}
        override fun onActivitySaveInstanceState(a: Activity, state: Bundle) {}
        override fun onActivityDestroyed(a: Activity) {}
    }
}
