package app.miralauncher.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract.Contacts
import app.miralauncher.App
import app.miralauncher.icons.Pictures
import app.miralauncher.model.P
import app.miralauncher.model.Prefs
import android.util.LruCache
import java.util.concurrent.Executors

/** Somebody among the contacts. [picture] is where their photo is, if there is one. */
class Person(val name: String, private val at: Uri, val picture: Uri?) {
    fun open(): Intent = Intent(Intent.ACTION_VIEW, at)

    companion object {
        const val MOST = 4
        private val reader = Executors.newSingleThreadExecutor()
        private val main = Handler(Looper.getMainLooper())
        /** What is looked for now. What was typed before that need not be looked for any more. */
        @Volatile private var wanted = ""

        fun allowed(c: Context, p: Prefs) = p[P.searchContacts] && c.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

        /** Asks the phone's contacts, which can take a while where there are many. Nothing of it is kept. */
        fun find(c: Context, q: String, then: (List<Person>) -> Unit) {
            val app = c.applicationContext; wanted = q
            reader.execute {
                if (q != wanted) return@execute
                val found = try { read(app, q) } catch (e: RuntimeException) { android.util.Log.w("Mira", "The contacts cannot be read", e); emptyList() }
                main.post { if (q == wanted) then(found) }
            }
        }

        /** The photo of somebody who was found with [q], cut to the icon shape, or null if it cannot be read. */
        fun photo(c: Context, q: String, at: Uri, known: LruCache<Uri, Bitmap>, then: (Bitmap?) -> Unit) {
            val app = c.applicationContext as App
            reader.execute {
                if (q != wanted) return@execute
                val b = known[at] ?: try { app.icons.photo(Pictures.read(app.contentResolver, at) { w, h -> minOf(w, h) / app.icons.size }).also { known.put(at, it) } } catch (e: Exception) { android.util.Log.w("Mira", "A photo cannot be read", e); null }
                main.post { then(b) }
            }
        }

        internal fun read(c: Context, q: String): List<Person> {
            val found = ArrayList<Person>()
            c.contentResolver.query(Uri.withAppendedPath(Contacts.CONTENT_FILTER_URI, Uri.encode(q)), arrayOf(Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY, Contacts.PHOTO_URI), null, null, null)?.use { r ->
                while (r.moveToNext() && found.size < MOST) found += Person(r.getString(2) ?: continue, Contacts.getLookupUri(r.getLong(0), r.getString(1)) ?: continue, r.getString(3)?.let(Uri::parse))
            }
            return found
        }
    }
}
