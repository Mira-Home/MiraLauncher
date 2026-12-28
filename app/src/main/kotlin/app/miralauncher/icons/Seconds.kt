package app.miralauncher.icons

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.core.graphics.createBitmap
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.hypot

/**
 * The hand for the seconds of a clock, as a picture of its own. The rest of a clock looks the same for a minute, so once a second only this has to be
 * turned. To draw all of the clock anew takes far longer, above all in the frame of an icon pack or as glass.
 *
 * It is found by comparing the finished icon with and without it. So it looks as it does in that pack, frame and style, whatever they do.
 */
class Hand private constructor(private val picture: Bitmap, private val x: Float, private val y: Float, private val midX: Float, private val midY: Float, private val size: Int, /** What lies on the clock and so hides the hand, such as the sign of a work app. */ private val over: Bitmap?) {
    fun draw(c: Canvas, b: RectF, second: Int, paint: Paint) {
        val k = b.width() / size; val n = if (over != null) c.saveLayer(b, null) else c.save()
        c.save(); c.translate(b.left, b.top); c.scale(k, k); c.rotate((second - AT) * 6f, midX, midY); c.drawBitmap(picture, x, y, paint); c.restore()
        if (over != null) c.drawBitmap(over, null, b, Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        c.restoreToCount(n)
    }

    companion object {
        /** The seconds at which the hand is looked at. It lies level then, which leaves its edges clean, and far from the hour and the minute hand at six o'clock. */
        const val AT = 45; const val AGAIN = 15
        /** How much a point has to differ to count, of 255. */ private const val SEEN = 10
        /** How much of what the hand changes may be different from what the turned picture makes of it. Light on its edges does not turn with it. */ private const val OFF = .5f
        /** A hand is thin. If more than this part of an icon changes, something else does. */ private const val MOST = .2f

        /**
         * The hand of a clock that looks like [bare] without it, and like [one] and [two] with it at [AT] and [AGAIN]. It is null if there is none to be
         * seen. If what changes is not something that turns, this is no hand, and [IllegalArgumentException] says so.
         */
        fun find(bare: Bitmap, one: Bitmap, two: Bitmap, over: Bitmap? = null): Hand? {
            val n = bare.width; val o = premultiplied(bare); val a = premultiplied(one); val b = premultiplied(two); val da = apart(o, a); val db = apart(o, b); val ab = apart(a, b)
            // Some styles shade all of a clock a little differently because of the hand. Only what is in another place the next time is the hand, and what is under both around the middle.
            val ha = IntArray(da.size) { if (ab[it] > 0 && da[it] > db[it]) da[it] else 0 }; val hb = IntArray(db.size) { if (ab[it] > 0 && db[it] > da[it]) db[it] else 0 }
            val ca = middle(ha, n); val cb = middle(hb, n); if (ca == null && cb == null) return null; require(ca != null && cb != null) { "only there at times" }
            require(maxOf(ca[2], cb[2], da.indices.count { da[it] > 0 && ha[it] == 0 }.toFloat()) < MOST * n * n) { "too much changes" }
            // Half a turn lies between the two, so what they turn around is halfway. Mostly it is the middle of the icon.
            var mx = (ca[0] + cb[0]) / 2; var my = (ca[1] + cb[1]) / 2; if (hypot(mx - n / 2f, my - n / 2f) < n * .02f) { mx = n / 2f; my = n / 2f }
            val k = n / 20; for (i in together((-k..k).flatMap { y -> (-k..k).map { x -> (my.toInt() + y).coerceIn(0, n - 1) * n + (mx.toInt() + x).coerceIn(0, n - 1) } }, n, BooleanArray(n * n)) { da[it] > 0 && db[it] > 0 && ab[it] == 0 }) { ha[i] = da[i]; hb[i] = db[i] }
            for (h in listOf(ha, hb)) tidy(h, n)
            val r = Rect(n, n, 0, 0); for (i in ha.indices) if (ha[i] > 0) r.union(i % n, i / n, i % n + 1, i / n + 1)
            val px = IntArray(r.width() * r.height())
            fun best(x: Int, y: Int, near: Int): Int { var best = y * n + x; for (v in maxOf(y - near, 0)..minOf(y + near, n - 1)) for (u in maxOf(x - near, 0)..minOf(x + near, n - 1)) if (ha[v * n + u] > ha[best]) best = v * n + u; return best }
            for (y in r.top until r.bottom) for (x in r.left until r.right) { val at = y * n + x; if (ha[at] == 0) continue
                // What goes the other way than the hand beside it, darker where that is bright, is its shadow. Light does not turn, so that is left out.
                // A hand that covers what it is on is of the same colour here and there, and one that lets that through does the same to it here and there.
                val beside = 4 * best(x, y, n / 16); fun alike(base: Int) = (1..3).sumOf { c -> (seen(a, 4 * at, c) - seen(o, 4 * at, c)) * (seen(a, beside, c) - seen(o, base, c)) } > 0
                if (!alike(4 * at) && !alike(beside)) continue
                // Where it is seen best near here, all of it is hand. That tells how much of it is at a point of its edge.
                px[(y - r.top) * r.width() + x - r.left] = part(o, a, 4 * at, 4 * best(x, y, maxOf(2, n / 60)))
            }
            val hand = Hand(Bitmap.createBitmap(px, r.width(), r.height(), Bitmap.Config.ARGB_8888).apply { setHasMipMap(true) }, r.left.toFloat(), r.top.toFloat(), mx, my, n, over)
            val turned = bare.copy(Bitmap.Config.ARGB_8888, true); Hand(hand.picture, hand.x, hand.y, mx, my, n, null).draw(Canvas(turned), RectF(0f, 0f, n.toFloat(), n.toFloat()), AGAIN, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            val t = premultiplied(turned); val on = apart(o, t); fun looks(x: IntArray, i: Int) = (1..3).maxOf { c -> abs(seen(x, 4 * i, c) - seen(b, 4 * i, c)) }
            val off = hb.indices.sumOf { if (hb[it] > 0 || on[it] > 0) looks(t, it).toLong() else 0 } / hb.indices.sumOf { if (hb[it] > 0) looks(o, it).toLong() else 0 }.coerceAtLeast(1).toFloat(); require(off < OFF) { "it does not turn: $off" }
            return hand
        }

        /** All points that [fit] and hang together with these. */
        private fun together(those: List<Int>, n: Int, known: BooleanArray, fit: (Int) -> Boolean): List<Int> {
            val all = ArrayList<Int>(); fun add(i: Int) { if (!known[i] && fit(i)) { known[i] = true; all += i } }
            those.forEach(::add); var i = 0
            while (i < all.size) { val x = all[i] % n; val y = all[i++] / n; for (v in maxOf(y - 1, 0)..minOf(y + 1, n - 1)) for (u in maxOf(x - 1, 0)..minOf(x + 1, n - 1)) add(v * n + u) }
            return all
        }
        /** Takes away specks. They come from edges that are shaded a little differently, and are no part of a hand. */
        private fun tidy(h: IntArray, n: Int) {
            val known = BooleanArray(h.size); val all = h.indices.mapNotNull { i -> if (h[i] > 0 && !known[i]) together(listOf(i), n, known) { h[it] > 0 } else null }
            val most = all.maxOfOrNull { it.size } ?: return; for (l in all) if (l.size < most / 20) for (i in l) h[i] = 0
        }
        /** How bright a point is in front of something that is neither light nor dark. */
        private fun seen(p: IntArray, at: Int, c: Int) = p[at + c] + (255 - p[at]) / 2

        /** What was laid on [at] to make it look so, where it is made of what is on [best]. */
        private fun part(o: IntArray, a: IntArray, at: Int, best: Int): Int {
            var up = 0f; var down = 0f; for (c in 0..3) { val d = (a[best + c] - o[at + c]).toFloat(); up += (a[at + c] - o[at + c]) * d; down += d * d }
            if (down == 0f) return 0; val much = (up / down).coerceIn(0f, 1f); val whole = o[best]
            // On something that lets light through, only a part of what is there now is the hand itself.
            // On glass a hand can be darker without being less transparent, or even more so. Then it is as opaque as it takes to look like that.
            fun was(c: Int) = seen(o, best, c).toFloat()
            fun now(c: Int) = seen(a, best, c).toFloat()
            val alpha = if (whole >= 250) 1f else maxOf((a[best] - whole) / (255f - whole), (1..3).maxOf { c -> maxOf(1 - now(c) / was(c).coerceAtLeast(1f), (now(c) - was(c)) / (255 - was(c)).coerceAtLeast(1f)) }).coerceIn(0f, 1f); if (alpha <= 0f) return 0
            fun color(c: Int) = ((now(c) - (1 - alpha) * was(c)) / alpha).toInt().coerceIn(0, 255)
            return Color.argb((255 * much * alpha).toInt(), color(1), color(2), color(3))
        }

        /** Alpha, red, green and blue of each point, with less of a colour where there is less of the point. */
        private fun premultiplied(b: Bitmap): IntArray {
            val n = b.width; val p = IntArray(n * b.height).also { b.getPixels(it, 0, n, 0, 0, n, b.height) }; val to = IntArray(4 * p.size)
            for (i in p.indices) { val a = p[i] ushr 24; to[4 * i] = a; to[4 * i + 1] = (p[i] shr 16 and 255) * a / 255; to[4 * i + 2] = (p[i] shr 8 and 255) * a / 255; to[4 * i + 3] = (p[i] and 255) * a / 255 }
            return to
        }
        /** How different each point is, or 0 where that cannot be seen. */
        private fun apart(o: IntArray, a: IntArray) = IntArray(o.size / 4) { i -> (0..3).maxOf { abs(a[4 * i + it] - o[4 * i + it]) }.let { if (it < SEEN) 0 else it } }
        /** The middle of what is different, and how many points that are, or null if there are none. */
        private fun middle(d: IntArray, n: Int): FloatArray? {
            var x = 0.0; var y = 0.0; var all = 0.0; var count = 0; for (i in d.indices) if (d[i] > 0) { x += (i % n + .5) * d[i]; y += (i / n + .5) * d[i]; all += d[i]; count++ }
            return if (count == 0) null else floatArrayOf((x / all).toFloat(), (y / all).toFloat(), count.toFloat())
        }
    }
}

/** Has the hands for the seconds go on, on whatever shows a clock. Only there is anything drawn, and only while it can be seen. For the main thread. */
class Seconds(private val on: () -> Boolean) {
    private val hands: MutableMap<Bitmap, Hand> = Collections.synchronizedMap(WeakHashMap())
    operator fun get(clock: Bitmap): Hand? = hands[clock]
    operator fun set(clock: Bitmap, hand: Hand) { hands[clock] = hand }

    /** What such a hand was drawn on, and where it stood then. */
    private val views = WeakHashMap<View, Int>()
    private val main = Handler(Looper.getMainLooper())
    private var going = false
    private val beat = Runnable { going = false; if (on()) look() else views.clear() }
    @androidx.annotation.VisibleForTesting internal var clock: () -> Long = System::currentTimeMillis
    /** Time zones differ in hours and minutes only. */
    private fun now() = (clock() / 1000 % 60).toInt()

    /** Draws the hand of [clock] on it, if it has one. [v]: what that is part of. A view that is not on the screen makes a picture for later, on which it would stand still. */
    fun draw(v: View, clock: Bitmap, c: Canvas, b: RectF, paint: Paint) {
        val h = hands[clock] ?: return; if (!shown || !v.isAttachedToWindow) return
        val s = now(); h.draw(c, b, s, paint); views[v] = s; go()
    }
    /** Whether clocks have such hands right now. Asking the phone takes too long for every frame. */
    @Volatile var shown = false

    /** Moves on those that can be seen and are behind. This is also for before a frame in which something may have come back into view. */
    fun look() {
        val s = now(); var some = false
        val i = views.entries.iterator()
        while (i.hasNext()) { val (v, was) = i.next(); if (!v.isAttachedToWindow) i.remove() else if (v.windowVisibility == View.VISIBLE) { some = true; if (was != s && seen(v)) v.invalidate() } }
        if (some) go()
    }
    @androidx.annotation.VisibleForTesting internal fun shownOn(v: View): Int? = views[v]
    private fun go() { if (!going) { going = true; main.postDelayed(beat, 1000 - clock() % 1000) } }

    private val r = Rect()
    /** Out of focus, no hand could be made out, and all that is behind a folder of glass would have to be put out of focus anew for it. */
    private fun seen(v: View): Boolean {
        if (!v.isShown) return false
        var p: Any? = v; while (p is View) { if (p.alpha == 0f || p.getTag(app.miralauncher.R.id.out_of_focus) == true) return false; p = p.parent }
        return v.getGlobalVisibleRect(r)
    }

    /** An icon for where a plain picture is shown, such as in a list. */
    inner class Picture(res: Resources, private val icon: Bitmap) : BitmapDrawable(res, icon) {
        private val box = RectF()
        override fun draw(c: Canvas) { super.draw(c); (callback as? View)?.let { v -> box.set(bounds); draw(v, icon, c, box, paint) } }
    }
}
