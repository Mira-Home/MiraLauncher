package app.miralauncher

import android.content.Context
import android.view.View
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment

/** Text from res/values/strings.xml in the user's language. No user-visible text is written in code. */
fun Context.str(@StringRes id: Int, vararg a: Any): String = if (a.isEmpty()) getString(id) else getString(id, *a)
fun View.str(@StringRes id: Int, vararg a: Any): String = context.str(id, *a)
fun Fragment.str(@StringRes id: Int, vararg a: Any): String = requireContext().str(id, *a)

/** Text with a count in it, in the right plural form. */
fun Context.count(@PluralsRes id: Int, n: Int): String = resources.getQuantityString(id, n, n)
fun Fragment.count(@PluralsRes id: Int, n: Int): String = requireContext().count(id, n)

/** Opens a file that the user has chosen, to write to. The app that keeps it can fail in any way, which always comes as an IOException. */
@Suppress("TooGenericExceptionCaught")
fun android.content.ContentResolver.overwrite(to: android.net.Uri, write: (java.io.OutputStream) -> Unit) = try {
    (openOutputStream(to, "wt") ?: throw java.io.IOException("nothing there")).use(write)
} catch (e: RuntimeException) { throw java.io.IOException(e.message, e) }
