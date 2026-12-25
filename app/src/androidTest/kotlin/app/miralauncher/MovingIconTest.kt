package app.miralauncher

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.miralauncher.icons.Moving
import app.miralauncher.icons.WeatherPack
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime

/** The app that holds these tests also says that it has icons that move, as a calendar or a clock would. */
@RunWith(AndroidJUnit4::class)
class MovingIconTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private fun of(name: String) = Moving.ofApp(ins.targetContext, ComponentName(ins.context.packageName, "app.miralauncher.test.$name"))!!
    private fun Moving.at(t: LocalDateTime) = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888).also { b ->
        val d = draw(t)!!; val c = Canvas(b)
        // Whole, as the shape of the phone would cut something off.
        (d as? android.graphics.drawable.AdaptiveIconDrawable)?.let { for (l in listOf(it.background, it.foreground)) { l.setBounds(0, 0, 108, 108); l.draw(c) } } ?: run { d.setBounds(0, 0, 108, 108); d.draw(c) }
    }

    @Test fun clocksShowTheTime() {
        val b = of("Clock").at(LocalDateTime.of(2026, 1, 1, 21, 15))
        fun near(x: Int, y: Int, red: Boolean) = b.getPixel(x, y).let { p -> if (red) Color.red(p) > 180 && Color.blue(p) < 90 else Color.blue(p) > 180 && Color.red(p) < 90 }
        assertTrue("the short hand at a quarter past nine: ${Integer.toHexString(b.getPixel(42, 53))}", near(42, 53, true))
        assertTrue("the long hand at a quarter: ${Integer.toHexString(b.getPixel(76, 54))}", near(76, 54, false))
        assertEquals("nothing where they are not", Color.WHITE, b.getPixel(54, 30))
    }

    @Test fun packsOfWeatherAppsAreRead() {
        val c = ins.targetContext; val pkg = ins.context.packageName
        assertTrue(pkg in WeatherPack.installed(c)); val p = WeatherPack.load(c, pkg)!!
        assertNotNull(p.sign(3, true)); assertNotNull(p.sign(61, true)); assertNull("not in this pack", p.sign(0, true)); assertNotNull(app.miralauncher.icons.WeatherIcons.of(c, "sky", pkg)!!.draw(LocalDateTime.now()))
    }

    @Test fun calendarsShowTheDay() {
        for (name in listOf("Calendar", "NovaCalendar")) {
            val m = of(name); fun day(d: Int) = m.at(LocalDateTime.of(2026, 1, d, 12, 0))
            assertFalse(name, day(1).sameAs(day(2))); assertTrue(name, day(1).sameAs(day(31)))
        }
    }
}
