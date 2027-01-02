package app.miralauncher.backup

import android.content.ComponentName
import android.content.Context
import android.util.Base64
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import app.miralauncher.R
import app.miralauncher.backup.NovaReader.readLimited
import app.miralauncher.model.*
import app.miralauncher.str

/** Mira's own backup: a zip holding one documented JSON file, followed by the themes the user keeps. */
object MiraBackup {
    private const val ENTRY = "mira.json"
    private const val THEMES = "themes/"
    /** What there is to know about the one in use. */
    private const val WORN = "theme-in-use/"
    private const val FONTS = "fonts/"
    /** Older versions of Mira take a file for a whole backup, and would empty what it leaves out. The higher number makes them refuse it. */
    private const val VERSION = 2

    /** What a file holds. The grid goes with the layout, as things have their places on it. */
    enum class Part { ALL, LAYOUT, SETTINGS }

    private fun Snapshot.only(part: Part) = when (part) {
        Part.ALL -> this
        Part.LAYOUT -> with(prefs.filterKeys { it in Store.LAYOUT_KEYS || it in Store.DRAWER_KEYS })
        Part.SETTINGS -> Snapshot(emptyList(), emptyList(), emptySet(), emptyList(), prefs.filterKeys { it !in Store.LAYOUT_KEYS && it !in Store.DRAWER_KEYS })
    }

    /** [here] is for a file that never leaves this phone, where widgets can keep the numbers that Android gave them. */
    fun write(s: Snapshot, out: OutputStream, part: Part = Part.ALL, themes: Map<String, ByteArray> = emptyMap(), worn: Map<String, ByteArray> = emptyMap(), here: Boolean = false, fonts: Map<String, ByteArray> = emptyMap()) = ZipOutputStream(out).use { zip ->
        fun entry(name: String, body: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(body); zip.closeEntry() }
        entry(ENTRY, toJson(s.only(part), part, here).toString(1).toByteArray())
        if (part != Part.LAYOUT) { themes.forEach { (name, body) -> entry(THEMES + name, body) }; worn.forEach { (name, body) -> entry(WORN + name, body) }; fonts.forEach { (name, body) -> entry(FONTS + name, body) } }
    }

    /** Opens either format, deciding by content rather than by file extension. */
    fun readAny(context: Context, input: InputStream, here: Boolean = false): ImportResult {
        val bytes = input.use { it.readLimited(context) }
        return try {
            read(context, bytes, here)
        } catch (e: BackupException) {
            throw e
        } catch (e: IOException) {
            throw BackupException(context.str(R.string.error_archive_damaged), e)
        } catch (e: IllegalArgumentException) { // a damaged file name inside the archive
            throw BackupException(context.str(R.string.error_archive_damaged), e)
        }
    }

    private fun read(context: Context, bytes: ByteArray, here: Boolean): ImportResult {
        if (NovaReader.isZip(bytes)) ZipInputStream(bytes.inputStream()).use { zip ->
            val first = zip.nextEntry
            if (first?.name == ENTRY) {
                val part: Part
                val s = try {
                    val o = JSONObject(String(zip.readLimited(context)))
                    part = Part.valueOf(o.optString("part", Part.ALL.name)); fromJson(context, o, here)
                } catch (e: JSONException) {
                    throw BackupException(context.str(R.string.error_mira_damaged), e)
                } catch (e: IllegalArgumentException) {
                    throw BackupException(context.str(R.string.error_mira_damaged), e)
                }
                val themes = ArrayList<ByteArray>(); val worn = HashMap<String, ByteArray>(); val fonts = LinkedHashMap<String, ByteArray>()
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.name.startsWith(THEMES)) themes += zip.readLimited(context) else if (e.name.startsWith(WORN)) worn[e.name.removePrefix(WORN)] = zip.readLimited(context) else if (e.name.startsWith(FONTS)) fonts[e.name.removePrefix(FONTS)] = zip.readLimited(context)
                }
                return ImportResult(s, hasLayout = part != Part.SETTINGS, hasSettings = part != Part.LAYOUT, notes = emptyList(), unmapped = emptyMap(), themes = themes, worn = worn, fonts = fonts)
            }
        }
        LawnchairBackup.read(context, bytes)?.let { return it }
        if (NovaJson.looksLike(bytes)) return NovaJson.read(context, bytes)
        return NovaMapper.map(context, NovaReader.read(context, bytes.inputStream()))
    }

    private fun b64(b: ByteArray?) = b?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
    private fun JSONObject.strOrNull(k: String): String? = if (isNull(k)) null else getString(k)
    private fun JSONObject.bytes(k: String) = strOrNull(k)?.let { Base64.decode(it, Base64.NO_WRAP) }
    private fun <T> JSONArray.map(f: (JSONObject) -> T) = (0 until length()).map { f(getJSONObject(it)) }
    private fun JSONArray.strings() = (0 until length()).map { getString(it) }

    private fun toJson(s: Snapshot, part: Part, here: Boolean) = JSONObject().apply {
        put("version", if (part == Part.ALL) 1 else VERSION); if (part != Part.ALL) put("part", part.name)
        put("items", JSONArray(s.items.map { i ->
            JSONObject().apply {
                put("id", i.id); put("type", i.type.name); put("container", i.container); put("screen", i.screen)
                put("x", i.x.toDouble()); put("y", i.y.toDouble()); put("w", i.w.toDouble()); put("h", i.h.toDouble())
                put("rank", i.rank); put("title", i.title); put("customTitle", i.customTitle)
                put("target", i.target?.serialize()); put("icon", b64(i.icon)); put("customIcon", i.customIcon)
                put("swipeUp", i.swipeUp?.serialize()); put("swipeDown", i.swipeDown?.serialize()); put("swipeToOpen", i.swipeToOpen)
                put("provider", i.provider?.flattenToString()); put("profile", i.profile); put("link", i.link); i.side?.let { put("side", it.toString()) }; i.look?.let { put("look", it) }; if (i.sorted) put("sorted", true); if (here) put("widgetId", i.widgetId)
            }
        }))
        put("groups", JSONArray(s.groups.map { g ->
            JSONObject().apply {
                put("id", g.id); put("title", g.title); put("type", g.type.name); put("order", g.order)
                put("hideFromAll", g.hideFromAll); put("apps", JSONArray(g.apps)); put("icon", b64(g.icon)); if (g.sorted) put("sorted", true)
            }
        }))
        put("hidden", JSONArray(s.hidden.toList()))
        put("overrides", JSONArray(s.overrides.map { JSONObject().apply { put("app", it.key); put("title", it.title); put("icon", b64(it.icon)) } }))
        put("settings", JSONObject().apply { s.prefs.forEach { (k, v) -> put(k, if (v is Set<*>) JSONArray(v) else if (k == P.cards.key && !here) Card.unbound(v as String) else v) } })
    }

    private fun fromJson(context: Context, o: JSONObject, here: Boolean): Snapshot {
        if (o.getInt("version") > VERSION) throw BackupException(context.str(R.string.error_newer))
        val items = o.getJSONArray("items").map { j ->
            Item(
                j.getLong("id"), ItemType.valueOf(j.getString("type")), j.getLong("container"), j.getInt("screen"),
                j.getDouble("x").toFloat(), j.getDouble("y").toFloat(), j.getDouble("w").toFloat(), j.getDouble("h").toFloat(),
                j.getInt("rank"), j.getString("title"), j.getBoolean("customTitle"), Launchable.parse(j.strOrNull("target")),
                j.bytes("icon"), j.getBoolean("customIcon"), Launchable.parse(j.strOrNull("swipeUp")), Launchable.parse(j.strOrNull("swipeDown")),
                j.getBoolean("swipeToOpen"), if (here) j.optInt("widgetId", -1) else -1, j.strOrNull("provider")?.let(ComponentName::unflattenFromString), j.getLong("profile"), j.optLong("link"), j.strOrNull("look"), Seat.read(j.strOrNull("side")), j.optBoolean("sorted"),
            )
        }
        val groups = o.getJSONArray("groups").map { j ->
            Group(j.getLong("id"), j.getString("title"), GroupType.valueOf(j.getString("type")), j.getInt("order"), j.getBoolean("hideFromAll"), j.getJSONArray("apps").strings(), j.bytes("icon"), j.optBoolean("sorted"))
        }
        val settings = o.getJSONObject("settings")
        val prefs = HashMap<String, Any>()
        for (k in settings.keys()) when (val v = settings.get(k)) {
            is JSONArray -> prefs[k] = v.strings().toSet()
            is Int, is Boolean, is String -> prefs[k] = v
        }
        // What was never touched is not in the file, but the grid that things have their places on has to come with them all the same.
        if (o.optString("part") != Part.SETTINGS.name) P.all.forEach { p -> if (p.key in Store.LAYOUT_KEYS) prefs.putIfAbsent(p.key, p.default) }
        return Snapshot(items, groups, o.getJSONArray("hidden").strings().toSet(),
            o.getJSONArray("overrides").map { AppOverride(it.getString("app"), it.strOrNull("title"), it.bytes("icon")) }, prefs)
    }
}
