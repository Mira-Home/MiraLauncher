package app.miralauncher.alive

import android.app.WallpaperColors
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.AnimatedImageDrawable
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.service.wallpaper.WallpaperService
import android.view.Surface
import android.view.SurfaceHolder
import app.miralauncher.App
import app.miralauncher.backup.Wallpapers
import app.miralauncher.ui.Backdrop
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Mira's own live wallpaper. Moving takes power, so it only does while it can be seen, at no more than [FRAMES] frames a second, and it stays still in
 * battery saver or if animations are turned off on the phone. All drawing is done on a thread of its own: the main one is the home screen's.
 */
class MovingPaper : WallpaperService() {
    override fun onCreateEngine(): Engine = Moving()

    inner class Moving : Engine() {
        private var play: Play? = null; private var wide = 0; private var tall = 0; private var seen = false; private var hears = false
        private val saver = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = go() }

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder); setOffsetNotificationsEnabled(false); all += this
            // Not for the service: when that ends, Android takes away what it listens to before it ends what it has on the screen.
            applicationContext.registerReceiver(saver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)); hears = true
        }
        // If another wallpaper follows at once, this one can end before it has begun.
        override fun onDestroy() { all -= this; if (hears) { hears = false; applicationContext.unregisterReceiver(saver) }; end(); super.onDestroy() }
        override fun onSurfaceChanged(h: SurfaceHolder, format: Int, w: Int, t: Int) { super.onSurfaceChanged(h, format, w, t); if (play == null || w != wide || t != tall) { wide = w; tall = t; open() } }
        override fun onSurfaceDestroyed(h: SurfaceHolder) { end(); wide = 0; tall = 0; super.onSurfaceDestroyed(h) }
        override fun onVisibilityChanged(visible: Boolean) { seen = visible; go() }

        /** Shows what is chosen now. */
        fun open() {
            end(); if (wide <= 0 || tall <= 0) return
            val c = applicationContext; val w = Film.now(c); val s = surfaceHolder.surface; if (!s.isValid) return
            val glass = if (isPreview) null else App.of(c).backdrop
            play = play(w, s, wide, tall, glass)
            go(); if (Build.VERSION.SDK_INT >= 27) notifyColorsChanged()
        }
        private fun end() { play?.end(); play = null }
        fun go() { play?.run((seen || front != null && !isPreview) && (isPreview || !covered), !calm(applicationContext)) }

        override fun onComputeColors(): WallpaperColors? = if (Build.VERSION.SDK_INT < 27) null else {
            val w = Film.now(applicationContext)
            (if (w.painted != null) Wallpapers.paint(w.painted, 90, 90 * tall.coerceAtLeast(1) / wide.coerceAtLeast(1).coerceAtLeast(tall / 4).coerceAtLeast(1)) else BitmapFactory.decodeFile(Film.still(w.file!!).path, BitmapFactory.Options().apply { inSampleSize = 8 }))?.let(WallpaperColors::fromBitmap)
        }
    }

    /** Something that can be on the screen. */
    internal interface Play {
        /** [seen]: whether anyone can see it. [moves]: whether it may move. */
        fun run(seen: Boolean, moves: Boolean)
        /** The last frame is on the screen. Only told where it is one of Mira's own. */
        fun shown() { }
        /** Whether Android has not shown the last frame for so long that it is not going to. */
        val stuck: Boolean get() = false
        /** After this, nothing touches the surface any more. */
        fun end()
    }

    /** Drawn by Mira, frame by frame. [make] may take a while. What it returns draws the moment that it is given, in seconds. */
    private class Drawn(private val to: Surface, private val w: Int, private val h: Int, /** The glass that lies on it. */ private val glass: Backdrop?, /** It only stands in for the wallpaper. */ private val stage: Boolean, make: () -> ((Canvas, Float) -> Unit)?) : Play {
        private val thread = HandlerThread("moving wallpaper").apply { start() }; private val on = Handler(thread.looper); private val lock = ReentrantLock()
        @Volatile private var ended = false; private var draw: ((Canvas, Float) -> Unit)? = null; private var stand: Stand? = null; private var tries = 0
        /** How long it has moved so far, and since when it does. */
        private var before = 0L; private var since = 0L; private var moves = false; private var seen = false
        private var mirror: Mirror? = null
        /**
         * Since when a frame waits to be shown on a [stage], or 0. The next one has to wait for that: on Mira's own screens, Android's thread that takes a frame in
         * is also the one that shows it. With no room for another, it would wait for itself, and Android 10 shows none at all after that.
         */
        @Volatile private var given = 0L
        override fun shown() { given = 0 }
        override val stuck get() = given.let { it != 0L && SystemClock.uptimeMillis() - it > 1500 }

        init { on.post { draw = try { make() } catch (_: OutOfMemoryError) { null }; if (seen) frame() } }

        override fun run(seen: Boolean, moves: Boolean) { on.post { val now = SystemClock.uptimeMillis()
            if (this.moves) before += now - since; since = now; this.seen = seen; this.moves = seen && moves; on.removeCallbacks(next); if (seen) frame() } }
        private val next = Runnable { frame() }
        private fun frame() {
            val began = SystemClock.uptimeMillis(); val d = draw ?: return
            if (stage && given != 0L) { on.postDelayed(next, 4); return }
            // Once an hour it begins anew, as the numbers grow less exact the larger they are.
            val t = ((before + if (moves) began - since else 0) % 3_600_000L) / 1000f
            mirror(d, t)
            lock.withLock {
                if (ended || !to.isValid) return
                if (Build.VERSION.SDK_INT >= 33 && !stage) try { (stand ?: Stand(to, w, h).also { stand = it }).show { d(it, t) } } catch (e: RuntimeException) {
                    // The one before may not have let go of the surface yet. One that stands still would have no other frame.
                    android.util.Log.w("Mira", "The wallpaper cannot be shown", e); if (!moves && tries++ < 20) on.postDelayed(next, 100)
                } else {
                val c = try { to.lockHardwareCanvas() } catch (_: RuntimeException) { null }
                if (c != null) try { d(c, t) } finally { if (stage) given = SystemClock.uptimeMillis(); try { to.unlockCanvasAndPost(c) } catch (_: RuntimeException) { given = 0 } }
                }
            }
            if (moves) on.postDelayed(next, (1000L / FRAMES - (SystemClock.uptimeMillis() - began)).coerceAtLeast(8))
        }
        /** Glass that bends sees the same moment. If it is still busy with the one before, it goes without this one. */
        private fun mirror(d: (Canvas, Float) -> Unit, t: Float) {
            if (Build.VERSION.SDK_INT < 33 || glass == null) return
            if (!glass.watches) { mirror?.end(); mirror = null; return }
            if (moves && glass.busy) return
            try { (mirror ?: Backdrop.mirror(glass, w, h).also { mirror = it }).take { d(it, t) }?.let { glass.watch(it, stage) } } catch (e: RuntimeException) { android.util.Log.w("Mira", "Glass cannot see the wallpaper move", e) }
        }
        /** From now on, something else may be shown there. */
        private fun leave() { if (Build.VERSION.SDK_INT >= 33) stand?.end(); stand = null }
        /** A frame may still wait for room that Android only makes once the home screen goes on, so that never waits for it for long. */
        override fun end() {
            ended = true; if (lock.tryLock(300, TimeUnit.MILLISECONDS)) try { leave() } finally { lock.unlock() }
            on.removeCallbacksAndMessages(null); on.post { if (Build.VERSION.SDK_INT >= 33) mirror?.end(); mirror = null; lock.withLock { leave() } }; thread.quitSafely()
        }
    }

    /** A video. Android plays it, without its sound. */
    private class Shown(to: Surface, f: File) : Play {
        private val p = MediaPlayer(); private var ready = false; private var began = false; private var seen = false; private var moves = true; private var ended = false
        init {
            try {
                p.setDataSource(f.path); p.setSurface(to); p.isLooping = true; p.setVolume(0f, 0f)
                p.setOnPreparedListener { if (!ended) { p.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING); ready = true; act() } }
                // One that must not move still has to show something.
                p.setOnInfoListener { _, what, _ -> if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) { began = true; act() }; false }
                p.setOnErrorListener { _, _, _ -> ready = false; true }
                p.prepareAsync()
            } catch (_: IOException) { } catch (_: RuntimeException) { }
        }
        private fun act() { if (!ready || ended) return; try { if (seen && (moves || !began)) { if (!p.isPlaying) p.start() } else if (p.isPlaying) p.pause() } catch (_: IllegalStateException) { } }
        override fun run(seen: Boolean, moves: Boolean) { this.seen = seen; this.moves = moves; act() }
        override fun end() { ended = true; p.release() }
    }

    companion object {
        const val FRAMES = 30
        private val all = ArrayList<Moving>()
        /** The user has chosen something else. */
        fun changed() = all.toList().forEach { it.open() }
        /** Glass wants to see it from now on. If it stands still, there would be no other frame. */
        fun again() = all.toList().forEach { it.go() }

        /** Shows [w] on [s]. Whoever does so says when it can be seen, and when it ends. */
        internal fun play(w: Film.What, s: Surface, wide: Int, tall: Int, glass: Backdrop?, stage: Boolean = false): Play =
            if (w.painted != null) Drawn(s, wide, tall, glass, stage) { Scenery(w.painted, wide, tall).let { m -> { to: Canvas, t: Float -> m.draw(to, t) } } }
            else if (Film.runs(w.file!!)) Shown(s, w.file) else Drawn(s, wide, tall, glass, stage) { loop(w.file, wide, tall) }

        /** While something else lies on all of it. */
        internal var covered = false; set(v) { if (field != v) { field = v; again() } }

        private var front: Any? = null
        /**
         * Mira's home screen, [who], can be seen from now on, or not any more. Then so can the wallpaper behind it, whatever Android says: Android 12 tells
         * wallpapers only when that changes, and one that was just set can miss it, as it is not quite there yet. It would stand still.
         */
        fun behind(who: Any, on: Boolean) { val now = if (on) who else front.takeIf { it !== who }; if (now !== front) { front = now; again() } }

        /** Whether nothing is to move now. */
        internal fun calm(c: Context) = c.getSystemService(PowerManager::class.java).isPowerSaveMode || Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

        /** A GIF or WebP that fills the screen. It keeps its own time, so it only has to be drawn often enough. */
        private fun loop(f: File, w: Int, h: Int): ((Canvas, Float) -> Unit)? {
            if (Build.VERSION.SDK_INT < 28) return null
            val d = try { ImageDecoder.decodeDrawable(ImageDecoder.createSource(f)) { dec, info, _ -> val k = maxOf(w / info.size.width.toFloat(), h / info.size.height.toFloat()); if (k < 1) dec.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1)) } } catch (_: IOException) { return null }
            val k = maxOf(w / d.intrinsicWidth.toFloat(), h / d.intrinsicHeight.toFloat()); val iw = (d.intrinsicWidth * k).toInt() + 1; val ih = (d.intrinsicHeight * k).toInt() + 1
            d.setBounds((w - iw) / 2, (h - ih) / 2, (w + iw) / 2, (h + ih) / 2); var last = -1f
            return { c, t -> if (d is AnimatedImageDrawable) { if (t != last && !d.isRunning) d.start() else if (t == last && d.isRunning) d.stop() }; last = t; c.drawColor(-0x1000000); d.draw(c) }
        }
    }
}
