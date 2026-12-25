package app.miralauncher.online

import android.content.Context
import android.net.Uri
import app.miralauncher.App
import app.miralauncher.model.P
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

/** The weather at a place, from Open-Meteo. */
class Weather(val now: Int, val sky: Sky, val day: Boolean, val days: List<Day>, /** The number for [sky], which says more. */ val code: Int) {
    class Day(val date: java.time.LocalDate, val sky: Sky, val low: Int, val high: Int)
    enum class Sky { CLEAR, CLOUDS, FOG, RAIN, SNOW, STORM }

    companion object {
        private const val HOUR = 3_600_000L

        /** At the place the user has chosen, as far as it is known. Asks for something newer only while somebody is [looking]. */
        fun at(c: Context, looking: Boolean, changed: () -> Unit): Weather? {
            val p = App.of(c).prefs; val at = Place.read(p[P.weatherPlace]) ?: return null
            return Net.kept(c, Online.WEATHER, url(at, p[P.weatherFahrenheit]), HOUR, looking, 6 * HOUR, changed)?.let(::parse)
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

        fun parse(r: ByteArray): Weather? = try {
            val o = JSONObject(String(r)); val c = o.getJSONObject("current"); val d = o.getJSONObject("daily"); val dates = d.getJSONArray("time")
            fun round(x: Double) = Math.round(x).toInt()
            Weather(round(c.getDouble("temperature_2m")), sky(c.getInt("weather_code")), c.optInt("is_day", 1) == 1, (0 until dates.length()).map { i ->
                Day(java.time.LocalDate.parse(dates.getString(i)), sky(d.getJSONArray("weather_code").getInt(i)), round(d.getJSONArray("temperature_2m_min").getDouble(i)), round(d.getJSONArray("temperature_2m_max").getDouble(i)))
            }, c.getInt("weather_code"))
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
