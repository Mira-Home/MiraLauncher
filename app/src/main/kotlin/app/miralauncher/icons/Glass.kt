package app.miralauncher.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import androidx.core.graphics.createBitmap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Draws what is seen through a piece of glass: on what, for which view, where in it, how round its corners are and in which shape. Whether it could. */
typealias Through = (Canvas, android.view.View, RectF, FloatArray, Path) -> Boolean

/** What a piece of glass is like: see [app.miralauncher.model.P.GlassOf]. For [blur], [bend] and [shine], 1 is usual, 0 is none and 2 is the most. */
data class Pane(val kind: String = "COLOR", /** From 0 to 1, or null: as the colour has it. */ val clear: Float? = null, val blur: Float = 1f, val bend: Float = 1f, val shine: Float = 1f) {
    /** The colour of a piece that is meant to be of this [color]. */
    fun tint(color: Int): Int = (clear ?: .65f).let { see -> when (kind) {
        "CLEAR" -> alpha(Color.WHITE, (1 - see) * .55f); "SMOKY" -> alpha(0xFF12131A.toInt(), .12f + (1 - see) * .75f); else -> if (clear == null) color else alpha(color, (1 - see) * .9f)
    } }
    private fun alpha(c: Int, a: Float) = (c and 0xFFFFFF) or ((a * 255 + .5f).toInt().coerceIn(1, 255) shl 24)
    companion object { val USUAL = Pane() }
}

/**
 * The light on the edge of a piece of glass. Its rim is rounded, so each part of it faces another way: what faces the light, up and to the left, is
 * the brightest, light that has passed through gathers on the opposite side, and the rest has only a thin line. Worked out from where the rim faces
 * rather than from where it is, so that a long bar is lit in the same way as a small icon.
 */
object Glass {
    /** How deep inside a shape each point is, and which way is out from there. */
    class Field(val w: Int, val h: Int, val depth: FloatArray, val outX: FloatArray, val outY: FloatArray)

    // Where the light comes from: mostly from above, and a little from the left.
    private const val LIGHT_X = -.6f; private const val LIGHT_Y = -.8f

    /** What the light adds at a point [d] inside of the edge, which faces ([x], [y]). [u]: the size of what is a dp on an icon of usual size. */
    internal fun light(d: Float, x: Float, y: Float, u: Float): Int {
        val f = x * LIGHT_X + y * LIGHT_Y; val to = max(f, 0f).let { it * it }; val from = max(-f, 0f).let { it * it }
        val line = (1 - abs(d - .55f * u) / (.65f * u)).coerceIn(0f, 1f); val glow = exp(-max(d, 0f) / (3.2f * u))
        val bright = (line * (.16f + .8f * to + .55f * from) + glow * (.05f + .2f * to + .14f * from)).coerceIn(0f, 1f)
        val dark = glow * (1 - abs(f)) * .07f
        val a = 1 - (1 - dark) * (1 - bright); if (a < .004f) return 0
        val v = (255 * bright / a).toInt().coerceIn(0, 255); return Color.argb((255 * a).toInt().coerceIn(0, 255), v, v, v)
    }
    /** Draws light as strong as it is to be: more than the usual is the same once more on top. */
    inline fun lit(shine: Float, alpha: Int = 255, draw: (Int) -> Unit) { var left = shine; while (left > .01f) { draw((alpha * min(left, 1f)).toInt()); left -= 1f } }
    /** How far in from the edge there is any light. */
    private fun reach(u: Float) = ceil(12 * u).toInt()

    // ---- Any shape ------------------------------------------------------------------------------------------------

    /** The outline of [p] as short lines from one point to the next: x, y and which way is out there, for each. A NaN ends one of several outlines. */
    private fun outline(p: Path, step: Float): FloatArray {
        val m = PathMeasure(p, true); val all = ArrayList<Float>(); val at = FloatArray(2); val along = FloatArray(2)
        do {
            val n = max(8, (m.length / step).toInt()); val line = FloatArray(n * 4); if (m.length <= 0) continue
            for (i in 0 until n) if (m.getPosTan(m.length * i / n, at, along)) { line[i * 4] = at[0]; line[i * 4 + 1] = at[1]; line[i * 4 + 2] = along[1]; line[i * 4 + 3] = -along[0] }
            // The other way round, out is on the other side.
            var area = 0f; for (i in 0 until n) { val o = (i + 1) % n * 4; area += line[i * 4] * line[o + 1] - line[o] * line[i * 4 + 1] }
            if (area < 0) for (i in 0 until n) { line[i * 4 + 2] *= -1f; line[i * 4 + 3] *= -1f }
            for (i in 0..n) for (k in 0..3) all += line[i % n * 4 + k]; all += Float.NaN; repeat(3) { all += 0f }
        } while (m.nextContour())
        return all.toFloatArray()
    }

    /** Looks for the closest place on the outline from each point. Outside, the depth is less than nothing. Only for small pictures. */
    fun field(p: Path, w: Int, h: Int): Field {
        val line = outline(p, max(1f, max(w, h) / 40f)); val depth = FloatArray(w * h); val ox = FloatArray(w * h); val oy = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x; val px = x + .5f; val py = y + .5f; var best = Float.MAX_VALUE; var at = 0; var part = 0f
            var k = 0; while (k + 4 < line.size) {
                val ax = line[k]; val ay = line[k + 1]; val dx = line[k + 4] - ax; val dy = line[k + 5] - ay
                if (!dx.isNaN()) { val t = (((px - ax) * dx + (py - ay) * dy) / max(dx * dx + dy * dy, 1e-6f)).coerceIn(0f, 1f); val qx = px - ax - t * dx; val qy = py - ay - t * dy; val q = qx * qx + qy * qy; if (q < best) { best = q; at = k; part = t } }
                k += 4
            }
            if (best == Float.MAX_VALUE) continue
            val nx = line[at + 2] + (line[at + 6] - line[at + 2]) * part; val ny = line[at + 3] + (line[at + 7] - line[at + 3]) * part; val l = hypot(nx, ny).coerceAtLeast(1e-3f); ox[i] = nx / l; oy[i] = ny / l
            val bx = line[at] + (line[at + 4] - line[at]) * part; val by = line[at + 1] + (line[at + 5] - line[at + 1]) * part
            kotlin.math.sqrt(best).let { depth[i] = if ((px - bx) * nx + (py - by) * ny > 0) -it else it }
        }
        return Field(w, h, depth, ox, oy)
    }

    /** The deeper inside a point is, the more of the rim around it counts for which way is out there. */
    private fun soften(f: Field, u: Float) {
        val r = max(1, (2 * u).toInt()); val inside = FloatArray(f.w * f.h) { if (f.depth[it] < -1) 0f else 1f }
        fun spread(a: FloatArray): FloatArray {
            var from = a; repeat(2) { for ((step, along, across) in listOf(Triple(1, f.w, f.h), Triple(f.w, f.h, f.w))) {
                val to = FloatArray(a.size); val next = if (step == 1) f.w else 1
                for (l in 0 until across) for (i in 0 until along) { var sum = 0f; for (k in max(0, i - r)..min(along - 1, i + r)) sum += from[l * next + k * step]; to[l * next + i * step] = sum }
                from = to
            } }
            return from
        }
        val much = spread(inside); val x = spread(FloatArray(inside.size) { f.outX[it] * inside[it] }); val y = spread(FloatArray(inside.size) { f.outY[it] * inside[it] })
        for (i in inside.indices) if (much[i] > 0) { val k = (f.depth[i] / (3 * u)).coerceIn(0f, 1f); f.outX[i] += (x[i] / much[i] - f.outX[i]) * k; f.outY[i] += (y[i] / much[i] - f.outY[i]) * k }
    }

    private val shapes = object : LruCache<List<Any>, Bitmap>(4_000_000) { override fun sizeOf(key: List<Any>, value: Bitmap) = value.byteCount }
    /** What tells one path from another: some of its points. */
    private fun sign(p: Path): List<Any> { val m = PathMeasure(p, true); val at = FloatArray(2); return (0 until 24).flatMap { m.getPosTan(m.length * it / 24, at, null); listOf((at[0] * 4).toInt(), (at[1] * 4).toInt()) } }

    /** The light on glass in this [shape], which lies within [b], or on the part of a larger one that does. [size] is that of an icon with a rim as thick as wanted.
     * [narrow]: two sides are close to each other somewhere. There, light from one goes over into that from the other instead of ending in the middle. */
    fun edge(c: Canvas, shape: Path, b: RectF, size: Float, alpha: Int = 255, narrow: Boolean = false) {
        val w = ceil(b.width()).toInt(); val h = ceil(b.height()).toInt(); if (w <= 0 || h <= 0) return
        val own = Path(shape).apply { offset(-b.left, -b.top) }
        // Of a larger one, only what is near enough to matter.
        val all = RectF().also { own.computeBounds(it, true) }; val far = 3f * reach(size / 54); val near = RectF(-far, -far, w + far, h + far)
        if (!near.contains(all)) own.op(Path().apply { addRect(near, Path.Direction.CW) }, Path.Op.INTERSECT)
        val key = listOf<Any>(w, h, size, narrow) + sign(own)
        val lit = shapes.get(key) ?: field(own, w, h).let { f ->
            val u = size / 54f; if (narrow) soften(f, u); val px = IntArray(w * h) { i -> if (f.depth[i] < -1f) 0 else light(max(f.depth[i], 0f), f.outX[i], f.outY[i], u) }
            // Cut to the shape by drawing it, which has a smooth edge.
            val raw = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
            createBitmap(w, h).also { o -> Canvas(o).drawPath(own, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.BitmapShader(raw, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP) }) }
        }.also { shapes.put(key, it) }
        c.drawBitmap(lit, b.left, b.top, Paint(Paint.FILTER_BITMAP_FLAG).apply { this.alpha = alpha })
    }

    // ---- Bars and panels --------------------------------------------------------------------------------------------

    /**
     * The light on a panel with these corners: top left, top right, bottom right, bottom left. The sides between them are the same all along,
     * so it is enough to work out the corners and to stretch what is between.
     */
    class Frame(private val round: FloatArray, private val u: Float, /** As in [Pane]. */ private val shine: Float = 1f) {
        private var of: Pair<Int, Int>? = null; private var picture: Bitmap? = null; private var cut = 0; private val paint = Paint(); private val from = Rect(); private val to = RectF()
        var alpha = 255

        private fun make(w: Int, h: Int): Bitmap {
            cut = min(max(ceil(round.max()).toInt(), reach(u)) + 1, min(w, h) / 2).coerceAtLeast(1); val mw = min(w, 2 * cut + 1); val mh = min(h, 2 * cut + 1)
            val px = IntArray(mw * mh); val hw = mw / 2f; val hh = mh / 2f; val least = min(hw, hh)
            for (y in 0 until mh) for (x in 0 until mw) {
                val qx = x + .5f - hw; val qy = y + .5f - hh; val r = min(round[if (qy < 0) (if (qx < 0) 0 else 1) else if (qx < 0) 3 else 2], least)
                val ax = abs(qx) - hw + r; val ay = abs(qy) - hh + r
                val d = r - hypot(max(ax, 0f), max(ay, 0f)) - min(max(ax, ay), 0f); val seen = (d + .5f).coerceIn(0f, 1f); if (seen == 0f || d > reach(u)) continue
                val far = min(max(r, 6 * u), least); val bx = max(abs(qx) - hw + far, 0f); val by = max(abs(qy) - hh + far, 0f); val l = hypot(bx, by); if (l == 0f) continue
                val lit = light(d, if (qx < 0) -bx / l else bx / l, if (qy < 0) -by / l else by / l, u)
                px[y * mw + x] = if (seen == 1f) lit else (lit and 0xFFFFFF) or ((Color.alpha(lit) * seen).toInt() shl 24)
            }
            return Bitmap.createBitmap(px, mw, mh, Bitmap.Config.ARGB_8888)
        }

        fun draw(c: Canvas, b: RectF) = lit(shine, alpha) { a -> paint.alpha = a; once(c, b) }
        private fun once(c: Canvas, b: RectF) {
            val w = b.width().toInt(); val h = b.height().toInt(); if (w <= 0 || h <= 0) return
            val p = picture?.takeIf { of == w to h } ?: make(w, h).also { picture = it; of = w to h }
            val xs = parts(p.width, w); val ys = parts(p.height, h)
            for ((sy, dy) in ys) for ((sx, dx) in xs) {
                from.set(sx.first, sy.first, sx.second, sy.second); to.set(b.left + dx.first, b.top + dy.first, b.left + dx.second, b.top + dy.second); c.drawBitmap(p, from, to, paint)
            }
        }
        /** Both ends as they are, and what is between stretched to fit: for each part, from where in the picture and where to. */
        private fun parts(n: Int, whole: Int) = if (n == whole) listOf((0 to n) to (0 to whole)) else listOf((0 to cut) to (0 to cut), (cut to n - cut) to (cut to whole - cut), (n - cut to n) to (whole - cut to whole))
    }
}
