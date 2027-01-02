package app.miralauncher.icons

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import app.miralauncher.model.Shapes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** Icon outlines, for a square of the given size. */
object IconShapes {
    /** What the phone's own shape is, where it cannot be asked: see [Layers.outline]. */
    @Volatile var phone: () -> String? = { null }

    /**
     * [shape] is a name from [Shapes.names], `CORNERS=` and what each corner is, or `OUTLINE=` and a measured outline.
     * After a colon may follow how it is adjusted, in percent, and after that, each behind a semicolon, `n=` the number of its parts, `deep=`, `tip=`, `stone=` and
     * `turn=`: see [app.miralauncher.model.P.Shaping].
     */
    fun path(shape: String, size: Float): Path {
        val parts = shape.split(';'); val name = parts[0].substringBefore(':'); val set = parts[0].substringAfter(':', "").toIntOrNull()
        val more = parts.drop(1).mapNotNull { x -> x.substringAfter('=').toIntOrNull()?.let { x.substringBefore('=') to it } }.toMap()
        return (if (name.startsWith(OUTLINE)) outline(name, size) else if (name.startsWith(CORNERS)) corners(name.removePrefix(CORNERS).split(','), size, set) else named(name, size, set, more)).also { p -> more["turn"]?.let { p.turn(it, size) } }
    }

    /**
     * How large the front of an icon can be in this shape, next to what it is in a circle or a square: less in a star, which would cut off its sides.
     * A front that fills all of its layer still reaches the edge, as layers are half as wide again as what is seen of them.
     */
    fun room(shape: String): Float = rooms.get(shape) ?: room(path(shape, 100f), 50f, 50f).also { if (!shape.startsWith("DEFAULT")) rooms.put(shape, it) } // the phone can change its own
    private val rooms = android.util.LruCache<String, Float>(32)
    /** The same for one around [mid] that reaches as far as [half] from there. */
    fun room(path: Path, mid: Float, half: Float): Float {
        val p = path.approximate(half / 250); var near = half
        for (i in 3 until p.size step 3) if (p[i] > p[i - 3]) {
            val x = p[i - 2] - mid; val y = p[i - 1] - mid; val dx = p[i + 1] - p[i - 2]; val dy = p[i + 2] - p[i - 1]; val long = dx * dx + dy * dy
            val at = if (long == 0f) 0f else (-(x * dx + y * dy) / long).coerceIn(0f, 1f); near = minOf(near, kotlin.math.hypot(x + at * dx, y + at * dy))
        }
        return (near / half / .72f).coerceIn(.68f, 1f)
    }

    /** Around the middle, and as much smaller as it must be to stay within its square. */
    private fun Path.turn(degrees: Int, size: Float) {
        transform(Matrix().apply { setRotate(degrees.toFloat(), size / 2, size / 2) }); val at = approximate(size / 2000)
        var far = size / 2; for (i in at.indices step 3) far = maxOf(far, abs(at[i + 1] - size / 2), abs(at[i + 2] - size / 2))
        if (far > size / 2) transform(Matrix().apply { setScale(size / 2 / far, size / 2 / far, size / 2, size / 2) })
    }

    /** So large that its points reach as far out as they did before they were rounded. */
    private fun Path.fill(size: Float) {
        val at = approximate(size / 2000); var far = 0f; for (i in at.indices step 3) far = maxOf(far, kotlin.math.hypot(at[i + 1] - size / 2, at[i + 2] - size / 2))
        if (far > 0 && far < size / 2) transform(Matrix().apply { setScale(size / 2 / far, size / 2 / far, size / 2, size / 2) })
    }

    private fun named(name: String, size: Float, set: Int?, more: Map<String, Int>) = Path().apply {
        val r = size / 2; val n = more["n"] ?: Shapes.counts[name]?.usual ?: 0
        val part = (set ?: Shapes.dials[name]?.usual ?: 0) / 100f
        when (name) {
            "CIRCLE" -> addCircle(r, r, r, Path.Direction.CW)
            "SQUARE" -> addRoundRect(0f, 0f, size, size, size * .05f, size * .05f, Path.Direction.CW)
            "ROUNDED" -> addRoundRect(0f, 0f, size, size, size * part, size * part, Path.Direction.CW)
            "TEARDROP" -> addRoundRect(0f, 0f, size, size, FloatArray(8) { if (it / 2 == (more["tip"] ?: 2)) size * part else r }, Path.Direction.CW)
            "CYLINDER" -> addRoundRect(size * .08f, 0f, size * .92f, size, r, size * part, Path.Direction.CW)
            "HEXAGON" -> polygon(6, r, 0.0, part)
            "OCTAGON" -> polygon(8, r, PI / 8, part)
            "PENTAGON" -> polygon(5, r, -PI / 2, part)
            "HEPTAGON" -> polygon(7, r, -PI / 2, part)
            "HEXAGON_TALL" -> polygon(6, r, PI / 2, part)
            "FLOWER" -> {
                val steps = maxOf(96, n * 24)
                for (i in 0..steps) {
                    val a = i * 2 * PI / steps
                    val d = r * (1 - part + part * cos(n * (a + PI / 2))) // the first petal points up
                    val x = (r + d * cos(a)).toFloat(); val y = (r + d * sin(a)).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            "PEBBLE" -> addRoundRect(0f, 0f, size, size, stone(more["stone"] ?: 0).let { s -> FloatArray(8) { size * s[it] } }, Path.Direction.CW)
            "STAR" -> { val inner = r * (1 - (more["deep"] ?: 45) / 100f); corners((0 until 2 * n).map { i -> (-PI / 2 + i * PI / n).let { a -> (if (i % 2 == 0) r else inner).let { d -> (r + d * cos(a)).toFloat() to (r + d * sin(a)).toFloat() } } }, part); fill(size) }
            "POLYGON" -> { polygon(n, r, -PI / 2, part); fill(size) }
            "VESSEL" -> { // stacked bars, wavy at the sides
                val high = if (n == 3) .36f else 1 / (n - .11f * (n - 1)); val apart = (1 - high) / (n - 1); val round = minOf(.16f, high * .45f)
                for (i in 0 until n) op(Path().apply { addRoundRect(size * .04f, size * i * apart, size * .96f, size * (i * apart + high), size * round, size * round, Path.Direction.CW) }, Path.Op.UNION)
                op(Path().apply { addRect(size * .1f, size * high / 2, size * .9f, size * (1 - high / 2), Path.Direction.CW) }, Path.Op.UNION)
            }
            "CROP" -> { val c = size * part; moveTo(c, 0f); lineTo(size - c, 0f); lineTo(size, c); lineTo(size, size - c); lineTo(size - c, size); lineTo(c, size); lineTo(0f, size - c); lineTo(0f, c); close() }
            "SQUIRCLE" -> {
                // From a square at 0 to a circle at 100.
                val bend = if (set == null) .5 else .06 + .94 * part.toDouble().pow(.92)
                for (i in 0..72) {
                    val t = i * 2 * PI / 72
                    val x = r + r * sign(cos(t)) * kotlin.math.abs(cos(t)).pow(bend)
                    val y = r + r * sign(sin(t)) * kotlin.math.abs(sin(t)).pow(bend)
                    if (i == 0) moveTo(x.toFloat(), y.toFloat()) else lineTo(x.toFloat(), y.toFloat())
                }
                close()
            }
            else -> phone()?.let { addPath(outline(it, size)) } ?: run { // the device's own shape
                val m = Matrix().apply { setScale(size / MASK, size / MASK) }
                AdaptiveIconDrawable(null, null).iconMask.transform(m, this)
            }
        }
    }

    /**
     * The corners of one of many pebbles. Each is ten steps from the one before and turns into the next on the way, and the first is the usual one. What two
     * corners have of a side adds up to all of it, so that none of them is flat anywhere.
     */
    private fun stone(v: Int): FloatArray {
        fun at(n: Int): FloatArray {
            if (n == 0) return floatArrayOf(.44f, .5f, .5f, .4f, .42f, .54f, .54f, .46f)
            var z = (n * 48271L + 11) * 7919 % 2147483647; val (t, e, b, l) = List(4) { z = z * 16807 % 2147483647; (z / 2147483647.0).let { u -> if (u < .5) .26 + .36 * u else .56 + .36 * (u - .5) }.toFloat() }
            return floatArrayOf(t, l, 1 - t, e, 1 - b, 1 - e, b, 1 - l)
        }
        val a = at(v / 10); val b = at(v / 10 + 1); val f = (v % 10) / 10f; val k = f * f * (3 - 2 * f); return FloatArray(8) { a[it] + (b[it] - a[it]) * k }
    }

    private const val OUTLINE = "OUTLINE="
    private const val CORNERS = "CORNERS="
    private const val STEPS = 180
    /** Where an outline turns by more than this, it has a corner. Everywhere else it is round. */
    private const val CORNER = .45

    /** A round line through all the points that were measured. What are corners stay corners. */
    private fun outline(name: String, size: Float) = Path().apply {
        val far = name.removePrefix(OUTLINE).split(',').mapNotNull { it.toFloatOrNull() }; val n = far.size; if (n < 3) return@apply
        val x = FloatArray(n) { (size / 2 * (1 + far[it] * cos(it * 2 * PI / n))).toFloat() }; val y = FloatArray(n) { (size / 2 * (1 + far[it] * sin(it * 2 * PI / n))).toFloat() }
        // Which way the line goes at each point: along with its neighbours, or nowhere at a corner.
        val dx = FloatArray(n); val dy = FloatArray(n)
        for (i in 0 until n) {
            val a = (i + n - 1) % n; val b = (i + 1) % n
            val turn = abs(atan2((y[b] - y[i]).toDouble(), (x[b] - x[i]).toDouble()) - atan2((y[i] - y[a]).toDouble(), (x[i] - x[a]).toDouble())).let { minOf(it, 2 * PI - it) }
            if (turn < CORNER) { dx[i] = (x[b] - x[a]) / 6; dy[i] = (y[b] - y[a]) / 6 }
        }
        moveTo(x[0], y[0])
        for (i in 0 until n) { val b = (i + 1) % n; cubicTo(x[i] + dx[i], y[i] + dy[i], x[b] - dx[b], y[b] - dy[b], x[b], y[b]) }
        close()
    }

    /** How far a picture reaches in each direction from its middle, where 1 is half its width. */
    private fun reach(b: Bitmap): FloatArray? {
        val w = b.width; val px = IntArray(w * b.height).also { b.getPixels(it, 0, w, 0, 0, w, b.height) }
        fun alpha(x: Int, y: Int) = if (x in 0 until w && y in 0 until b.height) Color.alpha(px[y * w + x]) else 0
        fun solid(x: Int, y: Int) = alpha(x, y) > 127
        var l = w; var t = b.height; var r = -1; var e = -1
        for (y in 0 until b.height) for (x in 0 until w) if (solid(x, y)) { l = minOf(l, x); r = maxOf(r, x); t = minOf(t, y); e = maxOf(e, y) }
        if (r - l < w / 2 || e - t < w / 2) return null
        // Between the middles of four pixels, how solid the picture is there. The edge is where half of it is, which is rarely at the side of a pixel.
        fun at(x: Double, y: Double): Double {
            val u = floor(x - .5).toInt(); val v = floor(y - .5).toInt(); val p = x - .5 - u; val q = y - .5 - v
            return (alpha(u, v) * (1 - p) + alpha(u + 1, v) * p) * (1 - q) + (alpha(u, v + 1) * (1 - p) + alpha(u + 1, v + 1) * p) * q
        }
        fun from(cx: Double, cy: Double, half: Double) = DoubleArray(STEPS) { i ->
            val a = i * 2 * PI / STEPS; var d = half * 1.5; var out = 0.0; var now = 0.0
            while (d > 0) { now = at(cx + d * cos(a), cy + d * sin(a)); if (now >= HALF) break; out = now; d -= STEP }
            if (d <= 0) 0.0 else if (now > out) d + STEP * (now - HALF) / (now - out) else d
        }
        // Its middle is found in whole pixels first, and then from its edge.
        var cx = (l + r + 1) / 2.0; var cy = (t + e + 1) / 2.0; var half = maxOf(r - l, e - t) / 2.0 + .5
        var far = from(cx, cy, half)
        repeat(2) {
            val xs = far.mapIndexed { i, d -> d * cos(i * 2 * PI / STEPS) }; val ys = far.mapIndexed { i, d -> d * sin(i * 2 * PI / STEPS) }
            cx += (xs.max() + xs.min()) / 2; cy += (ys.max() + ys.min()) / 2; half = maxOf(xs.max() - xs.min(), ys.max() - ys.min()) / 2
            far = from(cx, cy, half)
        }
        return FloatArray(STEPS) { (far[it] / half).toFloat() }
    }
    private const val HALF = 127.5
    private const val STEP = .25

    /** The outline of one icon as a shape name, or null if it is much too small for its picture. */
    fun outline(icon: Bitmap): String? = reach(icon)?.let(::said)
    private fun said(reach: FloatArray) = OUTLINE + reach.joinToString(",") { "%.4f".format(java.util.Locale.ROOT, it) }

    /** The outline that most of these icons share, as a shape name, or null if they have none in common. */
    fun shared(icons: List<Bitmap>): String? {
        val all = icons.mapNotNull(::reach)
        if (all.size < 3) return null
        fun middle(of: List<FloatArray>) = FloatArray(STEPS) { i -> of.map { it[i] }.sorted()[of.size / 2] }
        val first = middle(all)
        val alike = all.filter { a -> a.indices.sumOf { abs(a[it] - first[it]).toDouble() } / STEPS < .035 }
        return if (alike.size * 2 < icons.size) null else said(calm(middle(alike)))
    }

    /** Evens out what is only left over from pixels. Whatever is more than that belongs to the shape. */
    private fun calm(far: FloatArray): FloatArray {
        fun beside(i: Int) = (far[(i + far.size - 1) % far.size] + far[(i + 1) % far.size]) / 2
        return FloatArray(far.size) { i -> beside(i).let { if (abs(it - far[i]) < .006f) (it + far[i]) / 2 else far[i] } }
    }

    /** Each corner its own way: top left, top right, bottom right, bottom left. */
    private fun corners(kinds: List<String>, size: Float, set: Int?) = Path().apply {
        val part = (set ?: Shapes.dials.getValue("CUSTOM").usual) / 100.0; val cut = part / 1.1
        val r = size / 2; var first = true
        // From the middle of the right side, clockwise.
        for ((quarter, corner) in listOf(2, 3, 0, 1).withIndex()) for (i in 0..24) {
            val a = i / 24.0 * PI / 2
            fun round(k: Double) = 1 - k + k * cos(a) to 1 - k + k * sin(a)
            val kind = kinds.getOrNull(corner)?.substringBefore('*'); val own = kinds.getOrNull(corner)?.substringAfter('*', "")?.toIntOrNull()?.let { it / 100.0 }
            val (x, y) = when (kind) {
                "CIRCLE" -> round(own ?: 1.0)
                "SQUIRCLE" -> (own ?: 1.0).let { k -> 1 - k + k * cos(a).coerceAtLeast(0.0).pow(.5) to 1 - k + k * sin(a).coerceAtLeast(0.0).pow(.5) }
                "SQUARE" -> round(.1)
                "CUT" -> (own ?: cut).let { k -> (1 - k * i / 24) to (1 - k + k * i / 24) }
                // Hollow, around the corner itself.
                "SCOOP" -> ((own ?: part) * .8).let { k -> 1 - k * sin(a) to 1 - k * cos(a) }
                else -> round(own ?: part)
            }
            // A quarter turn for each corner after the first.
            val (tx, ty) = when (quarter) { 0 -> x to y; 1 -> -y to x; 2 -> -x to -y; else -> y to -x }
            val px = (r + r * tx).toFloat(); val py = (r + r * ty).toFloat()
            if (first) moveTo(px, py) else lineTo(px, py)
            first = false
        }
        close()
    }

    /** Android defines icon masks on a 100 x 100 grid. */
    private const val MASK = 100f

    /** [round] is how much of each side its corners take up at either end: none at 0, all of it at a half. */
    private fun Path.polygon(n: Int, r: Float, start: Double, round: Float) {
        corners((0 until n).map { i -> (start + i * 2 * PI / n).let { a -> (r + r * cos(a)).toFloat() to (r + r * sin(a)).toFloat() } }, round)
    }
    private fun Path.corners(points: List<Pair<Float, Float>>, round: Float) {
        val n = points.size
        for (i in 0 until n) {
            val (x, y) = points[i]; val (ax, ay) = points[(i + n - 1) % n]; val (bx, by) = points[(i + 1) % n]
            val fx = x + (ax - x) * round; val fy = y + (ay - y) * round
            if (i == 0) moveTo(fx, fy) else lineTo(fx, fy)
            quadTo(x, y, x + (bx - x) * round, y + (by - y) * round)
        }
        close()
    }
}
