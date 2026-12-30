package app.miralauncher.settings

import android.app.WallpaperInfo
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.service.wallpaper.WallpaperService
import androidx.core.graphics.createBitmap

/** The live wallpapers on this phone. Each is a service of some app that Android draws behind the icons, and only Android's own screen can turn one on. */
object Alive {
    class One(val name: String, val what: ComponentName, val info: WallpaperInfo)

    fun all(c: Context): List<One> {
        val pm = c.packageManager; if (!works(c)) return emptyList()
        return pm.queryIntentServices(Intent(WallpaperService.SERVICE_INTERFACE), PackageManager.GET_META_DATA)
            .filter { it.serviceInfo.permission == android.Manifest.permission.BIND_WALLPAPER && it.serviceInfo.packageName != c.packageName }
            // What an app says about its wallpaper can be anything.
            .mapNotNull { try { WallpaperInfo(c, it).let { i -> One(i.loadLabel(pm).toString(), i.component, i) } } catch (_: org.xmlpull.v1.XmlPullParserException) { null } catch (_: java.io.IOException) { null } catch (_: RuntimeException) { null } }
            .sortedBy { it.name.lowercase() }
    }
    /** Whether this phone has any, and a screen to choose them. */
    fun works(c: Context) = c.packageManager.let { pm -> Paper.settable(c) && pm.hasSystemFeature(PackageManager.FEATURE_LIVE_WALLPAPER) && pm.resolveActivity(set(ComponentName(c, "x")), 0) != null }
    /** The one behind the icons now, if there is one. */
    fun now(c: Context): ComponentName? = if (!Paper.has(c)) null else WallpaperManager.getInstance(c).wallpaperInfo?.component
    fun set(what: ComponentName) = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, what)

    /** The picture that it comes with, or the icon of its app. */
    fun picture(c: Context, a: One, w: Int, h: Int): Bitmap = createBitmap(w, h).also { b ->
        val pm = c.packageManager; val to = Canvas(b); to.drawColor(Color.rgb(0x2A, 0x33, 0x4F))
        val d = try { a.info.loadThumbnail(pm) } catch (_: RuntimeException) { null }
        val (x, k) = if (d != null && d.intrinsicWidth > 0 && d.intrinsicHeight > 0) d to maxOf(w / d.intrinsicWidth.toFloat(), h / d.intrinsicHeight.toFloat()) else a.info.serviceInfo.loadIcon(pm).let { it to w * .4f / it.intrinsicWidth.coerceAtLeast(1) }
        val iw = (x.intrinsicWidth * k).toInt(); val ih = (x.intrinsicHeight * k).toInt()
        x.setBounds((w - iw) / 2, (h - ih) / 2, (w + iw) / 2, (h + ih) / 2); x.draw(to)
    }
}
