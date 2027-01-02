package app.miralauncher.icons

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import app.miralauncher.online.Weather
import app.miralauncher.online.Weather.Sky
import app.miralauncher.ui.SkySign
import java.time.LocalDateTime

/**
 * The weather over all of an icon, as if it were a window: hills under the sky, and what comes down from it. How much of that there is depends on how hard
 * it rains or snows. It is drawn on 108 by 108 units, like all of them, of which the middle 72 are seen, or only a circle of those.
 */
internal class Scene(private val c: Context, w: Weather?, private val t: LocalDateTime) {
    private val code = w?.code ?: SkySign.PARTLY; private val day = w?.day ?: true; private val sky = Weather.sky(code)
    private val open = sky == Sky.CLEAR || code == SkySign.PARTLY
    /** From 1, a little, to 3, a lot. */
    private val much = when (code) { 51, 53, 55, 56, 57, 61, 66, 71, 77, 80, 85 -> 1; 65, 67, 75, 82, 86 -> 3; else -> 2 }
    private val sleet = code in listOf(56, 57, 66, 67)

    /** The sky itself, and the land under it. */
    fun back() = Moving.Sketch { s, p ->
        val (up, mid, down) = when {
            sky == Sky.STORM -> if (day) listOf(0xFF1F2336, 0xFF3E4564, 0xFF6E7596) else listOf(0xFF0E1020, 0xFF262B45, 0xFF474D70)
            sky == Sky.RAIN -> if (day) listOf(0xFF3A5068, 0xFF587491, 0xFF8AA5BC) else listOf(0xFF0E1526, 0xFF1F2C44, 0xFF3B4D69)
            sky == Sky.SNOW -> if (day) listOf(0xFF5C7FA3, 0xFF7E9FBF, 0xFFB4CADC) else listOf(0xFF141D38, 0xFF2A3960, 0xFF53678F)
            sky == Sky.FOG -> if (day) listOf(0xFF6F7E8B, 0xFF8B98A3, 0xFFB3BCC3) else listOf(0xFF1C2330, 0xFF343E4D, 0xFF586473)
            !day -> listOf(0xFF070C24, 0xFF18214D, 0xFF45518F)
            !open -> listOf(0xFF52687F, 0xFF738AA0, 0xFFA3B5C4)
            else -> listOf(0xFF1560C8, 0xFF3B90E8, 0xFF9BD0F8)
        }
        p.shader = LinearGradient(0f, 12f, 0f, 88f, intArrayOf(up.toInt(), mid.toInt(), down.toInt()), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP); s.drawRect(0f, 0f, 108f, 108f, p); p.shader = null
        if (!day && open) for ((i, o) in STARS.withIndex()) { p.color = ColorUtils.setAlphaComponent(Color.WHITE, 120 + i * 53 % 130); s.drawCircle(o.first, o.second, .5f + i % 3 * .35f, p) }
        if (open) glow(s, p, X, Y, if (day) 44f else 30f, if (day) 0xB3FFF2C0.toInt() else 0x4DDCE4FF)
        // Even in fog, it can be seen where the sun is.
        if (sky == Sky.FOG) { glow(s, p, X, Y, 26f, if (day) 0x99FFFFFF.toInt() else 0x40DCE4FF); if (day) { p.color = 0x8CFFFFFF.toInt(); s.drawCircle(X, Y, 8f, p) } }
        val (far, near) = when {
            sky == Sky.SNOW -> if (day) 0xFFD5E2EE to 0xFFF6FAFD else 0xFF8C9DC2 to 0xFFB9C7E2
            sky == Sky.FOG -> if (day) 0xFF98A5AF to 0xFF77868F else 0xFF465160 to 0xFF2C3643
            !day -> 0xFF232E5E to 0xFF10183A
            sky == Sky.STORM -> 0xFF3C4A5C to 0xFF26323F
            sky == Sky.RAIN -> 0xFF4E6F74 to 0xFF375556
            !open -> 0xFF6A8F80 to 0xFF4C7562
            else -> 0xFF62B47E to 0xFF3B9461
        }
        if (sky == Sky.FOG) { hill(s, p, 30f, 66f, 46f, ColorUtils.setAlphaComponent(far.toInt(), 0x80)); hill(s, p, 84f, 70f, 40f, ColorUtils.setAlphaComponent(far.toInt(), 0xB3)) }
        hill(s, p, 84f, 79f, 62f, far.toInt()); trees(s, p, if (sky == Sky.SNOW) (if (day) 0xFF6C8AA0 else 0xFF3A4A70).toInt() else ColorUtils.blendARGB(near.toInt(), Color.BLACK, .25f)); hill(s, p, 30f, 82f, 64f, near.toInt())
    }

    /** What is in the sky. Words are laid on that. */
    fun things(s: Canvas, p: Paint) {
        if (open) if (day) { p.shader = RadialGradient(X - 3, Y - 3, 15f, 0xFFFFF0A8.toInt(), 0xFFFFC93C.toInt(), Shader.TileMode.CLAMP); s.drawCircle(X, Y, 11f, p); p.shader = null }
            else SkySign(c, 0, false, Color.WHITE, moon = 0xFFF5EBC4.toInt(), now = t).run { setBounds((X - 14).toInt(), (Y - 14).toInt(), (X + 14).toInt(), (Y + 14).toInt()); draw(s) }
        val light = if (day) 0xFFFFFFFF.toInt() else 0xFF8592BE.toInt(); val shade = if (day) 0xFFC9DBEC.toInt() else 0xFF4A5688.toInt()
        when {
            sky == Sky.CLEAR -> { }
            code == SkySign.PARTLY -> { cloud(s, p, 76f, 53f, .72f, light, shade); cloud(s, p, 34f, 42f, .5f, light, shade) }
            sky == Sky.CLOUDS -> {
                val (a, b) = if (day) 0xFFC3D0DC.toInt() to 0xFF93A6B8.toInt() else 0xFF56618A.toInt() to 0xFF333D63.toInt(); cloud(s, p, 76f, 42f, .95f, a, b and 0xFFFFFF); cloud(s, p, 27f, 39f, .75f, a, b and 0xFFFFFF)
                cloud(s, p, 50f, 50f, 1.15f, if (day) 0xFFF7FAFC.toInt() else 0xFF8792B8.toInt(), if (day) 0xFFB4C4D3.toInt() else 0xFF4B567F.toInt())
            }
            sky == Sky.FOG -> for ((i, y) in listOf(50f, 62f, 73f, 84f).withIndex()) {
                // Each bank of it fades out to all sides.
                val x = if (i % 2 == 0) 42f else 68f; s.save(); s.scale(1f, .15f, x, y); glow(s, p, x, y, 42f, if (day) 0xB3FFFFFF.toInt() else 0x59C4CEDC); s.restore()
            }
            else -> {
                if (sky == Sky.STORM) { glow(s, p, 76f, 52f, 26f, 0x80FFE9A0.toInt()) }
                fall(s, p)
                if (sky == Sky.STORM) { p.color = 0xFFFFDB57.toInt(); s.drawPath(BOLT, p) }
                val (a, b) = when { sky == Sky.STORM -> 0xFF7D86A8.toInt() to 0xFF3B4160.toInt(); !day -> 0xFF6F7BA0.toInt() to 0xFF343E5E.toInt(); sky == Sky.SNOW -> 0xFFF4F8FB.toInt() to 0xFFB3C6D8.toInt(); much == 3 -> 0xFFB4C1CE.toInt() to 0xFF5F7387.toInt(); else -> 0xFFE3EAF0.toInt() to 0xFF8DA1B4.toInt() }
                for ((x, y, size) in listOf(Triple(79f, 45f, 1f), Triple(28f, 44f, .9f))) cloud(s, p, x, y, size, ColorUtils.blendARGB(a, b, .4f), b and 0xFFFFFF); cloud(s, p, 53f, 46f, 1.1f, a, b)
            }
        }
    }

    /** Drops or flakes. Those further away are smaller and fainter. */
    private fun fall(s: Canvas, p: Paint) {
        p.strokeCap = Paint.Cap.ROUND; val wide = listOf(14f, 10.5f, 8f)[much - 1]; val snow = sky == Sky.SNOW
        for (row in 0..5) for (i in 0..11) {
            val n = row * 7 + i * 5; val near = (row + i) % 2 == 0; /* Drops that ran into each other would look bent. */ val loose = if (snow) 3 else 1
            val x = 10f + i * wide + row % 2 * wide / 2 + n * 37 % (2 * loose + 1) - loose; val y = 42f + row * 9.5f + n * 23 % (if (snow) 9 else 5) - if (snow) 4 else 2; if (x > 98) continue
            if (snow || sleet && near) { p.color = ColorUtils.setAlphaComponent(Color.WHITE, if (near) 0xF2 else 0x99); s.drawCircle(x, y, if (near) 1.5f + n % 3 * .25f else .95f, p) }
            else { p.color = ColorUtils.setAlphaComponent(if (day) 0xFFE2F0FC.toInt() else 0xFFB4CCEA.toInt(), if (near) 0xCC else 0x73); p.strokeWidth = if (near) 1.25f else .85f; val long = (if (near) 6.5f else 4.5f) * if (much == 1) .6f else if (much == 3) 1.15f else 1f; s.drawLine(x, y, x - long * .24f, y + long, p) }
        }
    }

    private fun glow(s: Canvas, p: Paint, x: Float, y: Float, r: Float, color: Int) { p.color = Color.BLACK; p.shader = RadialGradient(x, y, r, color, color and 0xFFFFFF, Shader.TileMode.CLAMP); s.drawCircle(x, y, r, p); p.shader = null }
    /** Its top is at [x] and [y]. */
    private fun hill(s: Canvas, p: Paint, x: Float, y: Float, wide: Float, color: Int) { p.color = color; s.drawOval(x - wide, y, x + wide, y + 60, p) }
    private fun trees(s: Canvas, p: Paint, color: Int) { p.color = color; for ((x, y, h) in TREES) s.drawPath(Path().apply { moveTo(x, y - h); lineTo(x + h * .3f, y); lineTo(x - h * .3f, y); close() }, p) }

    /** One is 40 wide and stands on [y], with its middle at [x]. It is lit from above. Those further back have nothing at the [bottom], so that they go over into the sky. */
    private fun cloud(s: Canvas, p: Paint, x: Float, y: Float, size: Float, top: Int, bottom: Int) {
        val o = Path(); fun ball(cx: Float, cy: Float, r: Float) = o.op(Path().apply { addCircle(x + cx * size, y + cy * size, r * size, Path.Direction.CW) }, Path.Op.UNION)
        o.addRoundRect(x - 21 * size, y - 11 * size, x + 21 * size, y, 5.5f * size, 5.5f * size, Path.Direction.CW); ball(-10f, -9f, 7.5f); ball(0f, -14f, 9.5f); ball(11f, -9f, 7.5f)
        p.color = Color.BLACK; p.shader = LinearGradient(0f, y - 22 * size, 0f, y, top, bottom, Shader.TileMode.CLAMP); s.drawPath(o, p); p.shader = null
    }

    private companion object {
        /** Where the sun and the moon are: as far out as they can be seen whole in a round icon. */
        const val X = 68f; const val Y = 36f
        val STARS = listOf(28f to 42f, 38f to 28f, 47f to 38f, 33f to 55f, 84f to 56f, 24f to 64f, 80f to 68f, 51f to 23f, 88f to 46f, 58f to 50f, 22f to 50f, 42f to 47f)
        val TREES = listOf(Triple(66f, 83f, 8f), Triple(71f, 82f, 10.5f), Triple(76f, 82f, 7.5f), Triple(85f, 82f, 6.5f))
        val BOLT = Path().apply { moveTo(79f, 42f); lineTo(69.5f, 56f); lineTo(75.5f, 56f); lineTo(71f, 70f); lineTo(83.5f, 52.5f); lineTo(77.5f, 52.5f); lineTo(83f, 42f); close() }
    }
}
