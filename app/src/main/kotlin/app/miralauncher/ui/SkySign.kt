package app.miralauncher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import androidx.core.graphics.PathParser
import app.miralauncher.R
import app.miralauncher.online.Weather
import app.miralauncher.online.Weather.Sky
import app.miralauncher.weather.WeatherFrom
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * A sign for the weather with this [code]. At night the moon stands where the sun would be: as it really is that night when the sky is
 * clear, and otherwise as a crescent behind the clouds. [ink] is for clouds and what falls from them, [glow] for the sun.
 */
class SkySign(private val c: Context, private val code: Int, private val day: Boolean, private val ink: Int, private val glow: Int = ink, private val cloud: Int = ink, private val moon: Int = glow, private val now: LocalDateTime = LocalDateTime.now()) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(s: Canvas) {
        val n = s.save(); s.translate(bounds.left.toFloat(), bounds.top.toFloat()); s.scale(bounds.width() / SIDE, bounds.height() / SIDE)
        val sky = Weather.sky(code)
        if (sky == Sky.CLEAR) { if (day) sign(s, R.drawable.ic_sun, glow) else moon(s) }
        else if (day && code != PARTLY) sign(s, SIGNS.getValue(sky), cloud)
        else {
            val whole = s.saveLayer(0f, 0f, SIDE, SIDE, null)
            // More of it can be seen when there are only some clouds.
            val x = if (sky == Sky.CLOUDS && code != PARTLY) 15.6f else 16.8f; val y = if (code == PARTLY) 7.4f else if (sky == Sky.CLOUDS) 7.8f else 6.6f; val size = if (code == PARTLY) .64f else if (sky == Sky.CLOUDS) .42f else .54f
            s.save(); s.translate(x - 12 * size, y - 12 * size); s.scale(size, size); if (day) sign(s, R.drawable.ic_sun, glow) else { paint.color = moon; s.drawPath(CRESCENT, paint) }; s.restore()
            s.translate(-1.2f, if (sky == Sky.CLOUDS) 4.4f else 4.9f); s.scale(.86f, .8f)
            // Some room around the clouds keeps the two apart, also where both have one colour.
            val cut = s.saveLayer(-SIDE, -SIDE, 2 * SIDE, 2 * SIDE, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
            for (i in 0 until 12) { val a = i * PI / 6; s.save(); s.translate(cos(a).toFloat() * GAP, sin(a).toFloat() * GAP); sign(s, SIGNS.getValue(sky), ink or OPAQUE); s.restore() }
            s.restoreToCount(cut); sign(s, SIGNS.getValue(sky), cloud); s.restoreToCount(whole)
        }
        s.restoreToCount(n)
    }

    private fun sign(s: Canvas, id: Int, color: Int) = ContextCompat.getDrawable(c, id)!!.mutate().run { setTint(color); setBounds(0, 0, SIDE.toInt(), SIDE.toInt()); draw(s) }

    /** The lit part over a faint whole. South of the equator it is seen the other way round. */
    private fun moon(s: Canvas) {
        val r = 8.6f; val whole = s.saveLayer(0f, 0f, SIDE, SIDE, null); paint.color = moon; paint.alpha = paint.alpha * 60 / 255; s.drawCircle(12f, 12f, r, paint); paint.color = moon
        val at = phase(now).coerceIn(.07f, .93f); val left = (at > .5f) != south(c)
        val lit = Path().apply { addArc(12 - r, 12 - r, 12 + r, 12 + r, -90f, 180f) }; val bulge = cos(2 * PI * at).toFloat() * r
        val oval = Path().apply { addOval(12 - kotlin.math.abs(bulge), 12 - r, 12 + kotlin.math.abs(bulge), 12 + r, Path.Direction.CW) }
        lit.op(oval, if (bulge > 0) Path.Op.DIFFERENCE else Path.Op.UNION)
        s.save(); if (left) s.scale(-1f, 1f, 12f, 12f); s.drawPath(lit, paint); s.restore()
        // Its dark seas, without which a full moon could be taken for the sun.
        val sea = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT); alpha = 85 }
        for ((x, y, size) in SEAS) if (south(c)) s.drawCircle(24 - x, 24 - y, size, sea) else s.drawCircle(x, y, size, sea)
        s.restoreToCount(whole)
    }

    override fun setAlpha(a: Int) = Unit
    override fun setColorFilter(f: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        /** Some clouds, but not all over. */
        const val PARTLY = 2
        private const val SIDE = 24f
        private const val GAP = 1.5f
        private const val OPAQUE = 0xFF shl 24
        private val SIGNS = mapOf(Sky.CLOUDS to R.drawable.ic_cloud, Sky.FOG to R.drawable.ic_fog, Sky.RAIN to R.drawable.ic_rain, Sky.SNOW to R.drawable.ic_snow, Sky.STORM to R.drawable.ic_storm)
        private val SEAS = listOf(Triple(9f, 9.2f, 2.5f), Triple(14.6f, 8.4f, 1.6f), Triple(15.2f, 13.6f, 2.1f), Triple(9.4f, 15.2f, 1.5f), Triple(12.6f, 17.6f, 1f))
        private val CRESCENT = PathParser.createPathFromPathData("M21,14.5a9.5,9.5 0,1 1,-11.5 -11.5a7.6,7.6 0,0 0,11.5 11.5z")

        /**
         * From 0 at new moon over .5 when it is full to 1: how far the moon is ahead of the sun, seen from the earth, as a part of the whole round.
         * Neither moves evenly, which an average round would be up to a day wrong about. These are the largest terms for that from
         * "Astronomical Algorithms" by Jean Meeus, and right to within an hour.
         */
        fun phase(t: LocalDateTime): Float {
            val centuries = (t.atZone(ZoneId.systemDefault()).toEpochSecond() - NOON_2000) / 86400.0 / 36525
            fun at(start: Double, each: Double) = Math.toRadians((start + each * centuries) % 360)
            // On average: how far they are apart, where each is on its own round, and how far the moon is from the plane of the earth's.
            val apart = at(297.8501921, 445267.1114034); val sun = at(357.5291092, 35999.0502909); val moon = at(134.9633964, 477198.8675055); val high = at(93.2720950, 483202.0175233)
            val ahead = 6.288774 * sin(moon) + 1.274027 * sin(2 * apart - moon) + .658314 * sin(2 * apart) + .213618 * sin(2 * moon) - .185116 * sin(sun) - .114332 * sin(2 * high)
            val behind = 1.914602 * sin(sun) + .019993 * sin(2 * sun)
            return ((Math.toDegrees(apart) + ahead - behind) / 360).let { it - floor(it) }.toFloat()
        }
        /** Noon on 1 January 2000 in UTC, from which the terms count, in seconds. */
        private const val NOON_2000 = 946_728_000L

        fun south(c: Context) = WeatherFrom.south(c)
    }
}
