package app.miralauncher.ui

import android.content.res.Resources
import app.miralauncher.R
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * When the sun rises and sets, near enough for dark mode. Where the phone is comes from its time zone, which is named after a city, so
 * nobody has to be asked for their location.
 */
object Sun {
    /** Read once: `Region/City latitude longitude`, from the time zone database, which is in the public domain. */
    private var places: Map<String, Pair<Double, Double>>? = null
    private lateinit var from: Resources
    fun use(r: Resources) { from = r }

    private fun place(z: TimeZone, now: Long): Pair<Double, Double> {
        val all = places ?: from.openRawResource(R.raw.zones).bufferedReader().useLines { l -> l.map { it.split(' ') }.associate { it[0] to (it[1].toDouble() to it[2].toDouble()) } }.also { places = it }
        // Without a city, noon is where the clock says so.
        return all[z.id] ?: all[android.icu.util.TimeZone.getCanonicalID(z.id)] ?: (0.0 to (z.getOffset(now) - (if (z.inDaylightTime(java.util.Date(now))) z.dstSavings else 0)) / 240000.0)
    }

    /** Sunrise and sunset in minutes of this day by the clock. Both are the same where the sun does not rise, and a day apart where it does not set. */
    fun times(z: TimeZone = TimeZone.getDefault(), now: Long = System.currentTimeMillis()): Pair<Int, Int> {
        val (lat, lon) = place(z, now); val offset = z.getOffset(now)
        val day = java.util.Calendar.getInstance(z).apply { timeInMillis = now }.get(java.util.Calendar.DAY_OF_YEAR)
        val g = 2 * PI / 365 * (day - .5)
        val late = 229.18 * (.000075 + .001868 * cos(g) - .032077 * sin(g) - .014615 * cos(2 * g) - .040849 * sin(2 * g))
        val tilt = .006918 - .399912 * cos(g) + .070257 * sin(g) - .006758 * cos(2 * g) + .000907 * sin(2 * g) - .002697 * cos(3 * g) + .00148 * sin(3 * g)
        val phi = lat * PI / 180; val noon = 720 - 4 * lon - late + offset / 60000.0
        val half = acos((cos(90.833 * PI / 180) / (cos(phi) * cos(tilt)) - tan(phi) * tan(tilt)).coerceIn(-1.0, 1.0)) * 180 / PI * 4
        return (noon - half).roundToInt() to (noon + half).roundToInt()
    }

    fun isDown(z: TimeZone = TimeZone.getDefault(), now: Long = System.currentTimeMillis()): Boolean {
        val (up, down) = times(z, now); val t = java.util.Calendar.getInstance(z).apply { timeInMillis = now }.run { get(java.util.Calendar.HOUR_OF_DAY) * 60 + get(java.util.Calendar.MINUTE) }
        // Where clocks are far from the sun, a day of light can begin before midnight or end after it.
        return listOf(t, t - 1440, t + 1440).none { it >= up && it < down }
    }
}
