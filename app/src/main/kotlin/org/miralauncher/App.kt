package org.miralauncher

import android.app.Application
import android.content.Context
import org.miralauncher.apps.AppRepo
import org.miralauncher.icons.Icons
import org.miralauncher.model.Prefs
import org.miralauncher.model.Store

class App : Application() {
    val prefs by lazy { Prefs(this) }
    val store by lazy { Store(this) }
    val apps by lazy { AppRepo(this) }
    val icons by lazy { Icons(this) }

    /** Called when settings or layout were changed outside the launcher screen. */
    val listeners = LinkedHashSet<() -> Unit>()
    fun changed() = listeners.toList().forEach { it() }

    companion object {
        fun of(c: Context) = c.applicationContext as App
    }
}
