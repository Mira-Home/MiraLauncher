package app.miralauncher

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.miralauncher.ui.Sun
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.GregorianCalendar
import java.util.TimeZone

@RunWith(AndroidJUnit4::class)
class SunTest {
    private fun at(zone: String, y: Int, m: Int, d: Int, h: Int = 12) = TimeZone.getTimeZone(zone).let { it to GregorianCalendar(it).apply { clear(); set(y, m - 1, d, h, 0) }.timeInMillis }
    private fun near(what: String, minutes: Int, clock: String) = clock.split(':').let { (h, m) -> assertTrue("$what: ${minutes / 60}:${minutes % 60}, not $clock", kotlin.math.abs(minutes - h.toInt() * 60 - m.toInt()) <= 6) }

    /** Against what almanacs say for the cities the zones are named after. */
    @Test fun sunriseAndSunset() {
        ApplicationProvider.getApplicationContext<App>()
        for ((zone, day, sun) in listOf(
            Triple("Europe/London", Triple(2026, 6, 21), "4:43" to "21:21"), Triple("Europe/London", Triple(2026, 12, 21), "8:04" to "15:53"),
            Triple("America/New_York", Triple(2026, 6, 21), "5:25" to "20:31"), Triple("Australia/Sydney", Triple(2026, 12, 21), "5:41" to "20:05"),
            Triple("Asia/Tokyo", Triple(2026, 3, 20), "5:45" to "17:53"),
        )) at(zone, day.first, day.second, day.third).let { (z, t) -> val (up, down) = Sun.times(z, t); near("$zone up", up, sun.first); near("$zone down", down, sun.second) }
    }

    @Test fun darkAtNightEverywhere() {
        for (zone in listOf("Europe/London", "Asia/Calcutta", "Asia/Kolkata", "America/Los_Angeles", "Australia/Sydney", "Asia/Urumqi", "Pacific/Auckland", "GMT+05:00", "UTC")) {
            at(zone, 2026, 3, 21, 12).let { (z, t) -> assertFalse("$zone noon", Sun.isDown(z, t)) }; at(zone, 2026, 3, 21, 1).let { (z, t) -> assertTrue("$zone night", Sun.isDown(z, t)) }
        }
        // Where it does not set in summer, and does not rise in winter.
        for (h in listOf(0, 6, 12, 18, 23)) { at("Arctic/Longyearbyen", 2026, 6, 21, h).let { (z, t) -> assertFalse("$h", Sun.isDown(z, t)) }; at("Arctic/Longyearbyen", 2026, 12, 21, h).let { (z, t) -> assertTrue("$h", Sun.isDown(z, t)) } }
    }
}
