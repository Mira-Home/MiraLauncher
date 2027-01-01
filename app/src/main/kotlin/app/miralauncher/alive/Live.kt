package app.miralauncher.alive

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.core.graphics.createBitmap
import app.miralauncher.ui.Backdrop
import java.lang.ref.SoftReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Whatever moves on Mira's own screens does so in the same frames, and all of it begins together. */
private object Beat : Choreographer.FrameCallback {
    interface Mover {
        /** Whether it is not there yet. The others wait for it. */
        val waits: Boolean
        /** [now] is in milliseconds. Says whether it moves. */
        fun beat(now: Long): Boolean
    }
    private val all = LinkedHashSet<Mover>(); private var began = false
    fun add(m: Mover) { all += m; Choreographer.getInstance().removeFrameCallback(this); next(true) }
    fun remove(m: Mover) { all -= m; if (all.isEmpty()) began = false }
    // Less than there is between two of them, or a phone would leave out every other one that fits. While nothing moves, it only has to be noticed when that changes.
    private fun next(soon: Boolean) = Choreographer.getInstance().postFrameCallbackDelayed(this, if (soon) 1000L / MovingPaper.FRAMES - 8 else LOOK / 4)
    override fun doFrame(nanos: Long) {
        if (all.isEmpty()) return
        // One that joins the others later does not hold them up.
        if (!began && all.any { it.waits }) return next(true)
        began = true; next(all.toList().count { it.beat(nanos / 1_000_000) } > 0)
    }

    /** How often to see whether anything may move at all, in milliseconds. */
    const val LOOK = 1000L
}
private fun View.seen(): Boolean = isShown && windowVisibility == View.VISIBLE && getGlobalVisibleRect(Rect())

/**
 * One of Mira's painted wallpapers, small and moving, to choose from a page. It lies on a picture of the same, which is all there is to be seen as long as
 * nothing may move. Several of them take little work, as they are so small.
 */
@SuppressLint("ViewConstructor")
internal class LiveTile(c: Context, private val name: String) : View(c), Beat.Mover {
    private var film: Scenery? = null; private var failed = false
    override val waits get() = film == null && !failed && width > 0
    /** The moment that is shown, in seconds. It stands still while nobody sees it. */
    var time = clock; private set
    private var last = 0L; private var looked = 0L; private var calm = true

    // Also told when it is put on a screen. One that is left costs nothing.
    override fun onWindowVisibilityChanged(v: Int) { super.onWindowVisibilityChanged(v); if (v == VISIBLE) { looked = 0; last = 0; Beat.add(this) } else Beat.remove(this) }
    override fun onDetachedFromWindow() { Beat.remove(this); super.onDetachedFromWindow() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val key = Triple(name, w, h); film = made[key]?.get(); if (film != null || w == 0 || h == 0) return
        painter.execute {
            // Drawn once where nobody sees it, as it only then paints all that it needs.
            val s = try { Scenery(name, w, h).also { it.draw(Canvas(createBitmap(1, 1)), 0f) } } catch (_: OutOfMemoryError) { null }; if (s != null) made[key] = SoftReference(s)
            post { if (width == w && height == h) { film = s; failed = s == null } }
        }
    }
    override fun beat(now: Long): Boolean {
        if (looked == 0L || now - looked > Beat.LOOK) { looked = now; calm = MovingPaper.calm(context) }
        val since = if (last == 0L) 0 else now - last; last = now; if (calm || film == null || !seen()) return false
        time += since.coerceAtMost(100) / 1000f; clock = maxOf(clock, time); invalidate(); return true
    }
    override fun onDraw(c: Canvas) { if (time > 0) film?.draw(c, time) }

    companion object {
        private val painter = ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, LinkedBlockingQueue()).apply { allowCoreThreadTimeOut(true) }
        private val made = ConcurrentHashMap<Any, SoftReference<Scenery>>()
        /** Nobody is going to look at them for a while. */
        fun forget() { made.clear(); clock = 0f }
        /** How far they are. Those on a page that is built anew go on from here. */
        private var clock = 0f
    }
}

/**
 * What Mira's live wallpaper shows or would show, on one of Mira's own screens, drawn in the same way and on a thread of its own. Until its first frame is
 * there, what lies behind it is seen. [glass]: what lies on it bends it. Then this stands in for the wallpaper, which need not move meanwhile.
 */
@SuppressLint("ViewConstructor")
internal class LiveView(c: Context, val what: Film.What, private val glass: Backdrop? = null) : TextureView(c), TextureView.SurfaceTextureListener, Beat.Mover {
    private var play: MovingPaper.Play? = null; private var to: Surface? = null; private var runs: Pair<Boolean, Boolean>? = null; private var looked = 0L; private var again = 0
    override val waits get() = false
    init { surfaceTextureListener = this; isOpaque = false }

    override fun onWindowVisibilityChanged(v: Int) { super.onWindowVisibilityChanged(v); if (v == VISIBLE) Beat.add(this) else Beat.remove(this) }
    override fun onDetachedFromWindow() { Beat.remove(this); if (glass != null) MovingPaper.covered = false; super.onDetachedFromWindow() }
    // The real one is still behind other apps and on the lock screen.
    override fun onVisibilityAggregated(on: Boolean) { super.onVisibilityAggregated(on); if (glass != null) MovingPaper.covered = on && isAttachedToWindow; go() }

    override fun beat(now: Long): Boolean {
        if (now - looked < Beat.LOOK / 4) return false
        looked = now; go(); val t = surfaceTexture
        if (play?.stuck == true && runs?.first == true && t != null && again < 3) { again++; onSurfaceTextureAvailable(t, width, height) }
        return false
    }
    private fun go() { val p = play ?: return; val now = seen() to !MovingPaper.calm(context); if (now != runs) { runs = now; p.run(now.first, now.second) } }
    private fun end() { play?.end(); play = null; runs = null; to?.release(); to = null }

    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) { end(); if (w > 0 && h > 0) { to = Surface(t).also { play = MovingPaper.play(what, it, w, h, glass, stage = true) }; go() } }
    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) = onSurfaceTextureAvailable(t, w, h)
    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { end(); return true }
    // It is about to be shown. Once this thread is free again, it has been.
    override fun onSurfaceTextureUpdated(t: SurfaceTexture) { if (!isOpaque) isOpaque = true; val p = play; post { p?.shown() } }
}
