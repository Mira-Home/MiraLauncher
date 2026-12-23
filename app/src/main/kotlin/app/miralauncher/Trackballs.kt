package app.miralauncher

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.View
import android.view.inspector.WindowInspector

/** Experiment: movements of a trackball are handed over at once instead of in batches. */
@androidx.annotation.RequiresApi(30)
object Trackballs : Application.ActivityLifecycleCallbacks {
    fun start(app: Application) { if (android.provider.Settings.Global.getInt(app.contentResolver, "mira_at_once", 0) == 1) { android.util.Log.i("ATONCE", "on"); app.registerActivityLifecycleCallbacks(this) } }
    private val seen = java.util.WeakHashMap<View, Unit>()
    private fun mark(v: View) {
        if (seen.put(v, Unit) != null) return
        val ask = { v.requestUnbufferedDispatch(android.view.InputDevice.SOURCE_CLASS_TRACKBALL) }
        if (v.isAttachedToWindow) ask()
        v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener { override fun onViewAttachedToWindow(x: View) = ask(); override fun onViewDetachedFromWindow(x: View) {} })
        v.viewTreeObserver.addOnWindowFocusChangeListener { WindowInspector.getGlobalWindowViews().forEach(::mark) }
    }
    override fun onActivityCreated(a: Activity, state: Bundle?) = mark(a.window.decorView)
    override fun onActivityStarted(a: Activity) {}
    override fun onActivityResumed(a: Activity) {}
    override fun onActivityPaused(a: Activity) {}
    override fun onActivityStopped(a: Activity) {}
    override fun onActivitySaveInstanceState(a: Activity, state: Bundle) {}
    override fun onActivityDestroyed(a: Activity) {}
}
