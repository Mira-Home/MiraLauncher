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
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** What changes on a clock with each second, as a picture of its own. */
interface Mark { fun draw(c: Canvas, b: RectF, second: Int, paint: Paint) }

/** A colon that is there every other second. */
class Colon private constructor(private val picture: Bitmap, private val x: Float, private val y: Float, private val size: Int) : Mark {
    override fun draw(c: Canvas, b: RectF, second: Int, paint: Paint) {
        if (second % 2 != 0) return
        val k = b.width() / size; c.save(); c.translate(b.left, b.top); c.scale(k, k); c.drawBitmap(picture, x, y, paint); c.restore()
    }

    companion object {
        /** What makes [bare] look like [whole], or null if they look the same. */
        fun find(bare: Bitmap, whole: Bitmap): Colon? = Hand.between(bare, whole)?.let { (b, r) -> Colon(b, r.left.toFloat(), r.top.toFloat(), bare.width) }
    }
}

/**
 * The hand for the seconds of a clock, as a picture of its own. The rest of a clock looks the same for a minute, so once a second only this has to be
 * turned. To draw all of the clock anew takes far longer, above all in the frame of an icon pack or as glass.
 *
 * It is found by comparing the finished icon with and without it. So it looks as it does in that pack, frame and style, whatever they do.
 */
class Hand private constructor(private val picture: Bitmap, private val x: Float, private val y: Float, private val midX: Float, private val midY: Float, private val size: Int, /** What lies on the clock and so hides the hand, such as the sign of a work app. */ private val over: Bitmap?) : Mark {
    override fun draw(c: Canvas, b: RectF, second: Int, paint: Paint) {
        val k = b.width() / size; val n = if (over != null) c.saveLayer(b, null) else c.save()
        c.save(); c.translate(b.left, b.top); c.scale(k, k); c.rotate((second - AT) * 6f, midX, midY); c.drawBitmap(picture, x, y, paint); c.restore()
        if (over != null) c.drawBitmap(over, null, b, Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
        c.restoreToCount(n)
    }

    companion object {
        /** The seconds at which the hand is looked at. It lies level then, which leaves its edges clean, and far from the hour and the minute hand at six o'clock. */
        const val AT = 45; const val AGAIN = 15
        /** What slides from side to side goes just as far from the middle at those two. At this one, only a hand is askew. */ const val ASKEW = 55
        /** How much a point has to differ to count, of 255. */ private const val SEEN = 4
        /** How well the hand has to fit where it is half a turn later: 1 is just as it is there, 0 is somewhere else. */ private const val LIKE = .65
        /** A hand is thin. If more than this part of an icon changes, something else does. */ private const val MOST = .2f

        /**
         * The hand of a clock that looks like [bare] without it, and with it like [one] at [AT], [two] at [AGAIN] and [three] when [ASKEW]. It is null if
         * there is none to be seen. If what changes is not something that turns, this is no hand, and [IllegalArgumentException] says so.
         */
        fun find(bare: Bitmap, one: Bitmap, two: Bitmap, three: Bitmap, over: Bitmap? = null): Hand? {
            val n = bare.width; val o = premultiplied(bare); val a = premultiplied(one); val b = premultiplied(two)
            val ha = apart(o, a); val hb = apart(o, b); for (h in listOf(ha, hb)) tidy(h, n)
            val ca = middle(ha, n); val cb = middle(hb, n); if (ca == null && cb == null) return null; require(ca != null && cb != null) { "only there at times" }
            require(maxOf(ca[2], cb[2]) < MOST * n * n) { "too much changes" }
            // Half a turn lies between the two, so what they turn around is halfway. Mostly it is the middle of the icon.
            var mx = (ca[0] + cb[0]) / 2; var my = (ca[1] + cb[1]) / 2; if (hypot(mx - n / 2f, my - n / 2f) < n * .02f) { mx = n / 2f; my = n / 2f }
            val c = premultiplied(three); val hc = apart(o, c); tidy(hc, n); val cc = requireNotNull(middle(hc, n)) { "only there at times" }
            // How long it is may differ, as some of it can be beyond the edge. Which way it points may not, unless it is as long on its other side.
            val turn = Math.toRadians((ASKEW - AT) * 6.0); val dx = ca[0] - mx; val dy = ca[1] - my; val x = dx * cos(turn) - dy * sin(turn); val y = dx * sin(turn) + dy * cos(turn); val long = hypot(x, y); val u = cc[0] - mx; val v = cc[1] - my; val away = hypot(u, v)
            require(if (long < n * .02f) away < n * .05f else u * x + v * y > 0 && abs(u * y - v * x) / long < .3f * away + n * .01f) { "it goes elsewhere" }
            val r = Rect(n, n, 0, 0); for (i in ha.indices) if (ha[i] > 0) r.union(i % n, i / n, i % n + 1, i / n + 1)
            // Where the edge of a hand goes over into something else, a point can look like neither. So one by itself says nothing.
            val firm = BooleanArray(n * n) { i -> ha[i] > 0 && (-1..1).sumOf { v -> (-1..1).count { u -> ha.getOrElse(i + v * n + u) { 0 } > ha[i] * .7f } } > 2 }
            fun near(x: Int, y: Int, by: Int, f: (Int) -> Unit) { for (v in maxOf(y - by, r.top)..minOf(y + by, r.bottom - 1)) for (u in maxOf(x - by, r.left)..minOf(x + by, r.right - 1)) if (ha[v * n + u] > 0) f(v * n + u) }
            fun best(x: Int, y: Int): Int { val at = y * n + x; var best = -1; near(x, y, maxOf(2, n / 60)) { if (firm[it] && (best < 0 || ha[it] > ha[best])) best = it }; return if (best < 0) at else best }
            val color = DoubleArray(4); val change = DoubleArray(4); val points = ArrayList<IntArray>()
            // The hand lies level, so in each column it is what stands out the most, with what is right beside that. Fainter traces around it, or where the middle hides it, are none of it.
            val most = IntArray(n) { x -> (r.top until r.bottom).maxOfOrNull { ha[it * n + x] } ?: 0 }; val usual = (r.left until r.right).map { most[it] }.sorted()[r.width() / 2]
            for (y in r.top until r.bottom) for (x in r.left until r.right) { val at = y * n + x; if (ha[at] == 0 || most[x] < usual * .2f) continue
                val beside = maxOf(2, n / 90); if ((maxOf(y - beside, r.top)..minOf(y + beside, r.bottom - 1)).none { ha[it * n + x] > most[x] * .5f }) continue
                // What goes the other way than the hand beside it, darker where that is bright, is its shadow. Light does not turn, so that is left out.
                // A hand that covers what it is on is of the same colour here and there, and one that lets that through does the same to it here and there.
                color.fill(0.0); change.fill(0.0); near(x, y, n / 16) { i -> val much = ha[i].toDouble() * ha[i]; color[0] += much; for (c in 1..3) { color[c] += much * seen(a, 4 * i, c); change[c] += much * (seen(a, 4 * i, c) - seen(o, 4 * i, c)) } }
                fun here(c: Int) = seen(a, 4 * at, c) - seen(o, 4 * at, c)
                if ((1..3).sumOf { here(it) * (color[it] / color[0] - seen(o, 4 * at, it)) } <= 0 && (1..3).sumOf { here(it) * change[it] } <= 0) continue
                // Where it is seen best near here, all of it is hand. That tells how much of it is at a point of its edge.
                points += intArrayOf((y - r.top) * r.width() + x - r.left, 4 * at, 4 * best(x, y))
            }
            fun hand(much: Float, over: Bitmap?): Hand {
                val px = IntArray(r.width() * r.height()); for ((to, at, best) in points) px[to] = part(o, a, at, best, much)
                return Hand(Bitmap.createBitmap(px, r.width(), r.height(), Bitmap.Config.ARGB_8888).apply { setHasMipMap(true) }, r.left.toFloat(), r.top.toFloat(), mx, my, n, over)
            }
            val turned = bare.copy(Bitmap.Config.ARGB_8888, true); hand(1f, null).draw(Canvas(turned), RectF(0f, 0f, n.toFloat(), n.toFloat()), AGAIN, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            val t = premultiplied(turned); val on = apart(o, t); fun looks(x: IntArray, i: Int, b: IntArray) = (1..3).maxOf { c -> abs(seen(x, 4 * i, c) - seen(b, 4 * i, c)) }
            // Whether it is in the same places, however well it is seen there: light falls on glass from one side.
            var both = 0.0; var mine = 0.0; var real = 0.0
            for (i in hb.indices) if (hb[i] > 0 || on[i] > 0) for (c in 1..3) { val p = (seen(t, 4 * i, c) - seen(o, 4 * i, c)).toDouble(); val q = (seen(b, 4 * i, c) - seen(o, 4 * i, c)).toDouble(); both += p * q; mine += p * p; real += q * q }
            val like = both / sqrt(mine * real).coerceAtLeast(1.0); require(like > LIKE) { "it does not turn: $like" }
            // In one colour, one that is about as bright as its dial can hardly be seen on one side of it and well on another. Turned, it is the same all around: as strong as it is on the whole.
            fun strong(h: IntArray, x: IntArray) = h.indices.sumOf { if (h[it] > 0) looks(o, it, x).toLong() else 0 }.toFloat()
            val more = (strong(ha, a) + strong(hb, b) + strong(hc, c)) / 3 / strong(ha, a).coerceAtLeast(1f)
            return hand(if (more > 1.25f) more.coerceAtMost(3f) else 1f, over)
        }

        /** What has to be laid on [bare] for it to look like [whole], and where. */
        internal fun between(bare: Bitmap, whole: Bitmap): Pair<Bitmap, Rect>? {
            val n = bare.width; val o = premultiplied(bare); val a = premultiplied(whole); val d = apart(o, a); val r = Rect(n, n, 0, 0)
            for (i in d.indices) if (d[i] > 0) r.union(i % n, i / n, i % n + 1, i / n + 1)
            if (r.isEmpty) return null; val px = IntArray(r.width() * r.height())
            for (y in r.top until r.bottom) for (x in r.left until r.right) { val i = y * n + x; if (d[i] > 0) px[(y - r.top) * r.width() + x - r.left] = part(o, a, 4 * i, 4 * i, 1f) }
            return Bitmap.createBitmap(px, r.width(), r.height(), Bitmap.Config.ARGB_8888).apply { setHasMipMap(true) } to r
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

        /** What was laid on [at] to make it look so, where it is made of what is on [best]. [more]: how much stronger it is to be than that. */
        private fun part(o: IntArray, a: IntArray, at: Int, best: Int, more: Float): Int {
            var up = 0f; var down = 0f; for (c in 0..3) { val d = (a[best + c] - o[at + c]).toFloat(); up += (a[at + c] - o[at + c]) * d; down += d * d }
            if (down == 0f) return 0; val much = (up / down).coerceIn(0f, 1f); val whole = o[best]
            // On something that lets light through, only a part of what is there now is the hand itself.
            // On glass a hand can be darker without being less transparent, or even more so. Then it is as opaque as it takes to look like that.
            fun was(c: Int) = seen(o, best, c).toFloat()
            fun now(c: Int) = (was(c) + more * (seen(a, best, c) - was(c))).coerceIn(0f, 255f)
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

/** Has the hands for the seconds go on, and colons flash, on whatever shows a clock. Only there is anything drawn, and only while it can be seen. For the main thread. */
class Seconds(private val on: () -> Boolean) {
    private val hands: MutableMap<Bitmap, Mark> = Collections.synchronizedMap(WeakHashMap())
    operator fun get(clock: Bitmap): Mark? = hands[clock]
    operator fun set(clock: Bitmap, hand: Mark) { hands[clock] = hand }
    fun drop(clock: Bitmap) { hands.remove(clock) }
    /** Lets go of the hands of clocks that are gone. Such a map does that only when it is asked for something. */
    fun tidy() { hands.size }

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
