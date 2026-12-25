package app.miralauncher.ui

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.os.Build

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
        if (!known) { colors = WallpaperManager.getInstance(c).getWallpaperColors(WallpaperManager.FLAG_SYSTEM); known = told != null }
        return colors
    }
    fun main(c: Context): Int? = if (Build.VERSION.SDK_INT < 27) null else colors(c)?.primaryColor?.toArgb()
    fun are(now: WallpaperColors?) { colors = now; known = told != null }
}
