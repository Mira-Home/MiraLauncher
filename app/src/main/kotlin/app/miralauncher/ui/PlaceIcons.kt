package app.miralauncher.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.Engine
import app.miralauncher.model.Engines

/** What places to search look like: the icon the user chose, that of the app that opens them, or their logo. */
class PlaceIcons(private val c: Context) {
    private val app = App.of(c)
    private val openers = HashMap<String, Bitmap?>()
    private fun by(x: Intent) = x.resolveActivity(c.packageManager)?.packageName
    private val browser by lazy { by(open("https://example.com")) }
    private fun open(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url))

    /** The icon of the app that Android would open [i] with. None if that is the browser, which says nothing about the place, or if Android would ask. */
    private fun opener(key: String, i: Intent): Bitmap? = openers.getOrPut(key) { by(i)?.takeIf { it != browser }?.let(::icon) }
    private fun icon(pkg: String) = app.apps.all.firstOrNull { it.component.packageName == pkg }?.let(app.icons::of)

    /** Null if there is only a logo, or not even that. */
    fun picture(key: String): Bitmap? = when (key) {
        Engines.STORE -> opener(key, open("market://search?q=")); Engines.SYSTEM -> null; Actions.QUICK -> icon(Actions.QUICK_APP)
        else -> Engine.of(app.prefs, key)?.let(::picture) ?: Engines.KNOWN[key]?.let { opener(key, open(it.second)) }
    }
    fun picture(e: Engine): Bitmap? = e.icon?.let(app.icons::picked) ?: opener(e.url, open(e.url))

    /** As large as the icon of an app. */
    fun icon(key: String, own: Bitmap? = picture(key)): Bitmap = own ?: Actions.LOGOS[key].let { x -> app.icons.signed(x?.first ?: if (key == Engines.STORE) R.drawable.ic_store else R.drawable.ic_globe, x?.second ?: 0) }
}
