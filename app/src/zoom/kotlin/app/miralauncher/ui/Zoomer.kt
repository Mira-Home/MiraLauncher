package app.miralauncher.ui

import android.app.WallpaperManager
import android.os.Build
import android.os.IBinder
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * Tells Android how far to zoom the wallpaper out. Android has had this since version 11, but hides it from apps, so it takes a library.
 * Nothing else in Mira uses that library. Built with -Pzoom=false, Mira has neither, and the file in src/nozoom takes the place of this one.
 */
object Zoomer {
    const val BUILT = true
    private var refused = false
    /** Whether it works on this phone, as far as is known. */
    val works get() = Build.VERSION.SDK_INT >= 30 && !refused

    /** From 0, as usual, to 1. A phone where it fails is not asked again until Mira starts anew. */
    fun zoom(m: WallpaperManager, window: IBinder, amount: Float) {
        if (works) try { HiddenApiBypass.invoke(WallpaperManager::class.java, m, "setWallpaperZoomOut", window, amount) } catch (_: Throwable) { refused = true }
    }
}
