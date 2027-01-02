package app.miralauncher

import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.test.core.app.ActivityScenario
import app.miralauncher.icons.IconShapes
import app.miralauncher.ui.MapPicture
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.icons.Face
import app.miralauncher.icons.FaceKind
import app.miralauncher.icons.Moving
import app.miralauncher.icons.WeatherIcons
import app.miralauncher.icons.WeatherPack
import app.miralauncher.model.AppOverride
import app.miralauncher.model.Card
import app.miralauncher.model.Engines
import app.miralauncher.model.Item
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.model.Shapes
import app.miralauncher.online.*
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.SettingsScreen
import app.miralauncher.ui.SkySign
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
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class OnlineTest {
    private val app get() = TestPhone.app
    private val p get() = app.prefs
    private val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val real = Net.fetch
    private var down = false
    private val berlin = Place("Berlin, Germany", 52.52437, 13.41053)

    @Before fun standIn() {
        Net.fetch = { url, by, _ -> asked += url; assertEquals(url, Net.sender(java.net.URL(url).host), by); if (down) throw java.io.IOException("down"); answer(url) }
        Online.entries.forEach { it.allow(app, false) }
    }
    @After fun back() { Net.fetch = real; Online.entries.forEach { it.allow(app, false) } }

    private fun answer(url: String): ByteArray = when {
        "geocoding" in url -> """{"results":[{"name":"Berlin","latitude":52.52437,"longitude":13.41053,"country":"Germany","admin1":"Berlin"}]}"""
        "forecast" in url -> { val d = java.time.LocalDate.now(); """{"current":{"temperature_2m":-0.4,"weather_code":71,"is_day":1},"daily":{"time":["$d","${d.plusDays(1)}","${d.plusDays(2)}","${d.plusDays(3)}"],"weather_code":[71,3,0,95],"temperature_2m_max":[1.4,3.6,5.5,7],"temperature_2m_min":[-3.2,-1,0.4,2]}}""" }
        else -> return java.io.ByteArrayOutputStream().also { o -> android.graphics.Bitmap.createBitmap(256, 256, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(if (url.hashCode() % 2 == 0) 0xFF9BC49B.toInt() else 0xFFB9D3E8.toInt()) }.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) }.toByteArray()
    }.toByteArray()

    private fun wait(until: () -> Boolean) { repeat(100) { settle(); if (until()) return; Thread.sleep(20) }; fail("waited in vain, asked for $asked") }

    /** The map and Wikipedia want to know which app it is. Nobody else is told, and nobody learns the version. */
    @Test fun onlyThoseWhoDemandItLearnThatItIsMira() {
        val named = "MiraLauncher (+https://miralauncher.app)"; val plain = "Mozilla/5.0 (Android)"
        for (h in Online.MAP.hosts + Online.WEATHER.hosts + "en.wikipedia.org" + "de.wikipedia.org") assertEquals(h, named, Net.sender(h))
        for (h in Online.SUGGEST.hosts - "en.wikipedia.org" + "kagi.example" + "notwikipedia.org" + "wikipedia.org.example") assertEquals(h, plain, Net.sender(h))
        val by = java.util.Collections.synchronizedList(mutableListOf<String>()); Net.fetch = { u, x, _ -> by += x; engines(u) }
        Online.SUGGEST.allow(app, true, "duckduckgo.com"); var r: List<String>? = null; Suggest.ask(app, Suggest.ADDRESSES.getValue("DUCKDUCKGO"), "nem") { r = it }; wait { r != null }
        var icon: ByteArray? = null; SiteIcon.get("wiki.example") { icon = it }; wait { icon != null }
        assertTrue("$by", by.size > 2 && by.all { it == plain })
    }

    @Test fun nothingWithoutAYes() {
        install("t.a1" to "One"); p[P.cardPlaces] = setOf("DRAWER"); p[P.weatherPlace] = berlin.write(); p[P.mapPlace] = berlin.write()
        // As after a backup from another phone: the places are there, but nobody has agreed here.
        launcher { a -> a.openDrawer(); settle(); Thread.sleep(50); settle(); assertFalse("Berlin" in a.texts()) }
        var r: ByteArray? = ByteArray(0); Net.get(app, Online.WEATHER, Weather.url(berlin, false)) { r = it }; assertNull(r)
        Online.WEATHER.allow(app, true); r = ByteArray(0); Net.get(app, Online.WEATHER, "https://example.com/") { r = it }; assertNull("another server", r)
        for (wrong in listOf("", "https", "htt ps://a.b", "https://a.b:port/")) { r = ByteArray(0); Net.get(app, Online.SUGGEST, wrong) { r = it }; assertNull(wrong, r) }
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

    /** One line in the settings that opens a list. Open-Meteo knows two of the three; the third is worked out here. */
    @Test fun theTemperatureHasAUnit() {
        install("t.a1" to "One"); p[P.cardPlaces] = setOf("DRAWER"); p[P.weatherPlace] = berlin.write(); p[P.searchBar] = "TOP"; p[P.searchBarButtons] = setOf("WEATHER"); Online.WEATHER.allow(app, true)
        val names = listOf(R.string.celsius, R.string.fahrenheit, R.string.kelvin).map(app::getString)
        fun choose(name: String?): String { var now = ""
            androidx.test.core.app.ActivityScenario.launch<SettingsScreen>(android.content.Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "weather")).use { s -> s.onActivity { a ->
                settle(); val f = a.supportFragmentManager.fragments.last() as androidx.preference.PreferenceFragmentCompat; val x = f.findPreference<androidx.preference.ListPreference>(P.weatherUnit.key)!!
                assertEquals(app.getString(R.string.temperature_unit), x.title); assertEquals(names, x.entries.map { it.toString() })
                if (name != null) { f.scrollToPreference(x); settle(); a.picture("cards-unit"); x.performClick(); settle(); val d = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog; d.window!!.decorView.picture("weather-unit")
                    d.listView.performItemClick(null, names.indexOf(name), 0); settle() }
                now = x.summary.toString() } }
            return now
        }
        fun shown(now: String, range: String) = launcher { a -> wait { now in a.texts() }; a.openDrawer(); wait { range in a.texts() }; assertTrue("${a.texts()}", now in a.texts()); a.picture("card-weather-" + p[P.weatherUnit].lowercase()) }
        assertEquals("Celsius unless you say otherwise", names[0], choose(null)); shown("0\u00b0", "1\u00b0 / -3\u00b0"); assertFalse("fahrenheit" in asked.single())
        assertEquals(names[2], choose(names[2])); shown("273 K", "275 / 270 K"); assertEquals("nothing new has to be fetched for it", 1, asked.size)
        assertEquals(names[1], choose(names[1])); shown("0\u00b0", "1\u00b0 / -3\u00b0"); assertTrue(asked.last().endsWith("&temperature_unit=fahrenheit"))
    }

    /** It used to be a switch for Fahrenheit, on the phone as well as in backups. */
    @Test fun whoeverHadFahrenheitKeepsIt() {
        fun now() = Prefs(app).let { x -> assertFalse(x.sp.contains("weather_fahrenheit")); x[P.weatherUnit] }
        p.sp.edit().putBoolean("weather_fahrenheit", true).commit(); assertEquals("FAHRENHEIT", now()); assertEquals("FAHRENHEIT", now())
        p.sp.edit().clear().putBoolean("weather_fahrenheit", false).commit(); assertEquals("CELSIUS", now())
        p[P.weatherUnit] = "KELVIN"; p.putAll(mapOf("weather_fahrenheit" to true), clearFirst = false); assertEquals("a backup with it", "FAHRENHEIT", now())
        p.putAll(mapOf("weather_fahrenheit" to false), clearFirst = true); assertEquals("CELSIUS", now()); p.putAll(mapOf("weather_fahrenheit" to true, "weather_unit" to "KELVIN"), clearFirst = true); assertEquals("KELVIN", now())
        p[P.weatherUnit] = "RANKINE"; assertEquals("something from later on", Degrees.CELSIUS, Degrees.of(p))
    }

    private fun look(b: android.graphics.Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.toList()

    @Test fun anIconShowsTheWeather() {
        install("t.a1" to "One", "t.b1" to "Two"); val a = app.apps.all.first { it.label == "One" }; val b = app.apps.all.first { it.label == "Two" }
        for ((e, ground) in listOf(a to "sky", b to "light")) {
            app.store.setOverride(AppOverride(e.key, null, WeatherIcons.of(app, ground, null)!!.bytes())); app.store.save(Item(title = e.label, target = e.target, x = if (e === a) 0f else 1f))
        }
        app.icons.forgetAll(); p[P.weatherPlace] = berlin.write()
        launcher { l -> settle(); Thread.sleep(50); settle(); l.picture("icon-weather-unknown") }; assertEquals("nobody has agreed", emptyList<String>(), asked)
        val before = look(app.icons.of(a)); Online.WEATHER.allow(app, true)
        launcher { l -> wait { look(app.icons.of(a)) != before }; l.picture("icon-weather"); assertEquals("once for both", 1, asked.size); val snow = look(app.icons.of(a))
            app.icons.tick(java.time.LocalDateTime.now().plusMinutes(1)); repeat(10) { Thread.sleep(10); settle() }; assertEquals("the same weather", snow, look(app.icons.of(a))); assertEquals(1, asked.size)
        }
        // Without the yes it no longer claims to know.
        Online.WEATHER.allow(app, false); launcher { wait { look(app.icons.of(a)) == before } }
    }

    /** Off and on again, while the first answer is still on its way: that is no reason not to ask. */
    @Test fun whatWasForgottenIsAskedForAgain() {
        p[P.weatherPlace] = berlin.write(); Online.WEATHER.allow(app, true); val hold = java.util.concurrent.CountDownLatch(1); val begun = java.util.concurrent.CountDownLatch(1)
        Net.fetch = { _, _, _ -> begun.countDown(); hold.await(20, java.util.concurrent.TimeUnit.SECONDS); null }
        try {
            Weather.at(app, true) { }; assertTrue(begun.await(5, java.util.concurrent.TimeUnit.SECONDS))
            weather(17, 0, true)
        } finally { hold.countDown() }
    }

    private fun weather(now: Int, code: Int, day: Boolean) {
        Net.fetch = { _, _, _ -> """{"current":{"temperature_2m":$now,"weather_code":$code,"is_day":${if (day) 1 else 0}},"daily":{"time":["${java.time.LocalDate.now()}"],"weather_code":[$code],"temperature_2m_max":[$now],"temperature_2m_min":[$now]}}""".toByteArray() }
        Net.forget(app, Online.WEATHER); wait { Weather.at(app, true) { }?.now == now }
    }
    private fun sheet(name: String, across: Int, all: List<android.graphics.Bitmap>) {
        val s = all[0].width; val b = android.graphics.Bitmap.createBitmap(s * across, s * ((all.size + across - 1) / across), android.graphics.Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(b)
        c.drawColor(0xFF6A7488.toInt()); all.forEachIndexed { i, x -> c.drawBitmap(x, i % across * s.toFloat(), i / across * s.toFloat(), null) }
        System.getenv("PICTURES")?.let { f -> java.io.File(f, "$name.png").outputStream().use { o -> b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) } }
    }

    @Test fun iconsInAnyWeather() {
        p[P.weatherPlace] = berlin.write(); Online.WEATHER.allow(app, true); val seen = HashSet<Any>(); val all = WeatherIcons.OWN.flatMap { listOf(it to true, it to false) }.associateWith { ArrayList<android.graphics.Bitmap>() }
        for (day in listOf(true, false)) for (code in listOf(0, 2, 3, 45, 61, 75, 95)) {
            weather(7, code, day)
            for (g in WeatherIcons.OWN) { val m = WeatherIcons.of(app, g, null)!!; val b = app.icons.unstyled(m.bytes(), "CIRCLE")!!; all.getValue(g to day) += b; assertTrue("$code $day $g", seen.add(look(b))) }
        }
        sheet("weather-icons", 7, all.values.flatten())
    }

    /** Whatever the shape cuts off, it must not be a part of the number. */
    @Test fun theWidestNumberFitsInEveryShape() {
        p[P.weatherPlace] = berlin.write(); Online.WEATHER.allow(app, true); val all = ArrayList<android.graphics.Bitmap>()
        for ((now, unit) in listOf(-888 to "CELSIUS", 888 to "CELSIUS", -88 to "CELSIUS", 0 to "CELSIUS", 50 to "KELVIN")) { p[P.weatherUnit] = "CELSIUS"; weather(now, 61, true); p[P.weatherUnit] = unit; val m = WeatherIcons.of(app, "dark", null)!!
            // Bright spots below the sign are the number.
            fun ink(b: android.graphics.Bitmap) = look(b).let { l -> (b.width * b.height * 6 / 10 until l.size).filterTo(HashSet()) { android.graphics.Color.red(l[it]) > 200 && android.graphics.Color.alpha(l[it]) > 200 } }
            val whole = ink(app.icons.unstyled(m.bytes(), "SQUARE")!!); assertTrue("$now", whole.size > 40)
            for (shape in Shapes.names - setOf("CUSTOM", "PACK")) { val b = app.icons.unstyled(m.bytes(), shape)!!; if (now == -888 || now == 50) all += b; 
                // In a thin one, such as a star, all of it is smaller.
                val room = IconShapes.room(shape); if (room == 1f) { assertEquals("$now in $shape", 0, (whole - ink(b)).size); continue }
                val small = app.icons.unstyled(m.bytes(), "SQUARE")!!.let { o -> android.graphics.Bitmap.createBitmap(o.width, o.height, android.graphics.Bitmap.Config.ARGB_8888).also { android.graphics.Canvas(it).apply { scale(room, room, o.width / 2f, o.height / 2f); drawBitmap(o, 0f, 0f, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) } } }
                val seen = look(b); val cut = ink(small).filter { i -> listOf(0, 1, -1, b.width, -b.width).none { j -> android.graphics.Color.red(seen[i + j]) > 150 && android.graphics.Color.alpha(seen[i + j]) > 200 } }
                assertEquals("$now in $shape", 0, cut.size) }
        }
        sheet("weather-wide", 8, all)
        p[P.weatherUnit] = "CELSIUS"
        // In the search bar and on the card as well, however large the text.
        install("t.a1" to "One"); p[P.searchBar] = "TOP"; p[P.searchBarButtons] = setOf("WEATHER", "DATE", "VOICE", "ASSISTANT", "STORE", "DRAWER"); p[P.cardPlaces] = setOf("DRAWER"); weather(-888, 61, false)
        for (upright in listOf(true, false)) launcher { a ->
            if (!upright) a.openDrawer(); wait { "-888\u00b0" in a.texts() }; a.picture(if (upright) "wide-bar" else "wide-card")
            for (v in a.window.decorView.all().filterIsInstance<android.widget.TextView>().filter { "-888" in it.text && it.isShown }) { assertEquals(v.text.toString(), 0, v.layout.getEllipsisCount(0)); assertEquals("${v.text}", 1, v.lineCount); assertTrue("${v.text} is ${v.width} wide", v.layout.getLineWidth(0) <= v.width - v.paddingLeft - v.paddingRight + 1) }
        }
    }

    @Test fun theMoonIsAsItReallyIs() {
        p[P.weatherPlace] = berlin.write(); Online.WEATHER.allow(app, true); weather(7, 0, false)
        sheet("moons", 9, listOf("sky", "light").flatMap { g -> (0..32 step 4).map { d -> app.icons.of(WeatherIcons.of(app, g, null)!!.draw(java.time.LocalDateTime.of(2026, 12, 9, 22, 0).plusDays(d.toLong()))) } })
        fun at(y: Int, m: Int, d: Int, h: Int, min: Int) = SkySign.phase(java.time.LocalDateTime.of(y, m, d, h, min).atZone(java.time.ZoneId.of("UTC")).withZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDateTime())
        // Eclipses only happen at new moon, those of the sun, and at full moon. The others were in the almanac. All in UTC, and one hour is a 709th of the round.
        for ((what, real, seen) in listOf(Triple("sun, August 1999", 0f, at(1999, 8, 11, 11, 9)), Triple("sun, April 2024", 0f, at(2024, 4, 8, 18, 21)), Triple("sun, August 2026", 0f, at(2026, 8, 12, 17, 37)), Triple("sun, August 2027", 0f, at(2027, 8, 2, 10, 5)),
            Triple("moon, September 2024", .5f, at(2024, 9, 18, 2, 34)), Triple("moon, March 2025", .5f, at(2025, 3, 14, 6, 55)), Triple("moon, September 2025", .5f, at(2025, 9, 7, 18, 9)), Triple("moon, March 2026", .5f, at(2026, 3, 3, 11, 38)),
            Triple("new moon", 0f, at(2024, 1, 11, 11, 57)), Triple("half moon", .25f, at(2024, 1, 18, 3, 52)), Triple("full moon", .5f, at(2024, 1, 25, 17, 54)))) assertEquals(what, real, seen.let { if (it > .9f) it - 1 else it }, 1 / 709f)
        for (d in 0..400) { val t = java.time.LocalDateTime.of(2026, 1, 1, 0, 0).plusDays(d.toLong()); val step = (SkySign.phase(t.plusDays(1)) - SkySign.phase(t) + 1) % 1; assertTrue("$t: $step", step in .029f.. .043f) }
        p[P.weatherPlace] = berlin.write(); assertFalse(SkySign.south(app)); p[P.weatherPlace] = Place("Sydney", -33.87, 151.21).write(); assertTrue(SkySign.south(app))
        fun moon() = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888).also { SkySign(app, 0, false, -1).run { setBounds(0, 0, 96, 96); draw(android.graphics.Canvas(it)) } }
        val south = moon(); p[P.weatherPlace] = berlin.write(); val north = moon()
        if (SkySign.phase(java.time.LocalDateTime.now()) !in .47f.. .53f) assertNotEquals("the other way round", look(south), look(north))
    }

    @Test fun choosingAWeatherIconAsksFirst() {
        val pick = android.content.Intent(app, PickerActivity::class.java).putExtra(PickerActivity.EXTRA_MODE, PickerActivity.ICON)
        androidx.test.core.app.ActivityScenario.launchActivityForResult<PickerActivity>(pick).use { s ->
            s.onActivity { x ->
                fun tap(t: Int) { settle(); x.window.decorView.all().filterIsInstance<android.widget.ListView>().first().let { l -> val i = (0 until l.count).first { l.getItemAtPosition(it) == x.getString(t) }; l.setSelection(i); settle(); l.performItemClick(null, i, i.toLong()) }; settle() }
                fun dialog() = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
                fun ok() { dialog().getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick(); settle() }
                tap(R.string.moving_icons); repeat(10) { Thread.sleep(10); settle() }; x.picture("moving-choices-weather"); tap(R.string.weather); repeat(40) { Thread.sleep(20); settle() }; x.picture("moving-weather"); x.findViewById<android.view.View>(R.id.face_use).performClick(); settle()
                assertEquals(listOf(R.string.from_online, R.string.from_breezy).map(app::getString), (0 until dialog().listView.count).map { dialog().listView.getItemAtPosition(it) }); dialog().listView.performItemClick(null, 0, 0); settle()
                assertFalse("only a question so far", Online.WEATHER.allowed(app)); assertEquals(emptyList<String>(), asked)
                ok(); assertTrue(Online.WEATHER.allowed(app)); assertEquals("nothing before a place is given", emptyList<String>(), asked)
                dialog().findViewById<android.widget.EditText>(R.id.place_name)!!.setText("Berlin"); val before = dialog(); ok(); wait { dialog() !== before }
                dialog().listView.let { it.performItemClick(null, 0, 0) }; settle()
            }
            assertEquals(Face.ready(FaceKind.WEATHER)[0].toString(), Moving.read(app, s.result.resultData.getByteArrayExtra(PickerActivity.RESULT_ICON)!!)!!.name)
        }
        assertEquals(52.52, Place.read(p[P.weatherPlace])!!.lat, .01)
    }

    @Test fun packsForWeatherApps() {
        val pic = app.resources; val words = WeatherPack(app.packageName, pic, true, mapOf("weather_cloudy_night" to "ic_cloud", "weather_rain_day" to "ic_rain"))
        assertNotNull(words.sign(3, false)); assertNull("only by night", words.sign(3, true)); assertNotNull("no picture of sleet, so rain", words.sign(66, true)); assertNotNull(words.sign(2, false)); assertNull(words.sign(0, true))
        val numbers = WeatherPack(app.packageName, pic, false, mapOf("weather_33" to "ic_sun", "weather_na" to "ic_cloud"))
        assertNotNull(numbers.sign(0, false)); assertNotNull("not available", numbers.sign(45, true)); assertNull(WeatherPack(app.packageName, pic, false).sign(0, true))
        assertNull("a pack that is gone", WeatherIcons.of(app, "sky", "t.gone")); assertNull(WeatherIcons.of(app, "alone", null)); assertNull(WeatherIcons.of(app, "green", null))
        // What is stored for an icon brings the same one back.
        for (g in WeatherIcons.OWN) assertEquals("weather|$g", Moving.read(app, WeatherIcons.of(app, g, null)!!.bytes())!!.name)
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
            field.setText("nem"); wait { "nemesis" in a.texts() }; TestPhone.run { a.shown().first { it.contentDescription == app.getString(R.string.take_suggestion, "nemotron") } }.performClick()
            assertEquals("it can be added to", "nemotron", field.text.toString()); assertEquals(8, field.selectionStart)
            field.setText("nem"); wait { "nemesis" in a.texts() }; TestPhone.run { a.press("nemesis") }
            assertEquals("https://duckduckgo.com/?q=nemesis", generateSequence { org.robolectric.Shadows.shadowOf(a).nextStartedActivity }.last().dataString)
        }
        Online.SUGGEST.allow(app, false); assertFalse(Online.SUGGEST.allowed(app, "duckduckgo.com"))
        assertEquals(emptyList<String>(), Suggest.read("<html>", "x")); assertEquals(emptyList<String>(), Suggest.read("[\"x\"]", "x"))
    }

    /** Maps and Spotify offer none to everyone, and a chat has none. */
    @Test fun everyEngineThatOffersSuggestionsHasThem() {
        val none = Engines.KNOWN.keys - Suggest.ADDRESSES.keys; assertEquals(setOf("MAPS", "SPOTIFY", "CLAUDE", "CHATGPT", "PERPLEXITY"), none)
        for ((k, at) in Suggest.ADDRESSES) { assertTrue(k, k in Engines.KNOWN && at.startsWith("https://") && at.split("%s").size == 2); assertTrue("$k may be asked", Suggest.host(at) in Online.SUGGEST.hosts) }
        assertEquals("nothing is allowed that nobody uses", (Suggest.ADDRESSES.values + Suggest.KAGI_PASS).map(Suggest::host).toSet(), Online.SUGGEST.hosts)
        val bing = """{"AS":{"Query":"nem","FullResults":1,"Results":[{"Type":"AS","Suggests":[{"Txt":"nem","Type":"LS"},{"Txt":"nemo"},{"Type":"LS"}]},{"Type":"X"},{"Suggests":[{"Txt":"nemesis"},{"Txt":"Nemo"}]}]}}"""
        assertEquals(listOf("nemo", "nemesis"), Suggest.read(bing, "nem")); assertEquals(emptyList<String>(), Suggest.read("""{"AS":{"Query":"nem","FullResults":0}}""", "nem")); assertEquals(emptyList<String>(), Suggest.read("""{"error":1}""", "nem"))
        assertEquals("Wikipedia has more behind it", listOf("Nemo"), Suggest.read("""["nem",["Nem","Nemo"],["",""],["https://en.wikipedia.org/wiki/Nem","https://en.wikipedia.org/wiki/Nemo"]]""", "nem"))
    }

    @Test fun aSiteGivesItsIconAndNoOtherIsAsked() {
        Net.fetch = { u, _, _ -> asked += u; engines(u) }
        var icon: ByteArray? = null; SiteIcon.get("wiki.example") { icon = it }; wait { icon != null }
        assertNotNull(android.graphics.BitmapFactory.decodeByteArray(icon, 0, icon!!.size)); assertTrue("$asked", asked.none { "other.example" in it || it.endsWith("svg") })
        assertEquals("the largest it has", "https://wiki.example/i/touch.png?a=1&b=2", asked.last())
        var done = false; SiteIcon.get("nothing.example") { done = true; icon = it }; wait { done }; assertNull(icon)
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

    /** Any card can have a map, but shows none before the user has agreed to that. */
    @Test fun aCardCanHaveAMap() {
        install("t.a1" to "One"); p[P.cardPlaces] = setOf("DRAWER"); val on = Card(place = berlin.write()); p[P.cards] = Card.write(listOf(on, Card(title = "Gym", place = berlin.copy(name = "Pool, Town").write())))
        launcher { a -> a.openDrawer(); settle(); assertEquals("only what has more than a map", 0, a.shown().count { it is MapPicture }); assertTrue("Gym" in a.texts()); assertEquals(emptyList<String>(), asked) }
        Online.MAP.allow(app, true)
        launcher { a -> a.openDrawer(); settle(); a.picture("card-maps"); assertEquals(2, a.shown().count { it is MapPicture }); assertTrue("Pool" in a.texts()) }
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
        ActivityScenario.launch<SettingsScreen>(android.content.Intent(app, SettingsScreen::class.java).putExtra(SettingsScreen.EXTRA_PAGE, "cards")).use { s ->
            s.onActivity { a ->
                fun line(n: String) = a.supportFragmentManager.fragments.filterIsInstance<androidx.preference.PreferenceFragmentCompat>().last().preferenceScreen.all().first { it.title == n }
                fun dialog() = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
                fun press(n: String) { line(n).run { onPreferenceClickListener!!.onPreferenceClick(this) }; settle() }
                fun internet() { press("Weather from"); dialog().listView.let { it.performItemClick(null, 0, 0) }; settle() }
                settle(); assertEquals("Off", line("Weather").summary); press("Weather"); assertEquals("Off", line("Weather from").summary); internet()
                assertTrue("Open-Meteo" in dialog().findViewById<android.widget.TextView>(android.R.id.message)!!.text); dialog().window!!.decorView.picture("online-ask")
                dialog().getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick(); settle(); assertFalse(Online.WEATHER.allowed(app)); assertEquals("Off", line("Weather from").summary)
                internet(); dialog().getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick(); settle()
                assertTrue(Online.WEATHER.allowed(app)); assertFalse("one yes is not two", Online.MAP.allowed(app)); assertEquals("not until Search is pressed", emptyList<String>(), asked)
                fun field(v: android.view.View): android.widget.EditText? = v as? android.widget.EditText ?: (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { field(g.getChildAt(it)) } }
                val ask = dialog(); field(ask.window!!.decorView)!!.setText("Berlin"); ask.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick(); wait { dialog() !== ask }
                assertEquals("Berlin, Germany", dialog().listView.adapter.getItem(0)); dialog().listView.let { it.performItemClick(null, 0, 0) }; settle()
                assertEquals("Berlin, Germany", line("Place").summary); assertEquals("The internet", line("Weather from").summary); assertEquals(1, asked.size); assertTrue(asked[0].startsWith("https://geocoding-api.open-meteo.com/"))
            }
        }
    }

    /** Where the user lives is nobody's business but theirs. */
    @Test fun reportsKeepThePlaceToThemselves() {
        p[P.weatherPlace] = berlin.write(); p[P.mapPlace] = berlin.write(); val r = Report.write(app)
        assertFalse("Berlin" in r); assertFalse("52.5" in r)
    }
}
