package app.miralauncher.online

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.core.text.util.LocalePreferences
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import app.miralauncher.weather.WeatherFrom
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan

/** A place the user has chosen by name. Mira never asks where the phone is. */
data class Place(val name: String, val lat: Double, val lon: Double) {
    fun write() = "%.4f,%.4f,%s".format(Locale.ROOT, lat, lon, name)

    companion object {
        fun read(s: String): Place? {
            val f = s.split(",", limit = 3); if (f.size < 3) return null
            val lat = f[0].toDoubleOrNull() ?: return null; val lon = f[1].toDoubleOrNull() ?: return null
            return if (lat in -85.0..85.0 && lon in -180.0..180.0) Place(f[2], lat, lon) else null
        }

        /** Looks places up by name. Null if there was no answer. */
        fun find(c: Context, what: Online, name: String, then: (List<Place>?) -> Unit) {
            val url = Uri.parse("https://geocoding-api.open-meteo.com/v1/search").buildUpon().appendQueryParameter("name", name).appendQueryParameter("count", "8")
                .appendQueryParameter("language", Locale.getDefault().language).appendQueryParameter("format", "json").build().toString()
            Net.get(c, what, url) { r -> then(r?.let(::parse)) }
        }

        fun parse(r: ByteArray): List<Place>? = try {
            val all = JSONObject(String(r)).optJSONArray("results")
            (0 until (all?.length() ?: 0)).map { all!!.getJSONObject(it) }.map { o ->
                Place(listOf("name", "admin1", "country").map { o.optString(it) }.filter { it.isNotEmpty() }.distinct().joinToString(", "), o.getDouble("latitude"), o.getDouble("longitude"))
            }
        } catch (_: JSONException) { null }
    }
}

/** What temperatures are given in. */
enum class Degrees(@StringRes val label: Int, @StringRes val written: Int) {
    CELSIUS(R.string.celsius, R.string.degrees), FAHRENHEIT(R.string.fahrenheit, R.string.degrees), KELVIN(R.string.kelvin, R.string.kelvins);
    fun celsius(x: Double) = when (this) { CELSIUS -> x; FAHRENHEIT -> (x - 32) / 1.8; KELVIN -> x - 273.15 }
    fun from(celsius: Double) = when (this) { CELSIUS -> celsius; FAHRENHEIT -> celsius * 1.8 + 32; KELVIN -> celsius + 273.15 }
    companion object {
        fun of(p: Prefs) = entries.firstOrNull { it.name == p[P.weatherUnit] } ?: CELSIUS
        /** For what is on a widget. Null: as it is there. */
        fun ofWidget(p: Prefs) = entries.firstOrNull { it.name == p[P.widgetUnit] }
        /** What the user has set in Android, or else what is usual in their country. */
        fun ofPhone() = when (LocalePreferences.getTemperatureUnit()) { LocalePreferences.TemperatureUnit.FAHRENHEIT -> FAHRENHEIT; LocalePreferences.TemperatureUnit.KELVIN -> KELVIN; else -> CELSIUS }
    }
}

/** The weather at a place, from Open-Meteo or an app. */
class Weather(val now: Int, /** Says more than [sky]. */ val code: Int, val day: Boolean, val days: List<Day>, val unit: Degrees) {
    val sky get() = sky(code)
    /** Such as 21°, or 294 K. */
    fun text(c: Context, t: Int = now): String = c.getString(unit.written, t)
    /** The highest and the lowest of a day: 21° / 12°, or 294 / 285 K. */
    fun range(c: Context, d: Day): String = c.getString(R.string.low_high, text(c, d.high).let { if (unit == Degrees.KELVIN) it.substringBefore(' ') else it }, text(c, d.low))
    class Day(val date: java.time.LocalDate, val code: Int, val low: Int, val high: Int) { val sky get() = sky(code) }
    enum class Sky { CLEAR, CLOUDS, FOG, RAIN, SNOW, STORM }

    companion object {
        private const val HOUR = 3_600_000L

        /** From where the user has chosen, as far as it is known. Asks for something newer only while somebody is [looking]. A widget does not tell enough for this. */
        fun at(c: Context, looking: Boolean, changed: () -> Unit): Weather? {
            val p = App.of(c).prefs; val unit = Degrees.of(p); val from = WeatherFrom.chosen(c)
            if (from == WeatherFrom.BREEZY) return App.of(c).breezy.at(looking, unit, changed)
            val at = if (from == WeatherFrom.ONLINE) Place.read(p[P.weatherPlace]) ?: return null else return null
            return Net.kept(c, Online.WEATHER, url(at, unit == Degrees.FAHRENHEIT), HOUR, looking, 6 * HOUR, changed)?.let { parse(it, unit) }
        }

        /** To about a kilometre: enough for the weather, and it says no more about the user than it has to. */
        fun url(p: Place, fahrenheit: Boolean) = "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f".format(Locale.ROOT, p.lat, p.lon) +
            "&current=temperature_2m,weather_code,is_day&daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=4&timezone=auto" + if (fahrenheit) "&temperature_unit=fahrenheit" else ""

        /** The numbers are those of the World Meteorological Organization. */
        fun sky(code: Int) = when (code) {
            0, 1 -> Sky.CLEAR; 2, 3 -> Sky.CLOUDS; 45, 48 -> Sky.FOG
            in 71..77, 85, 86 -> Sky.SNOW; in 95..99 -> Sky.STORM; in 51..67, in 80..82 -> Sky.RAIN
            else -> Sky.CLOUDS
        }

        /** Open-Meteo does not know kelvins, so they are worked out here, from degrees Celsius. */
        fun parse(r: ByteArray, unit: Degrees = Degrees.CELSIUS): Weather? = try {
            val o = JSONObject(String(r)); val c = o.getJSONObject("current"); val d = o.getJSONObject("daily"); val dates = d.getJSONArray("time")
            fun round(x: Double) = Math.round(if (unit == Degrees.KELVIN) unit.from(x) else x).toInt()
            Weather(round(c.getDouble("temperature_2m")), c.getInt("weather_code"), c.optInt("is_day", 1) == 1, (0 until dates.length()).map { i ->
                Day(java.time.LocalDate.parse(dates.getString(i)), d.getJSONArray("weather_code").getInt(i), round(d.getJSONArray("temperature_2m_min").getDouble(i)), round(d.getJSONArray("temperature_2m_max").getDouble(i)))
            }, unit)
        } catch (_: JSONException) { null } catch (_: java.time.DateTimeException) { null }
    }
}

/** Where a place is on OpenStreetMap's tiles, which are squares of 256. */
object Tiles {
    const val SIDE = 256
    const val ZOOM = 14
    fun x(lon: Double) = (lon + 180) / 360 * (1 shl ZOOM) * SIDE
    fun y(lat: Double) = (1 - asinh(tan(lat * PI / 180)) / PI) / 2 * (1 shl ZOOM) * SIDE
    fun url(x: Int, y: Int) = "https://tile.openstreetmap.org/$ZOOM/${Math.floorMod(x, 1 shl ZOOM)}/$y.png"

    /** The tiles that a picture of [w] by [h] around [p] needs, and where they go in it. Never more than those. */
    fun around(p: Place, w: Int, h: Int): List<Triple<String, Int, Int>> {
        val left = floor(x(p.lon) - w / 2.0).toInt(); val top = floor(y(p.lat) - h / 2.0).toInt()
        return (Math.floorDiv(top, SIDE)..Math.floorDiv(top + h - 1, SIDE)).filter { it in 0 until (1 shl ZOOM) }.flatMap { ty ->
            (Math.floorDiv(left, SIDE)..Math.floorDiv(left + w - 1, SIDE)).map { tx -> Triple(url(tx, ty), tx * SIDE - left, ty * SIDE - top) }
        }
    }
}
