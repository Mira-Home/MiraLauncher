package app.miralauncher.ui

import android.app.WallpaperManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.Insets
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.miralauncher.backup.Wallpapers
import app.miralauncher.model.P
import app.miralauncher.service.ActionService
import app.miralauncher.settings.Paper
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Lets glass know a wallpaper that Android does not let Mira read. If the user has agreed to that, everything on the home screen steps aside for a
 * moment, and the accessibility service takes a picture of what is left: the wallpaper. One that moves along with the pages is wider than the
 * screen, so there is one picture of its left and one of its right, which are then put together.
 */
class WallpaperShot(private val l: LauncherActivity) {
    /** While nothing but the wallpaper is on the screen. */
    var busy = false; private set
    private val main = Handler(Looper.getMainLooper())
    /** The wallpaper that did not work, and how often. It is not tried for ever. */
    private var failed = 0 to 0

    /** Begins, if there is a wallpaper that Mira does not know and nothing is in the way. */
    fun take() {
        if (Build.VERSION.SDK_INT < 33 || busy || !l.app.prefs[P.wallpaperSeen] || ActionService.instance == null) return
        // Android takes a moment to change the wallpaper, and fades from one to the other.
        main.removeCallbacks(begin); main.postDelayed(begin, REST)
    }
    private val begin = Runnable { if (Build.VERSION.SDK_INT >= 33 && !busy && ready()) start() }

    private fun ready(): Boolean {
        val id = Paper.present(l) ?: return false
        return l.app.prefs[P.wallpaperSeen] && ActionService.instance != null && l.alone && !l.isInMultiWindowMode && Paper.unseen(l, l.wallpaperMoves) && !(failed.first == id && failed.second >= TRIES)
    }

    @RequiresApi(33) private fun start() {
        val id = Paper.present(l) ?: return; busy = true; val moves = l.wallpaperMoves
        val shots = ArrayList<Bitmap>(); val at = if (moves) listOf(0f, 1f, .5f) else listOf(.5f)
        l.root.alpha = 0f
        // The phone's buttons stay. Without them, Android would lay a panel about leaving the full screen over the wallpaper.
        WindowInsetsControllerCompat(l.window, l.root).hide(WindowInsetsCompat.Type.statusBars())
        fun next() {
            if (!busy) return
            l.window.decorView.windowToken?.let { WallpaperManager.getInstance(l).setWallpaperOffsets(it, at[shots.size], .5f) }
            main.postDelayed({
                val by = ActionService.instance; if (!busy) return@postDelayed; if (by == null || !l.hasWindowFocus()) return@postDelayed fail(id)
                by.picture(l.display?.displayId ?: Display.DEFAULT_DISPLAY) { all ->
                    if (!busy) return@picture; val bar = ViewCompat.getRootWindowInsets(l.root)?.getInsets(WindowInsetsCompat.Type.navigationBars()) ?: Insets.NONE
                    val b = all?.let { Seam.clean(it, bar.left, bar.right, bar.bottom) }; if (b == null || dark(b) && (Wall.main(l)?.let(Color::luminance) ?: 0f) > .02f) return@picture fail(id)
                    shots += b
                    // The third is only for one so wide that its left and right have nothing in common.
                    if (shots.size == 1 && moves) next()
                    else if (shots.size == 2) thread(name = "wallpaper") { val d = Seam.between(shots[0], shots[1]); main.post { if (busy) { if (d != null) finish(id, moves, listOf(shots[0] to 0, shots[1] to d)) else next() } } }
                    else if (shots.size == 3) thread(name = "wallpaper") {
                        val d = Seam.between(shots[0], shots[2]); val e = Seam.between(shots[2], shots[1])
                        main.post { if (busy) { if (d != null && e != null) finish(id, moves, listOf(shots[0] to 0, shots[2] to d, shots[1] to d + e)) else fail(id) } }
                    } else finish(id, moves, listOf(b to 0))
                }
            }, SETTLE)
        }
        // The status bar takes a moment to leave.
        main.postDelayed(::next, BARS)
    }

    private fun finish(id: Int, moves: Boolean, parts: List<Pair<Bitmap, Int>>) {
        stop(); val a = l.app
        thread(name = "wallpaper") {
            val done = try {
                val all = Seam.join(parts); Paper.keep(a, id, Wallpapers.file(all, Bitmap.CompressFormat.JPEG, 95), if (moves) Paper.Seen.ALL else Paper.Seen.PART); true
            } catch (_: OutOfMemoryError) { false }
            main.post { if (!done) failed = id to TRIES else if (!l.isDestroyed) l.bend() }
        }
    }
    private fun fail(id: Int) { failed = id to if (failed.first == id) failed.second + 1 else 1; stop() }

    /** Everything comes back, whether there is a picture or not. A finger on the screen or another window is enough for that. */
    fun stop() {
        main.removeCallbacks(begin); if (!busy) return
        busy = false; main.removeCallbacksAndMessages(null)
        l.root.animate().alpha(1f).setDuration(l.look.ms(150)).start(); l.applyBars(); l.scrollWallpaper(); l.root.requestApplyInsets()
    }

    private fun dark(b: Bitmap) = b.scale(8, 8).let { s -> (0 until 64).all { Color.luminance(s.getPixel(it % 8, it / 8)) < .002f } }

    private companion object { const val REST = 900L; const val BARS = 600L; const val SETTLE = 160L; const val TRIES = 2 }
}

/** Puts pictures of parts of the same wide picture together. */
internal object Seam {
    private const val SMALL = 160
    /** How different two pictures may be, of 255, where they show the same. */
    private const val ALIKE = 6.0

    /** How many points further right [b] lies on the picture that both are from, or null if they do not have enough in common to tell. */
    fun between(a: Bitmap, b: Bitmap): Int? {
        if (a.width != b.width || a.height != b.height) return null
        val w = minOf(SMALL, a.width); val h = (a.height * w / a.width).coerceAtLeast(1); val x = grey(a.scale(w, h)); val y = grey(b.scale(w, h))
        // Where nothing much is to be seen, many places fit. Then the nearest is as good as any.
        val rough = (0..w * 85 / 100).map { it to apart(x, y, w, h, it, 1) }; val best = rough.minOf { it.second }; if (best > ALIKE) return null
        val near = rough.first { it.second <= best + .05 }.first; val k = a.width / w.toFloat(); if (k <= 1f) return near
        val p = grey(a); val q = grey(b); val from = ((near - 1) * k).toInt().coerceAtLeast(0); val to = ((near + 1) * k).toInt().coerceAtMost(a.width - 1)
        return (from..to).minByOrNull { apart(p, q, a.width, a.height, it, 7) }
    }
    private fun grey(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.let { all -> IntArray(all.size) { val c = all[it]; (Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)) / 10 } }
    /** The mean difference where the second lies [d] to the right, from every [step]th point. */
    private fun apart(a: IntArray, b: IntArray, w: Int, h: Int, d: Int, step: Int): Double {
        var sum = 0L; var n = 0; var y = 0
        while (y < h) { var x = 0; while (x < w - d) { sum += abs(a[y * w + x + d] - b[y * w + x]); n++; x += step }; y += step }
        return sum / n.coerceAtLeast(1).toDouble()
    }

    /**
     * Takes the phone's buttons, or the line for gestures, off a picture of the screen. The bar they are in is as wide as given on each side. They are in the
     * middle of it, so what is at one edge of it goes over into what is at the other.
     */
    fun clean(b: Bitmap, left: Int, right: Int, bottom: Int): Bitmap = if (left <= 0 && right <= 0 && bottom <= 0) b else b.copy(Bitmap.Config.ARGB_8888, true).also { c ->
        if (bottom in 1..c.height) clean(c, 0, c.height - bottom, c.width, bottom, false)
        if (left in 1..c.width) clean(c, 0, 0, left, c.height, true); if (right in 1..c.width) clean(c, c.width - right, 0, right, c.height, true)
    }
    private fun clean(b: Bitmap, x: Int, y: Int, w: Int, h: Int, upright: Boolean) {
        val across = if (upright) w else h; val from = across / 10; val to = across - 1 - from; if (to - from < 2) return
        val p = IntArray(w * h).also { b.getPixels(it, 0, w, x, y, w, h) }; val step = if (upright) 1 else w
        for (i in 0 until if (upright) h else w) { val at = if (upright) i * w else i; val a = p[at + from * step]; val z = p[at + to * step]; for (j in from + 1 until to) p[at + j * step] = ColorUtils.blendARGB(a, z, (j - from) / (to - from).toFloat()) }
        b.setPixels(p, 0, w, x, y, w, h)
    }

    /** All in one, each as far to the right as it says. */
    fun join(parts: List<Pair<Bitmap, Int>>): Bitmap {
        val (first, _) = parts[0]; val more = parts.maxOf { it.second }; if (more == 0) return first
        return createBitmap(first.width + more, first.height).also { all -> val c = Canvas(all); for ((b, d) in parts) c.drawBitmap(b, d.toFloat(), 0f, null) }
    }
}
