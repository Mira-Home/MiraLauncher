package app.miralauncher

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import app.miralauncher.apps.AppRepo
import app.miralauncher.icons.Icons
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.model.Store

class App : Application() {
    val prefs by lazy { Prefs(this) }
    val store by lazy { Store(this).also { it.onEdit = ::edited } }
    val apps by lazy { AppRepo(this) }
    val icons by lazy { Icons(this) }

    /** Called when settings or layout were changed outside the launcher screen. */
    val listeners = LinkedHashSet<() -> Unit>()
    fun changed() = listeners.toList().forEach { it() }

    /** Called as soon as a setting or the layout changes, wherever that happens. */
    val editListeners = LinkedHashSet<() -> Unit>()
    private fun edited() = editListeners.toList().forEach { it() }

    /** Kept here because Android itself holds on to it only loosely. */
    private val onSetting = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == P.iconPack.key) icons.changePack() else if (key == P.packShape.key) Unit // found out by the icons themselves
        else if (key == null || key.startsWith("icon_") || key.startsWith("night_") || key == P.folderIconShape.key || key == P.glass.key) icons.refresh()
        if (key != P.clockHidden.key) edited() // that one notes what is, not what the user wants
    }

    override fun onCreate() { super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: android.app.Activity, b: android.os.Bundle?) {}
            override fun onActivityStarted(a: android.app.Activity) {}
            override fun onActivityResumed(a: android.app.Activity) { a.window.decorView.post { Stuck.follow() } }
            override fun onActivityPaused(a: android.app.Activity) {}
            override fun onActivityStopped(a: android.app.Activity) {}
            override fun onActivitySaveInstanceState(a: android.app.Activity, b: android.os.Bundle) {}
            override fun onActivityDestroyed(a: android.app.Activity) {}
        }); Report.watch(this); app.miralauncher.backup.Themes(this).endTrial(); prefs.sp.registerOnSharedPreferenceChangeListener(onSetting) }

    // Every window is made with one of these.
    override fun createConfigurationContext(o: android.content.res.Configuration) = LongScreenshots.guard(super.createConfigurationContext(o))
    override fun createDisplayContext(d: android.view.Display) = LongScreenshots.guard(super.createDisplayContext(d))

    companion object {
        fun of(c: Context) = c.applicationContext as App
    }
}
