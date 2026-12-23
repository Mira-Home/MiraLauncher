package app.miralauncher.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Continues the picture of an older icon past its edges, so that it can fill a frame without being cut. No picture is known to it: it works out from
 * the icon alone which way lines run at its edge and carries them on, adds the grain found nearby, and puts a border that the icon has of its own around
 * the new shape. All of it is plain arithmetic on squares of pixels. Slow, so not for the main thread.
 *
 * Sizes are given for a picture of 288 pixels, or of 512 where the icon itself is looked at.
 */
object ContentFill {
    /** Goes up when the same icon comes out differently, so that no stored picture of an earlier version is used. */
    const val VERSION = 2

    /** [size]: the icon, as a part of the frame. [border]: KEEP, REMOVE or CONTINUE. [grain]: from 0 to 1. [paper]: what is behind an icon without a background, or null for a pale tint of it. */
    data class Options(val size: Float = .9f, val border: String = "KEEP", val grain: Float = 1f, val paper: Int? = null)

    /** The shape of a frame's inside: where it is, and how much of each pixel belongs to it. */
    class Hole(val n: Int, val at: RectF, val cover: FloatArray)

    // ---- Tools ------------------------------------------------------------------------------------------------------

    /** For every pixel, how far the nearest one of those that count is, and which one it is. */
    class Near(n: Int, count: (Int) -> Boolean) {
        val far = FloatArray(n * n); val which = IntArray(n * n)
        init {
            // Along the columns first, then along the rows with the lower envelope of parabolas (Felzenszwalb and Huttenlocher).
            val none = 1 shl 14; val g = IntArray(n * n)
            for (x in 0 until n) {
                var last = -none; for (y in 0 until n) { val i = y * n + x; if (count(i)) last = y; g[i] = last }
                last = 2 * none; for (y in n - 1 downTo 0) { val i = y * n + x; if (g[i] == y) last = y; if (last - y < y - g[i]) g[i] = last }
            }
            val v = IntArray(n); val z = FloatArray(n + 1)
            for (y in 0 until n) {
                val row = y * n; fun f(x: Int) = (y - g[row + x]).toFloat().let { it * it }
                var k = 0; v[0] = 0; z[0] = -1e20f; z[1] = 1e20f
                for (q in 1 until n) {
                    var s: Float
                    while (true) { val p = v[k]; s = ((f(q) + q * q) - (f(p) + p * p)) / (2 * (q - p)); if (s <= z[k] && k > 0) k-- else break }
                    if (s <= z[k]) { v[k] = q; z[k + 1] = 1e20f } else { k++; v[k] = q; z[k] = s; z[k + 1] = 1e20f }
                }
                k = 0
                for (x in 0 until n) { while (z[k + 1] < x) k++; val p = v[k]; far[row + x] = sqrt((x - p) * (x - p) + f(p)); which[row + x] = g[row + p].coerceIn(0, n - 1) * n + p }
            }
        }
    }

    private fun bell(s: Float): FloatArray { val r = (3 * s).toInt() + 1; val g = FloatArray(2 * r + 1) { exp(-.5f * ((it - r) / s).let { x -> x * x }) }; val t = g.sum(); return FloatArray(g.size) { g[it] / t } }

    private fun blur(a: FloatArray, n: Int, s: Float): FloatArray {
        val g = bell(s); val r = g.size / 2; val m = FloatArray(n * n); val o = FloatArray(n * n); val line = FloatArray(n + 2 * r)
        for (y in 0 until n) { for (i in line.indices) line[i] = a[y * n + (i - r).coerceIn(0, n - 1)]; for (x in 0 until n) { var t = 0f; for (k in g.indices) t += g[k] * line[x + k]; m[y * n + x] = t } }
        for (x in 0 until n) { for (i in line.indices) line[i] = m[(i - r).coerceIn(0, n - 1) * n + x]; for (y in 0 until n) { var t = 0f; for (k in g.indices) t += g[k] * line[y + k]; o[y * n + x] = t } }
        return o
    }

    /** What is left of an area after taking away all that is within [r] pixels of its end. */
    private fun shrink(a: BooleanArray, n: Int, r: Int): BooleanArray {
        val s = IntArray((n + 1) * (n + 1)); for (y in 0 until n) for (x in 0 until n) s[(y + 1) * (n + 1) + x + 1] = s[y * (n + 1) + x + 1] + s[(y + 1) * (n + 1) + x] - s[y * (n + 1) + x] + (if (a[y * n + x]) 1 else 0)
        val w = 2 * r + 1
        return BooleanArray(n * n) { i -> val x = i % n; val y = i / n; x >= r && y >= r && x < n - r && y < n - r && s[(y + r + 1) * (n + 1) + x + r + 1] - s[(y - r) * (n + 1) + x + r + 1] - s[(y + r + 1) * (n + 1) + x - r] + s[(y - r) * (n + 1) + x - r] == w * w }
    }

    private class Rgb(val n: Int) {
        val c = Array(3) { FloatArray(n * n) }
        fun copy() = Rgb(n).also { o -> for (k in 0..2) c[k].copyInto(o.c[k]) }
        fun take(i: Int, from: Rgb, j: Int) { for (k in 0..2) c[k][i] = from.c[k][j] }
        /** Between pixels, a mixture of the four around. */
        fun at(k: Int, x: Float, y: Float): Float {
            val a = x.coerceIn(0f, n - 1.001f); val b = y.coerceIn(0f, n - 1.001f); val i = a.toInt(); val j = b.toInt(); val u = a - i; val v = b - j; val p = c[k]; val o = j * n + i
            return (p[o] * (1 - u) + p[o + 1] * u) * (1 - v) + (p[o + n] * (1 - u) + p[o + n + 1] * u) * v
        }
        companion object { fun of(px: IntArray, n: Int) = Rgb(n).also { o -> for (i in px.indices) { o.c[0][i] = Color.red(px[i]).toFloat(); o.c[1][i] = Color.green(px[i]).toFloat(); o.c[2][i] = Color.blue(px[i]).toFloat() } } }
    }
    private fun middle(l: List<Float>) = l.sorted().let { if (it.isEmpty()) 0f else it[it.size / 2] }

    // ---- The icon itself ----------------------------------------------------------------------------------------------

    /** Whether an icon has a background of its own: nearly a square, a circle or the like. One that has not is a sign, with nothing that could go on. */
    fun hasGround(px: IntArray, n: Int): Boolean {
        val ends = ArrayList<IntArray>(); var area = 0
        for (y in 0 until n) { var a = -1; var b = -1; for (x in 0 until n) if (Color.alpha(px[y * n + x]) > 128) { if (a < 0) a = x; b = x; area++ }; if (a >= 0) { ends += intArrayOf(a, y); ends += intArrayOf(b, y) } }
        if (ends.size < n / 2) return false
        val w = ends.maxOf { it[0] } - ends.minOf { it[0] } + 1; val h = ends.last()[1] - ends.first()[1] + 1
        if (w < n / 2 || min(w, h) < .94f * max(w, h)) return false
        // A circle covers 79 % of its square. A triangle, say, has no dents either, but is a sign.
        if (area < .74f * w * h) return false
        // As much as fits in a rubber band around it.
        ends.sortWith(compareBy({ it[0] }, { it[1] })); val hull = ArrayList<IntArray>()
        for (side in 0..1) { val from = hull.size; for (p in if (side == 0) ends else ends.asReversed()) { while (hull.size >= from + 2) { val a = hull[hull.size - 2]; val b = hull.last(); if ((b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0]) <= 0) hull.removeAt(hull.size - 1) else break }; hull += p }; hull.removeAt(hull.size - 1) }
        var twice = 0L; var round = 0f; for (i in hull.indices) { val a = hull[i]; val b = hull[(i + 1) % hull.size]; twice += a[0].toLong() * b[1] - b[0].toLong() * a[1]; round += hypot((a[0] - b[0]).toFloat(), (a[1] - b[1]).toFloat()) }
        // The corners were middles of pixels, of which half is outside.
        return area > .955f * (abs(twice) / 2f + round / 2 + 1)
    }

    /** The part of an icon that can go on: all of it, or what is within its border. [wide] is how wide that is, of 512, or 0. */
    private class Part(val known: BooleanArray, val box: RectF, val wide: Float, val inward: Near, val solid: RectF)

    private fun part(px: IntArray, c: Rgb, look: Boolean): Part {
        val n = c.n; val u = n / 512f
        val all = BooleanArray(n * n) { Color.alpha(px[it]) > 250 }; val inward = Near(n + 2) { i -> val x = i % (n + 2) - 1; val y = i / (n + 2) - 1; x < 0 || y < 0 || x >= n || y >= n || !all[y * n + x] }
        fun deep(x: Int, y: Int) = inward.far[(y + 1) * (n + 2) + x + 1]
        fun box(of: (Int) -> Boolean): RectF { var l = n; var t = n; var r = -1; var b = -1; for (i in 0 until n * n) if (of(i)) { val x = i % n; val y = i / n; l = min(l, x); r = max(r, x); t = min(t, y); b = max(b, y) }; return RectF(l.toFloat(), t.toFloat(), r + 1f, b + 1f) }
        val solid = box { all[it] }; val plain = Part(all, solid, 0f, inward, solid)
        if (!look) return plain
        val unit = solid.width() / 512
        // From many places at the edge straight inward: after how long is the colour another?
        val start = max(1.5f, 3 * unit); val d = blur(FloatArray(n * n) { deep(it % n, it / n) }, n, 4 * u); val cols = ArrayList<FloatArray>(); val turns = ArrayList<Float>()
        for (y in 1 until n - 1) for (x in 1 until n - 1) {
            if (deep(x, y) !in start..start + 1f) continue
            var gx = d[y * n + x + 1] - d[y * n + x - 1]; var gy = d[(y + 1) * n + x] - d[(y - 1) * n + x]; val g = hypot(gx, gy); if (g < 1e-6f) continue; gx /= g; gy /= g
            if (min(abs(gx), abs(gy)) > .35f) continue // Near corners it is not clear where inward is.
            val own = FloatArray(3) { c.c[it][y * n + x] }; var run = 0; var found = 99f
            for (t in 1..57) { var q = 0f; for (k in 0..2) q += (c.at(k, x + gx * t * unit, y + gy * t * unit) - own[k]).let { it * it }; run = if (q > 4900) run + 1 else 0; if (run == 3) { found = t - 2f; break } }
            cols += own; turns += found
        }
        if (turns.size < 20) return plain
        val main = FloatArray(3) { k -> middle(cols.map { it[k] }) }; fun off(o: FloatArray) = sqrt((0..2).sumOf { k -> (o[k] - main[k]).let { it * it }.toDouble() }).toFloat()
        var q = middle(turns.filterIndexed { i, _ -> off(cols[i]) < 130 }); val both = turns.indices.count { abs(turns[it] - q) <= max(4f, .35f * q) && off(cols[it]) < 130 } / turns.size.toFloat()
        // A border is thin, as wide on all sides and of one colour, though something may lie over a part of it.
        // A wider one has to be there on most of every side.
        if (q > (if (both > .7f) 28 else 15) || both < .25f) return plain
        q = max(q, turns.filter { it <= 2.2f * q }.sorted().let { it[(it.size * .85f).toInt().coerceAtMost(it.size - 1)] })
        val cut = (q + 9) * unit; val inner = BooleanArray(n * n) { all[it] && deep(it % n, it / n) > cut }; val b = box { inner[it] }; if (b.width() < n / 3f || b.height() < n / 3f) return plain
        // In the corners of a square more of the border is left, unless it is a badge of the same colour.
        val w = b.width(); val r = .19f * w
        for (right in listOf(false, true)) for (low in listOf(false, true)) {
            val gone = ArrayList<Int>(); var match = 0; var beside = 0; var alike = 0
            val mx = if (right) b.right - r else b.left + r; val my = if (low) b.bottom - r else b.top + r
            for (y in (if (low) my.toInt() else b.top.toInt()) until (if (low) b.bottom.toInt() else my.toInt())) for (x in (if (right) mx.toInt() else b.left.toInt()) until (if (right) b.right.toInt() else mx.toInt())) {
                val i = y * n + x; if (!inner[i]) continue
                val z = hypot(x + .5f - mx, y + .5f - my); val near = off(FloatArray(3) { c.c[it][i] }) < 130
                if (z > r) { gone += i; if (near) match++ } else if (z > r - .09f * w && z < r - .03f * w) { beside++; if (near) alike++ }
            }
            if (gone.isNotEmpty() && match > gone.size / 2 && alike < .4f * beside) gone.forEach { inner[it] = false }
        }
        return Part(inner, b, q + 3, inward, solid)
    }

    /** The colours of an icon's border: for each direction, from the outside inward. Null where something lies over it. */
    private fun border(c: Rgb, p: Part): Array<Array<FloatArray>?> {
        val n = c.n; val all = 240; val deep = ceil(p.wide).toInt(); val unit = p.solid.width() / 512; val mx = p.solid.centerX() - .5f; val my = p.solid.centerY() - .5f
        val raw = Array(all) { i ->
            val a = 2 * PI.toFloat() * i / all; val dx = cos(a); val dy = sin(a); var s = n * .72f; val out = Array(deep + 1) { FloatArray(3) }
            for (e in 0..deep) {
                val want = max(4, e) * unit
                while (s > 0) { val x = (mx + dx * s).roundToInt(); val y = (my + dy * s).roundToInt(); if (x in 0 until n && y in 0 until n && p.inward.far[(y + 1) * (n + 2) + x + 1] >= want) break; s -= .5f }
                for (k in 0..2) out[e][k] = c.at(k, mx + dx * s, my + dy * s)
            }
            out
        }
        // The middle one of its neighbours, so that a small thing does not leave a mark.
        val calm = Array(all) { i -> Array(deep + 1) { e -> FloatArray(3) { k -> middle((-5..5).map { raw[(i + it + all) % all][e][k] }) } } }
        val soft = bell(3f); val r = soft.size / 2; val smooth = Array(all) { i -> Array(deep + 1) { e -> FloatArray(3) { k -> var t = 0f; for (j in soft.indices) t += soft[j] * calm[(i + j - r + all) % all][e][k]; t } } }
        val main = FloatArray(3) { k -> middle(calm.map { it[0][k] }) }; val own = BooleanArray(all) { i -> (0..2).sumOf { k -> (calm[i][0][k] - main[k]).let { it * it }.toDouble() } < 95 * 95 }
        return Array(all) { i -> if ((-4..4).count { own[(i + it + all) % all] } >= 5) smooth[i] else null }
    }

    // ---- What was not there before ---------------------------------------------------------------------------------------

    /** The inside of the frame with the icon in it. [draw] puts the icon, of which [px] is a picture of the same size as the frame, on a canvas. */
    fun fill(px: IntArray, hole: Hole, o: Options, draw: (Canvas) -> Unit): IntArray {
        val n = hole.n; val u = n / 288f
        fun placed(from: RectF, part: Float): Pair<IntArray, FloatArray> {
            val s = min(hole.at.width(), hole.at.height()) * part / max(from.width(), from.height()); val x = hole.at.centerX() - from.centerX() * s; val y = hole.at.centerY() - from.centerY() * s
            val b = createBitmap(n, n); Canvas(b).run { translate(x, y); scale(s, s); draw(this) }
            return IntArray(n * n).also { b.getPixels(it, 0, n, 0, 0, n, n); b.recycle() } to floatArrayOf(s, x, y)
        }
        if (!hasGround(px, n)) {
            var l = n; var t = n; var r = 0; var b = 0; val sum = LongArray(4)
            for (i in px.indices) if (Color.alpha(px[i]) > 128) { val x = i % n; val y = i / n; l = min(l, x); r = max(r, x + 1); t = min(t, y); b = max(b, y + 1); sum[0] += Color.red(px[i]).toLong(); sum[1] += Color.green(px[i]).toLong(); sum[2] += Color.blue(px[i]).toLong(); sum[3]++ }
            fun pale(k: Int) = 255 - (255 - (sum[k] / max(1, sum[3])).toInt()) * 16 / 100
            val paper = (o.paper ?: Color.rgb(pale(0), pale(1), pale(2))) or 0xFF000000.toInt()
            // Its corners may be corners indeed, so it has to be a little smaller.
            val a = if (r > l) placed(RectF(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat()), o.size * .82f).first else IntArray(n * n)
            return IntArray(n * n) { androidx.core.graphics.ColorUtils.compositeColors(a[it], paper) }
        }
        val from = Rgb.of(px, n); val part = part(px, from, o.border != "CONTINUE")
        val (at, move) = placed(part.box, if (part.wide > 0) min(o.size, .86f) else o.size)
        // Where the icon is now, without its outermost pixels, which are often half something else.
        val here = BooleanArray(n * n) { i ->
            val x = ((i % n + .5f - move[1]) / move[0]).toInt(); val y = ((i / n + .5f - move[2]) / move[0]).toInt()
            Color.alpha(at[i]) > 250 && x in 0 until n && y in 0 until n && part.known[y * n + x]
        }
        val know = shrink(here, n, max(1, (2 * u).roundToInt())).let { k -> if (k.any { it }) k else here }
        if (know.none { it }) return at
        val out = lines(Rgb.of(at, n), know, hole, u)
        if (o.grain > 0) grain(out, know, hole, u, o.grain)
        if (part.wide > 0 && o.border == "KEEP") around(out, border(from, part), part.wide, hole)
        return IntArray(n * n) { i -> Color.rgb(out.c[0][i].roundToInt().coerceIn(0, 255), out.c[1][i].roundToInt().coerceIn(0, 255), out.c[2][i].roundToInt().coerceIn(0, 255)) }
    }

    /** Carries on what is there in the direction it runs at the edge. From the edge outward, each pixel becomes a mixture of its neighbours, those along the line before all. */
    private fun lines(a: Rgb, know: BooleanArray, hole: Hole, u: Float): Rgb {
        val n = a.n; val near = Near(n) { know[it] }; val full = a.copy(); for (i in know.indices) if (!know[i]) full.take(i, a, near.which[i])
        val deep = shrink(know, n, max(1, (2 * u).roundToInt())); val m = FloatArray(n * n) { if (deep[it]) 1f else 0f }
        var xx = FloatArray(n * n); var yy = FloatArray(n * n); var xy = FloatArray(n * n)
        for (y in 1 until n - 1) for (x in 1 until n - 1) { val i = y * n + x; if (deep[i]) for (p in full.c) { val gx = p[i + 1] - p[i - 1]; val gy = p[i + n] - p[i - n]; xx[i] += gx * gx; yy[i] += gy * gy; xy[i] += gx * gy } }
        val s = 2.5f * max(u, .6f); val w = blur(m, n, s); fun even(v: FloatArray) = blur(v, n, s).let { b -> blur(FloatArray(n * n) { near.which[it].let { j -> b[j] / (w[j] + 1e-6f) } }, n, 1.5f * max(u, .6f)) }
        xx = even(xx); yy = even(yy); xy = even(xy)
        val r = max(3, (5 * u).roundToInt()); val zone = Near(n) { hole.cover[it] > 0 }.far
        val todo = know.indices.filter { !know[it] && zone[it] <= 6 * u + 1 }.sortedBy { near.far[it] }; val have = know.copyOf(); val out = full.copy()
        val side = 2 * r + 1; val dist = FloatArray(side * side) { i -> val dx = i % side - r; val dy = i / side - r; (dx * dx + dy * dy).let { q -> if (q == 0 || q > r * r) 0f else 1f / q } }
        for (i in todo) {
            val x = i % n; val y = i / n; val gap = sqrt((xx[i] - yy[i]).let { it * it } + 4 * xy[i] * xy[i]); val turn = .5f * atan2(2 * xy[i], xx[i] - yy[i]) + PI.toFloat() / 2; val lx = cos(turn); val ly = sin(turn)
            val sure = if (gap > 30) 3 * exp(-300 / gap) * gap / (xx[i] + yy[i] + 1e-3f) / (u * u) else 0f
            var t = 0f; var c0 = 0f; var c1 = 0f; var c2 = 0f
            for (dy in -r..r) { val yj = y + dy; if (yj < 0 || yj >= n) continue
                for (dx in -r..r) { val q = dist[(dy + r) * side + dx + r]; val xj = x + dx; if (q == 0f || xj < 0 || xj >= n) continue; val j = yj * n + xj; if (!have[j]) continue
                    val off = dx * ly - dy * lx; val f = sure * off * off; if (f > 40) continue; val k = exp(-f) * q; t += k; c0 += k * out.c[0][j]; c1 += k * out.c[1][j]; c2 += k * out.c[2][j] } }
            // With nothing in that direction, it keeps the colour of the nearest pixel.
            if (t > 1e-12f) { out.c[0][i] = c0 / t; out.c[1][i] = c1 / t; out.c[2][i] = c2 / t }
            have[i] = true
        }
        return out
    }

    /** Adds the fine grain of the picture nearby. Shapes and colours stay, and where the picture is even, so is what goes on from it. */
    private fun grain(g: Rgb, know: BooleanArray, hole: Hole, u: Float, much: Float) {
        val n = g.n; val w = max(2, (4 * u).roundToInt()); val m = w / 2; val reach = (34 * u).roundToInt(); val s = 2.5f * max(u, .5f)
        // How strong it usually is near each place at the edge: the middle value, so that one thing there does not count.
        val fine = FloatArray(n * n); for (p in g.c) { val b = blur(p, n, s); for (i in fine.indices) fine[i] = max(fine[i], abs(p[i] - b[i])) }
        val near = Near(n) { know[it] }; val usual = FloatArray(n * n) { -1f }; val r = (9 * u).roundToInt(); val count = IntArray(256)
        val strong = blur(FloatArray(n * n) { i ->
            if (know[i]) 0f else { val j = near.which[i]
                if (usual[j] < 0) { count.fill(0); var k = 0; for (y in max(0, j / n - r)..min(n - 1, j / n + r)) for (x in max(0, j % n - r)..min(n - 1, j % n + r)) if (know[y * n + x]) { count[(fine[y * n + x] * 4).toInt().coerceAtMost(255)]++; k++ }
                    var left = k / 2; var v = 0; while (left >= count[v]) { left -= count[v]; v++ }; usual[j] = v / 4f }
                usual[j] }
        }, n, 2 * u)
        val limit = FloatArray(n * n) { if (know[it]) 0f else (strong[it] * 2.4f - 2.5f).coerceIn(0f, 26f) * much }
        val needed = BooleanArray(n * n) { hole.cover[it] > 0 && !know[it] }; if (needed.indices.none { needed[it] && limit[it] > 0 }) return
        // Patches of the picture that look the most like what is around each gap, from the edge outward.
        val whole = shrink(know, n, w); val have = know.copyOf(); val out = g.copy(); val side = 2 * w + 1; val fall = FloatArray(side * side) { i -> val x = i % side - w; val y = i / side - w; exp(-(x * x + y * y) / (2 * (w * .6f).let { it * it })) }; val sum = fall.sum()
        val a0 = g.c[0]; val a1 = g.c[1]; val a2 = g.c[2]; val o0 = out.c[0]; val o1 = out.c[1]; val o2 = out.c[2]; val t0 = FloatArray(side * side); val t1 = FloatArray(side * side); val t2 = FloatArray(side * side); val weight = FloatArray(side * side)
        for (i in needed.indices.filter { needed[it] }.sortedBy { near.far[it] }) {
            val x = i % n; val y = i / n; if (have[i] || x < w || y < w || x >= n - w || y >= n - w) continue
            // Where there is to be no grain, no patch has to be looked for.
            if (limit[i] <= 0) { have[i] = true; continue }
            for (k in 0 until side * side) { val j = i + (k / side - w) * n + k % side - w; t0[k] = o0[j]; t1[k] = o1[j]; t2[k] = o2[j]; weight[k] = fall[k] * (if (have[j]) 1f else 2f) }
            var best = Float.MAX_VALUE; var b = -1
            for (yy in max(y - reach, w) until min(y + reach, n - w) step 2) for (xx in max(x - reach, w) until min(x + reach, n - w) step 2) {
                val j = yy * n + xx; if (!whole[j]) continue
                var q = 0f; var k = 0
                for (dy in -w..w) { var p = j + dy * n - w; for (dx in 0 until side) { val d0 = a0[p] - t0[k]; val d1 = a1[p] - t1[k]; val d2 = a2[p] - t2[k]; q += (d0 * d0 + d1 * d1 + d2 * d2) * weight[k]; p++; k++ }; if (q > best) break }
                if (q < best) { best = q; b = j }
            }
            if (b < 0) { have[i] = true; continue }
            for (c in 0..2) { val p = g.c[c]; var shift = 0f; for (k in fall.indices) { val z = (k / side - w) * n + k % side - w; shift += fall[k] * (p[i + z] - p[b + z]) }; shift /= sum; for (dy in -m..m) for (dx in -m..m) { val z = dy * n + dx; if (!have[i + z]) out.c[c][i + z] = p[b + z] + shift } }
            for (dy in -m..m) for (dx in -m..m) have[i + dy * n + dx] = true
        }
        for (c in 0..2) { val low = blur(out.c[c], n, s); val p = g.c[c]; for (i in needed.indices) if (needed[i]) p[i] += (out.c[c][i] - low[i]).coerceIn(-limit[i], limit[i]) }
    }

    /** The icon's border again, as wide as it was, but along the frame. */
    private fun around(g: Rgb, colours: Array<Array<FloatArray>?>, wide: Float, hole: Hole) {
        val n = g.n; val unit = min(hole.at.width(), hole.at.height()) / 512; val m = n + 2; val edge = Near(m) { i -> val x = i % m - 1; val y = i / m - 1; x < 0 || y < 0 || x >= n || y >= n || hole.cover[y * n + x] <= .5f }.far
        val even = blur(edge, m, .8f); val last = colours.firstNotNullOfOrNull { it }?.size?.minus(1) ?: return
        for (y in 0 until n) for (x in 0 until n) {
            val i = y * n + x; if (hole.cover[i] <= 0) continue
            val e = even[(y + 1) * m + x + 1] - .5f; val part = (wide * unit - e + .5f).coerceIn(0f, 1f); if (part == 0f) continue
            val a = (atan2(y + .5f - hole.at.centerY(), x + .5f - hole.at.centerX()) / (2 * PI.toFloat()) * colours.size).roundToInt(); val c = colours[(a + colours.size) % colours.size] ?: continue
            val v = c[(e / unit).toInt().coerceIn(0, last)]; for (k in 0..2) g.c[k][i] += (v[k] - g.c[k][i]) * part
        }
    }
}
