package app.miralauncher

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.texts
import app.miralauncher.model.Card
import app.miralauncher.model.P
import app.miralauncher.online.Degrees
import app.miralauncher.online.Net
import app.miralauncher.online.Online
import app.miralauncher.online.Place
import app.miralauncher.online.Weather
import app.miralauncher.settings.SettingsActivity
import app.miralauncher.weather.Breezy
import app.miralauncher.weather.WeatherFrom
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.breezyweather.datasharing.json.BreezyCurrent
import org.breezyweather.datasharing.json.BreezyDaily
import org.breezyweather.datasharing.json.BreezyHalfDay
import org.breezyweather.datasharing.json.BreezyHourly
import org.breezyweather.datasharing.json.BreezyTemperature
import org.breezyweather.datasharing.json.BreezyUnit
import org.breezyweather.datasharing.json.BreezyWeather
import org.breezyweather.datasharing.provider.ProviderLocation
import org.breezyweather.datasharing.provider.ProviderUri
import org.breezyweather.datasharing.provider.ProviderVersion
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.GZIPOutputStream

/** Stands in for Breezy Weather, and answers with the classes and names of its own library. So when those change, this no longer fits. */
class FakeBreezy : ContentProvider() {
    class Spot(val id: String, val city: String, val here: Boolean = false, val lat: Double = 52.5, val zone: String = "Europe/Berlin", val weather: BreezyWeather? = null, val custom: String? = null)

    override fun onCreate() = true
    override fun query(u: Uri, projection: Array<String>?, which: String?, args: Array<String>?, order: String?): Cursor? {
        asked += u.toString().substringAfter("${Breezy.AUTHORITY}/") + which?.let { " $it" }.orEmpty(); failure?.let { throw it }
        return when (u.lastPathSegment) {
            ProviderUri.VERSION_PATH -> MatrixCursor(arrayOf(ProviderVersion.COLUMN_MAJOR, ProviderVersion.COLUMN_MINOR)).apply { addRow(arrayOf(major, ProviderVersion.MINOR)) }
            // As over there: the places come without their weather, and one that has none yet comes with the word "null" if it is asked for that.
            ProviderUri.LOCATIONS_PATH -> rows(spots.take(u.getQueryParameter("limit")?.toInt() ?: Int.MAX_VALUE), false)
            ProviderUri.WEATHER_PATH -> rows(spots.filter { which == "id=${it.id}" }, true)
            else -> null
        }
    }

    private fun rows(all: List<Spot>, weather: Boolean) = MatrixCursor(columns).apply { for (x in all) newRow().run {
        for (c in columns) add(c, when (c) {
            ProviderLocation.COLUMN_ID -> x.id; ProviderLocation.COLUMN_LATITUDE -> x.lat; ProviderLocation.COLUMN_LONGITUDE -> 13.4; ProviderLocation.COLUMN_IS_CURRENT_POSITION -> if (x.here) 1 else 0
            ProviderLocation.COLUMN_TIMEZONE -> x.zone; ProviderLocation.COLUMN_COUNTRY -> "Country"; ProviderLocation.COLUMN_CITY -> x.city; ProviderLocation.COLUMN_CUSTOM_NAME -> x.custom
            ProviderLocation.COLUMN_WEATHER -> if (weather) packed(x.weather) else null; else -> null
        })
    } }

    override fun getType(u: Uri) = null
    override fun insert(u: Uri, v: ContentValues?) = null
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0

    companion object {
        private val app get() = TestPhone.app
        val ALL = ProviderLocation::class.java.declaredFields.filter { it.name.startsWith("COLUMN_") }.map { it.get(null) as String }.toTypedArray()
        var columns = ALL
        var spots = emptyList<Spot>(); var major = ProviderVersion.MAJOR; var failure: RuntimeException? = null
        /** Replaces what the JSON would be. */
        var text: String? = null
        val asked: MutableList<String> = java.util.Collections.synchronizedList(ArrayList())
        fun packed(w: BreezyWeather?) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write((text ?: Json.encodeToString(w)).toByteArray()) } }.toByteArray()

        fun warm(x: Double?, unit: String? = "c") = BreezyTemperature(BreezyUnit(x, unit))
        /** Measured [age] minutes ago, with three days ahead. */
        fun weather(now: Double, code: String? = "rain", age: Long = 5, unit: String = "c", hours: Boolean = true, light: Boolean = true, zone: String = "Europe/Berlin"): BreezyWeather {
            val t = System.currentTimeMillis(); val today = LocalDate.now(ZoneId.of(zone)).minusDays(1)
            return BreezyWeather(t - age * 60_000, current = BreezyCurrent(weatherCode = code, temperature = warm(now, unit)),
                daily = (0L..6L).map { d -> BreezyDaily(today.plusDays(d).atStartOfDay(ZoneId.of(zone)).toInstant().toEpochMilli(), BreezyHalfDay(weatherCode = "snow", temperature = warm(10.0 + d, unit)), BreezyHalfDay(temperature = warm(d.toDouble(), unit))) },
                hourly = if (hours) (-3..5).map { h -> BreezyHourly(t - t % 3_600_000 + h * 3_600_000L, light, weatherCode = "cloudy", temperature = warm(30.0 + h, unit)) } else null)
        }

        fun start(allowed: Boolean = true) {
            columns = ALL; spots = emptyList(); major = ProviderVersion.MAJOR; failure = null; text = null; asked.clear()
            val info = ProviderInfo().apply { authority = Breezy.AUTHORITY; name = FakeBreezy::class.java.name; packageName = Breezy.APP; applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = Breezy.APP }; exported = true }
            install(Breezy.APP to "Breezy Weather"); shadowOf(app.packageManager).addOrUpdateProvider(info)
            Robolectric.buildContentProvider(FakeBreezy::class.java).create(info); if (allowed) shadowOf(app).grantPermissions(Breezy.PERMISSION) else shadowOf(app).denyPermissions(Breezy.PERMISSION)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(qualifiers = "w360dp-h720dp-xhdpi")
class BreezyTest {
    private val app get() = TestPhone.app
    private val p get() = app.prefs
    private val online = ArrayList<String>()
    @Before fun nothingOnline() { online.clear(); Net.fetch = { u, _, _ -> online += u; null } }
    @After fun stayedOffline() = assertEquals("Mira itself asks nobody", emptyList<String>(), online)

    private fun wait(what: () -> Boolean) { repeat(200) { settle(); if (what()) return; Thread.sleep(10) }; fail("nothing came") }
    private fun begin(vararg s: FakeBreezy.Spot, allowed: Boolean = true) { FakeBreezy.start(allowed); FakeBreezy.spots = s.toList(); p[P.weatherFrom] = "BREEZY" }
    private fun <T> asking(f: () -> T): Pair<T, List<String>> { FakeBreezy.asked.clear(); val r = f(); return r to FakeBreezy.asked.map { it.substringBefore("&") } }

    /** The words and numbers that Mira relies on. If a newer library has others, look at what else changed there before changing them here. */
    @Test fun theLibraryIsWhatMiraKnows() {
        assertEquals("a new major version is one that breaks things", 0, ProviderVersion.MAJOR); assertEquals("something was added: worth a look", 2, ProviderVersion.MINOR)
        assertEquals(listOf("version", "locations", "weather"), listOf(ProviderUri.VERSION_PATH, ProviderUri.LOCATIONS_PATH, ProviderUri.WEATHER_PATH))
        assertEquals("major", ProviderVersion.COLUMN_MAJOR)
        assertEquals(setOf("id", "latitude", "longitude", "is_current_position", "timezone", "custom_name", "country", "country_code", "admin1", "admin1_code", "admin2", "admin2_code", "admin3", "admin3_code", "admin4", "admin4_code", "city", "district", "weather"), FakeBreezy.ALL.toSet())
    }

    /** What is in the answer, as text. It has what Mira reads by the same names and in the same places. */
    @Test fun theAnswerIsWhatMiraKnows() {
        fun paths(e: kotlinx.serialization.json.JsonElement, at: String): List<String> = when (e) { is JsonObject -> e.flatMap { (k, v) -> paths(v, "$at.$k") }; is JsonArray -> e.flatMap { paths(it, at) }; is JsonPrimitive -> listOf(at) }
        assertEquals(setOf(".refreshTime", ".current.weatherCode", ".current.temperature.temperature.value", ".current.temperature.temperature.unit", ".daily.date", ".daily.day.weatherCode", ".daily.day.temperature.temperature.value", ".daily.day.temperature.temperature.unit",
            ".daily.night.temperature.temperature.value", ".daily.night.temperature.temperature.unit", ".hourly.date", ".hourly.isDaylight", ".hourly.weatherCode", ".hourly.temperature.temperature.value", ".hourly.temperature.temperature.unit"),
            paths(Json { encodeDefaults = false }.parseToJsonElement(Json.encodeToString(FakeBreezy.weather(1.0, light = false))).jsonObject, "").toSet())
        // One that was written down, with things in it that nobody here knows.
        begin(FakeBreezy.Spot("1&2&x", "Berlin", true)); FakeBreezy.spots = listOf(FakeBreezy.Spot("1&2&x", "Berlin", true, weather = BreezyWeather()))
        FakeBreezy.text = """{"refreshTime":${System.currentTimeMillis()},"new":{"a":1},"current":{"weatherText":"Regen","weatherCode":"thunder","temperature":{"temperature":{"value":21.6,"unit":"c","mood":"fine"}}},"daily":[]}"""
        val (s, x) = app.breezy.look(); assertEquals(Breezy.State.READY, s); val w = Breezy.read(x!!, Degrees.CELSIUS)!!; assertEquals(22, w.now); assertEquals(Weather.Sky.STORM, w.sky)
    }

    @Test fun onlyAsFarDownTheListAsNeeded() {
        val far = arrayOf(FakeBreezy.Spot("1&1&a", "Paris"), FakeBreezy.Spot("2&2&a", "Rome"), FakeBreezy.Spot("3&3&a", "Perth", true, weather = FakeBreezy.weather(20.0)), FakeBreezy.Spot("4&4&a", "Oslo"))
        begin(*far)
        val (first, a) = asking { app.breezy.look() }; assertEquals("Perth", first.second!!.city)
        assertEquals("the whole list, once", listOf("version", "locations", "weather?temperatureUnit=c"), a)
        assertTrue("nothing that is not needed: ${FakeBreezy.asked.last()}", listOf("withMinutely=false", "withAlerts=false", "withNormals=false", " id=3&3&a").all { it in FakeBreezy.asked.last() })
        val (_, b) = asking { app.breezy.look() }; assertEquals("locations?limit=3", b[1]); assertEquals(3, b.size)
        // Its number may be another one the next time.
        FakeBreezy.spots = far.toList().map { if (it.here) FakeBreezy.Spot("9&9&z", "Perth", true, weather = FakeBreezy.weather(21.0)) else it }
        assertEquals(Breezy.State.READY, app.breezy.look().first)
        // The user sorts the list, or removes a place.
        for (order in listOf(listOf(2, 0, 1, 3) to 1, listOf(0, 1, 3, 2) to 4)) {
            val spots = far.toList(); FakeBreezy.spots = order.first.map(spots::get); val (r, c) = asking { app.breezy.look() }
            assertEquals("Perth", r.second!!.city); assertEquals("looks through all of it again", "locations", c[2])
            assertEquals("and then knows", "locations?limit=${order.second}", asking { app.breezy.look() }.second[1])
        }
        assertEquals("only how far down it is", "3", java.io.File(app.noBackupFilesDir, "breezy").readText())
    }

    @Test fun withoutAPlaceThatFollowsThePhoneTheFirstOneCounts() {
        begin(FakeBreezy.Spot("1&1&a", "Paris", weather = FakeBreezy.weather(3.0)), FakeBreezy.Spot("2&2&a", "Rome"))
        assertEquals("Paris", app.breezy.look().second!!.city); assertEquals("locations?limit=1", asking { app.breezy.look() }.second[1])
    }

    @Test fun whyThereIsNothing() {
        fun state() = app.breezy.look().first
        assertEquals("not installed", Breezy.State.MISSING, state())
        begin(); assertEquals("no place", Breezy.State.EMPTY, state())
        FakeBreezy.spots = listOf(FakeBreezy.Spot("1&1&a", "Paris")); assertEquals("no weather for it yet", Breezy.State.EMPTY, state())
        FakeBreezy.spots = listOf(FakeBreezy.Spot("1&1&a", "Paris", weather = BreezyWeather(refreshTime = System.currentTimeMillis()))); assertEquals("weather without a temperature", Breezy.State.EMPTY, state())
        FakeBreezy.spots = listOf(FakeBreezy.Spot("1&1&a", "Paris", weather = FakeBreezy.weather(3.0))); assertEquals(Breezy.State.READY, state())
        FakeBreezy.major = ProviderVersion.MAJOR + 1; FakeBreezy.asked.clear(); assertEquals("a new version", Breezy.State.OTHER, state()); assertEquals("and no more questions", listOf("version"), FakeBreezy.asked.toList()); FakeBreezy.major = ProviderVersion.MAJOR
        FakeBreezy.columns = FakeBreezy.ALL.filter { it != ProviderLocation.COLUMN_CITY }.toTypedArray(); assertEquals("a column is gone", Breezy.State.OTHER, state()); FakeBreezy.columns = FakeBreezy.ALL
        for (wrong in listOf("""{"current":[]}""", "not even that", """{"daily":[{"date":"Monday"}]}""")) { FakeBreezy.text = wrong; assertEquals(wrong, Breezy.State.OTHER, state()) }; FakeBreezy.text = null
        FakeBreezy.failure = SecurityException("no longer allowed"); assertEquals(Breezy.State.EMPTY, state()); FakeBreezy.failure = IllegalStateException("something else"); assertEquals(Breezy.State.OTHER, state())
    }

    @Test fun theWeatherNow() {
        fun read(w: BreezyWeather, unit: Degrees = Degrees.CELSIUS): Weather? { begin(FakeBreezy.Spot("1&1&a", "Paris", true, weather = w)); return app.breezy.look().second?.let { Breezy.read(it, unit) } }
        read(FakeBreezy.weather(-0.4))!!.run { assertEquals(0, now); assertEquals(Weather.Sky.RAIN, sky); assertTrue(day)
            assertEquals("today first, and no more than fit", (0L..3L).map { LocalDate.now(ZoneId.of("Europe/Berlin")).plusDays(it) }, days.map { it.date }); assertEquals(listOf(11, 1), days[0].run { listOf(high, low) }); assertEquals(Weather.Sky.SNOW, days[0].sky) }
        assertFalse(read(FakeBreezy.weather(5.0, light = false))!!.day)
        // What was measured half a day ago says nothing about now, but what was expected for now does.
        read(FakeBreezy.weather(5.0, age = 700))!!.run { assertEquals(30, now); assertEquals(Weather.Sky.CLOUDS, sky) }
        assertEquals(5, read(FakeBreezy.weather(5.0, age = 200, hours = false))!!.now); assertNull(read(FakeBreezy.weather(5.0, age = 700, hours = false)))
        for ((unit, all) in mapOf("c" to 21.0, "f" to 69.8, "k" to 294.15, "dc" to 210.0)) assertEquals(unit, listOf(21, 70, 294), Degrees.entries.map { read(FakeBreezy.weather(all, unit = unit), it)!!.now })
        assertNull("a unit that nobody knows", read(FakeBreezy.weather(21.0, unit = "furlongs")))
        val skies = mapOf("clear" to Weather.Sky.CLEAR, "partly_cloudy" to Weather.Sky.CLOUDS, "cloudy" to Weather.Sky.CLOUDS, "rain" to Weather.Sky.RAIN, "snow" to Weather.Sky.SNOW, "wind" to Weather.Sky.CLOUDS, "fog" to Weather.Sky.FOG, "haze" to Weather.Sky.FOG, "sleet" to Weather.Sky.RAIN,
            "hail" to Weather.Sky.STORM, "thunder" to Weather.Sky.STORM, "thunderstorm" to Weather.Sky.STORM, "frogs" to Weather.Sky.CLOUDS)
        assertEquals(skies, skies.keys.associateWith { Weather.sky(Breezy.code(it)) })
    }

    /** The bar, the card with its days and a card that waits for rain, all without going online. */
    @Test fun itIsShownWhereTheWeatherIs() {
        begin(FakeBreezy.Spot("1&1&a", "Paris", true, weather = FakeBreezy.weather(7.0), custom = "Home")); install("t.a1" to "One")
        p[P.searchBar] = "TOP"; p[P.searchBarButtons] = setOf("WEATHER"); p[P.cardPlaces] = setOf("DRAWER"); p[P.cards] = Card.write(listOf("SNOW", "RAIN").map { Card(title = "In $it", shown = Card.SKY, having = it) })
        launcher { a ->
            wait { "7°" in a.texts() }; a.picture("breezy-bar"); a.openDrawer(); wait { "Home" in a.texts() }; a.picture("breezy-card")
            assertTrue("${a.texts()}", a.texts().containsAll(listOf("Rain", "11° / 1°", "In RAIN"))); assertFalse("In SNOW" in a.texts()); assertFalse("not theirs", app.getString(R.string.weather_source) in a.texts())
            assertEquals("one question for all of them", 1, FakeBreezy.asked.count { it.startsWith("weather") })
        }
    }

    @Test fun nothingIsAskedWithoutPermission() {
        begin(FakeBreezy.Spot("1&1&a", "Paris", true, weather = FakeBreezy.weather(7.0)), allowed = false); p[P.searchBar] = "TOP"; p[P.searchBarButtons] = setOf("WEATHER")
        assertNull(WeatherFrom.ready(app)); launcher { a -> settle(); Thread.sleep(50); settle(); assertFalse("7°" in a.texts()) }; assertEquals(emptyList<String>(), FakeBreezy.asked.toList())
    }

    private fun page(test: (SettingsActivity) -> Unit) { org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        ActivityScenario.launch<SettingsActivity>(Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, "weather")).use { s -> s.onActivity { settle(); test(it) } } }
    private fun dialog() = ShadowDialog.getLatestDialog() as AlertDialog
    private fun choose(a: SettingsActivity, name: Int) { TestPhone.run { a.press(R.string.weather_from) }; val l = dialog().listView; l.performItemClick(null, (0 until l.count).first { l.getItemAtPosition(it) == app.getString(name) }, 0); settle() }

    @Test fun goingOverToIt() {
        FakeBreezy.start(); FakeBreezy.spots = listOf(FakeBreezy.Spot("1&1&a", "Paris", true, weather = FakeBreezy.weather(7.0))); p[P.weatherPlace] = Place("Berlin", 52.5, 13.4).write(); Online.WEATHER.allow(app, true)
        page { a ->
            choose(a, R.string.from_breezy); assertEquals("only told so far", WeatherFrom.ONLINE, WeatherFrom.chosen(app)); assertEquals(emptyList<String>(), FakeBreezy.asked.toList())
            assertTrue(app.getString(R.string.breezy_tells) in dialog().window!!.decorView.let { d -> TestPhone.run { d.all() } }.filterIsInstance<TextView>().map { "${it.text}" })
            dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); wait { a.texts().any { "Paris · 7° · Rain" in it } }; a.picture("weather-page-breezy")
            assertFalse("Open-Meteo is no longer needed", Online.WEATHER.allowed(app)); assertEquals("", p[P.weatherPlace])
            assertTrue("it says so", a.texts().any { "experimental" in it })
            choose(a, R.string.off); assertNull(WeatherFrom.chosen(app)); assertFalse(java.io.File(app.noBackupFilesDir, "breezy").exists())
        }
    }

    @Test fun whoeverDoesNotHaveItIsToldWhatItNeeds() = page { a ->
        choose(a, R.string.from_breezy); assertNull(WeatherFrom.chosen(app)); dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); settle()
        assertEquals("market://details?id=org.breezyweather", shadowOf(a).nextStartedActivity.dataString)
    }
}
