package app.miralauncher.settings

import android.content.Context
import android.widget.Toast
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.model.Pref
import app.miralauncher.online.Net
import app.miralauncher.online.Online
import app.miralauncher.online.Place
import app.miralauncher.str
import app.miralauncher.ui.TextField

/** Nothing leaves the phone before the user has read what that would be and said yes. */
object GoOnline {
    /** Asks for that yes and then, unless there is one, for a place. [yes] comes after the first, [done] once there is a place. [here]: whether the page is still there to ask on. */
    fun ask(c: Context, what: Online, name: Int, tells: Int, x: Pref<String>, here: () -> Boolean, yes: () -> Unit = {}, done: () -> Unit) =
        may(c, what, name, tells, yes) { if (Place.read(App.of(c).prefs[x]) == null) place(c, what, x, here, done) else done() }

    /** [next] once the user has said yes to it, now or before. */
    fun may(c: Context, what: Online, name: Int, tells: Int, yes: () -> Unit = {}, next: () -> Unit) {
        if (what.allowed(c)) next()
        else Question(c).setTitle(c.str(name)).setMessage(c.str(tells)).setNegativeButton(android.R.string.cancel, null).setPositiveButton(c.str(R.string.go_online)) { _, _ -> what.allow(c, true); yes(); next() }.show()
    }

    /** Asks for a place by name, and which of those found is meant. */
    fun place(c: Context, what: Online, x: Pref<String>, here: () -> Boolean, done: () -> Unit) = place(c, what, here) { Net.forget(App.of(c), what); App.of(c).prefs[x] = it.write(); done() }
    fun place(c: Context, what: Online, here: () -> Boolean, found: (Place) -> Unit) {
        val field = TextField(c).apply { id = R.id.place_name; hint = c.str(R.string.place_hint); setSingleLine() }
        Question(c).setTitle(c.str(R.string.choose_place)).setView(field).setNegativeButton(android.R.string.cancel, null).setPositiveButton(c.str(R.string.search)) { _, _ ->
            val name = field.text.toString().trim(); val app = App.of(c)
            if (name.length > 1) Place.find(app, what, name) { all ->
                if (!here()) Unit
                else if (all.isNullOrEmpty()) Toast.makeText(c, c.str(if (all == null) R.string.no_answer else R.string.no_place), Toast.LENGTH_LONG).show()
                else Question(c).setTitle(c.str(R.string.place_source)).setItems(all.map { it.name }.toTypedArray()) { _, k -> found(all[k]) }.show()
            }
        }.show()
    }
}
