package app.miralauncher

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.widget.EditText
import app.miralauncher.TestPhone.install
import app.miralauncher.TestPhone.launcher
import app.miralauncher.TestPhone.picture
import app.miralauncher.TestPhone.press
import app.miralauncher.TestPhone.settle
import app.miralauncher.TestPhone.shown
import app.miralauncher.TestPhone.texts
import app.miralauncher.model.P
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Contacts in the search. A phone with thousands of them answers slowly, and must not hold up the typing. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class PeopleTest {
    class Contacts : ContentProvider() {
        @Volatile var on = false; @Volatile var fails = false; val asked = java.util.Collections.synchronizedList(ArrayList<String>()); val names = listOf("Kim Example", "Kimberley Sample", "Robin Example")
        override fun onCreate() = true
        override fun query(u: Uri, columns: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor {
            asked += u.lastPathSegment!!; on = on || Thread.currentThread() === android.os.Looper.getMainLooper().thread; if (fails) throw IllegalStateException("no storage")
            return MatrixCursor(columns).apply { names.forEachIndexed { i, n -> if (n.contains(u.lastPathSegment!!, true)) addRow(arrayOf<Any>(i + 1L, "key$i", n)) } }
        }
        override fun getType(u: Uri): String? = null
        override fun insert(u: Uri, v: ContentValues?): Uri? = throw AssertionError("Mira only reads")
        override fun delete(u: Uri, s: String?, a: Array<String>?): Int = throw AssertionError("Mira only reads")
        override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int = throw AssertionError("Mira only reads")
    }
    private val app get() = TestPhone.app
    private lateinit var contacts: Contacts
    @Before fun start() { contacts = Robolectric.buildContentProvider(Contacts::class.java).create("com.android.contacts").get() }
    private fun loaded() { repeat(40) { Thread.sleep(5); settle() } }

    @Test fun searchFindsPeople() {
        install("t.kit" to "Kitchen timer")
        launcher { a ->
            a.openSearch("kim"); loaded(); assertTrue("not without permission", contacts.asked.isEmpty())
            app.prefs[P.searchContacts] = true; shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS); a.closeSearch(); settle()
            a.openSearch("ki"); loaded(); a.picture("search-people"); assertTrue("${a.texts()}", a.texts().containsAll(listOf("Kim Example", "Kimberley Sample"))); assertFalse("Robin Example" in a.texts())
            val field = a.shown().filterIsInstance<EditText>().first()
            field.setText("kimb"); settle(); assertTrue("stays while the others are looked up", "Kimberley Sample" in a.texts()); assertFalse("Kim Example" in a.texts())
            field.setText("k"); loaded(); assertFalse("one letter says little", "Kim Example" in a.texts())
            field.setText("robin"); loaded(); assertFalse("never while the screen waits", contacts.on); a.press("Robin Example")
            assertEquals("content://com.android.contacts/contacts/lookup/key2/3", generateSequence { shadowOf(a).nextStartedActivity }.last { it.action == Intent.ACTION_VIEW }.dataString)
        }
    }

    @Test fun trouble() {
        app.prefs[P.searchContacts] = true; shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS); contacts.fails = true
        launcher { a -> a.openSearch("kim"); loaded(); assertTrue(contacts.asked.isNotEmpty()); assertFalse("Kim Example" in a.texts()) }
    }
}
