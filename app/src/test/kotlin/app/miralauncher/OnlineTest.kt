package app.miralauncher

import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.texts
import app.miralauncher.model.Card
import app.miralauncher.model.P
import app.miralauncher.online.*
import app.miralauncher.settings.SettingsActivity
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** The cards that go online, with a stand-in for the internet. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class OnlineTest {
    private val app get() = TestPhone.app
    private val p get() = app.prefs
    private val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val real = Net.fetch
    private var down = false
    private val berlin = Place("Berlin, Germany", 52.52437, 13.41053)

    @Before fun standIn() {
        Net.fetch = { url, app, _ -> asked += url; assertTrue(app, Regex("MiraLauncher/\\S+ \\(\\+https://miralauncher\\.app\\)").matches(app)); if (down) throw java.io.IOException("down"); answer(url) }
        Online.entries.forEach { it.allow(app, false) }
    }
    @After fun back() { Net.fetch = real; Online.entries.forEach { it.allow(app, false) } }

    private fun answer(url: String): ByteArray = when {
        "geocoding" in url -> """{"results":[{"name":"Berlin","latitude":52.52437,"longitude":13.41053,"country":"Germany","admin1":"Berlin"}]}"""
        "forecast" in url -> { val d = java.time.LocalDate.now(); """{"current":{"temperature_2m":-0.4,"weather_code":71,"is_day":1},"daily":{"time":["$d","${d.plusDays(1)}","${d.plusDays(2)}","${d.plusDays(3)}"],"weather_code":[71,3,0,95],"temperature_2m_max":[1.4,3.6,5.5,7],"temperature_2m_min":[-3.2,-1,0.4,2]}}""" }
        else -> return java.io.ByteArrayOutputStream().also { o -> android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(if (url.hashCode() % 2 == 0) 0xFF9BC49B.toInt() else 0xFFB9D3E8.toInt()) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) }.toByteArray()
    }.toByteArray()

    private fun wait(until: () -> Boolean) { repeat(100) { settle(); if (until()) return; Thread.sleep(20) }; fail("waited in vain, asked for $asked") }

    @Test fun nothingWithoutAYes() {
        install("t.a1" to "One"); p[P.cardPlaces] = setOf("DRAWER"); p[P.weatherPlace] = berlin.write(); p[P.mapPlace] = berlin.write()
        // As after a backup from another phone: the places are there, but nobody has agreed here.
        launcher { a -> a.openDrawer(); settle(); Thread.sleep(50); settle(); assertFalse("Berlin" in a.texts()) }
        var r: ByteArray? = ByteArray(0); Net.get(app, Online.WEATHER, Weather.url(berlin, false)) { r = it }; assertNull(r)
        Online.WEATHER.allow(app, true); r = ByteArray(0); Net.get(app, Online.WEATHER, "https://example.com/") { r = it }; assertNull("another server", r)
        r = ByteArray(0); Net.get(app, Online.WEATHER, "http://api.open-meteo.com/v1/forecast") { r = it }; assertNull("not encrypted", r)
        assertEquals(emptyList<String>(), asked)
    }

    @Test fun theWeatherShows() {
        install("t.a1" to "One"); p[P.cardPlaces] = setOf("DRAWER"); p[P.weatherPlace] = berlin.write(); Online.WEATHER.allow(app, true)
        launcher { a ->
            settle(); assertEquals("nobody looks yet", emptyList<String>(), asked)
            a.openDrawer(); wait { "0\u00b0" in a.texts() }; a.picture("card-weather")
            assertTrue("${a.texts()}", a.texts().containsAll(listOf("Berlin", "Snow", "1\u00b0 / -3\u00b0", "Weather data by Open-Meteo.com")))
            assertTrue("no more exact than needed", "latitude=52.52&longitude=13.41&" in asked.single())
            a.closeDrawer(); settle(); a.openDrawer(); settle(); Thread.sleep(50); settle(); assertEquals("fresh enough", 1, asked.size)
        }
        Online.WEATHER.allow(app, false); assertFalse("nothing is left behind", java.io.File(app.cacheDir, "online/WEATHER").exists())
    }

    @Test fun theSearchBarShowsTheWeather() {
        p[P.searchBar] = "TOP"; p[P.searchBarButtons] = setOf("WEATHER"); p[P.weatherPlace] = berlin.write()
        launcher { a -> settle(); assertFalse("nobody has agreed", "0\u00b0" in a.texts()) }; assertEquals(emptyList<String>(), asked)
        Online.WEATHER.allow(app, true); launcher { a -> wait { "0\u00b0" in a.texts() }; a.picture("bar-weather"); assertEquals(1, asked.size) }
    }

    @Test fun aCardWaitsForItsWeather() {
        install("t.a1" to "One"); p[P.cardPlaces] = setOf("DRAWER"); p[P.weatherPlace] = berlin.write(); Online.WEATHER.allow(app, true)
        p[P.cards] = Card.write(listOf("SNOW", "RAIN").map { Card(title = "In $it", shown = Card.SKY, having = it) })
        launcher { a -> a.openDrawer(); wait { "In SNOW" in a.texts() }; assertFalse("In RAIN" in a.texts()) }
    }

    private fun engines(url: String): ByteArray? = when {
        "/ac/" in url -> """["nem",["nemo","Nemo","nem","nemesis","nemotron","nemea","nematode"],[],{"x":[1]}]""".toByteArray()
        url == "https://wiki.example/" -> throw Net.Moved("https://www.wiki.example/home")
        url == "https://www.wiki.example/home" -> """<html><link rel="stylesheet" href="a.css"><LINK rel='icon' type="image/svg+xml" href="/x.svg"><link rel=icon sizes="32x32" href=/small.png><link href="https://other.example/big.png" sizes="192x192" rel="icon"><link rel="apple-touch-icon" href="/i/touch.png?a=1&amp;b=2">""".toByteArray()
        "wiki.example" in url -> answer("tile")
        else -> throw java.io.IOException("not there")
    }

    @Test fun suggestionsOnlyWithAYesForThatEngine() {
        install("t.a1" to "One"); val inner = Net.fetch; Net.fetch = { u, a, s -> if ("/ac/" in u) { asked += u; engines(u) } else inner(u, a, s) }
        launcher { a ->
            val field by lazy { a.window.decorView.let { v -> TestPhone.run { v.all() } }.filterIsInstance<android.widget.EditText>().first { it.isShown } }
            a.openSearch("nem"); settle(); Thread.sleep(50); settle(); assertEquals("nobody agreed", emptyList<String>(), asked)
            Online.SUGGEST.allow(app, true, "www.google.com"); field.setText("nemo"); settle(); Thread.sleep(50); settle(); assertEquals("that was for another engine", emptyList<String>(), asked)
            Online.SUGGEST.allow(app, true, "duckduckgo.com"); field.setText("nem"); wait { "nemesis" in a.texts() }; a.picture("search-suggest")
            assertEquals(listOf("https://duckduckgo.com/ac/?q=nem&type=list"), asked); assertTrue("four, and none twice", a.texts().containsAll(listOf("nemo", "nemesis", "nemotron", "nemea")) && "nematode" !in a.texts() && "Nemo" !in a.texts())
            for (x in listOf("n", "+49 30 123456", "1Z999AA10123456784", "me@example.com", "12+3")) { field.setText(x); settle(); Thread.sleep(30); settle() }
            assertEquals("none of that is sent", 1, asked.size)
            field.setText("nem"); wait { "nemesis" in a.texts() }; TestPhone.run { a.press("nemesis") }
            assertEquals("https://duckduckgo.com/?q=nemesis", generateSequence { org.robolectric.Shadows.shadowOf(a).nextStartedActivity }.last().dataString)
        }
        Online.SUGGEST.allow(app, false); assertFalse(Online.SUGGEST.allowed(app, "duckduckgo.com"))
        assertEquals(emptyList<String>(), Suggest.read("<html>", "x")); assertEquals(emptyList<String>(), Suggest.read("[\"x\"]", "x"))
    }

    @Test fun aSiteGivesItsIconAndNoOtherIsAsked() {
        Net.fetch = { u, _, _ -> asked += u; engines(u) }
        var icon: ByteArray? = null; SiteIcon.get(app, "wiki.example") { icon = it }; wait { icon != null }
        assertNotNull(android.graphics.BitmapFactory.decodeByteArray(icon, 0, icon!!.size)); assertTrue("$asked", asked.none { "other.example" in it || it.endsWith("svg") })
        assertEquals("the largest it has", "https://wiki.example/i/touch.png?a=1&b=2", asked.last())
        var done = false; SiteIcon.get(app, "nothing.example") { done = true; icon = it }; wait { done }; assertNull(icon)
    }

    @Test fun everybodyWhoWaitsIsTold() {
        val url = Weather.url(berlin, false); Online.WEATHER.allow(app, true); var bar = 0; var card = 0
        assertNull(Net.kept(app, Online.WEATHER, url, 1000, true) { bar++ }); assertNull(Net.kept(app, Online.WEATHER, url, 1000, true) { card++ })
        wait { bar == 1 && card == 1 }; assertEquals("fetched once", 1, asked.size)
        // Too old to be shown, and the server says that nothing has changed: then it is current again.
        val f = java.io.File(app.cacheDir, "online/WEATHER").listFiles()!!.single(); f.setLastModified(System.currentTimeMillis() - 9000)
        Net.fetch = { _, _, _ -> null }
        fun get() = Net.kept(app, Online.WEATHER, url, 1000, true, 5000) { bar++ }
        assertNull(get()); wait { bar == 2 }; assertNotNull(get())
    }

    @Test fun oldWeatherIsNotShownAsNew() {
        val url = Weather.url(berlin, false); Online.WEATHER.allow(app, true); var n = 0; fun get() = Net.kept(app, Online.WEATHER, url, 1000, true, 5000) { n++ }
        assertNull(get()); wait { n == 1 }; assertNotNull(get()); val f = java.io.File(app.cacheDir, "online/WEATHER").listFiles()!!.single()
        down = true; f.setLastModified(System.currentTimeMillis() - 3000); assertNotNull("a little old is better than nothing", get()); wait { asked.size == 2 }
        f.setLastModified(System.currentTimeMillis() - 9000); assertNull(get()); settle(); assertEquals("does not keep asking after a failure", 2, asked.size)
    }

    @Test fun theMapShows() {
        install("t.a1" to "One"); p[P.cardPlaces] = setOf("DRAWER"); p[P.mapPlace] = berlin.write(); Online.MAP.allow(app, true)
        launcher { a ->
            a.openDrawer(); wait { a.picture("card-map"); asked.isNotEmpty() && java.io.File(app.cacheDir, "online/MAP").listFiles().orEmpty().size == asked.size }; a.picture("card-map")
            assertTrue("\u00a9\ufe0e OpenStreetMap contributors" in a.texts()); assertTrue("$asked", asked.size <= 6 && asked.toSet().size == asked.size); assertTrue("$asked", asked.all { it.startsWith("https://tile.openstreetmap.org/14/") })
        }
    }

    /** The number for Berlin was worked out apart from Mira's code, with the formula in OpenStreetMap's wiki. */
    @Test fun tiles() {
        assertEquals(listOf("https://tile.openstreetmap.org/14/8802/5372.png"), Tiles.around(berlin, 1, 1).map { it.first })
        assertEquals(4, Tiles.around(Place("", 0.0, 0.0), 200, 100).size); assertTrue(Tiles.around(Place("", 0.0, 180.0), 200, 100).any { "/14/0/" in it.first })
        assertNull(Place.read("")); assertNull(Place.read("1,2")); assertNull(Place.read("99,0,Nowhere")); assertEquals("a, b", Place.read(Place("a, b", -1.5, 2.25).write())!!.name)
        assertNull(Weather.parse("<html>".toByteArray())); assertNull(Places("<html>")); assertEquals(emptyList<Place>(), Places("{}"))
    }
    private fun Places(s: String) = Place.parse(s.toByteArray())

    @Test fun settingsAskFirst() {
        fun PreferenceGroup.all(): List<Preference> = (0 until preferenceCount).flatMap { i -> getPreference(i).let { listOf(it) + ((it as? PreferenceGroup)?.all() ?: emptyList()) } }
        ActivityScenario.launch<SettingsActivity>(android.content.Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, "cards")).use { s ->
            s.onActivity { a ->
                fun line(n: String) = a.supportFragmentManager.fragments.filterIsInstance<androidx.preference.PreferenceFragmentCompat>().last().preferenceScreen.all().first { it.title == n }
                fun dialog() = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
                settle(); assertEquals("Off", line("Weather").summary); line("Weather").onPreferenceClickListener!!.onPreferenceClick(line("Weather")); settle()
                assertTrue("Open-Meteo" in dialog().findViewById<android.widget.TextView>(android.R.id.message)!!.text); dialog().window!!.decorView.picture("online-ask")
                dialog().getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick(); settle(); assertFalse(Online.WEATHER.allowed(app)); assertEquals("Off", line("Weather").summary)
                line("Weather").onPreferenceClickListener!!.onPreferenceClick(line("Weather")); settle(); dialog().getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick(); settle()
                assertTrue(Online.WEATHER.allowed(app)); assertFalse("one yes is not two", Online.MAP.allowed(app)); assertEquals("not until Search is pressed", emptyList<String>(), asked)
                fun field(v: android.view.View): android.widget.EditText? = v as? android.widget.EditText ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { field(g.getChildAt(it)) } }
                val ask = dialog(); field(ask.window!!.decorView)!!.setText("Berlin"); ask.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick(); wait { dialog() !== ask }
                assertEquals("Berlin, Germany", dialog().listView.adapter.getItem(0)); dialog().listView.let { it.performItemClick(null, 0, 0) }; settle()
                assertEquals("Berlin, Germany", line("Weather").summary); assertEquals(1, asked.size); assertTrue(asked[0].startsWith("https://geocoding-api.open-meteo.com/"))
            }
        }
    }

    /** Where the user lives is nobody's business but theirs. */
    @Test fun reportsKeepThePlaceToThemselves() {
        p[P.weatherPlace] = berlin.write(); p[P.mapPlace] = berlin.write(); val r = Report.write(app)
        assertFalse("Berlin" in r); assertFalse("52.5" in r)
    }
}
