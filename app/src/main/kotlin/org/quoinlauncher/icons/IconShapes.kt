package org.quoinlauncher.icons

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
    fun path(name: String, size: Float): Path = Path().apply {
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
