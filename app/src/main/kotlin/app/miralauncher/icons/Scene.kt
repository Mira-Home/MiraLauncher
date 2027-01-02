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

/** The weather over all of an icon, as if it were a window. It is drawn on 108 by 108 units, like all of them, of which the middle 72 are seen. */
internal class Scene(private val c: Context, w: Weather?, private val t: LocalDateTime) {
    private val code = w?.code ?: SkySign.PARTLY; private val day = w?.day ?: true; private val sky = Weather.sky(code)

    /** The sky itself. */
    fun back() = Moving.Sketch { s, p ->
        val (up, down) = when {
            sky == Sky.STORM -> 0xFF23283F to 0xFF59607F
            sky == Sky.RAIN -> if (day) 0xFF3A5570 to 0xFF7391AC else 0xFF141C30 to 0xFF35455F
            sky == Sky.SNOW -> if (day) 0xFF587FA6 to 0xFF9CB9D2 else 0xFF1A2440 to 0xFF4B5E85
            sky == Sky.FOG -> if (day) 0xFF6D7983 to 0xFF9DA7AF else 0xFF232A36 to 0xFF515B6A
            !day -> 0xFF0E1533 to 0xFF3F4D86
            sky == Sky.CLOUDS && code != SkySign.PARTLY -> 0xFF566B82 to 0xFF8A9EB1
            else -> 0xFF1E6FDB to 0xFF6FB6F4
        }
        p.shader = LinearGradient(0f, 14f, 0f, 94f, up.toInt(), down.toInt(), Shader.TileMode.CLAMP); s.drawRect(0f, 0f, 108f, 108f, p); p.shader = null
        if (!day && (sky == Sky.CLEAR || code == SkySign.PARTLY)) for ((i, o) in STARS.withIndex()) { p.color = ColorUtils.setAlphaComponent(Color.WHITE, 110 + i * 53 % 130); s.drawCircle(o.first, o.second, .6f + i % 3 * .35f, p) }
        if (day && (sky == Sky.CLEAR || code == SkySign.PARTLY)) { p.shader = RadialGradient(X, Y, 46f, 0x8CFFF0B8.toInt(), 0x00FFF0B8, Shader.TileMode.CLAMP); s.drawCircle(X, Y, 46f, p); p.shader = null }
        if (sky == Sky.SNOW) { p.color = if (day) 0xFFF4F8FC.toInt() else 0xFFB9C7DF.toInt(); s.drawOval(-20f, 80f, 78f, 130f, p); p.color = if (day) 0xFFE3ECF5.toInt() else 0xFFA3B3CF.toInt(); s.drawOval(44f, 83f, 140f, 130f, p) }
    }

    /** What is in it. Words are laid on that. */
    fun things(s: Canvas, p: Paint) {
        val clear = sky == Sky.CLEAR; val partly = code == SkySign.PARTLY
        if (clear || partly) if (day) { p.color = 0xFFFFD34D.toInt(); s.drawCircle(X, Y, 13f, p); p.color = 0xFFFFE07F.toInt(); s.drawCircle(X - 1.5f, Y - 1.5f, 10f, p) }
            else SkySign(c, 0, false, Color.WHITE, moon = 0xFFF5EBC4.toInt(), now = t).run { setBounds((X - 16).toInt(), (Y - 16).toInt(), (X + 16).toInt(), (Y + 16).toInt()); draw(s) }
        when {
            clear -> if (day) cloud(s, p, 34f, 84f, .8f, 0x59FFFFFF)
            partly -> { cloud(s, p, 78f, 50f, .62f, if (day) 0xD9FFFFFF.toInt() else 0xB38E9CC6.toInt()); cloud(s, p, 38f, 88f, 1.15f, if (day) 0x8CFFFFFF.toInt() else 0x668E9CC6) }
            sky == Sky.CLOUDS -> { cloud(s, p, 76f, 38f, 1f, if (day) 0x99DCE4EC.toInt() else 0x66808CA8); cloud(s, p, 36f, 32f, 1.1f, if (day) 0xE6EEF2F6.toInt() else 0x8C98A4C0.toInt()); cloud(s, p, 66f, 92f, 1.5f, if (day) 0x4DFFFFFF else 0x33808CA8) }
            sky == Sky.FOG -> { p.strokeCap = Paint.Cap.ROUND; for ((i, y) in listOf(28f, 37f, 74f, 83f).withIndex()) { p.strokeWidth = 5f; p.color = if (day) 0x80FFFFFF.toInt() else 0x66AEB8C8; val x = if (i % 2 == 0) 20f else 34f; s.drawLine(x, y, x + 32, y, p); s.drawLine(x + 42, y, x + 62, y, p) } }
            else -> {
                p.strokeCap = Paint.Cap.ROUND
                if (sky == Sky.SNOW) { p.color = -1; for ((i, o) in DROPS.withIndex()) s.drawCircle(o.first, o.second, 1.5f + i % 3 * .5f, p) }
                else { p.color = if (day) 0xB3CFE6FA.toInt() else 0x99A8C4E4.toInt(); p.strokeWidth = 1.7f; for ((x, y) in DROPS) s.drawLine(x, y, x - 3, y + 8, p) }
                if (sky == Sky.STORM) { p.color = 0xFFFFD34D.toInt(); s.drawPath(BOLT, p) }
                val dark = sky == Sky.STORM || !day; cloud(s, p, 74f, 31f, 1.05f, if (dark) 0xFF6C7595.toInt() else 0xFFB9C6D3.toInt()); cloud(s, p, 38f, 29f, 1.2f, if (dark) 0xFF8791AF.toInt() else 0xFFE4EAF0.toInt())
            }
        }
    }

    /** One is 40 wide and stands on [y], with its middle at [x]. */
    private fun cloud(s: Canvas, p: Paint, x: Float, y: Float, size: Float, color: Int) {
        val o = Path(); fun ball(cx: Float, cy: Float, r: Float) = o.op(Path().apply { addCircle(x + cx * size, y + cy * size, r * size, Path.Direction.CW) }, Path.Op.UNION)
        o.addRoundRect(x - 20 * size, y - 11 * size, x + 20 * size, y, 5.5f * size, 5.5f * size, Path.Direction.CW); ball(-7f, -11f, 8f); ball(5f, -13f, 10f); ball(13f, -7f, 7f); p.color = color; s.drawPath(o, p)
    }

    private companion object {
        /** Where the sun and the moon are. */
        const val X = 70f; const val Y = 36f
        val STARS = listOf(28f to 40f, 38f to 27f, 48f to 36f, 33f to 54f, 84f to 58f, 24f to 66f, 76f to 74f, 52f to 22f, 88f to 46f, 58f to 84f, 36f to 80f, 46f to 48f)
        val DROPS = listOf(28f to 40f, 42f to 37f, 56f to 42f, 70f to 38f, 84f to 42f, 24f to 56f, 86f to 60f, 34f to 72f, 76f to 74f, 48f to 78f, 62f to 76f)
        val BOLT = Path().apply { moveTo(79f, 33f); lineTo(69f, 51f); lineTo(75.5f, 51f); lineTo(71f, 66f); lineTo(84f, 46f); lineTo(77.5f, 46f); lineTo(83f, 33f); close() }
    }
}
