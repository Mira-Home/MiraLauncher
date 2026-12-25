package app.miralauncher.ui

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.text.format.DateUtils
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import java.util.TimeZone
import java.util.concurrent.Executors

/** One event in the calendar. Those that repeat are listed once, with the next time they happen. */
class Event(val id: Long, val title: String, val place: String, val begin: Long, val end: Long, val allDay: Boolean) {
    fun open(): Intent = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(Events.CONTENT_URI, id))
        .putExtra("beginTime", begin).putExtra("endTime", end)

    /** The day, the time unless it lasts all day, and the place. */
    fun about(c: Context): String {
        val day = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL
        // Days are stored as midnight in UTC, wherever the phone is.
        val time = if (allDay) DateUtils.formatDateRange(c, java.util.Formatter(), begin, begin, day, "UTC").toString() else DateUtils.formatDateTime(c, begin, day or DateUtils.FORMAT_SHOW_TIME)
        return listOf(time, place).filter { it.isNotEmpty() }.joinToString(" · ")
    }

    companion object {
        private val reader = Executors.newSingleThreadExecutor()
        private val main = Handler(Looper.getMainLooper())

        fun allowed(c: Context, p: Prefs) = p[P.searchCalendar] && c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

        /** Reads what is coming up within a year. It is kept for as long as the search is open, and nowhere else. */
        fun coming(c: Context, then: (List<Event>) -> Unit) {
            val app = c.applicationContext
            reader.execute { val found = try { read(app, System.currentTimeMillis()) } catch (e: RuntimeException) { android.util.Log.w("Mira", "The calendar cannot be read", e); emptyList() }; main.post { then(found) } }
        }

        internal fun read(c: Context, now: Long): List<Event> {
            val uri = Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, now - DateUtils.DAY_IN_MILLIS); ContentUris.appendId(it, now + 365 * DateUtils.DAY_IN_MILLIS) }.build()
            val columns = arrayOf(Instances.EVENT_ID, Instances.TITLE, Instances.EVENT_LOCATION, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.STATUS, Instances.SELF_ATTENDEE_STATUS)
            val found = ArrayList<Event>()
            c.contentResolver.query(uri, columns, "${Instances.VISIBLE} = 1", null, "${Instances.BEGIN} ASC")?.use { r ->
                while (r.moveToNext()) {
                    if (!r.isNull(6) && r.getInt(6) == Events.STATUS_CANCELED || r.getInt(7) == Attendees.ATTENDEE_STATUS_DECLINED) continue
                    val e = Event(r.getLong(0), r.getString(1)?.trim().orEmpty().ifEmpty { continue }, r.getString(2)?.trim().orEmpty(), r.getLong(3), r.getLong(4), r.getInt(5) == 1)
                    if (e.end - (if (e.allDay) TimeZone.getDefault().getOffset(e.end) else 0) > now) found += e
                }
            }
            return found.distinctBy { it.id }
        }
    }
}
