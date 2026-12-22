package org.quoinlauncher

import android.app.Application
import android.content.Context
import org.quoinlauncher.apps.AppRepo
import org.quoinlauncher.icons.Icons
import org.quoinlauncher.model.Prefs
import org.quoinlauncher.model.Store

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
