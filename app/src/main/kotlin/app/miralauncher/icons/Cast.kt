package app.miralauncher.icons

import android.graphics.Bitmap
import android.graphics.Color
import android.util.LruCache
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A small drawing made of glass, such as a sun behind a cloud. Each part in a clearly different colour is a piece of its own, with light along its edge.
 * [mask]: where there is glass, [field]: which way is out from each point and how deep inside it is, and [light]: what is drawn on top, with a soft shadow.
 */
class Cast private constructor(val mask: Bitmap, val field: Bitmap, val light: Bitmap) {
    companion object {
        /** The size of [field], and how depth is written down there: as a part of the width, with [EDGE] added, of which [DEEP] is the most. */
        const val FIELD = 96; const val DEEP = .4f; const val EDGE = .04f
        /** Of how many parts a drawing is at the most, and how different their colours are at least. What is more colourful is a photo. */
        private const val PARTS = 5; private const val APART = 24
        private val made = LruCache<List<Int>, Any>(24)

        /**
         * [b] in glass. [dp]: how many of its points are one. [own]: whether its parts keep their colours, or else it is clear glass, which is [dark] if what is
         * written next to it is. Null if it is too thin for glass, as writing is, or a photo. The same drawing is often there several times.
         */
        fun of(b: Bitmap, dp: Float, own: Boolean, dark: Boolean): Cast? {
            val w = b.width; val h = b.height; val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }; val key = listOf(px.contentHashCode(), w, h, dp.toBits(), if (own) 2 else if (dark) 1 else 0)
            return (made.get(key) ?: (make(px, w, h, dp, own, dark) ?: false).also { made.put(key, it) }) as? Cast
        }

        private fun make(px: IntArray, w: Int, h: Int, dp: Float, own: Boolean, dark: Boolean): Cast? {
            val most = px.maxOf(Color::alpha); if (most < 40) return null
            val solid = FloatArray(px.size) { Color.alpha(px[it]) / most.toFloat() }
            // What is bent by all of it goes over from point to point so gently that half as many will do.
            val w2 = w / 2; val h2 = h / 2; if (w2 < 8 || h2 < 8) return null
            val depth = depth(w2, h2) { val i = it / w2 * 2 * w + it % w2 * 2; solid[i] + solid[i + 1] + solid[i + w] + solid[i + w + 1] > 2 }; if (depth.max() < 1.3f * dp) return null
            val (part, colors) = parts(px, solid, w, h, dp) ?: return null
            // Of clear glass, the brighter a part was, the more light it takes up. That way a cloud can be told from the sun behind it.
            val rank = colors.indices.sortedBy { colors[it][0] }.let { o -> FloatArray(o.size) { i -> if (o.size == 1) 1f else o.indexOf(i) / (o.size - 1f) } }
            val out = IntArray(px.size)
            for (k in colors.indices) {
                val inside = depth(w, h) { part[it] == k }; val way = Way(spread(inside, w, h, max(1, (1.1f * dp).toInt())), w, h); val c = colors[k]
                val tint = if (own) ColorUtils.LABToColor(min(100.0, c[0] + 6), c[1] * 1.1, c[2] * 1.1) else if (dark) 0xFF2A2C33.toInt() else Color.WHITE
                val full = if (own) .82f else if (dark) .2f + .22f * (1 - rank[k]) else .24f + .26f * rank[k]
                for (i in px.indices) if (part[i] == k) {
                    // Thinner towards the bottom right, where light has passed through.
                    val fall = i % w / w.toFloat() * .4f + i / w / h.toFloat() * .6f; way.at(i)
                    out[i] = ColorUtils.compositeColors(Glass.light(max(0f, inside[i] - .5f), way.x, way.y, dp), ColorUtils.setAlphaComponent(tint, (255 * full * (1 - .4f * fall)).toInt()))
                }
            }
            // A shadow lifts it off what is behind it, but is not seen through it.
            val shade = spread(solid, w, h, max(1, (1.2f * dp).toInt())); val low = max(1, (.8f * dp).toInt())
            val light = IntArray(px.size) { i ->
                val under = Color.argb((70 * (if (i >= low * w) shade[i - low * w] else 0f) * (1 - solid[i])).toInt(), 0, 0, 0)
                if (out[i] == 0) under else ColorUtils.compositeColors(ColorUtils.setAlphaComponent(out[i], (Color.alpha(out[i]) * solid[i]).toInt()), under)
            }
            val way = Way(spread(depth, w2, h2, max(1, (dp / 2).toInt())), w2, h2); fun part(x: Float) = (x * 255).toInt().coerceIn(0, 255)
            val field = IntArray(depth.size) { i -> way.at(i); Color.rgb(part(way.x / 2 + .5f), part(way.y / 2 + .5f), part((depth[i] / w2 + EDGE) / DEEP)) }
            fun picture(p: IntArray, w: Int, h: Int) = createBitmap(w, h).also { it.setPixels(p, 0, w, 0, 0, w, h) }
            return Cast(picture(IntArray(px.size) { Color.argb((255 * solid[it]).toInt(), 0, 0, 0) }, w, h), picture(field, w2, h2).scale(FIELD, FIELD), picture(light, w, h))
        }

        /** Which part each point belongs to, or -1, and what colours those have. Null if there are too many. */
        private fun parts(px: IntArray, solid: FloatArray, w: Int, h: Int, dp: Float): Pair<IntArray, List<DoubleArray>>? {
            // Colours that are nearly the same are looked at once.
            fun bin(c: Int) = (Color.red(c) shr 3 shl 10) or (Color.green(c) shr 3 shl 5) or (Color.blue(c) shr 3)
            val count = IntArray(1 shl 15); val sum = Array(3) { IntArray(1 shl 15) }; var all = 0
            for (i in px.indices) if (solid[i] > .85f) { val b = bin(px[i]); count[b]++; all++; sum[0][b] += Color.red(px[i]); sum[1][b] += Color.green(px[i]); sum[2][b] += Color.blue(px[i]) }
            if (all == 0) return null
            fun lab(c: Int) = DoubleArray(3).also { ColorUtils.colorToLAB(c or Color.BLACK, it) }
            class Shade(val lab: DoubleArray, val n: Int)
            fun mean(l: List<Shade>) = l.sumOf { it.n }.let { n -> DoubleArray(3) { k -> l.sumOf { it.lab[k] * it.n } / n } }
            var left = count.indices.filter { count[it] > 0 }.map { b -> Shade(lab(Color.rgb(sum[0][b] / count[b], sum[1][b] / count[b], sum[2][b] / count[b])), count[b]) }; var found = ArrayList<DoubleArray>()
            while (found.size < PARTS && left.sumOf { it.n } > all * .04) {
                var c = left.maxBy { it.n }.lab; repeat(4) { c = mean(left.filter { far(it.lab, c) < APART }.ifEmpty { return@repeat }) }
                val rest = left.filter { far(it.lab, c) >= APART }; if (rest.size == left.size) break; left = rest; found += c
            }
            if (found.isEmpty() || left.sumOf { it.n } > all * .1) return null
            val known = IntArray(1 shl 15) { -1 }
            fun next(c: Int): Int { val b = bin(c); if (known[b] < 0) lab(c).let { l -> known[b] = found.indices.minBy { far(l, found[it]) } }; return known[b] }
            var part = IntArray(px.size) { if (solid[it] > .3f) next(px[it]) else -1 }
            // Where one colour goes over into another bit by bit, both are one part.
            val steps = Array(found.size) { DoubleArray(found.size) }; val times = Array(found.size) { IntArray(found.size) }
            for (y in 0 until h - 1) for (x in 0 until w - 1) { val i = y * w + x; for (o in intArrayOf(1, w)) { val a = part[i]; val b = part[i + o]
                if (a >= 0 && b >= 0 && a != b && solid[i] > .85f && solid[i + o] > .85f) { val d = far(lab(px[i]), lab(px[i + o])); steps[min(a, b)][max(a, b)] += d; times[min(a, b)][max(a, b)]++ } } }
            val into = IntArray(found.size) { it }
            for (a in found.indices) for (b in a + 1 until found.size) if (times[a][b] > 0 && steps[a][b] / times[a][b] < 7) { val (x, y) = into[a] to into[b]; for (k in into.indices) if (into[k] == y) into[k] = x }
            if (into.distinct().size < found.size) { val kept = into.distinct(); found = ArrayList(kept.map { k -> val m = found.indices.filter { into[it] == k }; DoubleArray(3) { c -> m.sumOf { found[it][c] } / m.size } }); for (i in part.indices) if (part[i] >= 0) part[i] = kept.indexOf(into[part[i]]) }
            // Between two colours there may be a line in what looks like a third one.
            if (found.size > 1) repeat(max(1, (dp / 2).toInt())) { val was = part; val n = IntArray(found.size)
                part = IntArray(was.size) { i -> val x = i % w; val y = i / w; if (was[i] < 0 || x == 0 || y == 0 || x == w - 1 || y == h - 1) was[i] else { n.fill(0); for (dy in -1..1) for (dx in -1..1) was[i + dy * w + dx].let { if (it >= 0) n[it]++ }; n[was[i]]++; n.indices.maxBy { n[it] } } } }
            return part to found
        }
        /** How different two colours are, with less weight on how bright they are: shading does not make another part. */
        private fun far(a: DoubleArray, b: DoubleArray): Double { val l = a[0] - b[0]; val x = a[1] - b[1]; val y = a[2] - b[2]; return sqrt(l * l * .5 + x * x + y * y) }

        /** Which way is out, for one point after the other: where it gets less deep. */
        private class Way(private val depth: FloatArray, private val w: Int, private val h: Int) {
            var x = 0f; var y = 0f
            fun at(i: Int) {
                val a = i % w; val b = i / w; val dx = depth[b * w + max(0, a - 1)] - depth[b * w + min(w - 1, a + 1)]; val dy = depth[max(0, b - 1) * w + a] - depth[min(h - 1, b + 1) * w + a]
                val l = hypot(dx, dy).coerceAtLeast(1e-3f); x = dx / l; y = dy / l
            }
        }

        /** How far each point that is [on] is from the next one that is not, or from the edge of the picture. */
        private inline fun depth(w: Int, h: Int, on: (Int) -> Boolean): FloatArray {
            val up = FloatArray(w * h) { if (on(it)) 1f else 0f }; val far = 1e6f
            for (x in 0 until w) {
                var d = 0f; for (y in 0 until h) { val i = y * w + x; d = if (up[i] > 0) d + 1 else 0f; up[i] = d }
                d = 0f; for (y in h - 1 downTo 0) { val i = y * w + x; d = if (up[i] > 0) d + 1 else 0f; up[i] = min(up[i], d) }
            }
            return FloatArray(w * h) { i -> if (up[i] == 0f) 0f else {
                val x = i % w; val row = i - x; var best = far; var k = 0
                while (k < w && k * k < best) { val l = if (x - k < 0) 0f else up[row + x - k]; val r = if (x + k >= w) 0f else up[row + x + k]; best = min(best, k * k + min(l * l, r * r)); k++ }
                sqrt(best)
            } }
        }
        /** Each point as the mean of those around it. */
        private fun spread(a: FloatArray, w: Int, h: Int, r: Int): FloatArray {
            var from = a
            repeat(2) { for ((step, along, across) in listOf(Triple(1, w, h), Triple(w, h, w))) {
                val to = FloatArray(a.size); val next = if (step == 1) w else 1
                for (l in 0 until across) { var sum = 0f; for (i in -r until along) { if (i + r < along) sum += from[l * next + (i + r) * step]; if (i - r - 1 >= 0) sum -= from[l * next + (i - r - 1) * step]; if (i >= 0) to[l * next + i * step] = sum / (2 * r + 1) } }
                from = to
            } }
            return from
        }
    }
}
