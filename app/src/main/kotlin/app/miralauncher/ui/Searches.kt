package app.miralauncher.ui

import android.content.Context

/** The last searches, newest first. They are no setting: they are in no backup and in no report, and leave the phone in no other way. */
object Searches {
    private const val FILE = "searches"
    private const val KEPT = 8
    private fun file(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun all(c: Context): List<String> = file(c).getString(FILE, "").orEmpty().lines().filter(String::isNotEmpty)
    fun add(c: Context, words: String) {
        val q = words.trim().replace('\n', ' '); if (q.length < 2) return
        file(c).edit().putString(FILE, (listOf(q) + all(c).filter { !it.equals(q, true) }).take(KEPT).joinToString("\n")).apply()
    }
    fun forget(c: Context) = file(c).edit().clear().apply()
}
