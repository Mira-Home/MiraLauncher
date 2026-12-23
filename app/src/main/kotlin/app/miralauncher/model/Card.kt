package app.miralauncher.model

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A card the user made: something to open, and a few buttons. Times are minutes after midnight. */
data class Card(val title: String = "", val main: Launchable? = null, val buttons: List<Launchable> = emptyList(), val shown: String = ALWAYS, val from: Int = 8 * 60, val to: Int = 17 * 60) {
    /** Whether it belongs on the screen at [minute], given what is plugged in. Hours may run past midnight. */
    fun due(minute: Int, headphones: Boolean, charging: Boolean) = when (shown) {
        HOURS -> if (from <= to) minute in from until to else minute >= from || minute < to
        HEADPHONES -> headphones
        CHARGING -> charging
        else -> true
    }

    companion object {
        const val ALWAYS = "ALWAYS"; const val HOURS = "HOURS"; const val HEADPHONES = "HEADPHONES"; const val CHARGING = "CHARGING"
        const val MAX_BUTTONS = 6

        fun write(all: List<Card>): String = if (all.isEmpty()) "" else JSONArray(all.map { c ->
            JSONObject().put("title", c.title).put("main", c.main?.serialize().orEmpty()).put("buttons", JSONArray(c.buttons.map { it.serialize() })).put("shown", c.shown).put("from", c.from).put("to", c.to)
        }).toString()

        fun read(s: String): List<Card> = if (s.isEmpty()) emptyList() else try {
            val a = JSONArray(s)
            (0 until a.length()).map(a::getJSONObject).map { o ->
                val b = o.optJSONArray("buttons") ?: JSONArray()
                Card(o.optString("title"), Launchable.parse(o.optString("main")), (0 until b.length()).mapNotNull { Launchable.parse(b.optString(it)) }.take(MAX_BUTTONS), o.optString("shown", ALWAYS), o.optInt("from"), o.optInt("to"))
            }
        } catch (_: JSONException) { emptyList() }
    }
}
