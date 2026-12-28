package app.miralauncher.icons

import android.graphics.Color
import android.graphics.Rect
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Icon packs put a frame behind the icons of apps they have none for. Many have frames in several colours and leave it to chance which
 * app gets which. Here the icon fills the frame, or if it cannot, the frame takes on its colour, so that the two look like one. Pictures are squares of [size] pixels.
 */
object Frame {
    /** The colour along the edge of an icon that has a background of its own, or the most common one there if it has many. Null for one without a background. */
    fun edge(px: IntArray, size: Int): Int? {
        var l = size; var t = size; var r = -1; var b = -1; var n = 0
        for (y in 0 until size) for (x in 0 until size) if (Color.alpha(px[y * size + x]) > 200) { n++; l = minOf(l, x); r = maxOf(r, x); t = minOf(t, y); b = maxOf(b, y) }
        val w = r - l + 1; val h = b - t + 1
        // A circle covers 79 % of its square.
        if (n == 0 || w < size / 3 || h < size / 3 || n < .74f * w * h) return null
        val seen = ArrayList<Int>(); val deep = maxOf(2, size / 40)
        fun look(x: Int, y: Int) { if (x in 0 until size && y in 0 until size) px[y * size + x].let { if (Color.alpha(it) > 200) seen += it } }
        for (y in t + h / 5..b - h / 5) { val row = (l..r).filter { Color.alpha(px[y * size + it]) > 200 }; if (row.isNotEmpty()) { look(row.first() + deep, y); look(row.last() - deep, y) } }
        for (x in l + w / 5..r - w / 5) { val col = (t..b).filter { Color.alpha(px[it * size + x]) > 200 }; if (col.isNotEmpty()) { look(x, col.first() + deep); look(x, col.last() - deep) } }
        if (seen.isEmpty()) return null
        val mean = mean(seen)
        if (seen.sumOf { c -> far(c, mean).toDouble() } / seen.size < 40) return mean
        // Of many colours, the one with the most others like it. A lively one counts for more than black, white or grey, which are often text or shade.
        val some = seen.filterIndexed { i, _ -> i % maxOf(1, seen.size / 200) == 0 }; fun like(c: Int) = some.filter { far(it, c) < 60 }
        fun lively(c: Int) = maxOf(Color.red(c), Color.green(c), Color.blue(c)).let { m -> if (m == 0) 0f else (m - minOf(Color.red(c), Color.green(c), Color.blue(c))) / 255f }
        return mean(like(some.maxBy { c -> like(c).size * (1 + lively(c)) }))
    }

    /** An outline with a colour put into what it encloses, so that it can be filled like any other frame. Null if it encloses nothing, or has something in the middle already. */
    fun closed(px: IntArray, size: Int): IntArray? {
        val within = BooleanArray(px.size); val todo = IntArray(px.size); var n = 0; var at = 0
        fun go(i: Int) { if (!within[i] && Color.alpha(px[i]) <= 100) { within[i] = true; todo[n++] = i } }
        go(size / 2 * size + size / 2)
        while (at < n) {
            val i = todo[at++]; val x = i % size; val y = i / size
            if (x == 0 || y == 0 || x == size - 1 || y == size - 1) return null
            go(i - 1); go(i + 1); go(i - size); go(i + size)
        }
        if (n < .2f * px.size) return null
        // One that stands out from the outline. That is softer at its edge, so the colour goes on for a little beneath it.
        val line = px.filter { Color.alpha(it) > 100 }; val paper = if (line.isEmpty() || light(mean(line)) < 128) Color.WHITE else Color.BLACK
        val out = px.copyOf()
        for (k in 0 until n) { val i = todo[k]; for (dy in -2..2) for (dx in -2..2) { val x = i % size + dx; val y = i / size + dy; if (x in 0 until size && y in 0 until size) (y * size + x).let { out[it] = ColorUtils.compositeColors(px[it], paper) } } }
        return out
    }

    /** A frame that is filled with a colour. Null for a mere outline. */
    fun read(px: IntArray, size: Int): Filled? {
        // How many pixels there are of each kind of colour, and the sum of those.
        val count = IntArray(4096); val sum = Array(3) { LongArray(4096) }; var solid = 0
        for (c in px) if (Color.alpha(c) > 200) {
            val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c); val k = (r shr 4 shl 8) or (g shr 4 shl 4) or (b shr 4)
            solid++; count[k]++; sum[0][k] += r.toLong(); sum[1][k] += g.toLong(); sum[2][k] += b.toLong()
        }
        // A star covers less than half of its square, but unlike an outline it is filled in the middle.
        val middle = size * 3 / 8 until size * 5 / 8
        if (solid < .2f * size * size || middle.sumOf { y -> middle.count { x -> Color.alpha(px[y * size + x]) > 200 } } < .9f * middle.count() * middle.count()) return null
        fun tone(k: Int) = Color.rgb((sum[0][k] / count[k]).toInt(), (sum[1][k] / count[k]).toInt(), (sum[2][k] / count[k]).toInt())
        val main = tone(count.indices.maxBy { count[it] })
        // Between the main colour and the next one, at a border, lie mixtures of both. They change by as much as they have of the main one.
        val reach = count.indices.filter { count[it] > solid / 100 }.sortedByDescending { count[it] }.map { far(tone(it), main) }.firstOrNull { it > 60 } ?: 200f
        val flat = Filled(px, size, main, { reach }) { main }
        val sheet = sheet(px, size); val held = sheet.indices.count { sheet[it] }
        // Where one colour is all that such a frame has, a shade on it or a gloss is left for the icon that fills it.
        return if (held < .2f * solid || sheet.indices.count { sheet[it] && far(px[it], main) < reach / 2 } > .9f * held) flat else gradient(px, size, sheet)
    }

    /** All that hangs together with the middle without a hard edge, even if it goes over from one colour into another. */
    private fun sheet(px: IntArray, size: Int): BooleanArray {
        val most = 2000f / size + 4 // How much the colour may change over four points. At an edge that is smooth it is more than that at least one way.
        fun calm(i: Int): Boolean {
            val x = i % size; val y = i / size; if (x < 2 || y < 2 || x >= size - 2 || y >= size - 2) return false
            val l = px[i - 2]; val r = px[i + 2]; val t = px[i - 2 * size]; val b = px[i + 2 * size]
            return minOf(Color.alpha(px[i]), minOf(Color.alpha(l), Color.alpha(r)), minOf(Color.alpha(t), Color.alpha(b))) > 200 && far(l, r) < most && far(t, b) < most
        }
        val on = BooleanArray(px.size); val todo = IntArray(px.size); var n = 0; var at = 0
        fun go(i: Int) { if (!on[i] && calm(i)) { on[i] = true; todo[n++] = i } }
        go(size / 2 * size + size / 2)
        while (at < n) { val i = todo[at++]; go(i - 1); go(i + 1); go(i - size); go(i + size) }
        return on
    }

    /** A frame that has another colour at each point of its [sheet]. Beside that, it has the one of the nearest. */
    private fun gradient(px: IntArray, size: Int, sheet: BooleanArray): Filled {
        val from = IntArray(px.size) { if (sheet[it]) it else -1 }; val todo = IntArray(px.size); var n = 0; var at = 0
        for (i in px.indices) if (sheet[i]) todo[n++] = i
        fun go(i: Int, of: Int) { if (from[i] < 0) { from[i] = of; todo[n++] = i } }
        while (at < n) { val i = todo[at++]; val x = i % size; if (x > 0) go(i - 1, from[i]); if (x < size - 1) go(i + 1, from[i]); if (i >= size) go(i - size, from[i]); if (i < px.size - size) go(i + size, from[i]) }
        val other = px.indices.filter { !sheet[it] && Color.alpha(px[it]) > 200 && far(px[it], px[from[it]]) > 60 }.map { px[it] }
        val border = if (other.size > n / 100) other.groupBy { it and 0xF0F0F0 }.values.maxBy { it.size }.let(::mean) else null
        val main = mean(px.indices.filter { sheet[it] }.map { px[it] }); val away = FloatArray(px.size) { if (border == null) 200f else far(border, px[from[it]]).coerceAtLeast(20f) }
        return Filled(px, size, main, away::get) { px[from[it]] }
    }

    /** [main]: its colour on the whole. [own]: the one that it has at a point, which is another there if it goes over from one into another. */
    class Filled internal constructor(private val px: IntArray, private val size: Int, private val main: Int, /** How far from that its border is. */ private val reach: (Int) -> Float, private val own: (Int) -> Int) {
        /** How much of its own colour is in each pixel. */
        private val share = FloatArray(px.size) { if (Color.alpha(px[it]) == 0) 0f else (1 - far(px[it], own(it)) / reach(it)).coerceAtLeast(0f) }

        /** Gives its main colour to [to]. The border, shading and the like stay. */
        fun recolour(to: Int) = IntArray(px.size) { if (share[it] > 0) mixed(it, to) else px[it] }

        private fun mixed(i: Int, to: Int): Int {
            val own = own(i); val shade = shade(own)
            fun part(get: (Int) -> Int) = (get(px[i]) + share[i] * (get(to) + shade - get(own))).toInt().coerceIn(0, 255)
            return Color.argb(Color.alpha(px[i]), part(Color::red), part(Color::green), part(Color::blue))
        }

        /** How much lighter or darker than the frame on the whole something becomes where that has this [colour]. */
        private fun shade(colour: Int) = ((light(colour) - light(main)) / 2).coerceIn(-30, 30)

        /** Where the frame ends and what it holds begins. */
        val inside: Rect
        /** How much of what the frame holds shows in each pixel: all of it, but for the edge. */
        val cover: FloatArray

        init {
            val rows = Array(size) { y -> ends { share[y * size + it] } }; val cols = Array(size) { x -> ends { share[it * size + x] } }
            val r = Rect(size, size, 0, 0)
            cover = FloatArray(px.size) { i ->
                val x = i % size; val y = i / size
                if (share[i] > .5f) r.union(x, y, x + 1, y + 1)
                if (x > rows[y].first + 1 && x < rows[y].last - 1 && y > cols[x].first + 1 && y < cols[x].last - 1) 1f else share[i]
            }
            inside = r
        }
        private inline fun ends(at: (Int) -> Float): IntRange {
            var a = size; var b = -1
            for (i in 0 until size) if (at(i) > .5f) { if (a == size) a = i; b = i }
            return a..b
        }

        /** Puts the picture [ground] in place of the main colour. Where the frame was lighter or darker, so is the picture. */
        fun fill(ground: IntArray) = IntArray(px.size) { i ->
            when {
                Color.alpha(ground[i]) < 255 || cover[i] == 0f -> px[i]
                cover[i] < 1f -> mixed(i, ground[i])
                else -> {
                    val shade = shade(px[i]); val g = ground[i]
                    Color.argb(Color.alpha(px[i]), (Color.red(g) + shade).coerceIn(0, 255), (Color.green(g) + shade).coerceIn(0, 255), (Color.blue(g) + shade).coerceIn(0, 255))
                }
            }
        }
    }

    private fun light(c: Int) = (Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)) / 10
    private fun mean(l: List<Int>) = Color.rgb(l.sumOf { Color.red(it) } / l.size, l.sumOf { Color.green(it) } / l.size, l.sumOf { Color.blue(it) } / l.size)
    private fun far(a: Int, b: Int): Float {
        val r = abs(Color.red(a) - Color.red(b)).toFloat(); val g = abs(Color.green(a) - Color.green(b)).toFloat(); val bl = abs(Color.blue(a) - Color.blue(b)).toFloat()
        return sqrt(r * r + g * g + bl * bl)
    }
}
