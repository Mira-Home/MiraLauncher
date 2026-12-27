package app.miralauncher.ui

import android.animation.ValueAnimator
import android.app.WallpaperManager
import android.view.animation.DecelerateInterpolator
import app.miralauncher.model.P
import kotlin.math.abs

/** The wallpaper steps back a little while the app drawer is open or the home screen is being edited, and follows the finger there. */
class WallpaperZoom(private val l: LauncherActivity) {
    private var moving: ValueAnimator? = null
    /** 0 is the wallpaper as usual, 1 is zoomed all the way. */
    var amount = 0f; private set

    /** At once, as when it follows a finger. */
    fun set(to: Float) { moving?.cancel(); moving = null; put(to) }

    fun glide(to: Float) {
        val goal = if (l.app.prefs[P.wallpaperZoom]) to else 0f
        val ms = l.look.ms(260)
        moving?.cancel(); moving = null
        if (goal == amount) return
        if (ms == 0L) return put(goal)
        moving = ValueAnimator.ofFloat(amount, goal).apply { duration = ms; interpolator = DecelerateInterpolator(); addUpdateListener { put(it.animatedValue as Float) }; start() }
    }

    private fun put(to: Float) {
        val x = if (l.app.prefs[P.wallpaperZoom]) to.coerceIn(0f, 1f) else 0f
        // Android passes each step on to the wallpaper, so none are sent that nobody could see.
        if (x == amount || x != 0f && x != 1f && abs(x - amount) < .01f) return
        val window = l.root.windowToken ?: return
        amount = x; Zoomer.zoom(WallpaperManager.getInstance(l), window, x); l.app.backdrop.back = if (Zoomer.works) x else 0f
    }
}
