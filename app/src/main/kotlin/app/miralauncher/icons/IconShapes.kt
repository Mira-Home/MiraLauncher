package app.miralauncher.icons

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import app.miralauncher.model.Shapes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** Icon outlines, for a square of the given size. */
object IconShapes {
    /** What the phone's own shape is, where it cannot be asked: see [Layers.outline]. */
    @Volatile var phone: Lazy<String?> = lazyOf(null)

    /**
     * [shape] is a name from [Shapes.names], `CORNERS=` and what each corner is, or `OUTLINE=` and a measured outline.
     * After a colon may follow how it is adjusted, in percent.
     */
    fun path(shape: String, size: Float): Path {
        val name = shape.substringBefore(':'); val set = shape.substringAfter(':', "").toIntOrNull()
        return if (name.startsWith(OUTLINE)) outline(name, size) else if (name.startsWith(CORNERS)) corners(name.removePrefix(CORNERS).split(','), size, set) else named(name, size, set)
    }

    private fun named(name: String, size: Float, set: Int?) = Path().apply {
        val r = size / 2
        val part = (set ?: Shapes.dials[name]?.usual ?: 0) / 100f
        when (name) {
            "CIRCLE" -> addCircle(r, r, r, Path.Direction.CW)
            "SQUARE" -> addRoundRect(0f, 0f, size, size, size * .05f, size * .05f, Path.Direction.CW)
            "ROUNDED" -> addRoundRect(0f, 0f, size, size, size * part, size * part, Path.Direction.CW)
            "TEARDROP" -> addRoundRect(0f, 0f, size, size, floatArrayOf(r, r, r, r, size * part, size * part, r, r), Path.Direction.CW)
            "CYLINDER" -> addRoundRect(size * .08f, 0f, size * .92f, size, r, size * part, Path.Direction.CW)
            "HEXAGON" -> polygon(6, r, 0.0, part)
            "OCTAGON" -> polygon(8, r, PI / 8, part)
            "PENTAGON" -> polygon(5, r, -PI / 2, part)
            "HEPTAGON" -> polygon(7, r, -PI / 2, part)
            "HEXAGON_TALL" -> polygon(6, r, PI / 2, part)
            "FLOWER" -> {
                for (i in 0..96) {
                    val a = i * 2 * PI / 96
                    val d = r * (1 - part + part * cos(4 * a))
                    val x = (r + d * cos(a)).toFloat(); val y = (r + d * sin(a)).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            "PEBBLE" -> addRoundRect(0f, 0f, size, size, floatArrayOf(size * .44f, size * .5f, size * .5f, size * .4f, size * .42f, size * .54f, size * .54f, size * .46f), Path.Direction.CW)
            "VESSEL" -> for (i in 0..2) { // three stacked bars, wavy at the sides
                val bar = Path().apply { addRoundRect(size * .04f, size * i * .32f, size * .96f, size * (i * .32f + .36f), size * .16f, size * .16f, Path.Direction.CW) }
                val fill = Path().apply { addRect(size * .1f, size * .18f, size * .9f, size * .82f, Path.Direction.CW) }
                op(bar, Path.Op.UNION); op(fill, Path.Op.UNION)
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
            else -> phone.value?.let { addPath(outline(it, size)) } ?: run { // the device's own shape
                val m = Matrix().apply { setScale(size / MASK, size / MASK) }
                AdaptiveIconDrawable(null, null).iconMask.transform(m, this)
            }
        }
    }

    private const val OUTLINE = "OUTLINE="
    private const val CORNERS = "CORNERS="
    private const val STEPS = 120

    private fun outline(name: String, size: Float) = Path().apply {
        name.removePrefix(OUTLINE).split(',').mapNotNull { it.toFloatOrNull() }.forEachIndexed { i, d ->
            val a = i * 2 * PI / STEPS; val x = (size / 2 * (1 + d * cos(a))).toFloat(); val y = (size / 2 * (1 + d * sin(a))).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }

    /** How far a picture reaches in each direction from its middle, where 1 is half its width. */
    private fun reach(b: Bitmap): FloatArray? {
        val w = b.width; val px = IntArray(w * b.height).also { b.getPixels(it, 0, w, 0, 0, w, b.height) }
        fun solid(x: Int, y: Int) = x in 0 until w && y in 0 until b.height && Color.alpha(px[y * w + x]) > 127
        var l = w; var t = b.height; var r = -1; var e = -1
        for (y in 0 until b.height) for (x in 0 until w) if (solid(x, y)) { l = minOf(l, x); r = maxOf(r, x); t = minOf(t, y); e = maxOf(e, y) }
        if (r - l < w / 2 || e - t < w / 2) return null
        val cx = (l + r + 1) / 2f; val cy = (t + e + 1) / 2f; val half = maxOf(r - l, e - t) / 2f + .5f
        return FloatArray(STEPS) { i ->
            val a = i * 2 * PI / STEPS; var d = half * 1.5f
            while (d > 0 && !solid(floor(cx + d * cos(a)).toInt(), floor(cy + d * sin(a)).toInt())) d -= .25f
            d / half
        }
    }

    /** The outline of one icon as a shape name, or null if it is much too small for its picture. */
    fun outline(icon: Bitmap): String? = reach(icon)?.let(::said)
    private fun said(reach: FloatArray) = OUTLINE + reach.joinToString(",") { "%.3f".format(java.util.Locale.ROOT, it) }

    /** The outline that most of these icons share, as a shape name, or null if they have none in common. */
    fun shared(icons: List<Bitmap>): String? {
        val all = icons.mapNotNull(::reach)
        if (all.size < 3) return null
        fun middle(of: List<FloatArray>) = FloatArray(STEPS) { i -> of.map { it[i] }.sorted()[of.size / 2] }
        val first = middle(all)
        val alike = all.filter { a -> a.indices.sumOf { abs(a[it] - first[it]).toDouble() } / STEPS < .035 }
        return if (alike.size * 2 < icons.size) null else said(middle(alike))
    }

    /** Each corner its own way: top left, top right, bottom right, bottom left. */
    private fun corners(kinds: List<String>, size: Float, set: Int?) = Path().apply {
        val part = (set ?: Shapes.dials.getValue("CUSTOM").usual) / 100.0; val cut = part / 1.1
        val r = size / 2; var first = true
        // From the middle of the right side, clockwise.
        for ((quarter, corner) in listOf(2, 3, 0, 1).withIndex()) for (i in 0..24) {
            val a = i / 24.0 * PI / 2
            fun round(k: Double) = 1 - k + k * cos(a) to 1 - k + k * sin(a)
            val (x, y) = when (kinds.getOrNull(corner)) {
                "CIRCLE" -> round(1.0)
                "SQUIRCLE" -> cos(a).coerceAtLeast(0.0).pow(.5) to sin(a).coerceAtLeast(0.0).pow(.5)
                "SQUARE" -> round(.1)
                "CUT" -> (1 - cut * i / 24) to (1 - cut + cut * i / 24)
                else -> round(part)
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
        val points = (0 until n).map { i -> (start + i * 2 * PI / n).let { a -> (r + r * cos(a)).toFloat() to (r + r * sin(a)).toFloat() } }
        for (i in 0 until n) {
            val (x, y) = points[i]; val (ax, ay) = points[(i + n - 1) % n]; val (bx, by) = points[(i + 1) % n]
            val fx = x + (ax - x) * round; val fy = y + (ay - y) * round
            if (i == 0) moveTo(fx, fy) else lineTo(fx, fy)
            quadTo(x, y, x + (bx - x) * round, y + (by - y) * round)
        }
        close()
    }
}
