package app.miralauncher

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.widget.EditText
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.model.P
import app.miralauncher.ui.Event
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.TimeZone

/** Upcoming events in the search. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class EventTest {
    class Calendar : ContentProvider() {
        val rows = ArrayList<Array<Any?>>(); var asked = 0
        override fun onCreate() = true
        override fun query(u: Uri, columns: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor { asked++; return MatrixCursor(columns).apply { rows.sortedBy { it[3] as Long }.forEach(::addRow) } }
        override fun getType(u: Uri): String? = null
        override fun insert(u: Uri, v: ContentValues?): Uri? = throw AssertionError("Mira only reads")
        override fun delete(u: Uri, s: String?, a: Array<String>?): Int = throw AssertionError("Mira only reads")
        override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int = throw AssertionError("Mira only reads")
    }
    private val app get() = TestPhone.app
    private lateinit var calendar: Calendar
    private val zone = TimeZone.getDefault()
    private val hour = 3_600_000L; private val day = 24 * hour

    @Before fun start() { calendar = Robolectric.buildContentProvider(Calendar::class.java).create("com.android.calendar").get() }
    @After fun end() = TimeZone.setDefault(zone)

    private fun event(id: Long, title: String?, begin: Long, end: Long = begin + hour, place: String? = null, allDay: Int = 0, status: Int? = 1, answer: Int = 0) { calendar.rows += arrayOf(id, title, place, begin, end, allDay, status, answer) }

    @Test fun onlyWhatIsComing() {
        val now = 1_800_000_000_000L
        event(1, "Over", now - 2 * hour); event(2, "Going on", now - hour / 2); event(3, "Weekly", now + 9 * day); event(3, "Weekly", now + 2 * day)
        event(4, "Cancelled", now + hour, status = 2); event(5, "Declined", now + hour, answer = 2); event(6, null, now + hour); event(7, "No status", now + 3 * day, status = null)
        val found = Event.read(app, now)
        assertEquals(listOf("Going on", "Weekly", "No status"), found.map { it.title }); assertEquals("the next time it happens", now + 2 * day, found[1].begin)
    }

    /** Days that last all day are midnight to midnight in UTC, but end when the day does where the phone is. */
    @Test fun wholeDaysFollowThePhonesClock() {
        val midnight = 1_800_000_000_000L / day * day
        event(1, "Birthday", midnight, midnight + day, allDay = 1)
        for ((where, offset) in listOf("GMT+10:00" to 10, "GMT-08:00" to -8)) {
            TimeZone.setDefault(TimeZone.getTimeZone(where)); val over = midnight + day - offset * hour
            assertEquals(where, 1, Event.read(app, over - 1).size); assertEquals(where, 0, Event.read(app, over + 1).size)
            val about = Event.read(app, over - 1).single().about(app)
            assertTrue("$where: $about", "${java.time.Instant.ofEpochMilli(midnight).atZone(java.time.ZoneOffset.UTC).dayOfMonth}" in about); assertFalse("no time of day: $about", ":" in about)
        }
    }

    private fun loaded() { repeat(100) { Thread.sleep(5); settle() } }

    @Test fun searchFindsEvents() {
        val at = System.currentTimeMillis() + 3 * day
        event(8, "Dentist", at, place = "Main Street 5"); event(9, "Dinner with Kim", at + hour)
        launcher { a ->
            fun search(q: String) { a.openSearch(q); loaded() }
            search("dentist"); assertEquals("off until turned on", 0, calendar.asked); a.closeSearch(); settle()
            app.prefs[P.searchCalendar] = true
            search("dentist"); assertEquals("not without permission", 0, calendar.asked); assertFalse("Dentist" in a.texts()); a.closeSearch(); settle()
            shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
            search("dentist"); assertTrue("${a.texts()}", "Dentist" in a.texts()); assertTrue(a.texts().any { it.endsWith(" · Main Street 5") }); a.picture("search-events")
            val field = a.shown().filterIsInstance<EditText>().first()
            field.setText("main street"); settle(); assertTrue("by its place", "Dentist" in a.texts())
            field.setText("kim"); settle(); assertTrue("Dinner with Kim" in a.texts()); assertFalse("Dentist" in a.texts())
            field.setText("d"); settle(); assertFalse("one letter says little", "Dentist" in a.texts()); assertEquals("read once", 1, calendar.asked)
            field.setText("dentist"); settle(); a.press("Dentist")
            val sent = generateSequence { shadowOf(a).nextStartedActivity }.last()
            assertEquals(Intent.ACTION_VIEW, sent.action); assertEquals("content://com.android.calendar/events/8", sent.dataString); assertEquals(at, sent.getLongExtra("beginTime", 0))
        }
    }
}
