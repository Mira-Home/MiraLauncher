package app.miralauncher

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.miralauncher.model.P
import app.miralauncher.online.Degrees
import app.miralauncher.settings.SettingsActivity
import app.miralauncher.weather.Breezy
import app.miralauncher.weather.WeatherFrom
import org.breezyweather.datasharing.provider.ProviderLocation
import org.breezyweather.datasharing.provider.ProviderUri
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern
import java.util.zip.GZIPInputStream

/**
 * With the newest Breezy Weather, which `device-tests.sh` installs after Mira. How it shares the weather is still being tested over there. If this
 * fails without a change here, they have changed something, and Mira has to follow.
 */
@RunWith(AndroidJUnit4::class)
class RealBreezyTest {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val device = UiDevice.getInstance(ins); private val app = App.of(ins.targetContext)
    private fun open(i: Intent) = app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    private fun exactly(s: String) = By.text(Pattern.compile(Pattern.quote(s), Pattern.CASE_INSENSITIVE))
    private fun tap(s: BySelector, ms: Long = 15_000): Boolean {
        while (true) try { (device.wait(Until.findObject(s), ms) ?: return false).click(); return true } catch (_: StaleObjectException) { } // it has just been drawn anew
    }
    /** Android's own questions come sliding in, and until they have arrived a tap on them can be lost. Then, one taps again. */
    private fun answer(s: BySelector, ms: Long = 15_000): Boolean { repeat(5) { if (!tap(s, if (it == 0) ms else 1_000)) return it > 0; if (device.wait(Until.gone(s), 3_000) == true) return true }; return false }

    @Test fun theNewestOneCanBeRead() {
        val b = app.breezy; assumeTrue("Breezy Weather is not installed", b.installed())
        ins.runOnMainSync { app.prefs[P.onboarded] = true; WeatherFrom.use(app, null) }

        // As a user would. The permission is Breezy Weather's own, so it did not exist yet when Mira was installed.
        open(Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, "weather"))
        assertTrue("no page about the weather", tap(exactly(app.getString(R.string.weather_from)))); assertTrue("not on offer", tap(exactly(app.getString(R.string.from_breezy))))
        val asks = !b.allowed(); assertTrue("nothing is explained", tap(exactly(app.getString(R.string.agree))))
        // Android 8.1 to 10 remember the answer even if Breezy Weather was uninstalled meanwhile.
        if (asks) assertTrue("Android does not ask", answer(By.res(Pattern.compile(".*:id/permission_allow_button"))))
        assertTrue("allowed, but nothing came of it", waitFor(10_000) { b.allowed() && WeatherFrom.ready(app) == WeatherFrom.BREEZY })
        assertEquals("no place yet", Breezy.State.EMPTY, b.look().first)

        // Its first screen offers the place where the phone is.
        open(app.packageManager.getLaunchIntentForPackage(Breezy.APP)!!); tap(exactly("Add current location")); tap(exactly("Save"))
        val ready = waitFor(60_000) { val s = b.look().first; assertTrue("$s", s == Breezy.State.EMPTY || s == Breezy.State.READY); s == Breezy.State.READY }
        if (ready) {
            val x = b.look().second!!; assertTrue("it follows the phone", x.isCurrentPosition); val w = Breezy.read(x, Degrees.CELSIUS)
            assertTrue("$w", w != null && w.now in -70..60); assertTrue("${w!!.days}", w.days.isNotEmpty() && w.days.all { it.low <= it.high && it.low > -80 && it.high < 65 })
            theSameOnItsWidget(listOf(w, Breezy.read(x, Degrees.FAHRENHEIT)!!).map { it.now })
        } else Log.w("MiraTest", "Breezy Weather has not found out where it is, so there was no weather to read: ${sent()}")
        ins.runOnMainSync { WeatherFrom.use(app, null) }; device.pressHome()
    }

    /** What Breezy Weather says itself, for the log. */
    private fun sent() = app.contentResolver.query(Uri.parse("content://${Breezy.AUTHORITY}/${ProviderUri.LOCATIONS_PATH}"), null, null, null, null)!!.use { c ->
        generateSequence { if (c.moveToNext()) c.getString(c.getColumnIndexOrThrow(ProviderLocation.COLUMN_ID)) to c.getString(c.getColumnIndexOrThrow(ProviderLocation.COLUMN_CITY)) else null }.toList()
    }.map { (id, city) -> "$id in '$city': " + app.contentResolver.query(Uri.parse("content://${Breezy.AUTHORITY}/${ProviderUri.WEATHER_PATH}"), null, "${ProviderLocation.COLUMN_ID}=$id", null, null)!!.use { c ->
        if (!c.moveToFirst()) "nothing" else c.getBlob(c.getColumnIndexOrThrow(ProviderLocation.COLUMN_WEATHER))?.let { GZIPInputStream(it.inputStream()).reader().readText().take(400) }
    } }

    /** The other way for Mira to know the temperature, which has to come to the same. */
    private fun theSameOnItsWidget(expected: List<Int>) {
        device.executeShellCommand("appwidget grantbind --package ${app.packageName} --user 0")
        try {
            val i = AppWidgetManager.getInstance(app).installedProviders.first { it.provider.packageName == Breezy.APP && it.configure == null }; val w = app.weatherWidget; var seen: String? = null
            ins.runOnMainSync { WeatherFrom.use(app, WeatherFrom.WIDGET); assertTrue(w.take(i)); w.look(this); w.begin() }
            try { assertTrue("${i.provider} shows nothing that can be read", waitFor(30_000) { ins.runOnMainSync { seen = w.glance(0)?.text }; seen != null }) } finally { ins.runOnMainSync { w.leave(this) } }
            val n = seen!!.filter { it.isDigit() || it == '-' }.toInt(); assertTrue("$seen on ${i.provider}, but $expected", expected.any { n in it - 1..it + 1 })
        } finally { device.executeShellCommand("appwidget revokebind --package ${app.packageName} --user 0") }
    }

    private fun waitFor(ms: Long, good: () -> Boolean): Boolean { val end = System.currentTimeMillis() + ms; while (!good()) { if (System.currentTimeMillis() > end) return false; Thread.sleep(500) }; return true }
}
