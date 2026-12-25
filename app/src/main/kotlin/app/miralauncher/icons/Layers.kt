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

    /** Whether this is such a phone. Then not even Mira's own icon comes in layers. */
    val baked by lazy { asked() !is AdaptiveIconDrawable }

    /** The shape such a phone gives to all icons, for [IconShapes.path]. What it tells apps about its shape need not be true. */
    val outline: String? by lazy { if (baked) asked()?.let { d -> IconShapes.outline(app.icons.flat(d)) } else null }

    /** Mira's icon. Its layers are drawings like any other to the phone. */
    fun own(): AdaptiveIconDrawable {
        fun part(id: Int) = ResourcesCompat.getDrawable(app.resources, id, null)
        return asked() as? AdaptiveIconDrawable ?: if (Build.VERSION.SDK_INT >= 33) AdaptiveIconDrawable(part(R.drawable.ic_bg), part(R.drawable.ic_fg), part(R.drawable.ic_fg)) else AdaptiveIconDrawable(part(R.drawable.ic_bg), part(R.drawable.ic_fg))
    }

    /** Null on a phone that hands them out itself, and for an app that has none. */
    fun of(e: AppEntry): Drawable? = if (!baked) null else {
        val i = if (Build.VERSION.SDK_INT >= 31) e.info.activityInfo else try { app.packageManager.getActivityInfo(e.component, 0) } catch (_: PackageManager.NameNotFoundException) { null }
        of(e.info.applicationInfo, i?.iconResource ?: e.info.applicationInfo.icon)
    }
    fun of(i: ActivityInfo): Drawable? = if (baked) of(i.applicationInfo, i.iconResource) else null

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
