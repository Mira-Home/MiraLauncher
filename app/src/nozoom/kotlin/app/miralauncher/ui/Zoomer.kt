package app.miralauncher.ui

import android.app.WallpaperManager
import android.os.IBinder

/** Takes the place of the file in src/zoom when Mira is built with -Pzoom=false: no zoom, no setting for it, no library. */
object Zoomer {
    const val BUILT = false
    val works get() = false
    @Suppress("UNUSED_PARAMETER") fun zoom(m: WallpaperManager, window: IBinder, amount: Float) = Unit
}
