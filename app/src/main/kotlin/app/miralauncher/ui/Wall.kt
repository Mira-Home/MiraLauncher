package app.miralauncher.ui

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import kotlin.math.abs

/** The colours of the wallpaper. Android can be slow to answer, so it is asked only once as long as a home screen is there to be told of changes. */
object Wall {
    /** The colours, and whether all of the picture is dark or light. */
    private class Tone(val colors: WallpaperColors?, val dark: Boolean = false, val light: Boolean = false)
    private var real = Tone(null)
    /** Of the picture that stands in for the wallpaper while the user looks at how that would be. */
    private var other: Tone? = null
    private var known = false
    /** The home screen that is told of changes. */
    private var told: Any? = null

    fun tells(home: Any) { told = home; known = false }
    fun leaves(home: Any) { if (told === home) { told = null; known = false } }

    /** Of what is seen behind the icons. */
    fun colors(c: Context): WallpaperColors? = tone(c)?.colors
    /** Of the wallpaper itself, even while something else is seen instead. */
    fun own(c: Context): WallpaperColors? {
        if (Build.VERSION.SDK_INT < 27) return null
        if (!known) take(WallpaperManager.getInstance(c).getWallpaperColors(WallpaperManager.FLAG_SYSTEM))
        return real.colors
    }
    private fun tone(c: Context) = other ?: own(c)?.let { real }
    fun are(now: WallpaperColors?) = take(now)

    /** From now on this [picture] is seen instead of the wallpaper, or the wallpaper again. A small one is enough. Returns whether that makes a difference. */
    fun stands(picture: Bitmap?): Boolean {
        if (Build.VERSION.SDK_INT < 27) return false
        val was = other ?: real; other = picture?.let { of(WallpaperColors.fromBitmap(it)) }
        return (other ?: real).colors != was.colors
    }

    /** Its main colour, but as light or as dark as all of it is. Android may have that colour from a small part, such as the moon in a black sky. */
    fun main(c: Context): Int? {
        if (Build.VERSION.SDK_INT < 27) return null
        val t = tone(c); val main = t?.colors?.primaryColor?.toArgb() ?: return null; val lab = DoubleArray(3); ColorUtils.colorToLAB(main, lab)
        val l = if (t.dark) minOf(lab[0], 40.0) else if (t.light) maxOf(lab[0], 80.0) else lab[0]
        return if (l == lab[0]) main else ColorUtils.LABToColor(l, lab[1], lab[2])
    }
    /** The main colour of the picture that stands in for the wallpaper, if there is one. */
    val instead: Int? get() = if (Build.VERSION.SDK_INT < 27) null else other?.colors?.primaryColor?.toArgb()

    private fun of(now: WallpaperColors?): Tone {
        if (Build.VERSION.SDK_INT < 31) return Tone(now)
        val hints = now?.colorHints ?: 0; return Tone(now, hints and WallpaperColors.HINT_SUPPORTS_DARK_THEME != 0, hints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0)
    }
    private fun take(now: WallpaperColors?) {
        val was = real; val t = of(now); known = told != null
        // Android can find one that is just about dark to be that and not to be that by turns. It stays dark until there is another.
        real = if (Build.VERSION.SDK_INT >= 31 && was.dark && !t.dark && !t.light && now != null && was.colors != null && alike(now, was.colors)) Tone(now, dark = true) else t
    }
    @RequiresApi(27) private fun alike(a: WallpaperColors, b: WallpaperColors) = listOf(16, 8, 0).all { abs((a.primaryColor.toArgb() shr it and 255) - (b.primaryColor.toArgb() shr it and 255)) <= 16 }
}
