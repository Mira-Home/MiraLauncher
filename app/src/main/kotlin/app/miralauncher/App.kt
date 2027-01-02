package app.miralauncher

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import app.miralauncher.apps.AppRepo
import app.miralauncher.backup.Themes
import app.miralauncher.icons.Icons
import app.miralauncher.model.Item
import app.miralauncher.model.Launchable
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.model.Store

class App : Application() {
    val prefs by lazy { Prefs(this) }
    val store by lazy { Store(this).also { it.onEdit = ::edited } }
    private val repo = lazy { AppRepo(this) }
    val apps by repo
    val icons by lazy { Icons(this) }
    /** What is seen through glass. */
    val backdrop by lazy { app.miralauncher.ui.Backdrop(this) }
    /** The icon that Mira itself has, once that is known. */
    var ownIcon: app.miralauncher.icons.OwnIcon? = null
    val breezy by lazy { app.miralauncher.weather.Breezy(this) }
    val weatherWidget by lazy { app.miralauncher.weather.WeatherWidget(this) }

    /** Called when settings or layout were changed outside the launcher screen. */
    val listeners = LinkedHashSet<() -> Unit>()
    fun changed() = listeners.toList().forEach { it() }

    /** Called as soon as a setting or the layout changes, wherever that happens. */
    val editListeners = LinkedHashSet<() -> Unit>()
    private fun edited() = editListeners.toList().forEach { it() }

    /** Kept here because Android itself holds on to it only loosely. */
    private val onSetting = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == P.iconPack.key) { if (prefs[P.iconPack].isEmpty()) prefs.packGone(); icons.changePack() } else if (key == P.packShape.key) Unit // found out by the icons themselves
        else if (key == null || key.startsWith("icon_") || key.startsWith("studio_") || key.startsWith("night_") || key == P.folderIconShape.key || key == P.glass.key) icons.refresh()
        if (key == null || key in Themes.MODE) main.run { removeCallbacks(turning); post(turning) }
        // The first notes what is, not what the user wants. The second is changed on the card itself, which sees to it.
        if (key != P.clockHidden.key && key != P.cardMediaCompact.key) edited()
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val turning = Runnable { turn() }
    /** Whenever dark mode may have begun or ended: a theme can have another look for that. */
    fun turn() = Themes(this).turn()

    override fun onCreate() { super.onCreate(); app.miralauncher.ui.Sun.use(resources); languages = resources.configuration.locales.toLanguageTags(); Report.watch(this); app.miralauncher.service.Shown.watch(this); Themes(this).run { endTrial(); arrived(); turn() }; prefs.sp.registerOnSharedPreferenceChangeListener(onSetting); ready = android.os.SystemClock.uptimeMillis() }
    /** When Mira had started, whatever for. */
    var ready = 0L; private set

    /** The languages that Mira has now. */
    var languages = ""; private set
    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c); turn()
        // Apps can have another name in another language, and names another order.
        if (languages != c.locales.toLanguageTags()) { languages = c.locales.toLanguageTags(); app.miralauncher.service.Shown.renew(); if (repo.isInitialized()) { apps.reload(); changed() } }
    }

    // Every window is made with one of these.
    override fun createConfigurationContext(o: android.content.res.Configuration) = LongScreenshots.guard(super.createConfigurationContext(o))
    override fun createDisplayContext(d: android.view.Display) = LongScreenshots.guard(super.createDisplayContext(d))

    /** The name that an app, shortcut or folder shows. */
    fun nameOf(item: Item): String {
        val owner = store.owner(item)
        return store.groups.firstOrNull { item.link < 0 && it.id == -item.link }?.title ?: if (owner !== item) owner.title
            else if (item.customTitle) item.title else (item.target as? Launchable.App)?.let(apps::find)?.label ?: item.title
    }

    /** What a home folder shows, in its order. */
    fun inside(folder: Item): List<Item> = store.folderItems(folder).let { all -> if (store.owner(folder).sorted) all.sortedWith(compareBy(apps.byName, ::nameOf)) else all }

    companion object {
        fun of(c: Context) = c.applicationContext as App
    }
}
