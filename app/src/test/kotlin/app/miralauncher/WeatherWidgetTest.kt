package app.miralauncher

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.icu.util.ULocale
import android.os.Bundle
import android.os.UserHandle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.TextClock
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.preference.ListPreference
import androidx.preference.PreferenceFragmentCompat
import androidx.test.core.app.ActivityScenario
import app.miralauncher.TestPhone.all
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.texts
import app.miralauncher.icons.WeatherIcons
import app.miralauncher.model.AppOverride
import app.miralauncher.model.Item
import app.miralauncher.model.P
import app.miralauncher.model.Shapes
import app.miralauncher.online.Degrees
import app.miralauncher.settings.PickerActivity
import app.miralauncher.settings.SettingsActivity
import app.miralauncher.weather.Spot
import app.miralauncher.weather.WeatherFrom
import app.miralauncher.ui.IconView
import app.miralauncher.weather.WeatherWidget
import app.miralauncher.weather.WidgetReader
import app.miralauncher.weather.WidgetReader.again
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAppWidgetManager
import org.robolectric.shadows.ShadowDialog
import java.util.Locale

/** Robolectric knows only the older way to take in a widget, which does not say for which user of the phone. */
@Implements(AppWidgetManager::class)
class Binding : ShadowAppWidgetManager() {
    @Implementation fun bindAppWidgetIdIfAllowed(id: Int, who: UserHandle, provider: ComponentName, o: Bundle?): Boolean = super.bindAppWidgetIdIfAllowed(id, provider, o)
}

/** Reading the weather from the widget of another app. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi", shadows = [Binding::class])
class WeatherWidgetTest {
    private val app get() = TestPhone.app
    private val p get() = app.prefs
    private fun text(s: String, size: Float = 14f, id: Int = View.NO_ID) = TextView(app).apply { text = s; textSize = size; this.id = id }
    private fun box(vararg v: View) = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL; v.forEach(::addView) }
    private val WidgetReader.Number.value get() = Math.round(exact).toInt()
    private fun numbers(vararg s: String) = WidgetReader.numbers(box(*s.map { text(it) }.toTypedArray()))

    @Test fun whatIsATemperature() {
        val all = mapOf("23°" to 23, "23 °" to 23, "-3°C" to -3, "−3 °C" to -3, "– 3°" to -3, "73°F" to 73, "73F" to 73, "21.5°" to 22, "21,4 °C" to 21, "-0.4°" to 0, "18℃" to 18, "64℉" to 64, "294 K" to 294, "9º" to 9, "7˚C" to 7, "+4°" to 4, "104°" to 104,
            "٢٣°" to 23, "२३°" to 23, "\u200e-5°\u200e" to -5, "Now 12° in Perth" to 12, "Partly cloudy, 8°C" to 8, "Feels like 5°." to 5)
        for ((s, n) in all) assertEquals(s, listOf(n to true), numbers(s).map { it.value to it.degrees })
        fun unit(s: String) = numbers(s).single().unit
        for ((s, u) in mapOf("23°" to null, "23°C" to Degrees.CELSIUS, "23 ℃" to Degrees.CELSIUS, "73°F" to Degrees.FAHRENHEIT, "73°f" to Degrees.FAHRENHEIT, "73F" to Degrees.FAHRENHEIT, "73 F" to Degrees.FAHRENHEIT, "294 K" to Degrees.KELVIN, "270°K" to Degrees.KELVIN, "٢٥ درجة مئوية" to Degrees.CELSIUS, "25 درجة" to null, "25 st. C" to Degrees.CELSIUS, "888°K" to Degrees.KELVIN, "25° Cloudy" to null, "25°Cloudy" to null)) assertEquals(s, u, unit(s))
        assertEquals("nothing on Earth has that in another unit", Degrees.KELVIN, unit("270°"))
        assertEquals("however hot or cold", listOf(-888, 888, 999, -129), numbers("-888°C", "888°", "999°", "-129°F").map { it.value })
        // Two in one text, and which of them a dash belongs to.
        for ((s, l) in mapOf("28° / 17°" to listOf(28, 17), "28°/-3°" to listOf(28, -3), "17-28°" to listOf(28), "17° - 28°" to listOf(17, 28), "17°–28°" to listOf(17, 28), "H:28° L:17°" to listOf(28, 17), "-3° … -9°" to listOf(-3, -9), "Max 28°C\nMin 17°C" to listOf(28, 17))) assertEquals(s, l, numbers(s).map { it.value })
        for (s in listOf("12:30", "45%", "Sat 26", "26 Dec", "12 km/h", "1013 hPa", "5 K run", "2026", "°", "--°", "Updating…", "", "4.5 Fahrten", "10 Cent", "v1.23.4", "F 25", "N° 5", "52°N", "31.95°S", "52°31'N", "73f", "250 k", "25 د")) assertEquals(s, emptyList<Int>(), numbers(s).map { it.value })
    }

    /** It may be one, but only the user can tell. */
    @Test fun aNumberByItself() {
        assertEquals(listOf(23 to false), numbers("23").map { it.value to it.degrees }); assertEquals(listOf(-3 to false), numbers("-3").map { it.value to it.degrees })
        assertEquals("the sign is in a text of its own", listOf(23 to true, 26 to false), numbers("23", "°C", "26").map { it.value to it.degrees }); assertEquals(Degrees.KELVIN, numbers("294", "K").single().unit); assertEquals(Degrees.FAHRENHEIT, numbers("73", "°F").single().unit)
    }

    /** A widget does not mix them, unless it has a button to change them. */
    @Test fun whatOneSaysGoesForAll() {
        fun units(vararg s: String) = numbers(*s).map { it.unit }.distinct().single()
        assertEquals(Degrees.FAHRENHEIT, units("73°", "H 80°F", "L 60°")); assertEquals("in a corner of its own", Degrees.CELSIUS, units("°C", "Perth", "23°")); assertNull(units("°C", "°F", "Perth", "24°"))
    }

    /** As Android writes it, in every language it knows. */
    @Test fun inAllLanguages() {
        val bad = ArrayList<String>(); var n = 0
        for (w in listOf(MeasureFormat.FormatWidth.SHORT, MeasureFormat.FormatWidth.NARROW)) for ((u, unit) in mapOf(MeasureUnit.CELSIUS to Degrees.CELSIUS, MeasureUnit.FAHRENHEIT to Degrees.FAHRENHEIT, MeasureUnit.KELVIN to Degrees.KELVIN, MeasureUnit.GENERIC_TEMPERATURE to null))
            // One is made up for testing, and one splits a number of three digits. In Tongan, 25°S could just as well be a place.
            for (l in ULocale.getAvailableLocales().filter { it.language != "tok" && !(it.language == "to" && w == MeasureFormat.FormatWidth.NARROW) && it.country != "XA" && it.country != "XB" }) for (v in if (unit == Degrees.KELVIN) listOf(288) else listOf(-88, -5, 25)) {
                val s = MeasureFormat.getInstance(l, w).format(Measure(v, u)); val r = numbers(s).singleOrNull(); n++
                // The shortest way often leaves the unit out.
                if (r == null || r.value != v || !r.degrees || r.unit != unit && !(w == MeasureFormat.FormatWidth.NARROW && r.unit == null)) bad += "$l $w $s: ${r?.value} ${r?.unit}"
            }
        assertTrue("$n", n > 10_000); assertEquals(bad.joinToString("\n"), 0, bad.size)
    }

    @Test fun onlyWhatCanBeSeen() {
        val gone = text("1°").apply { visibility = View.GONE }; val inside = box(text("2°")).apply { visibility = View.INVISIBLE }; val clear = text("3°").apply { alpha = 0f }
        assertEquals(listOf(4), WidgetReader.numbers(box(gone, inside, clear, text("4°"), TextClock(app))).map { it.value })
    }

    /** After a change, the same number is found again: by its name, or else by where it is. */
    @Test fun findingItAgain() {
        val before = WidgetReader.numbers(box(text("30°", id = R.id.tile_ground), text("20°", id = R.id.place_name), box(text("5°"), text("1° / 2°")))); fun spot(n: Int) = before.first { it.value == n }.spot
        val after = WidgetReader.numbers(box(text("Rain soon"), text("31°", id = R.id.tile_ground), text("21°", id = R.id.place_name), box(text("6°"), text("3° / 4°"))))
        assertEquals("another line above it", 21, after.again(spot(20)) { it.spot }!!.value)
        val same = WidgetReader.numbers(box(text("29°", id = R.id.tile_ground), text("19°", id = R.id.place_name), box(text("7°"), text("8° / 9°"))))
        assertEquals(listOf(29, 19, 7, 8, 9), listOf(30, 20, 5, 1, 2).map { same.again(spot(it)) { x -> x.spot }!!.value })
        assertEquals("the only one left", 12, WidgetReader.numbers(box(box(box(text("12°"))))).again(spot(20)) { it.spot }!!.value); assertNull(numbers("1°", "2°", "3°").again(Spot("gone", 0, ".9")) { it.spot })
        for (s in before.map { it.spot }) assertEquals(s, Spot.read(s.write())); assertNull(Spot.read("")); assertNull(Spot.read("a|b|c|d"))
    }

    private fun flat(color: Int, w: Int = 40, h: Int = 40, other: Int = color) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(0); for (y in 10 until h - 5) for (x in 5 until w - 5) setPixel(x, y, if (x > w / 2) other else color) }
    /** As a weather app would send it: a picture and one line. */
    private fun widget(text: String, picture: Bitmap? = null) = RemoteViews("android", android.R.layout.activity_list_item).apply { setTextViewText(android.R.id.text1, text); if (picture != null) setImageViewBitmap(android.R.id.icon, picture) }
    private fun hidden() = app.weatherWidget.view() as AppWidgetHostView
    private fun show(r: RemoteViews) { hidden().updateAppWidget(r); settle() }
    private fun take() { install("t.wx" to "Sunny"); TestPhone.widget("t.wx", "Now", 80); WeatherFrom.use(app, WeatherFrom.WIDGET); shadowOf(AppWidgetManager.getInstance(app)).setAllowedToBindAppWidgets(true)
        assertTrue(app.weatherWidget.take(AppWidgetManager.getInstance(app).installedProviders.first { it.provider.packageName == "t.wx" })); app.weatherWidget.begin() }

    @Test fun theSearchBarShowsWhatIsOnIt() {
        take(); p[P.searchBar] = "TOP"; p[P.searchBarButtons] = setOf("WEATHER"); p[P.cardPlaces] = setOf("DRAWER"); install("t.wx" to "Sunny", "t.a1" to "One"); show(widget("Perth 23°", flat(Color.WHITE)))
        assertEquals(WeatherFrom.WIDGET, WeatherFrom.ready(app)); assertFalse("but not whether it rains", WeatherFrom.sky(app))
        launcher { a ->
            assertTrue("${a.texts()}", "23°" in a.texts()); a.picture("widget-bar"); show(widget("Perth 24°", flat(Color.YELLOW, other = Color.BLUE))); assertTrue("as soon as it changes", "24°" in a.texts() && "23°" !in a.texts())
            show(widget("Updating…")); assertTrue("for a while the last one will do", "24°" in a.texts())
            a.openDrawer(); settle(); assertTrue("${a.texts()}", a.texts().containsAll(listOf("t.wx", "24°"))); a.picture("widget-card"); a.closeDrawer(); settle()
            assertNull("it stays out of sight", hidden().parent)
            while (shadowOf(a).nextStartedActivity != null) Unit
            shadowOf(app.packageManager).run { val i = Intent(Intent.ACTION_MAIN).setPackage("t.wx"); for (c in listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_INFO)) addResolveInfoForIntent(Intent(i).addCategory(c), android.content.pm.ResolveInfo().apply { activityInfo = android.content.pm.ActivityInfo().apply { packageName = "t.wx"; name = "t.wx.Main" } }) }
            a.window.decorView.all().first { it.isShown && it.contentDescription == "24°" }.performClick(); settle(); assertEquals("t.wx", shadowOf(a).nextStartedActivity?.run { component?.packageName ?: `package` })
        }
    }

    /** Icons that show the weather have it from the widget as well: its picture, as Mira cannot know what that stands for, and the temperature. */
    @Test fun anIconShowsWhatIsOnIt() {
        fun look(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.toList()
        /** White lines on nothing, as many widgets have it. */
        val sun = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).also { b -> val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 12f; strokeCap = Paint.Cap.ROUND }; val c = Canvas(b)
            c.drawCircle(80f, 80f, 30f, p); repeat(8) { c.drawLine(80f, 26f, 80f, 10f, p); c.rotate(45f, 80f, 80f) } }
        fun wait(what: String, until: () -> Boolean) { val end = System.currentTimeMillis() + 20_000; while (!until() && System.currentTimeMillis() < end) { Thread.sleep(10); settle() }; assertTrue(what, until()) }
        take(); install("t.wx" to "Sunny", "t.a1" to "One"); val a = app.apps.all.first { it.label == "One" }
        app.store.setOverride(AppOverride(a.key, null, WeatherIcons.of(app, "dark", null)!!.bytes())); app.store.save(Item(title = "One", target = a.target)); app.icons.forgetAll()
        val seen = LinkedHashMap<String, Bitmap>(); fun all(name: String) { for (g in WeatherIcons.OWN.keys) seen["$name $g"] = app.icons.unstyled(WeatherIcons.of(app, g, null)!!.bytes(), "CIRCLE")!! }
        launcher { l ->
            settle(); val unknown = look(app.icons.of(a)); all("unknown")
            show(widget("25°", sun)); wait("the icon on the home screen follows") { look(app.icons.of(a)) != unknown }; val now = look(app.icons.of(a)); all("sun"); l.picture("widget-icon")
            show(widget("25°", sun.copy(Bitmap.Config.ARGB_8888, false))); val m = app.weatherWidget.moment; show(widget("25°", sun)); assertEquals("the same is not drawn anew", m, app.weatherWidget.moment)
            show(widget("-14°", flat(Color.YELLOW, other = Color.BLUE))); wait("and again") { look(app.icons.of(a)) != now }; all("in colour")
            show(widget("25°")); all("no picture"); show(widget("294 K", sun)); all("kelvins")
            WeatherFrom.use(app, null); app.icons.tick(); wait("without it, nothing is known") { look(app.icons.of(a)) == unknown }
        }
        assertEquals("each looks different", seen.size, seen.values.map(::look).toSet().size)
        val s = seen.values.first().width; val b = Bitmap.createBitmap(s * 3, s * seen.size / 3, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(0xFF6A7488.toInt()); seen.values.forEachIndexed { i, x -> c.drawBitmap(x, i % 3 * s.toFloat(), i / 3 * s.toFloat(), null) }
        System.getenv("PICTURES")?.let { f -> java.io.File(f, "widget-icons.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    /** The window where an icon is chosen follows the weather too. */
    @Test fun thePickedIconFollowsIt() {
        take(); install("t.wx" to "Sunny", "t.a1" to "One"); val a = app.apps.all.first { it.label == "One" }; app.store.save(Item(title = "One", target = a.target))
        launcher { l ->
            settle(); l.window.decorView.all().filterIsInstance<IconView>().first { it.label == "One" }.performLongClick(); settle(); l.press(R.string.edit)
            val v = ShadowDialog.getLatestDialog().window!!.decorView.findViewById<android.view.ViewGroup>(R.id.edit_icon)
            fun seen() = ((v.getChildAt(0) as android.widget.ImageView).drawable as android.graphics.drawable.BitmapDrawable).let { d -> d to IntArray(d.bitmap.width * d.bitmap.height).also { d.bitmap.getPixels(it, 0, d.bitmap.width, 0, 0, d.bitmap.width, d.bitmap.height) }.toList() }
            v.performClick(); settle(); shadowOf(l).receiveResult(shadowOf(l).nextStartedActivityForResult.intent, android.app.Activity.RESULT_OK, Intent().putExtra(PickerActivity.RESULT_ICON, WeatherIcons.of(app, "dark", null)!!.bytes())); settle()
            val (d, before) = seen(); show(widget("25°", flat(Color.WHITE))); val end = System.currentTimeMillis() + 20_000
            while (seen().second == before) { assertTrue("in time", System.currentTimeMillis() < end); Thread.sleep(20); settle() }
            assertNotSame("drawn again", d, seen().first)
        }
    }

    /** Whatever the shape cuts off, it must not be a part of the number or of the picture. */
    @Test fun allOfItFitsInEveryShape() {
        take(); val all = ArrayList<Bitmap>()
        for ((text, picture) in listOf("-888°C" to flat(Color.WHITE), "-888°C" to null, "888 K" to flat(Color.WHITE), "888 K" to null)) {
            show(widget(text, picture)); assertEquals(text.removeSuffix("C"), app.weatherWidget.glance(0)!!.text); val m = WeatherIcons.of(app, "dark", null)!!
            fun ink(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }.let { l -> l.indices.filterTo(HashSet()) { Color.red(l[it]) > 200 && Color.alpha(l[it]) > 200 } }
            val whole = ink(app.icons.unstyled(m.bytes(), "SQUARE")!!); assertTrue(text, whole.size > 40)
            for (shape in Shapes.names - setOf("CUSTOM", "PACK")) { val b = app.icons.unstyled(m.bytes(), shape)!!; all += b; assertEquals("$text in $shape, ${picture != null}", 0, (whole - ink(b)).size) }
        }
        val s = all[0].width; val b = Bitmap.createBitmap(s * (all.size / 4), s * 4, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(0xFF6A7488.toInt()); all.forEachIndexed { i, x -> c.drawBitmap(x, i % (all.size / 4) * s.toFloat(), i / (all.size / 4) * s.toFloat(), null) }
        System.getenv("PICTURES")?.let { f -> java.io.File(f, "widget-shapes.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    @Test fun theWidestNumberFitsInTheBarAndOnTheCard() {
        take(); p[P.searchBar] = "TOP"; p[P.searchBarButtons] = setOf("WEATHER", "DATE", "VOICE", "ASSISTANT", "STORE", "DRAWER"); p[P.cardPlaces] = setOf("DRAWER"); install("t.wx" to "Sunny", "t.a1" to "One"); show(widget("-888°F", flat(Color.WHITE)))
        for (upright in listOf(true, false)) launcher { a ->
            if (!upright) { a.openDrawer(); settle() }
            a.picture(if (upright) "widget-wide-bar" else "widget-wide-card")
            val all = a.window.decorView.all().filterIsInstance<TextView>().filter { "-888" in it.text && it.isShown }.toList(); assertTrue("${a.texts()}", all.isNotEmpty())
            for (v in all) { assertEquals(1, v.lineCount); assertEquals("cut short", 0, v.layout.getEllipsisCount(0)); assertTrue("${v.layout.getLineWidth(0)} in ${v.width}", v.layout.getLineWidth(0) <= v.width - v.paddingLeft - v.paddingRight + 1) }
        }
    }

    /** White on white cannot be seen, but a picture with colours of its own keeps them. */
    @Test fun aPictureInOneColourTakesThatOfTheWords() {
        take(); fun colours(ink: Int) = app.weatherWidget.glance(ink)!!.sign!!.let { d -> Bitmap.createBitmap(30, 30, Bitmap.Config.ARGB_8888).also { d.setBounds(0, 0, 30, 30); d.draw(android.graphics.Canvas(it)) } }.run { listOf(getPixel(8, 15), getPixel(22, 15)) }
        show(widget("5°", flat(Color.WHITE))); assertEquals(listOf(Color.BLACK, Color.BLACK), colours(Color.BLACK))
        show(widget("5°", flat(Color.YELLOW, other = Color.BLUE))); assertEquals(listOf(Color.YELLOW, Color.BLUE), colours(Color.BLACK))
    }

    @Test fun itIsThereAgainAfterARestartButNotOnAnotherPhone() {
        take(); show(widget("5°")); val k = app.weatherWidget.kept!!; assertNotNull(k.number)
        val again = WeatherWidget(app).kept!!; assertEquals(listOf(k.id, k.provider, k.number), listOf(again.id, again.provider, again.number))
        assertFalse("not in a backup", p.sp.all.toString().contains("t.wx")); assertTrue(java.io.File(app.noBackupFilesDir, "weather_widget").exists())
        WeatherFrom.use(app, null); assertNull(app.weatherWidget.kept); assertFalse(java.io.File(app.noBackupFilesDir, "weather_widget").exists()); assertNull(WeatherFrom.chosen(app))
        p[P.weatherFrom] = "WIDGET"; assertNull("as after a backup from elsewhere", WeatherFrom.ready(app)); launcher { settle() }
    }

    private fun page(test: (SettingsActivity) -> Unit) { assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        ActivityScenario.launch<SettingsActivity>(Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, "weather")).use { s -> s.onActivity { settle(); test(it) } } }

    @Test fun choosingAWidgetAndWhatIsReadOnIt() {
        install("t.wx" to "Sunny"); TestPhone.widget("t.wx", "Now", 80); shadowOf(AppWidgetManager.getInstance(app)).setAllowedToBindAppWidgets(true)
        page { a ->
            a.press(R.string.weather_from); (ShadowDialog.getLatestDialog() as AlertDialog).listView.run { performItemClick(null, (0 until count).first { getItemAtPosition(it) == app.getString(R.string.from_widget) }, 0) }; settle()
            val i = shadowOf(a).nextStartedActivityForResult; assertEquals(PickerActivity.WIDGET, i.intent.getStringExtra(PickerActivity.EXTRA_MODE))
            shadowOf(a).receiveResult(i.intent, android.app.Activity.RESULT_OK, Intent().putExtra(PickerActivity.RESULT_WIDGET, "t.wx/t.wx.Now")); settle()
            assertEquals(WeatherFrom.WIDGET, WeatherFrom.chosen(app)); assertTrue("${a.texts()}", app.getString(R.string.widget_unread) in a.texts()); assertNull("nothing to show yet", WeatherFrom.ready(app))
            show(widget("28° / 17°", flat(Color.WHITE))); a.picture("weather-page-widget"); assertTrue("${a.texts()}", "28°" in a.texts() && app.getString(R.string.widget_unread) !in a.texts())
            assertNotNull("the widget can be seen here", a.window.decorView.all().filterIsInstance<AppWidgetHostView>().singleOrNull())
            a.press(R.string.temperature); val d = ShadowDialog.getLatestDialog() as AlertDialog; assertEquals(listOf("28°   (28° / 17°)", "17°   (28° / 17°)"), (0 until d.listView.count).map { "${d.listView.getItemAtPosition(it)}" })
            d.window!!.decorView.picture("weather-numbers"); d.listView.performItemClick(null, 1, 0); settle(); assertTrue("${a.texts()}", "17°" in a.texts()); show(widget("29° / 18°", flat(Color.WHITE))); assertTrue("18°" in a.texts())
            a.press(R.string.picture); val t = ShadowDialog.getLatestDialog(); t.window!!.decorView.picture("weather-pictures"); t.window!!.decorView.all().first { it.tag == "-1" }.performClick(); settle(); assertNull(app.weatherWidget.glance(0)!!.sign)
            show(widget("30° / 19°", flat(Color.WHITE))); assertNull("it is not chosen again", app.weatherWidget.glance(0)!!.sign)
        }
    }

    /** As it is on the widget, unless the user wants something else. */
    @Test fun inAnotherUnit() {
        take(); fun shown() = app.weatherWidget.glance(0)!!.text
        fun row(a: SettingsActivity) = (a.supportFragmentManager.fragments.first() as PreferenceFragmentCompat).findPreference<ListPreference>("weather_widget_unit")
        show(widget("77.4°F")); assertEquals("77°", shown())
        for ((to, s) in mapOf("CELSIUS" to "25°", "KELVIN" to "298 K", "FAHRENHEIT" to "77°", "" to "77°")) { val before = app.weatherWidget.moment; p[P.widgetUnit] = to; assertEquals(to, s, shown()); assertEquals(to, before == app.weatherWidget.moment, s == "77°" && to.isEmpty()) }
        p[P.widgetUnit] = "FAHRENHEIT"; for ((t, s) in mapOf("-40°C" to "-40°", "21,5 °C" to "71°", "300 K" to "80°", "270°" to "26°")) { show(widget(t)); assertEquals(t, s, shown()) }
        // One that does not say has the unit of the phone, most likely.
        val before = Locale.getDefault()
        try {
            for ((phone, all) in mapOf("en-AU" to listOf("25°", "25°", "77°", "298 K"), "en-US" to listOf("25°", "-4°", "25°", "269 K"), "en-US-u-mu-celsius" to listOf("25°", "25°", "77°", "298 K"))) {
                Locale.setDefault(Locale.forLanguageTag(phone)); show(widget("25°")); assertEquals(phone, all, listOf("", "CELSIUS", "FAHRENHEIT", "KELVIN").map { p[P.widgetUnit] = it; shown() })
            }
        } finally { Locale.setDefault(before) }
        p[P.widgetUnit] = ""; show(widget("270°K")); assertEquals("270 K", shown())
        page { a ->
            val r = row(a)!!; assertEquals(app.getString(R.string.as_on_widget), "${r.summary}"); a.picture("widget-unit"); a.press(R.string.temperature_unit); val d = ShadowDialog.getLatestDialog() as AlertDialog
            assertEquals(listOf(R.string.as_on_widget, R.string.celsius, R.string.fahrenheit, R.string.kelvin).map(app::getString), (0 until d.listView.count).map { "${d.listView.getItemAtPosition(it)}" }); d.listView.performItemClick(null, 1, 0); settle()
            assertEquals("-3°", shown()); assertTrue("${a.texts()}", "-3°" in a.texts())
        }
    }

    /** Android asks before the first widget. Without a yes, everything is as it was. */
    @Test fun withoutAYesThereIsNoWidget() {
        install("t.wx" to "Sunny"); TestPhone.widget("t.wx", "Now", 80); shadowOf(AppWidgetManager.getInstance(app)).setAllowedToBindAppWidgets(false)
        page { a ->
            a.press(R.string.weather_from); (ShadowDialog.getLatestDialog() as AlertDialog).listView.run { performItemClick(null, (0 until count).first { getItemAtPosition(it) == app.getString(R.string.from_widget) }, 0) }; settle()
            shadowOf(a).receiveResult(shadowOf(a).nextStartedActivityForResult.intent, android.app.Activity.RESULT_OK, Intent().putExtra(PickerActivity.RESULT_WIDGET, "t.wx/t.wx.Now")); settle()
            val ask = shadowOf(a).nextStartedActivityForResult.intent; assertEquals(AppWidgetManager.ACTION_APPWIDGET_BIND, ask.action)
            shadowOf(a).receiveResult(ask, android.app.Activity.RESULT_CANCELED, null); settle(); assertNull(WeatherFrom.chosen(app)); assertNull(app.weatherWidget.kept)
        }
    }

    /** Somebody who only looks at another widget and then turns back keeps the one there was. */
    @Test fun withoutAYesTheOneBeforeStays() {
        take(); show(widget("5°")); val before = app.weatherWidget.kept!!.id; TestPhone.widget("t.wx", "Later", 80); shadowOf(AppWidgetManager.getInstance(app)).setAllowedToBindAppWidgets(false)
        page { a ->
            a.press(R.string.card_widget); shadowOf(a).receiveResult(shadowOf(a).nextStartedActivityForResult.intent, android.app.Activity.RESULT_OK, Intent().putExtra(PickerActivity.RESULT_WIDGET, "t.wx/t.wx.Later")); settle()
            shadowOf(a).receiveResult(shadowOf(a).nextStartedActivityForResult.intent, android.app.Activity.RESULT_CANCELED, null); settle()
            assertEquals(WeatherFrom.WIDGET, WeatherFrom.ready(app)); assertEquals(before, app.weatherWidget.kept!!.id); assertEquals("5°", app.weatherWidget.glance(0)!!.text)
        }
    }

    /** On a page, the widget is laid out after it has changed. */
    @Test fun itsPictureIsFoundOnceItIsLaidOut() {
        take(); val on = android.widget.FrameLayout(app); on.addView(hidden()); show(widget("5°", flat(Color.RED))); assertEquals("5°", app.weatherWidget.glance(0)!!.text)
        on.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.EXACTLY)); on.layout(0, 0, 400, 200); settle(); assertNotNull(app.weatherWidget.glance(0)!!.sign)
    }

    /** A sign for the weather, but not a line, a dot or what the widget lies on. */
    @Test fun whichPicturesCount() {
        fun image(w: Int, h: Int) = ImageView(app).apply { setImageBitmap(flat(Color.RED)); layoutParams = LinearLayout.LayoutParams(w, h) }
        fun plate(vararg c: Int) = ImageView(app).apply { setImageBitmap(Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).also { b -> GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, c).apply { cornerRadius = 25f; setBounds(0, 0, 100, 100); draw(Canvas(b)) } }); layoutParams = LinearLayout.LayoutParams(100, 100) }
        val sun = ImageView(app).apply { setImageBitmap(Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).also { Canvas(it).drawCircle(50f, 50f, 50f, Paint().apply { color = Color.YELLOW }) }); layoutParams = LinearLayout.LayoutParams(50, 50) }
        val v = box(image(600, 300), image(600, 4), image(8, 8), image(100, 90), image(300, 60), ImageView(app), text("5°"), image(60, 60), plate(Color.BLACK, Color.BLACK), plate(0x20FFFFFF, 0x60FFFFFF), sun); v.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY), 0); v.layout(0, 0, 600, v.measuredHeight)
        assertEquals(listOf(100, 60, 50), WidgetReader.pictures(v).map { it.view.width })
        fun likely(name: String) = WidgetReader.Picture(Spot(name, 0, ""), sun).likely
        for (n in listOf("btn_settings", "widget_update", "wind_icon", "humidity_icon", "classicwidget_windarrow", "location_on")) assertFalse(n, likely(n))
        for (n in listOf("", "widget_clock_day_icon", "classicwidget_weatherconditionicon", "widget_window_sign")) assertTrue(n, likely(n))
    }
}
