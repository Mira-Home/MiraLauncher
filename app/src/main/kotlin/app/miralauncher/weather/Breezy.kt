package app.miralauncher.weather

import android.content.ContentProviderClient
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.RemoteException
import app.miralauncher.App
import app.miralauncher.online.Degrees
import app.miralauncher.online.Weather
import app.miralauncher.ui.SkySign
import org.breezyweather.datasharing.BreezyLocation
import org.breezyweather.datasharing.json.BreezyTemperature
import org.breezyweather.datasharing.provider.ProviderLocation
import org.breezyweather.datasharing.provider.ProviderUri
import org.breezyweather.datasharing.provider.ProviderVersion
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

/**
 * The weather from the app Breezy Weather, which shares it through a library of its own. That is still being tested over there and can
 * change, so this is an experiment. Tests compare what is used here with the library, and with the newest Breezy Weather itself.
 *
 * Breezy Weather gives away every place its user has saved, and not only the one that is needed. Mira looks for the one where the phone
 * is, remembers how far down in the list that was, and from then on asks for no more than that. Nothing of the answers is stored.
 */
class Breezy(private val app: App) {
    enum class State { /** Not installed, or too old to share anything. */ MISSING, /** It shares the weather in some way that is not known here. */ OTHER, /** It has no place yet, or does not know how warm it is there. */ EMPTY, READY }

    /** How the last attempt went. Null before the first one. */
    var state: State? = null; private set
    private var kept: BreezyLocation? = null
    val place get() = kept?.run { customName?.ifBlank { null } ?: district?.ifBlank { null } ?: city.ifBlank { null } ?: admin1?.ifBlank { null } ?: country }.orEmpty()
    val south get() = (kept?.latitude ?: 0.0) < 0

    fun installed() = app.packageManager.resolveContentProvider(AUTHORITY, 0) != null
    fun allowed() = app.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "breezy").apply { isDaemon = true } }
    private val ui = Handler(Looper.getMainLooper())
    private var asked = 0L
    private val waiting = LinkedHashSet<() -> Unit>()

    /** What is known. Asks for something newer, at most every few minutes, while somebody is [looking]. */
    fun at(looking: Boolean, unit: Degrees, changed: () -> Unit): Weather? {
        if (looking && allowed()) {
            val now = System.currentTimeMillis()
            if (waiting.isNotEmpty()) waiting += changed
            else if (now - asked !in 0..if (state == State.READY) AGAIN else SOON) {
                asked = now; waiting += changed
                worker.execute {
                    val (s, x) = look()
                    ui.post { if (asked != 0L) { state = s; if (x != null || s != State.EMPTY) kept = x }; waiting.toList().also { waiting.clear() }.forEach { it() } }
                }
            }
        }
        return kept?.let { read(it, unit) }
    }

    /** Asks again the next time, such as after the user was in Breezy Weather to change something. */
    fun again() { asked = 0 }
    fun forget() { asked = 0; state = null; kept = null; whole = true; file.delete() }

    /** How far down in the list of places the one is that follows the phone, or -1 if there was none. */
    private val file get() = File(app.noBackupFilesDir, "breezy")
    /** Without a place that follows the phone, the whole list is looked through once each time Mira starts, in case there is one by now. */
    @Volatile private var whole = true

    /** Asks Breezy Weather. If that crashes meanwhile, it does not take Mira with it, as a client that is not "unstable" would. */
    internal fun look(): Pair<State, BreezyLocation?> {
        if (!installed()) return State.MISSING to null
        return try {
            val all = app.contentResolver.acquireUnstableContentProviderClient(AUTHORITY) ?: return State.MISSING to null
            try {
                val version = all.ask(ProviderUri.VERSION_PATH) { if (it.moveToFirst()) it.getInt(it.getColumnIndexOrThrow(ProviderVersion.COLUMN_MAJOR)) else null }
                if (version != ProviderVersion.MAJOR) return State.OTHER to null
                val here = all.here() ?: return State.EMPTY to null
                // Its number can be another one the next time, so it is not kept.
                val x = all.ask(ProviderUri.WEATHER_PATH, WHAT, "${ProviderLocation.COLUMN_ID}=${here.id}") { if (it.moveToFirst() && it.hasWeather()) BreezyLocation.toBreezyLocation(it) else null }
                // If only its forecast could not be fetched, Breezy Weather still shares the rest, as if it was new. Without a temperature, that is not enough here.
                if (x == null || read(x, Degrees.CELSIUS) == null) State.EMPTY to null else State.READY to x
            } finally { all.close() }
        }
        catch (_: SecurityException) { State.EMPTY to null } // the permission has just been taken away
        catch (_: RemoteException) { State.EMPTY to null } // it crashed or was updated: the next time will do
        catch (_: IOException) { State.OTHER to null }
        catch (e: RuntimeException) { android.util.Log.w("Mira", "Breezy Weather answers in a way that Mira does not know", e); State.OTHER to null } // a column or a value is missing or is something else
    }

    /** For a place without weather, Breezy Weather 6.2 sends the word "null", and then its own library fails. */
    private fun Cursor.hasWeather(): Boolean {
        val all = getBlob(getColumnIndexOrThrow(ProviderLocation.COLUMN_WEATHER)) ?: return false
        return GZIPInputStream(all.inputStream()).reader().use { r -> CharArray(5).let { String(it, 0, maxOf(r.read(it), 0)) } }.trim() !in listOf("", "null")
    }

    private fun ContentProviderClient.here(): BreezyLocation? {
        val n = try { file.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() } catch (_: IOException) { null }
        if (n != null && n >= 0) places(n + 1).getOrNull(n)?.takeIf { it.isCurrentPosition }?.let { return it }
        if (n == -1 && !whole) return places(1).firstOrNull()
        val all = places(null); if (all.isEmpty()) return null
        val i = all.indexOfFirst { it.isCurrentPosition }; whole = false
        try { file.writeText("$i") } catch (_: IOException) { } // then the next time takes the long way once more
        return all[maxOf(i, 0)]
    }
    private fun ContentProviderClient.places(limit: Int?): List<BreezyLocation> =
        ask(ProviderUri.LOCATIONS_PATH, limit?.let { mapOf("limit" to "$it") }.orEmpty()) { generateSequence { if (it.moveToNext()) BreezyLocation.toBreezyLocation(it) else null }.toList() }.orEmpty()

    private fun <T> ContentProviderClient.ask(path: String, what: Map<String, String> = emptyMap(), which: String? = null, read: (Cursor) -> T): T? =
        query(Uri.parse("content://$AUTHORITY/$path").buildUpon().apply { what.forEach(::appendQueryParameter) }.build(), null, which, null, null)?.use(read)

    companion object {
        const val APP = "org.breezyweather"
        const val PERMISSION = "$APP.READ_PROVIDER"
        const val AUTHORITY = "$APP.provider.weather"
        /** All that is needed, and nothing else that Breezy Weather has. The hours tell whether it is day, and how warm it is if it has not looked for a while. */
        private val WHAT = mapOf("temperatureUnit" to "c", "withMinutely" to "false", "withAlerts" to "false", "withNormals" to "false")
        private const val MINUTE = 60_000L
        private const val HOUR = 60 * MINUTE
        private const val AGAIN = 15 * MINUTE
        private const val SOON = MINUTE

        /** The weather now, from what was measured last or, if that is too long ago, what was expected for this hour. */
        internal fun read(x: BreezyLocation, unit: Degrees, now: Long = System.currentTimeMillis()): Weather? {
            val w = x.weather ?: return null; val zone = x.timeZone.toZoneId(); val age = w.refreshTime?.let { now - it } ?: Long.MAX_VALUE
            val hour = w.hourly.orEmpty().filter { it.date <= now && now - it.date < 3 * HOUR }.maxByOrNull { it.date }
            val seen = w.current?.temperature.degrees(unit); val expected = hour?.temperature.degrees(unit)
            val fresh = seen != null && (age < 90 * MINUTE || expected == null && age < 6 * HOUR)
            val t = (if (fresh) seen else expected) ?: return null; val at = Instant.ofEpochMilli(now).atZone(zone)
            return Weather(t, code(if (fresh) w.current?.weatherCode ?: hour?.weatherCode else hour?.weatherCode), hour?.isDaylight ?: (at.hour in 6..18), w.daily.orEmpty().mapNotNull { d ->
                val date = Instant.ofEpochMilli(d.date).atZone(zone).toLocalDate(); val high = d.day?.temperature.degrees(unit); val low = d.night?.temperature.degrees(unit)
                if (high == null || low == null || date.isBefore(at.toLocalDate())) null else Weather.Day(date, code(d.day?.weatherCode), minOf(low, high), maxOf(low, high))
            }.sortedBy { it.date }.take(4), unit)
        }

        /** In the unit the user has chosen in Mira, whatever this comes in. Null if that is not known. */
        private fun BreezyTemperature?.degrees(to: Degrees): Int? {
            val x = this?.temperature ?: return null; val v = x.value ?: return null
            val celsius = when (x.unit) { "c" -> v; "f" -> (v - 32) / 1.8; "k" -> v - 273.15; "dc" -> v / 10; else -> return null }
            return Math.round(when (to) { Degrees.CELSIUS -> celsius; Degrees.FAHRENHEIT -> celsius * 1.8 + 32; Degrees.KELVIN -> celsius + 273.15 }).toInt()
        }

        /** Breezy Weather's words for it, as the numbers that [Weather] has. What is new or has no sign of its own here is some sun and some clouds. */
        internal fun code(word: String?) = when (word) {
            "clear" -> 0; "cloudy" -> 3; "fog", "haze" -> 45; "rain" -> 61; "sleet" -> 66; "snow" -> 73; "hail" -> 96; "thunder", "thunderstorm" -> 95; else -> SkySign.PARTLY
        }
    }
}
