package app.miralauncher.model

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A card the user made: something to open, and a few buttons. Times are minutes after midnight. */
data class Card(val title: String = "", val main: Launchable? = null, val buttons: List<Launchable> = emptyList(), val shown: String = ALWAYS, val from: Int = 8 * 60, val to: Int = 17 * 60,
    /** The device or the kind of weather that [shown] waits for. */
    val having: String = "",
    /** A widget on the card, its number once Android has allowed it, and its height in rows of 72 dp. */
    val widget: String = "", val widgetId: Int = -1, val rows: Int = 2,
    /** The days it shows on, 1 for Monday to 7 for Sunday. None means all of them. */
    val days: Set<Int> = emptySet(),
    /** A place to show on a map, as [app.miralauncher.online.Place] writes it. */
    val place: String = "") {
    /** What is going on around the phone. [sky] is the weather, if Mira may ask for it. */
    class Now(val minute: Int, val headphones: Boolean = false, val charging: Boolean = false, val wifi: Boolean = false, val devices: Set<String> = emptySet(), val sky: String? = null, /** 1 for Monday. */ val day: Int = 1)

    /** Whether there is nothing on it yet. */
    val empty get() = title.isBlank() && main == null && buttons.isEmpty() && widget.isEmpty() && place.isEmpty()
    /** Whether there is nothing on it without its map. */
    val onlyMap get() = place.isNotEmpty() && copy(place = "").empty

    /** Whether it belongs on the screen. Hours may run past midnight, and then belong to the day they began on. */
    fun due(now: Now) = (days.isEmpty() || (if (shown == HOURS && from > to && now.minute < to) (now.day + 5) % 7 + 1 else now.day) in days) && when (shown) {
        HOURS -> if (from <= to) now.minute in from until to else now.minute >= from || now.minute < to
        HEADPHONES -> now.headphones
        CHARGING -> now.charging
        WIFI -> now.wifi
        DEVICE -> having in now.devices
        SKY -> having == now.sky
        else -> true
    }

    companion object {
        const val ALWAYS = "ALWAYS"; const val HOURS = "HOURS"; const val HEADPHONES = "HEADPHONES"; const val CHARGING = "CHARGING"; const val WIFI = "WIFI"; const val DEVICE = "DEVICE"; const val SKY = "SKY"
        const val MAX_BUTTONS = 6

        /** Headsets, speakers and cars that are connected, by name. Android tells an app this much without a permission. */
        fun devices(c: Context): Set<String> = c.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type in OUTSIDE }.map { it.productName.toString().trim() }.filterTo(sortedSetOf()) { it.isNotEmpty() }
        /** Bluetooth sound of every kind, and USB. The last two are new in Android 12 and 13. */
        private val OUTSIDE = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_USB_HEADSET, 26, 27)

        /** For a backup: another phone gives widgets numbers of its own. */
        fun unbound(s: String) = write(read(s).map { it.copy(widgetId = -1) })

        fun write(all: List<Card>): String = if (all.isEmpty()) "" else JSONArray(all.map { c ->
            JSONObject().put("title", c.title).put("main", c.main?.serialize().orEmpty()).put("buttons", JSONArray(c.buttons.map { it.serialize() })).put("shown", c.shown).put("from", c.from).put("to", c.to).put("having", c.having).put("days", c.days.sorted().joinToString("")).put("place", c.place).put("widget", c.widget).put("widgetId", c.widgetId).put("rows", c.rows)
        }).toString()

        fun read(s: String): List<Card> = if (s.isEmpty()) emptyList() else try {
            val a = JSONArray(s)
            (0 until a.length()).map(a::getJSONObject).map { o ->
                val b = o.optJSONArray("buttons") ?: JSONArray()
                Card(o.optString("title"), Launchable.parse(o.optString("main")), (0 until b.length()).mapNotNull { Launchable.parse(b.optString(it)) }.take(MAX_BUTTONS), o.optString("shown", ALWAYS), o.optInt("from"), o.optInt("to"), o.optString("having"), o.optString("widget"), o.optInt("widgetId", -1), o.optInt("rows", 2).coerceIn(1, 6),
                    days = o.optString("days").mapNotNull { it.digitToIntOrNull()?.takeIf { d -> d in 1..7 } }.toSet(), place = o.optString("place"))
            }
        } catch (_: JSONException) { emptyList() }
    }
}
