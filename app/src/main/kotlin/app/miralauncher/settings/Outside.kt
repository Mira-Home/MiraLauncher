package app.miralauncher.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import app.miralauncher.R
import app.miralauncher.str

/** Asks another app for a file or a picture. Not every phone has one that can do that, and some keep it to themselves: then the user is told, and this is false. */
internal fun <I> ActivityResultLauncher<I>.ask(c: Context, what: I): Boolean =
    try { launch(what); true } catch (_: ActivityNotFoundException) { none(c) } catch (_: SecurityException) { none(c) }

private fun none(c: Context): Boolean { Toast.makeText(c, c.str(R.string.no_app_for_files), Toast.LENGTH_LONG).show(); return false }
