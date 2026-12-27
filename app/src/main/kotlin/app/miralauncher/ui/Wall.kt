package app.miralauncher.ui

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import kotlin.math.abs

/** The colours of the wallpaper. Android can be slow to answer, so it is asked only once as long as a home screen is there to be told of changes. */
object Wall {
    private var colors: WallpaperColors? = null
    private var known = false
    /** The home screen that is told of changes. */
    private var told: Any? = null

    fun tells(home: Any) { told = home; known = false }
    fun leaves(home: Any) { if (told === home) { told = null; known = false } }

    fun colors(c: Context): WallpaperColors? {
        if (Build.VERSION.SDK_INT < 27) return null
        if (!known) take(WallpaperManager.getInstance(c).getWallpaperColors(WallpaperManager.FLAG_SYSTEM))
        return colors
    }
    fun are(now: WallpaperColors?) = take(now)

    /** Its main colour, but as light or as dark as all of it is. Android may have that colour from a small part, such as the moon in a black sky. */
    fun main(c: Context): Int? {
        if (Build.VERSION.SDK_INT < 27) return null
        val main = colors(c)?.primaryColor?.toArgb() ?: return null; val lab = DoubleArray(3); ColorUtils.colorToLAB(main, lab)
        val l = if (dark) minOf(lab[0], 40.0) else if (light) maxOf(lab[0], 80.0) else lab[0]
        return if (l == lab[0]) main else ColorUtils.LABToColor(l, lab[1], lab[2])
    }
    private var dark = false
    private var light = false

    private fun take(now: WallpaperColors?) {
        val was = colors; colors = now; known = told != null; if (Build.VERSION.SDK_INT < 31) return
        val hints = now?.colorHints ?: 0; light = hints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        // Android can find one that is just about dark to be that and not to be that by turns. It stays dark until there is another.
        dark = hints and WallpaperColors.HINT_SUPPORTS_DARK_THEME != 0 || dark && !light && now != null && was != null && alike(now, was)
    }
    @RequiresApi(27) private fun alike(a: WallpaperColors, b: WallpaperColors) = listOf(16, 8, 0).all { abs((a.primaryColor.toArgb() shr it and 255) - (b.primaryColor.toArgb() shr it and 255)) <= 16 }
}
