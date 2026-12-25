package app.miralauncher.icons

import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Xml
import androidx.core.content.res.ResourcesCompat
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.apps.AppEntry
import org.xmlpull.v1.XmlPullParser

/**
 * App icons in the layers they are made of. Some phones, such as those of Honor, never hand these out: every app's icon comes as a finished
 * picture, cut to a shape of the phone's own. Another shape could only be put around that. What the app itself has can still be read.
 */
class Layers(private val app: App) {
    private fun asked() = ResourcesCompat.getDrawable(app.resources, R.mipmap.ic_launcher, null)

    /**
     * Mira's icon as a finished picture, if that is what the phone hands out. Asked for in the way that icons of apps are, as what Mira
     * finds among its own files need not be the same: some phones only step in when a launcher asks.
     */
    private val flattened: Drawable? by lazy {
        sequenceOf(
            { app.apps.launcherApps.getActivityList(app.packageName, android.os.Process.myUserHandle()).firstOrNull()?.getIcon(0) },
            { app.packageManager.getApplicationIcon(app.packageName) }, ::asked,
        ).firstNotNullOfOrNull { ask -> try { ask() } catch (_: RuntimeException) { null } catch (_: PackageManager.NameNotFoundException) { null }?.takeIf { it !is AdaptiveIconDrawable } }
    }

    /** Whether this is such a phone, as far as Mira's own icon tells. Nothing but speed may depend on it: each app is looked at by itself. */
    val baked get() = flattened != null

    /** The shape such a phone gives to all icons, for [IconShapes.path]. What it tells apps about its shape need not be true. */
    val outline: String? by lazy { flattened?.let { d -> IconShapes.outline(app.icons.flat(d)) } }

    /** Mira's icon. Its layers are drawings like any other to the phone. */
    fun own(): AdaptiveIconDrawable {
        fun part(id: Int) = ResourcesCompat.getDrawable(app.resources, id, null)
        return asked() as? AdaptiveIconDrawable ?: if (Build.VERSION.SDK_INT >= 33) AdaptiveIconDrawable(part(R.drawable.ic_bg), part(R.drawable.ic_fg), part(R.drawable.ic_fg)) else AdaptiveIconDrawable(part(R.drawable.ic_bg), part(R.drawable.ic_fg))
    }

    /** What the phone hands out for an app, unless that is a picture of an icon that the app has in layers. */
    fun icon(e: AppEntry): Drawable? = better({ e.info.getIcon(0) }) { of(e) }
    fun icon(i: ActivityInfo): Drawable? = better({ i.loadIcon(app.packageManager) }) { of(i.applicationInfo, i.iconResource) }

    /** Where most are pictures, it saves time to look into the app first. */
    private fun better(given: () -> Drawable?, read: () -> Drawable?): Drawable? =
        if (baked) read() ?: given() else given().let { d -> if (d is AdaptiveIconDrawable) d else read() ?: d }

    /** What the app itself has. Null if it is not in layers. */
    fun of(e: AppEntry): Drawable? {
        val i = if (Build.VERSION.SDK_INT >= 31) e.info.activityInfo else try { app.packageManager.getActivityInfo(e.component, 0) } catch (_: PackageManager.NameNotFoundException) { null }
        return of(e.info.applicationInfo, i?.iconResource ?: e.info.applicationInfo.icon)
    }

    private fun of(a: ApplicationInfo, id: Int) = try { read(app.packageManager.getResourcesForApplication(a), id) } catch (_: PackageManager.NameNotFoundException) { null }

    companion object {
        /** The icon in the file that [id] stands for, without asking for it as an icon. Null if it is not in layers. */
        fun read(res: Resources, id: Int): AdaptiveIconDrawable? = if (id == 0) null else try {
            res.getXml(id).use { x ->
                var at = x.next(); while (at != XmlPullParser.START_TAG && at != XmlPullParser.END_DOCUMENT) at = x.next()
                if (x.name == "adaptive-icon") Drawable.createFromXmlInner(res, x, Xml.asAttributeSet(x), null) as? AdaptiveIconDrawable else null
            }
        } catch (_: Exception) { null } // Whatever is wrong with another app's files, the phone's picture of it will do.
    }
}
