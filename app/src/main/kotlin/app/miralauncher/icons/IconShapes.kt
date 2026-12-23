package app.miralauncher.icons

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin

/** Icon outlines, for a square of the given size. */
object IconShapes {
    fun path(name: String, size: Float): Path = if (name.startsWith("CORNERS:")) corners(name.substringAfter(':').split(','), size) else Path().apply {
        val r = size / 2
        when (name) {
            "CIRCLE" -> addCircle(r, r, r, Path.Direction.CW)
            "SQUARE" -> addRoundRect(0f, 0f, size, size, size * .05f, size * .05f, Path.Direction.CW)
            "ROUNDED" -> addRoundRect(0f, 0f, size, size, size * .22f, size * .22f, Path.Direction.CW)
            "TEARDROP" -> addRoundRect(0f, 0f, size, size, floatArrayOf(r, r, r, r, size * .12f, size * .12f, r, r), Path.Direction.CW)
            "CYLINDER" -> addRoundRect(size * .08f, 0f, size * .92f, size, r, size * .2f, Path.Direction.CW)
            "HEXAGON" -> polygon(6, r, 0.0)
            "OCTAGON" -> polygon(8, r, PI / 8)
            "PENTAGON" -> polygon(5, r, -PI / 2)
            "HEPTAGON" -> polygon(7, r, -PI / 2)
            "HEXAGON_TALL" -> polygon(6, r, PI / 2)
            "FLOWER" -> {
                for (i in 0..96) {
                    val a = i * 2 * PI / 96
                    val d = r * (.9 + .1 * cos(4 * a))
                    val x = (r + d * cos(a)).toFloat(); val y = (r + d * sin(a)).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            "PEBBLE" -> addRoundRect(0f, 0f, size, size, floatArrayOf(size * .44f, size * .5f, size * .5f, size * .4f, size * .42f, size * .54f, size * .54f, size * .46f), Path.Direction.CW)
            "VESSEL" -> for (i in 0..2) { // three stacked bars, wavy at the sides
                val part = Path().apply { addRoundRect(size * .04f, size * i * .32f, size * .96f, size * (i * .32f + .36f), size * .16f, size * .16f, Path.Direction.CW) }
                val fill = Path().apply { addRect(size * .1f, size * .18f, size * .9f, size * .82f, Path.Direction.CW) }
                op(part, Path.Op.UNION); op(fill, Path.Op.UNION)
            }
            "CROP" -> { val c = size * .16f; moveTo(c, 0f); lineTo(size - c, 0f); lineTo(size, c); lineTo(size, size - c); lineTo(size - c, size); lineTo(c, size); lineTo(0f, size - c); lineTo(0f, c); close() }
            "SQUIRCLE" -> {
                for (i in 0..72) {
                    val t = i * 2 * PI / 72
                    val x = r + r * sign(cos(t)) * kotlin.math.abs(cos(t)).pow(0.5)
                    val y = r + r * sign(sin(t)) * kotlin.math.abs(sin(t)).pow(0.5)
                    if (i == 0) moveTo(x.toFloat(), y.toFloat()) else lineTo(x.toFloat(), y.toFloat())
                }
                close()
            }
            else -> { // the device's own shape
                val m = Matrix().apply { setScale(size / MASK, size / MASK) }
                AdaptiveIconDrawable(null, null).iconMask.transform(m, this)
            }
        }
    }

    /** Each corner its own way: top left, top right, bottom right, bottom left. */
    private fun corners(kinds: List<String>, size: Float) = Path().apply {
        val r = size / 2; var first = true
        // From the middle of the right side, clockwise.
        for ((quarter, corner) in listOf(2, 3, 0, 1).withIndex()) for (i in 0..24) {
            val a = i / 24.0 * PI / 2
            fun round(k: Double) = 1 - k + k * cos(a) to 1 - k + k * sin(a)
            val (x, y) = when (kinds.getOrNull(corner)) {
                "CIRCLE" -> round(1.0)
                "SQUIRCLE" -> cos(a).coerceAtLeast(0.0).pow(.5) to sin(a).coerceAtLeast(0.0).pow(.5)
                "SQUARE" -> round(.1)
                "CUT" -> (1 - .4 * i / 24) to (.6 + .4 * i / 24)
                else -> round(.44)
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

    private fun Path.polygon(n: Int, r: Float, start: Double) {
        for (i in 0 until n) {
            val a = start + i * 2 * PI / n
            val x = (r + r * cos(a)).toFloat(); val y = (r + r * sin(a)).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}
