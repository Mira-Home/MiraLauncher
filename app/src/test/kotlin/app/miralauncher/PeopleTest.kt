package app.miralauncher

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.widget.EditText
import android.widget.ImageView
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

private const val BLUE = 0xFF2255CC.toInt()

/** Contacts in the search. A phone with thousands of them answers slowly, and must not hold up the typing. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class PeopleTest {
    class Contacts : ContentProvider() {
        @Volatile var on = false; @Volatile var fails = false; val asked = java.util.Collections.synchronizedList(ArrayList<String>()); val names = listOf("Kim Example", "Kimberley Sample", "Robin Example")
        override fun onCreate() = true
        override fun query(u: Uri, columns: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor {
            asked += u.lastPathSegment!!; on = on || Thread.currentThread() === android.os.Looper.getMainLooper().thread; if (fails) throw IllegalStateException("no storage")
            return MatrixCursor(columns).apply { names.forEachIndexed { i, n -> if (n.contains(u.lastPathSegment!!, true)) addRow(arrayOf<Any?>(i + 1L, "key$i", n, photos[n])) } }
        }
        /** Where the photo of each is. The last one cannot be read. */
        val photos = HashMap<String, String?>(); @Volatile var hold: java.util.concurrent.CountDownLatch? = null; val read = java.util.concurrent.atomic.AtomicInteger()
        override fun openAssetFile(u: Uri, mode: String): android.content.res.AssetFileDescriptor {
            on = on || Thread.currentThread() === android.os.Looper.getMainLooper().thread; hold?.await(20, java.util.concurrent.TimeUnit.SECONDS); read.incrementAndGet(); if (u.lastPathSegment == "broken") throw java.io.FileNotFoundException("gone")
            val f = java.io.File.createTempFile("photo", ".png"); f.outputStream().use { o -> Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888).apply { eraseColor(BLUE) }.compress(Bitmap.CompressFormat.PNG, 100, o) }
            return android.content.res.AssetFileDescriptor(android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY), 0, f.length())
        }
        override fun getType(u: Uri): String? = null
        override fun insert(u: Uri, v: ContentValues?): Uri? = throw AssertionError("Mira only reads")
        override fun delete(u: Uri, s: String?, a: Array<String>?): Int = throw AssertionError("Mira only reads")
        override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int = throw AssertionError("Mira only reads")
    }
    private val app get() = TestPhone.app
    private lateinit var contacts: Contacts
    @Before fun start() { contacts = Robolectric.buildContentProvider(Contacts::class.java).create("com.android.contacts").get() }
    private fun until(what: String, so: () -> Boolean) { repeat(400) { settle(); if (so()) return; Thread.sleep(10) }; fail(what) }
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

    /** Each line has the photo that is in the contacts, in the icon shape. Whoever has none keeps the sign for a person. */
    @Test fun theyHaveTheirPhotos() {
        install("t.kit" to "Kitchen timer"); app.prefs[P.searchContacts] = true; app.prefs[P.iconShape] = "SQUIRCLE"; shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS)
        contacts.photos["Kim Example"] = "content://com.android.contacts/display_photo/1"; contacts.photos["Robin Example"] = "content://com.android.contacts/display_photo/broken"; contacts.hold = java.util.concurrent.CountDownLatch(1)
        launcher { a ->
            fun line(name: String) = a.shown().filterIsInstance<android.widget.TextView>().first { it.text.toString() == name }.let { it.parent.parent as android.view.ViewGroup }
            fun picture(name: String) = (line(name).getChildAt(0) as ImageView).let { v -> Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { v.draw(android.graphics.Canvas(it)) } }
            fun middle(name: String) = picture(name).let { it.getPixel(it.width / 2, it.height / 4) }
            fun sign(name: String) = picture(name).let { b -> (0 until b.width).any { x -> (0 until b.height).any { y -> b.getPixel(x, y) ushr 24 > 200 } } }
            a.openSearch("kim"); loaded(); assertTrue("the names do not wait for the photos", a.texts().containsAll(listOf("Kim Example", "Kimberley Sample"))); assertEquals("nothing there yet", 0, middle("Kim Example")); val before = line("Kim Example").height
            contacts.hold!!.countDown(); until("the photo is there") { middle("Kim Example") == BLUE }; a.picture("search-photos"); assertEquals("nothing jumps", before, line("Kim Example").height)
            picture("Kim Example").let { assertEquals("in the icon shape", 0, it.getPixel(1, 1) ushr 24); assertEquals("and not squeezed", BLUE, it.getPixel(it.width / 2, it.height - it.height / 8)) }
            assertTrue("a sign for the other one", sign("Kimberley Sample")); assertNotEquals(BLUE, middle("Kimberley Sample"))
            val field = a.shown().filterIsInstance<EditText>().first(); field.setText("kim e"); settle(); assertEquals("there at once while one types on", BLUE, middle("Kim Example")); loaded(); assertEquals("read only once", 1, contacts.read.get())
            field.setText("robin"); loaded(); assertTrue("one that cannot be read has the sign", sign("Robin Example")); assertFalse("never while the screen waits", contacts.on)
        }
    }

    @Test fun trouble() {
        app.prefs[P.searchContacts] = true; shadowOf(app).grantPermissions(Manifest.permission.READ_CONTACTS); contacts.fails = true
        launcher { a -> a.openSearch("kim"); loaded(); assertTrue(contacts.asked.isNotEmpty()); assertFalse("Kim Example" in a.texts()) }
    }
}
