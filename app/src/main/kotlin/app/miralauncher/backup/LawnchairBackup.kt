package app.miralauncher.backup

import android.content.Context
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.backup.NovaReader.readLimited
import app.miralauncher.model.*
import app.miralauncher.str
import org.json.JSONException
import org.json.JSONObject
import java.util.zip.ZipInputStream

/**
 * Reads a `.lawnchairbackup`: a zip with Android's usual launcher database, settings as XML, more settings in Android's
 * newer DataStore format, and a second database with the drawer's folders.
 */
object LawnchairBackup {
    private const val LAYOUT = "launcher.db"
    private const val XML = "com.android.launcher3.prefs.xml"
    private const val STORE = "preferences.preferences_pb"
    private const val FOLDERS = "preferences"

    /** Null if this is something else. */
    fun read(c: Context, bytes: ByteArray): ImportResult? {
        if (!NovaReader.isZip(bytes)) return null
        val files = HashMap<String, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.name == "info.pb") files[e.name] = ByteArray(0) else if (e.name in setOf(LAYOUT, XML, STORE, FOLDERS)) files[e.name] = zip.readLimited(c)
            }
        }
        if ("info.pb" !in files || LAYOUT !in files) return null
        val old = files[XML]?.let { NovaReader.readPrefs(c, it) }.orEmpty()
        val new = files[STORE]?.let { try { store(it) } catch (_: IndexOutOfBoundsException) { throw BackupException(c.str(R.string.error_settings_damaged)) } }.orEmpty()

        val rows = NovaReader.readDb(c, files.getValue(LAYOUT))["favorites"].orEmpty()
        val r = NovaMapper.map(c, NovaRaw(mapOf("favorites" to rows.map(LauncherSource::dock)), emptyMap()))
        val prefs = HashMap(r.snapshot.prefs); val used = HashSet<String>()
        settings(old, new, prefs, used)

        val names = HashMap<String, String>()
        (old["pref_appNameMap"] as? String)?.let { used += "pref_appNameMap"; try { JSONObject(it).run { for (k in keys()) key(k)?.let { a -> names[a] = getString(k) } } } catch (_: JSONException) { } }
        used += "hidden_apps"
        val hidden = (new["hidden_apps"] as? Set<*>).orEmpty().mapNotNull { key(it.toString()) }.toSet()

        val db = files[FOLDERS]?.takeIf(NovaReader::isSqlite)?.let { try { NovaReader.readDb(c, it, listOf("Folders", "FolderItems"), "folders") } catch (_: BackupException) { null } }.orEmpty()
        val inside = db["folderitems"].orEmpty().sortedBy { it.int("rank") ?: 0 }.groupBy { it.long("folderId") }
        val away = old["pref_hideFolderApps"] as? Boolean ?: true; used += "pref_hideFolderApps"
        val groups = db["folders"].orEmpty().filter { !it.bool("hide") }.sortedBy { it.int("rank") ?: 0 }.mapIndexedNotNull { i, f ->
            val id = f.long("id") ?: return@mapIndexedNotNull null
            Group(id, f.str("title").orEmpty(), GroupType.FOLDER, i, away, inside[id].orEmpty().mapNotNull { it.str("item_info")?.let(::key) }.distinct())
        }

        val s = r.snapshot
        val overrides = (s.overrides.filter { it.key !in names } + names.map { (k, v) -> AppOverride(k, v, null) })
        val left = (old + new).filterKeys { it !in used }.filterKeys { k -> SKIP.none { it in k } }.mapValues { it.value.toString() }.toSortedMap()
        return ImportResult(Snapshot(s.items, groups, hidden, overrides, prefs), hasLayout = r.hasLayout, hasSettings = prefs.isNotEmpty(), notes = r.notes + (if (left.isEmpty()) emptyList() else listOf(c.str(R.string.lawnchair_left))), unmapped = left, partial = true, hasDrawer = groups.isNotEmpty() || hidden.isNotEmpty())
    }

    /** What Lawnchair notes for itself rather than for the user. */
    private val SKIP = listOf("Version", "launcher.", "migrat", "hasOpened", "_DATABASE", "restored", "session", "debug", "Debug", "ShortcutHelper", "home_bounce", "_tip", "education")

    /** `package/class#user` as Lawnchair writes it. The phone's owner is user 0 there. */
    private fun key(s: String): String? {
        val name = android.content.ComponentName.unflattenFromString(s.substringBeforeLast('#')) ?: return null
        val user = s.substringAfterLast('#', "0").toLongOrNull() ?: 0
        return "${name.flattenToString()}#${if (user == 0L) -1 else user}"
    }

    private fun settings(old: Map<String, Any>, new: Map<String, Any>, out: HashMap<String, Any>, used: HashSet<String>) {
        fun get(k: String): Any? = (new[k] ?: old[k])?.also { used += k }
        fun int(k: String, p: Pref<Int>, range: IntRange) { (get(k) as? Number)?.toInt()?.takeIf { it in range }?.let { out[p.key] = it } }
        fun bool(k: String, p: Pref<Boolean>, not: Boolean = false) { (get(k) as? Boolean)?.let { out[p.key] = it != not } }
        fun size(k: String, p: Pref<Int>, base: Int, range: IntRange) { (get(k) as? Number)?.let { out[p.key] = (it.toFloat() * base).toInt().coerceIn(range) } }
        int("pref_workspaceColumns", P.desktopCols, 2..12); int("pref_workspaceRows", P.desktopRows, 2..16); int("pref_hotseatColumns", P.dockCols, 2..12); int("pref_dockPages", P.dockPages, 1..5)
        int("drawer_columns", P.drawerCols, 2..12); int("folder_columns", P.folderCols, 2..9); int("pref_folderRows", P.folderRows, 1..9)
        size("home_icon_size_factor", P.desktopCell.iconScale, 100, 40..220); size("drawer_icon_size_factor", P.drawerCell.iconScale, 100, 40..220)
        size("home_icon_label_size_factor", P.desktopCell.labelSize, P.desktopCell.labelSize.default, 8..24); size("drawer_icon_label_size_factor", P.drawerCell.labelSize, P.drawerCell.labelSize.default, 8..24)
        bool("show_icon_labels_on_home_screen", P.desktopCell.label); bool("show_icon_labels_in_drawer", P.drawerCell.label); bool("show_icon_labels_on_home_screen_folder", P.folderCell.label); bool("enable_label_dock", P.dockCell.label)
        bool("two_line_all_apps", P.drawerCell.singleLine, not = true)
        bool("pref_infiniteScrolling", P.infiniteScroll); (get("pref_wallpaperScrolling") as? Boolean)?.let { out[P.wallpaperScroll.key] = if (it) "ON" else "OFF" }
        bool("pref_add_icon_to_home", P.autoAddApps); bool("lock_home_screen", P.desktopLock); bool("allow_widget_overlap", P.overlapWidgets); bool("show_top_shadow", P.edgeShadow)
        bool("themed_icons", P.monochrome); bool("prefs_wrapAdaptive", P.reshapeLegacy); bool("pref_shadowBGIcons", P.iconShadow); bool("pref_show_hotseat", P.dockEnabled); bool("show_status_bar", P.hideStatusBar, not = true)
        bool("all_apps_remember_position", P.drawerKeepPosition); bool("all_apps_show_scrollbar", P.drawerFastScroll); bool("auto_show_keyboard_in_drawer", P.drawerPersistentSearch); bool("pref_searchResultCalculator", P.searchCalculator)
        (get("hide_app_drawer_search_bar") as? Boolean)?.let { out[P.drawerSearch.key] = if (it) "NONE" else "TOP" }
        (get("hidden_apps_in_search") as? String)?.let { out[P.searchHidden.key] = !it.equals("never", true) }
        (get("show_notification_count") as? Boolean)?.let { if (it) out[P.badgeStyle.key] = "COUNT" }
        (get("pref_iconPackPackage") as? String)?.let { out[P.iconPack.key] = it }
        (get("pref_launcherTheme") as? String)?.let { out[P.nightMode.key] = when (it) { "dark" -> "ALWAYS"; "light" -> "OFF"; else -> P.nightMode.default } }
        for ((k, p) in listOf("icon_shape" to P.iconShape, "folder_shape" to P.folderIconShape)) (new[k] as? String)?.let { v -> SHAPES[v]?.let { used += k; out[p.key] = it } }
    }

    private val SHAPES = mapOf("system" to "DEFAULT", "circle" to "CIRCLE", "square" to "SQUARE", "sharpSquare" to "SQUARE", "roundedSquare" to "ROUNDED", "squircle" to "SQUIRCLE", "teardrop" to "TEARDROP", "cylinder" to "CYLINDER",
        "hexagon" to "HEXAGON", "roundedhexagon" to "HEXAGON", "octagon" to "OCTAGON", "flower" to "FLOWER", "pebble" to "PEBBLE", "vessel" to "VESSEL")

    /** Android's DataStore: a list of entries, each a name and a value of one of a few types, in the protobuf encoding. */
    internal fun store(b: ByteArray): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        Proto(b).each { field, e -> if (field == 1 && e is ByteArray) {
            var name = ""; var value: Any? = null
            Proto(e).each { f, x -> if (x is ByteArray) if (f == 1) name = String(x) else if (f == 2) Proto(x).each { kind, v ->
                value = when (kind) {
                    1 -> v != 0L; 2 -> Float.fromBits((v as Long).toInt()); 3 -> (v as Long).toInt(); 4 -> v; 5 -> String(v as ByteArray); 7 -> Double.fromBits(v as Long).toFloat()
                    6 -> buildSet { Proto(v as ByteArray).each { _, s -> if (s is ByteArray) add(String(s)) } }
                    else -> null
                }
            } }
            value?.let { out[name] = it }
        } }
        return out
    }

    private class Proto(private val b: ByteArray) {
        private var at = 0
        private fun fixed(n: Int): Long { var v = 0L; for (i in 0 until n) v = v or ((b[at++].toLong() and 0xFF) shl (8 * i)); return v }
        private fun varint(): Long { var v = 0L; var shift = 0; while (true) { val x = b[at++].toLong(); v = v or ((x and 0x7F) shl shift); if (x >= 0 || shift > 63) return v; shift += 7 } }
        /** Hands over each field: a number, or bytes. */
        fun each(f: (Int, Any) -> Unit) {
            while (at < b.size) {
                val tag = varint().toInt()
                f(tag ushr 3, when (tag and 7) {
                    0 -> varint(); 1 -> fixed(8); 5 -> fixed(4)
                    2 -> { val n = varint().toInt(); if (n < 0 || n > b.size - at) throw IndexOutOfBoundsException(); b.copyOfRange(at, at + n).also { at += n } }
                    else -> throw IndexOutOfBoundsException()
                })
            }
        }
    }
}
