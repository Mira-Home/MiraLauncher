package app.miralauncher.icons

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import kotlin.math.abs
import kotlin.math.pow

/** Redraws finished icons in another style. To do so it first tells the picture on an icon from the plain tile behind it. */
object IconStyle {
    /** The picture on an icon: how much of each point belongs to it, and the colour of the tile, or null if it has none. */
    private class Parts(val part: FloatArray, val tile: Int?, val photo: Boolean, /** How much each point stands out from the tile, from 0 to 1. */ val depth: FloatArray? = null)

    /** What was found out about an icon as a whole, such as which colour its tile has. */
    class Findings private constructor(private val all: HashMap<String, Any?>, /** Nothing is added any more. */ val done: Boolean) {
        constructor() : this(HashMap(), false)
        @Suppress("UNCHECKED_CAST") fun <T> once(what: String, find: () -> T): T { if (what !in all) { if (done) return find(); all[what] = find() }; return all[what] as T }
        /** The few of them that a clock keeps for as long as it is around. Those about each point would take too much memory. */
        fun lasting() = Findings(HashMap(all.filterKeys { it in LASTING }), true)
    }
    /** See [Studio]: what it makes of an icon as a whole. */
    private val LASTING = setOf("main", "closest", "stands", "place")
    private val findings = ThreadLocal<Findings>()
    /** While [draw] runs, all that is found out about the first icon goes for the others too. So the dial of a clock looks the same wherever its hand is. */
    fun <T> alike(first: Findings, draw: () -> T): T { findings.set(first); try { return draw() } finally { findings.remove() } }
    private val turns = ThreadLocal<Boolean>()
    /** Whether what is drawn now is a clock. */
    val turning get() = turns.get() == true
    fun <T> clock(yes: Boolean, draw: () -> T): T { if (!yes) return draw(); turns.set(true); try { return draw() } finally { turns.remove() } }
    fun <T> same(what: String, find: () -> T): T = findings.get().let { if (it == null) find() else it.once(what, find) }
    /** [a] with what the first icon has wherever that looks the same. */
    private fun same(what: String, px: IntArray, a: FloatArray): FloatArray {
        val f = findings.get()?.takeIf { !it.done } ?: return a; val before = f.once("points") { px }; val was = f.once(what) { a.copyOf() }
        if (before !== px) for (i in a.indices) if (px[i] == before[i]) a[i] = was[i]; return a
    }

    /** What an app gives for its icon: something behind, and something in front of it. */
    class Layers(val back: Bitmap, val front: Bitmap?)

    /**
     * What is behind, if it is the tile that the picture is on. Many games have the picture itself there, and only a word in front of it. With others
     * all of it is in front, and nobody ever sees what is behind.
     */
    private fun Layers.tile(px: IntArray, w: Int): IntArray? {
        val b = pixels(back); if (b.count { Color.alpha(it) > 200 } <= .5f * b.size) return null
        if (front != null) { val f = pixels(front); val all = px.count { Color.alpha(it) > 200 }; if (px.indices.count { Color.alpha(px[it]) > 200 && Color.alpha(f[it]) < 128 } < .04f * all) return null }
        return b.takeIf { lost(b, FloatArray(b.size) { i -> if (Color.alpha(b[i]) > 200) 1f else 0f }, w) < PICTURE }
    }

    /** A plain tile, or one that goes evenly from one colour to another, as most do. For each channel: the colour in the middle, and what is added to the right and down. */
    private class Tile(private val of: Array<FloatArray>) {
        fun at(x: Float, y: Float) = Color.rgb(value(0, x, y), value(1, x, y), value(2, x, y))
        private fun value(k: Int, x: Float, y: Float) = (of[k][0] + of[k][1] * x + of[k][2] * y).toInt().coerceIn(0, 255)

        companion object {
            /** The one that is closest to these colours. [x] and [y] are where each is, counted from their middle. */
            fun through(x: FloatArray, y: FloatArray, colors: IntArray, use: (Int) -> Boolean): Tile? {
                val i = colors.indices.filter(use); if (i.size < 8) return null
                val n = i.size.toFloat(); val mx = i.sumOf { x[it].toDouble() } / n; val my = i.sumOf { y[it].toDouble() } / n
                val xx = i.sumOf { (x[it] - mx) * (x[it] - mx) }; val yy = i.sumOf { (y[it] - my) * (y[it] - my) }; val xy = i.sumOf { (x[it] - mx) * (y[it] - my) }
                val det = xx * yy - xy * xy; if (det < 1e-3 * xx * yy || det == 0.0) return null
                return Tile(Array(3) { k ->
                    val v = { c: Int -> (c shr (16 - 8 * k) and 255).toDouble() }; val mean = i.sumOf { v(colors[it]) } / n
                    val xv = i.sumOf { (x[it] - mx) * (v(colors[it]) - mean) }; val yv = i.sumOf { (y[it] - my) * (v(colors[it]) - mean) }
                    val a = (xv * yy - yv * xy) / det; val b = (yv * xx - xv * xy) / det
                    floatArrayOf((mean - a * mx - b * my).toFloat(), a.toFloat(), b.toFloat())
                })
            }
        }
    }

    /** Points along the edge of an icon, with where they are counted from its middle. */
    private class Edge(val colors: ArrayList<Int> = ArrayList(), private val x: ArrayList<Float> = ArrayList(), private val y: ArrayList<Float> = ArrayList()) {
        fun add(color: Int, atX: Float, atY: Float) { colors += color; x += atX; y += atY }
        operator fun plus(e: Edge) = Edge(ArrayList(colors + e.colors), ArrayList(x + e.x), ArrayList(y + e.y))

        /** The tile that these belong to, how many of them match it closely, and how many do more or less, from 0 to 1. */
        fun tile(): Triple<Tile?, Float, Float> {
            val xs = x.toFloatArray(); val ys = y.toFloatArray(); val c = colors.toIntArray()
            fun far(t: Tile, i: Int) = apart(c[i], t.at(xs[i], ys[i]))
            var t = Tile.through(xs, ys, c) { true } ?: return Triple(null, 0f, 0f)
            // Found again without what is something else, such as a stripe at one side.
            repeat(3) { val was = t; val most = c.indices.map { far(was, it) }.sorted()[c.size * 6 / 10]; t = Tile.through(xs, ys, c) { far(was, it) <= maxOf(most, 6) } ?: was }
            return Triple(t, c.indices.count { far(t, it) < 12 } / c.size.toFloat(), c.indices.count { far(t, it) < 32 } / c.size.toFloat())
        }
    }

    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    private fun apart(a: Int, b: Int) = maxOf(abs(Color.red(a) - Color.red(b)), abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b)))
    private fun mean(of: List<Int>) = Color.rgb(of.sumOf { Color.red(it) } / of.size, of.sumOf { Color.green(it) } / of.size, of.sumOf { Color.blue(it) } / of.size)

    private fun parts(px: IntArray, layers: Layers?, w: Int, shape: Path): Parts {
        val back = layers?.takeIf { same("own") { it.tile(px, w) != null } }?.let { pixels(it.back) }
        val h = px.size / w
        val solid = same("solid") { px.count { Color.alpha(it) > 200 } }
        // Just inside the edge, all the way round, there is only tile, if there is a tile.
        val sides = Edge(); val ends = Edge()
        fun look(n: Int, into: Edge, at: (Int) -> Int) {
            val from = (0 until n).firstOrNull { Color.alpha(px[at(it)]) > 200 } ?: return
            val to = (n - 1 downTo 0).first { Color.alpha(px[at(it)]) > 200 }
            if (to - from > n / 12) for (i in intArrayOf(at(from + n / 40), at(to - n / 40))) into.add(px[i], (i % w).toFloat() / w - .5f, (i / w).toFloat() / h - .5f)
        }
        for (y in 0 until h step 2) look(w, sides) { y * w + it }
        for (x in 0 until w step 2) look(h, ends) { it * w + x }
        val rim = same("rim") { if (sides.colors.isEmpty()) Color.WHITE else mean(sides.colors) }
        // Something else may lie along one side, or along the top or bottom. What tells most of its own edge best is right.
        val (ground, _, told) = same("ground") { listOf(sides, ends, sides + ends).map { it.tile() }.maxBy { it.second } }
        val even = told > .75f
        val own = back != null
        // A symbol without a tile covers little of the icon. So does a whole icon in a slim shape, but that covers all of its shape.
        if (!own && solid < .5f * px.size && !same("fills") { fills(px, w, shape) }) return Parts(FloatArray(px.size) { Color.alpha(px[it]) / 255f }, null, false)
        fun off(plain: Int?) = IntArray(px.size) { i -> if (Color.alpha(px[i]) < 128) 0 else apart(px[i], if (own && Color.alpha(back[i]) > 200) back[i] else plain ?: ground?.at((i % w).toFloat() / w - .5f, (i / w).toFloat() / h - .5f) ?: rim) }
        fun bare(off: IntArray) = px.indices.count { Color.alpha(px[it]) > 200 && off[it] <= UNEVEN }
        val edge = if (own || even) off(null) else null; val seen = if (own) 0 else same("bare") { edge?.let(::bare) ?: 0 }
        // Where a drawing goes beyond the edge, the edge can look like a tile that goes from one of its colours to another, and that hardly any of it has.
        // It has to reach the edge all the same, or it is only the largest thing in the picture.
        val plain = if (own || seen >= .5f * solid) null else same("plain") { common(px, w)?.takeIf { c -> (sides + ends).colors.let { l -> l.count { apart(it, c) <= 2 * UNEVEN } > .4f * l.size } && (edge == null || bare(off(c)) > 1.5f * seen) } }
        if (!own && !even && plain == null) return photo(px, rim)
        val off = if (plain == null && edge != null) edge else off(plain)
        // A picture that fills the whole icon can have an even edge too. A tile can be seen around the picture on it.
        if (!own && same("filled") { bare(off) < .24f * solid }) return photo(px, rim)
        // How many points stand out by how much.
        val many = IntArray(256); for (o in off) many[o]++
        val clear = same("clear") { (25..255).sumOf { many[it] } }
        // Hardly anything stands out: the whole icon is the picture.
        if (clear < .015f * px.size) return photo(px, rim)
        /** What [share] of those that stand out do not go beyond. */
        fun amount(share: Float): Float { var left = clear * share; for (o in 25..255) { left -= many[o]; if (left < 0) return o.toFloat() }; return 255f }
        val full = same("full") { (amount(.5f) * .6f).coerceAtLeast(40f) }; val most = same("most") { amount(.9f) }
        val tile = if (own) mean(back.toList().filterIndexed { i, c -> i % 13 == 0 && Color.alpha(c) > 200 }.ifEmpty { listOf(rim) }) else plain ?: rim
        // The more the picture stands out, the more of what hardly does is only an uneven tile.
        val least = maxOf(10f, .16f * most)
        val part = FloatArray(px.size) { ((off[it] - least) / (full - 10)).coerceIn(0f, 1f) * Color.alpha(px[it]) / 255f }
        val depth = FloatArray(px.size) { (off[it] / most).coerceAtMost(1f) }; val inside = inside(px, w)
        unlined(part, inside, w)
        faint(part, depth, off, px, inside, most, w)
        return Parts(same("part", px, part), tile, false, same("depth", px, depth))
    }

    /** Whether there is something wherever [shape] is, so that the icon was cut to it. */
    private fun fills(px: IntArray, w: Int, shape: Path): Boolean {
        val all = pixels(createBitmap(w, px.size / w).also { Canvas(it).drawPath(shape, Paint()) }); val of = all.count { Color.alpha(it) > 200 }
        return of > 0 && px.indices.count { Color.alpha(all[it]) > 200 && Color.alpha(px[it]) > 200 } > .95f * of
    }

    /**
     * What a drawing in a few flat colours is on, even if parts of it go beyond the edge of the icon, as the lines of a grid do: the colour that
     * at least half of it has. Null for anything else.
     */
    private fun common(px: IntArray, w: Int): Int? {
        val solid = px.indices.filter { Color.alpha(px[it]) > 200 }; val by = maxOf(1, w / 60)
        // Where one colour goes over into another says nothing about how many there are. There is a lot of that in an icon that was enlarged.
        fun between(i: Int): Boolean { val x = i % w; val y = i / w
            return x >= by && x < w - by && apart(px[i - by], px[i + by]) > 2 * UNEVEN || y >= by && y < px.size / w - by && apart(px[i - by * w], px[i + by * w]) > 2 * UNEVEN }
        val even = solid.filter { !between(it) }; if (even.size < .5f * solid.size) return null
        val part = FloatArray(px.size); for (i in even) part[i] = 1f; if (few(px, part) < DRAWN) return null
        val most = even.groupBy { px[it].let { c -> c shr 12 and 0xF00 or (c shr 8 and 0xF0) or (c shr 4 and 0xF) } }.maxBy { it.value.size }.value.let { l -> mean(l.map { px[it] }) }
        return most.takeIf { c -> even.count { apart(px[it], c) <= UNEVEN } >= .5f * even.size }
    }

    /** What is further from the edge of the icon than a line along it would be. */
    private fun inside(px: IntArray, w: Int): BooleanArray {
        val h = px.size / w
        fun span(n: Int, at: (Int) -> Int): IntRange {
            val from = (0 until n).firstOrNull { Color.alpha(px[at(it)]) > 200 } ?: return IntRange.EMPTY
            return from + n * 3 / 50..(n - 1 downTo 0).first { Color.alpha(px[at(it)]) > 200 } - n * 3 / 50
        }
        val rows = Array(h) { y -> span(w) { y * w + it } }; val columns = Array(w) { x -> span(h) { it * w + x } }
        return BooleanArray(px.size) { it % w in rows[it / w] && it / w in columns[it % w] }
    }

    /** Goes over each piece of [of] that hangs together, by the places of its points: the first so many of the array. */
    private inline fun pieces(of: BooleanArray, w: Int, each: (IntArray, Int) -> Unit) {
        val seen = BooleanArray(of.size); val todo = IntArray(of.size)
        for (first in of.indices) {
            if (seen[first] || !of[first]) continue
            var n = 0; var k = 0; todo[n++] = first; seen[first] = true
            while (k < n) {
                val i = todo[k++]; val x = i % w
                if (x > 0 && !seen[i - 1] && of[i - 1]) { seen[i - 1] = true; todo[n++] = i - 1 }
                if (x < w - 1 && !seen[i + 1] && of[i + 1]) { seen[i + 1] = true; todo[n++] = i + 1 }
                if (i >= w && !seen[i - w] && of[i - w]) { seen[i - w] = true; todo[n++] = i - w }
                if (i + w < of.size && !seen[i + w] && of[i + w]) { seen[i + w] = true; todo[n++] = i + w }
            }
            each(todo, n)
        }
    }

    /** Takes away what lies along the edge and nowhere else: the bright or dark line that many tiles have there, not a piece of the picture. */
    private fun unlined(part: FloatArray, inside: BooleanArray, w: Int) = pieces(BooleanArray(part.size) { part[it] > 0 }, w) { at, n ->
        if ((0 until n).none { inside[at[it]] }) for (k in 0 until n) part[at[k]] = 0f
    }

    /**
     * Shapes that hardly stand out from the tile, such as the index of an address book, would come out ragged or not at all if each point were
     * looked at by itself. One that is even and ends sharply is meant to be seen, and gets one smooth tone. A shadow, which fades away, does not.
     */
    private fun faint(part: FloatArray, depth: FloatArray, off: IntArray, px: IntArray, inside: BooleanArray, most: Float, w: Int) {
        val h = px.size / w; val r = maxOf(1, w / 110)
        val weak = BooleanArray(px.size) { off[it] > UNEVEN && depth[it] < .5f }
        /** Goes over the points up to [by] away from [i]. */
        fun near(i: Int, by: Int, f: (Int) -> Unit) { val x = i % w; val y = i / w; for (v in maxOf(0, y - by)..minOf(h - 1, y + by)) for (u in maxOf(0, x - by)..minOf(w - 1, x + by)) f(v * w + u) }
        // Without lines and single points.
        val core = BooleanArray(px.size) { i -> if (!weak[i]) false else { var all = true; near(i, r) { if (!weak[it] && Color.alpha(px[it]) >= 128) all = false }; all } }
        fun middle(many: IntArray): Int { var left = many.sum() / 2; for (o in many.indices) { left -= many[o]; if (left < 0) return o }; return 0 }
        val small = ArrayList<IntArray>(); val tones = ArrayList<Int>()
        fun usual(at: IntArray, n: Int): Int { val many = IntArray(256); for (k in 0 until n) many[off[at[k]]]++; return middle(many) }
        fun smooth(at: IntArray, n: Int, usual: Int) {
            val whole = BooleanArray(px.size); for (k in 0 until n) near(at[k], r) { if (weak[it]) whole[it] = true }
            // Next to the tile, a shape that ends sharply is as strong as everywhere else.
            val edge = IntArray(256); var ends = 0
            for (i in px.indices) if (whole[i]) {
                var bare = false; near(i, 1) { if (off[it] <= UNEVEN && Color.alpha(px[it]) >= 128) bare = true }
                if (bare) { var top = 0; near(i, 2 + r) { if (whole[it] && off[it] > top) top = off[it] }; edge[top]++; ends++ }
            }
            if (ends > 8 && middle(edge) < .75f * usual) return
            tones += usual
            for (i in px.indices) {
                if (Color.alpha(px[i]) < 128) continue
                // How much of the point and those around it is covered, by this or by something else.
                var own = 0; var full = 0; near(i, 1) { if (whole[it]) own++; if (off[it] > UNEVEN || Color.alpha(px[it]) < 128) full++ }
                if (own == 0 && !(off[i] > UNEVEN && depth[i] < .7f)) continue
                var sum = 0; var of = 0; near(i, 2) { if (whole[it]) { sum += off[it]; of++ } }; if (of == 0) continue
                val tone = (.15f + sum / of / most) * if (own == 0) 1f else full / 9f
                if (whole[i] || part[i] * (.3f + .7f * depth[i]) < tone) { part[i] = tone; depth[i] = 1f }
            }
        }
        pieces(core, w) { at, n ->
            if (n < .004f * px.size || (0 until n).none { inside[at[it]] }) { if (part[at[0]] > 0) small += at.copyOf(n); return@pieces }
            val usual = usual(at, n); if (usual >= .2f * most) smooth(at, n, usual)
        }
        // What a digit cuts off from the rest of its square, for one, is as strong as that. By itself it would say nothing.
        for (tone in tones.distinct()) {
            val like = small.filter { abs(usual(it, it.size) - tone) <= UNEVEN / 2 }.ifEmpty { continue }; small -= like.toSet()
            smooth(like.reduce { x, y -> x + y }, like.sumOf { it.size }, tone)
        }
    }

    /** No tile is quite even. This much, of 255, says nothing. */
    private const val UNEVEN = 12

    private fun photo(px: IntArray, rim: Int) = Parts(FloatArray(px.size) { Color.alpha(px[it]) / 255f }, rim, true)

    /**
     * How much of the picture nobody would see if all of it were drawn in one flat colour: where one colour ends and another begins in the middle of
     * what is to be filled, such as between the layers of a burger. As a part of the whole icon. With [drawn], how much is lost if it is drawn that way.
     */
    private fun lost(px: IntArray, part: FloatArray, w: Int, drawn: FloatArray? = null): Float {
        val h = px.size / w; val far = maxOf(2, w / 60); var n = 0
        // Filled well past both sides, or it is the edge of the picture itself.
        for (y in far until h - 2 * far) for (x in far until w - 2 * far) {
            val i = y * w + x; if (part[i] < FULL) continue
            fun ends(step: Int): Boolean {
                for (k in -far..2 * far) if (part[i + k * step] < FULL) return false
                return apart(px[i], px[i + far * step]) > 40 && (drawn == null || abs(drawn[i] - drawn[i + far * step]) < .1f)
            }
            if (ends(1) || ends(w)) n++
        }
        return n / px.size.toFloat()
    }

    /**
     * The one-colour picture that an app brings, unless it says nothing: some are empty, and others a filled square, or all of the icon with its tile.
     * What is drawn on such an icon would be gone.
     */
    private fun brought(mono: Bitmap, px: IntArray, w: Int): FloatArray? {
        val all = pixels(mono).let { p -> FloatArray(p.size) { Color.alpha(p[it]) / 255f } }
        return all.takeIf {
            same("brought") {
                val seen = FloatArray(px.size) { if (Color.alpha(px[it]) > 200) all[it] else 0f }; val most = seen.max(); val solid = px.count { Color.alpha(it) > 200 }
                if (most > 0) for (i in seen.indices) seen[i] /= most
                seen.sum() > .01f * solid && (seen.count { it >= FULL } < .6f * solid || lost(px, seen, w) < LOST)
            }
        }
    }

    /** The picture without holes. What has the colour of the tile in the middle of it, such as a reflection or teeth, belongs to it. */
    private fun whole(px: IntArray, part: FloatArray, w: Int): FloatArray {
        val out = part.copyOf(); val inside = inside(px, w)
        pieces(BooleanArray(px.size) { part[it] < FULL }, w) { at, n -> if ((0 until n).all { inside[at[it]] }) for (k in 0 until n) out[at[k]] = 1f }
        return out
    }

    /** The mean of [a] over the picture. */
    private fun mean(a: FloatArray, part: FloatArray): Float { var sum = 0f; var of = 0f; for (i in a.indices) { sum += a[i] * part[i]; of += part[i] }; return if (of > 0) sum / of else 0f }

    /** What a tenth of the picture has more of than this, but not so little that a dull one would become harsh. */
    private fun strong(a: FloatArray, part: FloatArray): Float {
        val many = IntArray(256); for (i in a.indices) if (part[i] >= FULL) many[(a[i] * 255).toInt()]++
        var left = many.sum() / 10; for (l in 255 downTo 0) { left -= many[l]; if (left < 0) return (l / 255f).coerceAtLeast(.4f) }; return 1f
    }

    /** How much of the picture has one of its four most common colours. A symbol has hardly any others. */
    private fun few(px: IntArray, part: FloatArray): Float {
        val many = IntArray(4096); var all = 0
        for (i in px.indices) if (part[i] >= FULL) { val c = px[i]; many[(c shr 20 and 15 shl 8) or (c shr 12 and 15 shl 4) or (c shr 4 and 15)]++; all++ }
        many.sort(); return (1..4).sumOf { many[many.size - it] } / all.coerceAtLeast(1).toFloat()
    }
    private const val FULL = .95f
    /** How much of a flat drawing has one of its few colours. The rest is where one goes over into another. */
    private const val DRAWN = .75f
    /** From this much on, an icon is not drawn flat. */
    private const val LOST = .01f
    /** How much weaker the darkest or the lightest of a picture on a tile may be. */
    private const val DEEP = .8f
    /** And from this much on, what is behind an icon is a picture rather than a tile. */
    private const val PICTURE = .02f

    /**
     * Everything in one colour on a plain tile. [mono] is the one-colour picture that some apps bring for this. [shaded]: how much weaker what hardly
     * stands out from its tile may be. [flat]: only where the picture could not be told otherwise.
     */
    /** The colour of [all] that suits an icon best: the one closest to what it has most of, or for one without much colour, one of the quieter ones that is about as light. */
    fun closest(icon: Bitmap, all: List<Int>): Int {
        val n = 24; val small = Bitmap.createScaledBitmap(icon, n, n, true); val hsv = FloatArray(3); var much = 0.0; var there = 0.0; var bright = 0.0
        val px = IntArray(n * n); small.getPixels(px, 0, n, 0, 0, n, n)
        // The circle of hues in 36 parts. The largest one counts, as something between red and blue would be neither.
        val part = DoubleArray(36); val glow = DoubleArray(36)
        for (c in px) {
            val a = Color.alpha(c) / 255.0; if (a < .5) continue
            Color.colorToHSV(c, hsv); there += a; bright += a * light(c); if (hsv[1] < .25f || hsv[2] < .2f) continue
            val k = a * hsv[1] * hsv[2]; much += k; for (d in -1..1) ((hsv[0] / 10).toInt() + d + 36).let { val near = if (d == 0) k else k / 2; part[it % 36] += near; glow[it % 36] += near * light(c) }
        }
        fun sat(c: Int): Float { Color.colorToHSV(c, hsv); return hsv[1] }
        if (much < there * .06) { val l = (bright / there.coerceAtLeast(1.0)).toFloat(); return all.sortedBy(::sat).take((all.size * 2 + 2) / 3).minBy { abs(light(it) - l) } }
        val main = part.indices.maxBy { part[it] }; val l = (glow[main] / part[main]).toFloat()
        return all.filter { sat(it) > .2f }.ifEmpty { all }.minBy { sat(it); val d = abs(hsv[0] - main * 10 - 5); minOf(d, 360 - d) + 30 * abs(light(it) - l) }
    }

    /** What a picture is drawn in on a [tile]: in [ink] where that stands out from it, or else in something dark or pale of the tile's own hue. */
    fun inkOn(tile: Int, ink: Int): Int {
        fun apart(c: Int) = ColorUtils.calculateContrast(c or Color.BLACK, tile or Color.BLACK)
        if (apart(ink) >= 2.8) return ink
        val hsl = FloatArray(3); ColorUtils.colorToHSL(tile, hsl); return listOf(.17f, .94f).map { ColorUtils.HSLToColor(floatArrayOf(hsl[0], minOf(hsl[1], .55f), it)) }.maxBy(::apart)
    }

    /** The colours of the tile and of the picture on it, as they are set. */
    fun flat(icon: Bitmap, get: (Pref<Int>) -> Int, many: Boolean): Pair<Int, Int> =
        if (!many) get(P.iconTile) to get(P.iconGlyph) else closest(icon, P.iconTiles.map(get)).let { it to inkOn(it, get(P.iconGlyph)) }

    fun glyph(icon: Bitmap, layers: Layers?, mono: Bitmap?, shape: Path, tile: Int, ink: Int, shaded: Float = 0f, flat: Boolean = false): Bitmap {
        val w = icon.width
        var found: Parts? = null
        val px = pixels(icon); val brought = mono?.let { brought(it, px, w) }
        val amount = brought ?: run {
            val x = parts(px, layers, w, shape); found = x; val pale = ColorUtils.calculateLuminance(ink or Color.BLACK) > .5
            // A photo keeps its light and dark, but there is more of the tile than of the other colour.
            if (x.photo) lean(natural(px, x.part, pale), x.part, w) else tones(px, x, w, pale, shaded, flat)
        }
        val front = createBitmap(w, icon.height)
        front.setPixels(IntArray(amount.size) { ColorUtils.setAlphaComponent(ink, (Color.alpha(ink) * amount[it]).toInt()) }, 0, w, 0, 0, w, icon.height)
        return within(icon, shape) { c -> c.drawColor(tile); settle(c, found) { c.drawBitmap(front, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG)) } }
    }

    /** An icon as the user has designed it. */
    fun studio(icon: Bitmap, layers: Layers?, mono: Bitmap?, shape: Path, design: Studio.Design, paper: Bitmap? = null): Bitmap {
        val w = icon.width; val px = pixels(icon); val x by lazy(LazyThreadSafetyMode.NONE) { parts(px, layers, w, shape) }; val brought by lazy(LazyThreadSafetyMode.NONE) { mono?.let { brought(it, px, w) } }
        return Studio.draw(icon, shape, design, paper) { pale ->
            val b = if (pale == null) null else brought
            when {
                pale == null -> Studio.Symbol(px, x.part, x.tile, x.photo)
                b != null -> Studio.Symbol(px, b, 0, false)
                x.photo -> Studio.Symbol(px, lean(natural(px, x.part, pale), x.part, w), x.tile, true)
                else -> Studio.Symbol(px, tones(px, x, w, pale, Icons.SHADED, flat = true), x.tile, false)
            }
        }
    }

    /** How much of the ink each point gets if light stays light and dark stays dark, from none to all of it. */
    private fun natural(px: IntArray, part: FloatArray, pale: Boolean): FloatArray {
        val from = same("lights") { lights(px, part) }
        return FloatArray(px.size) { val l = ((light(px[it]) - from.start) / (from.endInclusive - from.start)).coerceIn(0f, 1f); if (pale) l else 1 - l }
    }

    /**
     * How much of a [pale] or a dark ink each point of a picture on a tile gets, so that what is within the picture can still be told.
     * [bright]: what is strongest in it gets all of the ink, as there is no tile to make up for it.
     */
    private fun tones(px: IntArray, x: Parts, w: Int, pale: Boolean, shaded: Float, flat: Boolean, bright: Boolean = false): FloatArray {
        if (x.depth == null || shaded <= 0) return x.part
        val detail = same("detail") { lost(px, x.part, w) }
        // Next to a tile, what stands out most from it gets the most ink.
        val usual = if (flat && detail < LOST) x.part else FloatArray(px.size) { x.part[it] * (1 - shaded * (1 - x.depth[it])) }
        val symbol = detail < LOST || same("symbol") { few(px, x.part) >= .5f }
        if (detail < LOST || usual === x.part || same("usual") { lost(px, x.part, w, usual) < LOST } && (detail < 2 * LOST || symbol)) return usual
        // Like a photo, it keeps its light and dark. A face on a white tile would look like a negative, and a smile in it could be gone.
        val part = if (symbol) x.part else same("whole", px, whole(px, x.part, w))
        val n = natural(px, part, pale); val turned = symbol && same("turned") { mean(n, part) < .5f } // the main thing about a symbol is its shape
        if (turned) for (i in n.indices) n[i] = 1 - n[i]
        val most = if (bright) same("strong") { strong(n, part) } else 1f
        return FloatArray(px.size) { part[it] * (1 - DEEP * (1 - (n[it] / most).coerceAtMost(1f))) }
    }

    /** A picture that had no tile gets one here, and so needs room around it. */
    private inline fun settle(c: Canvas, x: Parts?, draw: () -> Unit) {
        c.save(); if (x != null && x.tile == null) c.scale(.68f, .68f, c.width / 2f, c.height / 2f)
        draw(); c.restore()
    }

    /** The darkest and the lightest that there is more than a little of, but no closer together than would make a dull picture harsh. */
    private fun lights(px: IntArray, part: FloatArray): ClosedFloatingPointRange<Float> {
        val many = IntArray(256); for (i in px.indices) if (part[i] > .78f) many[(light(px[i]) * 255).toInt()]++
        val few = many.sum() * .03f
        fun end(order: IntProgression): Float { var n = 0; for (l in order) { n += many[l]; if (n > few) return l / 255f }; return order.last / 255f }
        val low = end(0..255); val high = end(255 downTo 0); val more = (.45f - (high - low)).coerceAtLeast(0f) / 2
        return low - more..high + more
    }

    /**
     * A full picture would look much the same on a dark tile as on a pale one, as light stays light and dark stays dark. So its broad tones lean
     * towards the tile until that has most of the icon, while what is fine in it, such as a face or a word, stands out as before and a little more.
     * [a]: how much of the ink there is at each point. [solid]: how much of the point there is at all, which comes out with it.
     */
    private fun lean(a: FloatArray, solid: FloatArray, w: Int): FloatArray {
        val r = maxOf(1, w / 26); val near = solid.copyOf(); repeat(2) { smooth(near, w, r) }
        /** What there is of [x] around each point. */
        fun around(x: (Int) -> Float) = FloatArray(a.size) { x(it) * solid[it] }.also { o -> repeat(2) { smooth(o, w, r) }; for (i in o.indices) o[i] = if (near[i] > .001f) o[i] / near[i] else 0f }
        // Where it is about even, the broad tone is the mean around a point. Where something ends sharply, it ends there too: a mean of both sides would leave a glow along the edge.
        val mean = around { a[it] }; val square = around { a[it] * a[it] }
        val ends = FloatArray(a.size) { val by = (square[it] - mean[it] * mean[it]).coerceAtLeast(0f); by / (by + SHARP) }
        val keeps = same("keeps") { around { ends[it] } }; val level = same("level") { around { mean[it] * (1 - ends[it]) } }
        val broad = FloatArray(a.size) { (keeps[it] * a[it] + level[it]).coerceIn(0f, 1f) }
        // Where there is much that is fine, it needs room to both sides, or a pale word on a pale tile would be gone.
        return leant(a, solid, broad, same("wide") { wide(a, w, maxOf(1, w / THIN)) }, same("fine") { FloatArray(a.size) { abs(a[it] - broad[it]) * solid[it] }.also { o -> repeat(2) { smooth(o, w, r) } } })
    }
    /** How much the light has to differ around a point, squared, for something to end there. */
    private const val SHARP = .01f
    private fun leant(a: FloatArray, solid: FloatArray, broad: FloatArray, wide: FloatArray, fine: FloatArray): FloatArray {
        val many = DoubleArray(1024); var all = 0.0
        for (i in a.indices) { many[(broad[i] * 1023).toInt()] += solid[i].toDouble(); all += solid[i] }
        // The more there is of the other colour, the more it takes. One that leans that way by itself stays as it is.
        var low = 1.0; var high = MOST
        repeat(12) { val by = (low + high) / 2; if ((0..1023).sumOf { many[it] * (it / 1023.0).pow(by) } > all / 3) low = by else high = by }
        val curve = FloatArray(1024) { (it / 1023.0).pow(low).toFloat() }
        return FloatArray(a.size) {
            val v = (maxOf(curve[(broad[it] * 1023).toInt()], minOf(broad[it], 1.6f * fine[it])) + 1.3f * (a[it] - broad[it])).coerceIn(0f, 1f)
            // Writing, or the leaves of a tree, are not to go under with what they are on.
            (v + (a[it] - wide[it]).coerceIn(0f, 1f) * (1 - v)) * solid[it]
        }
    }
    /** More than this, and what is dark on grey would be gone with it. */
    private const val MOST = 2.5
    /** Which part of an icon is thin. */
    private const val THIN = 40

    /** [a] without what is bright and thinner than about twice [r]. The edges of all else stay where they are. */
    private fun wide(a: FloatArray, w: Int, r: Int): FloatArray {
        val h = a.size / w; var from = a.copyOf(); var to = FloatArray(a.size)
        fun go(least: Boolean, across: Boolean) {
            for (y in 0 until h) for (x in 0 until w) {
                var v = from[y * w + x]; val at = if (across) x else y; val n = if (across) w else h; val step = if (across) 1 else w; val i = y * w + x
                for (k in maxOf(-r, -at)..minOf(r, n - 1 - at)) { val o = from[i + k * step]; if (if (least) o < v else o > v) v = o }
                to[i] = v
            }
            val x = from; from = to; to = x
        }
        go(true, true); go(true, false); go(false, true); go(false, false); return from
    }

    /** Each point becomes the mean of those up to [r] away, first along the rows, then along the columns. */
    internal fun smooth(a: FloatArray, w: Int, r: Int) {
        val h = a.size / w; val line = FloatArray(maxOf(w, h))
        fun go(n: Int, first: Int, step: Int) {
            for (k in 0 until n) line[k] = a[first + k * step]
            var sum = 0f; for (k in -r..r) sum += line[k.coerceIn(0, n - 1)]
            for (k in 0 until n) { a[first + k * step] = sum / (2 * r + 1); sum += line[(k + r + 1).coerceAtMost(n - 1)] - line[(k - r).coerceAtLeast(0)] }
        }
        for (y in 0 until h) go(w, y * w, 1); for (x in 0 until w) go(h, x, w)
    }

    private fun light(c: Int) = (.3f * Color.red(c) + .59f * Color.green(c) + .11f * Color.blue(c)) / 255f

    /**
     * The picture on see-through glass. LIQUID: white on clear glass that catches the light at its edge.
     * GLASS_COLOR: in its own colours on glass tinted like the tile it had. GLASS: white on smoky glass.
     */
    fun glass(icon: Bitmap, layers: Layers?, mono: Bitmap?, shape: Path, kind: String): Bitmap {
        val w = icon.width; val h = icon.height; val px = pixels(icon)
        val colored = kind == "GLASS_COLOR"; val smoky = kind == "GLASS"
        val brought = if (colored) null else mono?.let { brought(it, px, w) }
        val x = if (brought != null) Parts(brought, 0, false) else parts(px, layers, w, shape)
        // White alone would leave nothing but the outline of a camera, so light stays light in there and dark stays dark.
        val much = when {
            colored || brought != null -> x.part
            x.photo -> natural(px, x.part, true).also { n -> for (i in n.indices) n[i] = x.part[i] * (.04f + .92f * n[i]) }
            else -> tones(px, x, w, true, Icons.SHADED, flat = true, bright = true)
        }
        val front = createBitmap(w, h)
        front.setPixels(IntArray(px.size) { i ->
            if (colored) ColorUtils.setAlphaComponent(px[i], ((if (x.photo) .82f else 1f) * 255 * x.part[i]).toInt())
            else ColorUtils.setAlphaComponent(ColorUtils.blendARGB(Color.WHITE, 0xFFDCDDE1.toInt(), i / w / h.toFloat()), (255 * much[i]).toInt())
        }, 0, w, 0, 0, w, h)
        val tint = if (colored) x.tile ?: Color.WHITE else Color.WHITE
        val out = within(icon, shape) { c ->
            val p = Paint()
            val pale = colored && ColorUtils.calculateLuminance(tint) > .6
            fun wash(x1: Float, y1: Float, a: Int, b: Int) { p.shader = LinearGradient(0f, 0f, x1, y1, a, b, Shader.TileMode.CLAMP); c.drawPaint(p) }
            when {
                smoky -> { wash(w * .3f, h.toFloat(), 0xB0707278.toInt(), 0x90585A60.toInt()); wash(0f, h * .55f, 0x1FFFFFFF, 0x00FFFFFF) }
                // A breath of grey first, so that white on it can be read over a bright wallpaper too.
                !colored -> { c.drawColor(0x291A1E28); wash(w * .5f, h.toFloat(), 0x40FFFFFF, 0x0FFFFFFF) }
                // Thinner towards the bottom right. A coloured one is denser, or what is white on it would be hard to see.
                !x.photo -> wash(w.toFloat(), h.toFloat(), ColorUtils.setAlphaComponent(tint, if (pale) 0x9E else 0xC4), ColorUtils.setAlphaComponent(tint, if (pale) 0x5C else 0x8C))
            }
            settle(c, x) {
                // A soft shadow lifts it off the glass.
                val at = IntArray(2); val shade = front.extractAlpha(Paint().apply { maskFilter = android.graphics.BlurMaskFilter(w * .02f, android.graphics.BlurMaskFilter.Blur.NORMAL) }, at)
                c.drawBitmap(shade, at[0].toFloat(), at[1] + w * .012f, Paint().apply { color = if (colored) 0x26000000 else 0x4D000000 })
                c.drawBitmap(front, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
            }
            if (!smoky) Glass.edge(c, shape, RectF(0f, 0f, w.toFloat(), h.toFloat()), w.toFloat())
        }
        if (smoky) rim(Canvas(out), shape, RectF(0f, 0f, w.toFloat(), h.toFloat()))
        return out
    }

    /** The bright edge of a piece of smoky glass, with light from the top left. */
    private fun rim(c: Canvas, shape: Path, b: RectF) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = b.width() * .016f }
        p.shader = LinearGradient(b.left, b.top, b.right, b.bottom, intArrayOf(0xC4FFFFFF.toInt(), 0x47FFFFFF, 0x47FFFFFF, 0x8AFFFFFF.toInt()), floatArrayOf(.1f, .42f, .6f, .92f), Shader.TileMode.CLAMP)
        c.drawPath(shape, p)
    }

    /**
     * A panel of glass, with rounded corners or in a [shape] of its own. If [through] can draw what is behind it so that words on it can be read,
     * it needs less colour of its own: only as much as [thin] says.
     */
    class Panel(private val color: Int, private val radii: FloatArray, private val size: Float, private val shape: Path? = null, private val through: Through? = null, private val thin: Float = 1f, /** As in [Pane]. */ private val shine: Float = 1f) : android.graphics.drawable.Drawable() {
        private val path = Path(); private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = this@Panel.color }; private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
        private val round = FloatArray(4) { radii[it * 2] }; private val light = Glass.Frame(round, size / 54, shine)
        override fun onBoundsChange(b: android.graphics.Rect) {
            if (shape != null) path.set(shape) else { path.reset(); path.addRoundRect(RectF(b), radii, Path.Direction.CW) }
            sheen.shader = LinearGradient(b.left.toFloat(), b.top.toFloat(), b.left + b.width() * .4f, b.bottom.toFloat(), white(0x24), white(0x05), Shader.TileMode.CLAMP)
        }
        override fun draw(c: Canvas) {
            val b = RectF(bounds); val body = if (part != null) RectF(part) else b; val seen = through != null && whole && on()?.let { through(c, it, body, round, path) } == true
            if (seen != solid) { solid = seen; on()?.let { it.post(it::invalidateOutline) } }
            fill.alpha = (Color.alpha(color) * if (seen) thin else 1f).toInt().let { if (whole) it else it * light.alpha / 255 }
            c.drawPath(path, fill); c.drawPath(path, sheen); val a = arrow ?: return light.draw(c, body)
            // The light goes around the arrow, and not between that and the rest.
            c.save(); c.clipOutRect(a); light.draw(c, body); c.restore(); Glass.lit(shine, light.alpha) { Glass.edge(c, path, a, size, it, narrow = true) }
        }
        private fun white(a: Int) = Color.argb((a * shine).toInt(), 255, 255, 255)
        private val whole get() = light.alpha == 255
        /** Whether nothing that is under it is seen as it is, not even its own shadow. */
        private var solid = false
        /** The part of it that has corners, if the [shape] has more, and the view it is drawn for if that has not taken it as its background. */
        var part: RectF? = null; var view: android.view.View? = null
        /** Where the [shape] has an arrow, with some of what is next to it. */
        var arrow: RectF? = null
        /** The view that this is the background of, or a part of that. */
        private fun on(): android.view.View? { var x: Any? = callback; while (x is android.graphics.drawable.Drawable) x = x.callback; return view ?: x as? android.view.View }
        /** Lets the panel cast a shadow in its own shape. */
        override fun getOutline(o: android.graphics.Outline) {
            val r = radii.max(); if (radii.all { it == r }) o.setRoundRect(bounds, r) else o.setRect(bounds)
            o.alpha = if (solid) .9f else 0f // while what is behind shows through, there can be no hard shadow under it
        }
        override fun setAlpha(a: Int) { sheen.alpha = a; light.alpha = a; invalidateSelf() }
        override fun setColorFilter(f: android.graphics.ColorFilter?) { fill.colorFilter = f }
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun within(like: Bitmap, shape: Path, content: (Canvas) -> Unit): Bitmap {
        val layer = createBitmap(like.width, like.height).also { content(Canvas(it)) }
        return createBitmap(like.width, like.height).also { b ->
            val c = Canvas(b); val p = Paint(Paint.ANTI_ALIAS_FLAG)
            c.drawPath(shape, p); p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN); c.drawBitmap(layer, 0f, 0f, p)
        }
    }
}
