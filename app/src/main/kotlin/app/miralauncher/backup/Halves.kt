package app.miralauncher.backup

import app.miralauncher.App
import app.miralauncher.alive.Film
import app.miralauncher.settings.Paper
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale

/**
 * The theme in use, if it looks different in the dark. The settings always are those of the half that is on. What is kept here are the ones that
 * differ, for both halves, so that Mira can go from one to the other. If the user changes one of them, that holds for the half it was changed in,
 * and for all other settings a change holds for both.
 */
internal class Halves(private val app: App) {
    private val dir = File(app.filesDir, "theme-halves")
    private val file = File(dir, "halves.json")
    val exist get() = file.exists()

    private fun read(): JSONObject? = try { if (exist) JSONObject(file.readText()) else null } catch (_: JSONException) { null } catch (_: IOException) { null }
    private fun write(o: JSONObject) { dir.mkdirs(); val f = File(dir, "part"); f.writeText(o.toString()); if (!f.renameTo(file)) throw IOException(file.name) }
    private fun half(dark: Boolean) = if (dark) "dark" else "day"
    fun forget() = synchronized(LOCK) { dir.deleteRecursively(); Unit }

    /** To be called before [t] is put on, with the settings there are until then. */
    fun split(t: Theme, dark: Boolean, was: Map<String, Any>, /** Says of an icon pack that it is not on this phone. */ lacks: (Any?) -> Boolean) = synchronized(LOCK) {
        dir.deleteRecursively(); val d = t.dark ?: return@synchronized
        val keys = d.settings.keys.filter { it in ThemeFile.keys && it !in Themes.MODE && t.settings[it] != d.settings[it] }
        // Next to each value is the one that the theme has, if it has any, as the user may change the first. A pack that is still to come has a third note.
        fun side(s: Map<String, Any>) = JSONObject().apply { for (k in keys) put(k, JSONArray(s[k].let { v ->
            if (v == null) listOf(Themes.json(was[k])) else if (k == PACK && lacks(v)) listOf(Themes.json(was[k]), v, true) else listOf(Themes.json(v), Themes.json(v))
        })) }
        val o = JSONObject().put("isDark", dark).put("day", side(t.settings)).put("dark", side(d.settings))
        if (d.painted != t.painted || !(d.wallpaper contentEquals t.wallpaper)) for ((n, x) in listOf(false to t, true to d)) {
            o.put(half(n) + "Paper", x.painted ?: ""); x.wallpaper?.let { dir.mkdirs(); File(dir, half(n)).writeBytes(it) }
        }
        write(o)
    }

    /** Whether the wallpaper that the theme brought is still there. */
    val hung get() = read()?.let { it.has("hung") && it.get("hung").toString() == present() } == true
    /** What tells the wallpaper there is now from others: its number, or for Mira's live one what that shows. */
    private fun present() = if (Film.on(app)) Film.now(app).run { painted ?: file!!.name } else Paper.present(app)?.toString()
    /** Notes that the theme's wallpaper hangs now. Without that, the wallpaper is the user's business. */
    fun hangs() = synchronized(LOCK) { read()?.let { o -> if (o.has("dayPaper")) present()?.let { write(o.put("hung", it)) } } }

    /**
     * Goes over to the other half if it is time for it. [note] is what a theme has changed, for going back, as [Themes] keeps it: it is told about
     * the settings that are the theme's from now on. [lacks] is as above.
     */
    fun turn(dark: Boolean, note: JSONObject?, lacks: (Any?) -> Boolean): Map<String, Any?>? = synchronized(LOCK) {
        val o = read() ?: return null; if (o.getBoolean("isDark") == dark) return null
        val from = o.getJSONObject(half(!dark)); val to = o.getJSONObject(half(dark)); val now = app.prefs.snapshot(); val next = HashMap<String, Any?>()
        for (k in to.keys()) {
            val a = from.optJSONArray(k) ?: continue; val b = to.getJSONArray(k); val theirs = Themes.json(now[k])
            // Whoever has chosen something else does not wait for a pack any more.
            if ("$theirs" != "${a.get(0)}") { a.put(0, theirs); a.remove(2) }
            if (b.length() > 2 && !lacks(b.get(1))) { b.put(0, b.get(1)); b.remove(2) }
            if (note != null) { val before = note.optJSONArray(k)?.get(0) ?: theirs; if (b.length() > 1) note.put(k, JSONArray(listOf(before, b.get(1)))) else note.remove(k) }
            next[k] = Themes.value(b.get(0))
        }
        write(o.put("isDark", dark)); next
    }

    /** If the halves differ in their icon pack: the one that this half waits for, or none. */
    fun pack(dark: Boolean): String? = read()?.optJSONObject(half(dark))?.optJSONArray(PACK)?.let { if (it.length() > 2) it.optString(1) else "" }
    /** The settings of the half that is not on, where they differ. */
    fun other(): Pair<Boolean, Map<String, Any?>>? = read()?.let { o -> val dark = o.getBoolean("isDark"); val s = o.getJSONObject(half(!dark)); !dark to s.keys().asSequence().associateWith { Themes.value(s.getJSONArray(it).get(0)) } }
    /** The wallpaper for this half: a painted one, or a picture. Both null if there is none, or none that differs. */
    fun paper(dark: Boolean): Pair<String?, ByteArray?> = Pair(read()?.optString(half(dark) + "Paper")?.takeIf { it.isNotEmpty() }?.uppercase(Locale.ROOT), File(dir, half(dark)).takeIf { it.exists() }?.readBytes())

    /** For a backup. The wallpaper itself is none of the settings, so another phone does not have it. */
    fun keep(): Map<String, ByteArray> = read()?.let { o -> o.remove("hung"); mapOf(file.name to o.toString().toByteArray()) + listOf(false, true).mapNotNull { d -> File(dir, half(d)).takeIf { it.exists() }?.let { it.name to it.readBytes() } } }.orEmpty()
    fun put(files: Map<String, ByteArray>) { forget(); dir.mkdirs(); for (n in listOf(file.name, half(false), half(true))) files[n]?.let { File(dir, n).writeBytes(it) } }

    private companion object { val LOCK = Any(); const val PACK = "icon_pack" }
}
