package app.miralauncher.settings

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import app.miralauncher.App
import app.miralauncher.backup.ThemeFile
import app.miralauncher.model.P

/** What the look was before, step by step, so that whoever tries things out in a studio can always go back. All that is changed at once, or by one move of a slider, is one step. */
class Past private constructor(private val app: App) : SharedPreferences.OnSharedPreferenceChangeListener {
    private val all = P.all.filter { it.key in ThemeFile.keys || it === P.paletteFrom }
    /** Names of apps have the colour that reads best for as long as nobody has chosen one, so there it matters whether one is set. A slider sets what is usual as soon as it is seen, which is no change. */
    private val inks = listOf(P.desktopCell, P.dockCell, P.drawerCell, P.folderCell).map { it.labelColor.key }.toSet()
    private val back = ArrayDeque<Map<String, Any?>>(); private val forth = ArrayDeque<Map<String, Any?>>(); private var now = read()
    private val main = Handler(Looper.getMainLooper()); private val soon = Runnable { note() }
    private var told: (() -> Unit)? = null
    /** What it was when the user came to the studio. */
    private var start = now
    val before: Map<String, Any?> get() = start
    val canReset get() = now != start
    val canUndo get() = back.isNotEmpty(); val canRedo get() = forth.isNotEmpty()

    /** Follows what is changed from now on. What was changed elsewhere since the last time is a step as well. [f] is told whenever there is another one. */
    fun follow(f: () -> Unit) { told = f; app.prefs.sp.registerOnSharedPreferenceChangeListener(this); note() }
    fun leave(f: () -> Unit) { if (told !== f) return; note(); told = null; app.prefs.sp.unregisterOnSharedPreferenceChangeListener(this) }
    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) { if (key == null || all.any { it.key == key }) { main.removeCallbacks(soon); main.postDelayed(soon, PAUSE) } }

    private fun read(): Map<String, Any?> = all.associate { it.key to if (app.prefs.has(it) && (it.key in inks || app.prefs[it] != it.default)) app.prefs[it] else null }
    /** What is new ends a step here. */
    fun note() { main.removeCallbacks(soon); val n = read(); if (n == now) return; back += now; if (back.size > MOST) back.removeFirst(); forth.clear(); now = n; told?.invoke() }
    fun undo() = go(back, forth)
    fun redo() = go(forth, back)
    /** The user has just come to a studio. Whatever was changed before that stays when all is taken back. */
    fun begin() { note(); start = now }
    /** All is as it was when the user came. That is one step too, so it can be undone. */
    fun reset() { note(); if (now == start) return; app.prefs.restore(start); app.icons.refresh(); note() }
    private fun go(from: ArrayDeque<Map<String, Any?>>, to: ArrayDeque<Map<String, Any?>>) {
        note(); val n = from.removeLastOrNull() ?: return; to += now; now = n; app.prefs.restore(n); app.icons.refresh(); main.removeCallbacks(soon); told?.invoke()
    }

    companion object {
        private const val PAUSE = 700L; private const val MOST = 50
        private var one: Past? = null
        fun of(app: App) = one?.takeIf { it.app === app } ?: Past(app).also { one = it }
    }
}
