package app.miralauncher.backup

import android.content.Context
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import app.miralauncher.App
import app.miralauncher.R
import app.miralauncher.backup.NovaReader.readLimited
import app.miralauncher.icons.IconPack
import app.miralauncher.model.P
import app.miralauncher.model.Pref
import app.miralauncher.str
import app.miralauncher.settings.Paper
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A look: settings for colours, shapes and icons, and perhaps a wallpaper. Apps, folders and their places are no part of it. */
class Theme(val name: String, val author: String, val settings: Map<String, Any>, val wallpaper: ByteArray? = null, /** What the file asks for that Mira does not have. */ val unknown: List<String> = emptyList(),
    /** One of [Wallpapers], for Mira's own themes. */ val painted: String? = null) {
    val hasWallpaper get() = wallpaper != null || painted != null
    fun copy(settings: Map<String, Any> = this.settings, wallpaper: ByteArray? = this.wallpaper) = Theme(name, author, settings, wallpaper, unknown, painted)
}

/** A theme together with what the user has ticked for it. */
class Choice(val theme: Theme, /** The name of the file it is kept in. */ val file: String?, /** Off for Mira's own, which are always there. */ val keep: Boolean,
    /** Settings of the user that stay. */ val mine: List<Pref<String>> = emptyList(), val restyle: Boolean? = null, val saveFirst: Boolean = false, val wallpaper: Boolean = false)

/** Reads Nova's `.novatheme` and Mira's own `.miratheme` files. Both are a zip with one JSON file and an optional picture. */
object ThemeFile {
    private const val NOVA = "theme.json"
    private const val MIRA = "mira-theme.json"
    private const val VERSION = 1

    /** The settings that make up a look. */
    val keys: Set<String> = buildSet {
        fun add(vararg x: Pref<*>) { x.forEach { add(it.key) } }
        for (c in listOf(P.desktopCell, P.dockCell, P.drawerCell, P.folderCell)) add(c.iconScale, c.label, c.labelSize, c.labelColor, c.labelShadow, c.labelFont, c.singleLine, c.matchDesktop)
        add(P.indicator, P.indicatorColor, P.searchBarColor, P.searchBarRadius, P.searchBarOutline, P.searchBarShadow, P.dockColor, P.dockRadius, P.dockCorners, P.dockShadow)
        add(P.drawerColor, P.drawerCards, P.drawerCardColor, P.drawerSearchColor, P.drawerSearchRadius, P.drawerSearchOutline, P.drawerSearchShadow, P.drawerTabStyle)
        add(P.folderPreview, P.folderIconShape, P.folderIconColor, P.folderMatch, P.folderIconOutline, P.folderBackground, P.folderRadius, P.folderShadow)
        add(P.iconPack, P.iconShape, P.missingShape, P.iconShadow, P.roundLegacy, P.reshapeLegacy, P.maskUnthemed, P.iconFrames, P.fillSize, P.fillBorder, P.fillGrain, P.fillPaper, P.fillColor, P.normalizeIcons, P.monochrome, P.themeAll, P.iconStyle, P.iconTile, P.iconGlyph, P.glass, P.wallpaperColors)
        P.corners.forEach { add(it) }; P.iconDials.values.forEach { add(it) }; P.folderDials.values.forEach { add(it) }
        add(P.popupRadius, P.popupColor, P.nightMode, P.nightColor, P.nightStart, P.nightEnd, P.nightTargets); P.nightOwn.values.forEach { add(it) }
        add(P.searchColor, P.searchNightColor, P.searchRadius, P.badgeStyle, P.badgePosition, P.badgeSize, P.badgeRadius, P.badgeOutline, P.badgeColor, P.badgeAutoColor)
    }

    /** The look as it is now. */
    fun current(app: App, name: String) = Theme(name, "", P.all.filter { it.key in keys }.associate { it.key to app.prefs[it] })

    fun looksLike(b: ByteArray) = NovaReader.isZip(b) && try { entries(b) { it == NOVA || it == MIRA }.isNotEmpty() } catch (_: IOException) { false } catch (_: IllegalArgumentException) { false }

    private fun entries(b: ByteArray, context: Context? = null, want: (String) -> Boolean): Map<String, ByteArray> = ZipInputStream(b.inputStream()).use { zip ->
        val out = LinkedHashMap<String, ByteArray>()
        while (true) { val e = zip.nextEntry ?: break; if (!e.isDirectory && want(e.name)) out[e.name] = if (context == null) ByteArray(0) else zip.readLimited(context) }
        out
    }

    fun read(context: Context, b: ByteArray): Theme = try {
        val text = entries(b, context) { it == NOVA || it == MIRA }
        val o = JSONObject(String(text[MIRA] ?: text[NOVA] ?: throw BackupException(context.str(R.string.error_theme_damaged))))
        val picture = (if (MIRA in text) o.optString("wallpaper") else o.optJSONObject("wallpaper")?.optString("file").orEmpty())
            .takeIf { it.isNotEmpty() }?.let { n -> entries(b, context) { it == n }[n] }
        if (MIRA in text) mira(context, o, picture) else Nova(o).read(context, picture)
    } catch (e: BackupException) { throw e
    } catch (e: Exception) { if (e is JSONException || e is IOException || e is IllegalArgumentException) throw BackupException(context.str(R.string.error_theme_damaged), e) else throw e }

    private fun mira(context: Context, o: JSONObject, picture: ByteArray?): Theme {
        if (o.getInt("version") > VERSION) throw BackupException(context.str(R.string.error_newer))
        val s = o.getJSONObject("settings"); val out = HashMap<String, Any>(); val unknown = ArrayList<String>()
        for (k in s.keys()) {
            val v = s.get(k).let { a -> if (a is JSONArray) (0 until a.length()).map { a.getString(it) }.toSet() else a }
            // Whatever is no part of a look has no business in a theme from someone else.
            if (k !in keys) unknown += k else if (v is Int || v is Boolean || v is String || v is Set<*>) out[k] = v
        }
        (out[P.iconPack.key] as? String)?.let { if (it.isNotEmpty() && it !in IconPack.installed(context)) { out -= P.iconPack.key; unknown += context.str(R.string.icon_pack) + ": " + it } }
        return Theme(o.optString("name"), o.optString("author"), out, picture, unknown)
    }

    fun write(t: Theme): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(MIRA))
            zip.write(JSONObject().apply {
                put("version", VERSION); put("name", t.name); if (t.author.isNotEmpty()) put("author", t.author); if (t.wallpaper != null) put("wallpaper", "wallpaper")
                put("settings", JSONObject().apply { t.settings.toSortedMap().forEach { (k, v) -> put(k, if (v is Set<*>) JSONArray(v) else v) } })
            }.toString(1).toByteArray())
            zip.closeEntry()
            t.wallpaper?.let { zip.putNextEntry(ZipEntry("wallpaper")); zip.write(it); zip.closeEntry() }
        }
    }.toByteArray()

    /** Nova's format, version 1, worked out from its own files. */
    private class Nova(private val o: JSONObject) {
        private val out = HashMap<String, Any>()
        private val unknown = ArrayList<String>()
        private fun <T : Any> set(p: Pref<T>, v: T) { out[p.key] = v }
        private fun color(o: JSONObject?, k: String): Int? = o?.optString(k)?.takeIf { it.isNotEmpty() }?.let(Color::parseColor)
        private fun rest(o: JSONObject, at: String, known: Set<String>) { for (k in o.keys()) if (k !in known) unknown += at + k }

        fun read(context: Context, picture: ByteArray?): Theme {
            if (o.optInt("formatVersion", 1) > 1) throw BackupException(context.str(R.string.error_newer_nova_theme))
            rest(o, "", setOf("formatVersion", "id", "name", "author", "mode", "color", "icons", "shape", "wallpaper", "surfaceStyle"))
            val mode = o.optString("mode")
            when (mode) { "dark" -> set(P.nightMode, "ALWAYS"); "light" -> set(P.nightMode, "OFF"); "" -> Unit; else -> unknown += "mode: $mode" }
            o.optJSONObject("color")?.let { colors(it, mode == "dark") }
            o.optJSONObject("icons")?.let { i ->
                rest(i, "icons.", setOf("type", "tile", "glyph"))
                when (val t = i.optString("type")) {
                    "glass" -> set(P.iconStyle, "GLASS")
                    "glyph" -> { set(P.iconStyle, "GLYPH"); color(i, "tile")?.let { set(P.iconTile, it) }; color(i, "glyph")?.let { set(P.iconGlyph, it) } }
                    else -> unknown += "icons: $t"
                }
            }
            o.optString("shape").takeIf { it.isNotEmpty() }?.let { s -> NovaMapper.SHAPES[s.uppercase(java.util.Locale.ROOT)]?.let { set(P.iconShape, it) } ?: run { unknown += "shape: $s" } }
            o.optString("surfaceStyle").takeIf { it.isNotEmpty() }?.let { if (it == "glass") set(P.glass, true) else unknown += "surfaceStyle: $it" }
            return Theme(o.optString("name"), o.optString("author"), out, picture, unknown)
        }

        private fun colors(c: JSONObject, dark: Boolean) {
            rest(c, "color.", setOf("seed", "surfaces", "darkSurfaces"))
            val day = c.optJSONObject("surfaces"); val night = c.optJSONObject("darkSurfaces")
            // The wallpaper's colour would cover those that the theme brings.
            set(P.wallpaperColors, false); set(P.nightTargets, P.nightTargets.default)
            // Whatever has no colour of its own takes on a hint of the main one.
            color(c, "seed")?.let { seed ->
                val pale = ColorUtils.blendARGB(seed, Color.WHITE, .9f); val deep = ColorUtils.blendARGB(seed, 0xFF0E0F12.toInt(), .8f)
                for (p in listOf(P.drawerColor, P.folderBackground, P.searchColor, P.popupColor, P.searchBarColor)) set(p, pale)
                set(P.nightColor, deep); set(P.searchNightColor, deep); set(P.folderIconColor, ColorUtils.setAlphaComponent(pale, 0xA0))
            }
            P.nightOwn.values.forEach { set(it, 0) }
            color(c, "seed")?.let { set(P.nightOwn.getValue("FOLDER_ICON"), ColorUtils.setAlphaComponent(ColorUtils.blendARGB(it, 0xFF3A3D46.toInt(), .75f), 0xC0)) }
            fun surface(name: String, p: Pref<Int>, atNight: Pref<Int>?) {
                color(day?.optJSONObject(name), "bg")?.let { set(p, it) }
                if (atNight != null) (color(night?.optJSONObject(name), "bg") ?: if (dark) color(day?.optJSONObject(name), "bg") else null)?.let { set(atNight, it) }
            }
            surface("dock", P.dockColor, P.nightOwn["DOCK"]); surface("desktopSearchBar", P.searchBarColor, P.nightOwn["SEARCH_BAR"])
            surface("drawer", P.drawerColor, P.nightOwn["DRAWER"]); surface("drawerSearchBar", P.drawerSearchColor, P.nightOwn["DRAWER_SEARCH"])
            surface("desktopFolderIcon", P.folderIconColor, P.nightOwn["FOLDER_ICON"]); surface("desktopFolder", P.folderBackground, P.nightOwn["FOLDER"])
            surface("popupMenu", P.popupColor, P.nightOwn["POPUP"]); surface("searchWindow", P.searchColor, P.searchNightColor); surface("numericBadge", P.badgeColor, null)
            if (P.badgeColor.key in out) set(P.badgeAutoColor, false)
            for ((name, p) in listOf("dock" to P.dockCell, "drawer" to P.drawerCell, "desktopFolder" to P.folderCell)) color(day?.optJSONObject(name), "fg")?.let { set(p.labelColor, it) }
            // Text elsewhere is black or white by itself, whichever reads better.
            val known = setOf("dock", "desktopSearchBar", "drawer", "drawerSearchBar", "desktopFolderIcon", "desktopFolder", "popupMenu", "searchWindow", "numericBadge")
            unknown += listOfNotNull(day, night).flatMap { s -> s.keys().asSequence().filter { it !in known }.map { "color.$it" } }.distinct()
        }
    }
}

/** The themes kept on this phone, and putting them on. */
class Themes(private val app: App) {
    private val dir = File(app.filesDir, "themes")
    private val before = File(app.filesDir, "before-theme.json")

    /** Tells one state of the kept themes from another, without reading them. */
    fun kept() = dir.listFiles().orEmpty().map { it.name to it.lastModified() }.toSet()

    /** Kept themes by file name, in alphabetical order. */
    fun all(): Map<String, Theme> = dir.listFiles().orEmpty().mapNotNull { f -> try { f.name to ThemeFile.read(app, f.readBytes()) } catch (_: IOException) { null } }.sortedWith(compareBy(java.text.Collator.getInstance()) { it.second.name }).toMap()

    /** The files themselves, for a backup. */
    fun files(): Map<String, ByteArray> = dir.listFiles().orEmpty().sortedBy { it.name }.mapNotNull { f -> try { f.name to f.readBytes() } catch (_: IOException) { null } }.toMap()

    /** Mira's own. */
    fun ready(): List<Theme> {
        fun night(vararg c: Pair<String, Int>) = c.associate { (k, v) -> P.nightOwn.getValue(k).key to v }
        val glass = mapOf(P.iconStyle.key to "LIQUID", P.glass.key to true, P.iconShape.key to "SQUIRCLE", P.folderIconShape.key to "SQUIRCLE", P.wallpaperColors.key to false,
            P.dockColor.key to 0x24FFFFFF, P.dockRadius.key to 28, P.dockCorners.key to P.dockCorners.default, P.searchBarColor.key to 0x2EFFFFFF, P.drawerColor.key to 0xC9EFF2F8.toInt(), P.drawerSearchColor.key to 0x59FFFFFF,
            P.folderIconColor.key to 0x2EFFFFFF, P.folderBackground.key to 0x9EF4F6FA.toInt(), P.popupColor.key to 0xE0F4F6FA.toInt(), P.searchColor.key to 0xE0EFF2F8.toInt(), P.searchNightColor.key to 0xE614171E.toInt()) +
            night("DOCK" to 0x3D141820, "SEARCH_BAR" to 0x47141820, "DRAWER" to 0xCC14171E.toInt(), "DRAWER_SEARCH" to 0x33FFFFFF, "FOLDER_ICON" to 0x3D141820, "FOLDER" to 0x991B1F28.toInt(), "POPUP" to 0xE61B1F28.toInt())
        fun plain(mode: String, paper: Int, card: Int, ink: Int, dim: Int) = mapOf(P.nightMode.key to mode, P.iconStyle.key to "GLYPH", P.iconTile.key to card, P.iconGlyph.key to ink, P.glass.key to false, P.wallpaperColors.key to false,
            P.dockColor.key to 0, P.searchBarColor.key to card, P.drawerColor.key to paper, P.drawerSearchColor.key to dim, P.drawerCell.labelColor.key to ink, P.folderCell.labelColor.key to ink,
            P.folderIconColor.key to card, P.folderBackground.key to card, P.popupColor.key to card, P.searchColor.key to paper, P.searchNightColor.key to paper, P.nightColor.key to paper, P.badgeColor.key to ink, P.badgeAutoColor.key to false) +
            P.nightOwn.values.associate { it.key to 0 } + if (mode == "ALWAYS") night("SEARCH_BAR" to card, "FOLDER" to card, "POPUP" to card, "DRAWER_SEARCH" to dim) else emptyMap()
        return listOf(
            Theme(app.str(R.string.theme_glass), "", glass, painted = Wallpapers.GLASS),
            Theme(app.str(R.string.theme_ink), "", plain("ALWAYS", 0xFF0B0C0F.toInt(), 0xFF1A1C21.toInt(), 0xFFE9E6DF.toInt(), 0xFF24272E.toInt()), painted = Wallpapers.INK),
            Theme(app.str(R.string.theme_chalk), "", plain("OFF", 0xFFF3F1EC.toInt(), 0xFFFFFFFF.toInt(), 0xFF2A2A2E.toInt(), 0xFFE4E1DA.toInt()), painted = Wallpapers.CHALK),
        )
    }

    /** Tells the name of its file. */
    fun keep(t: Theme): String {
        dir.mkdirs()
        val same = all().entries.firstOrNull { it.value.name == t.name }?.key
        return (same ?: fresh().name).also { File(dir, it).writeBytes(ThemeFile.write(t)) }
    }
    private fun fresh() = generateSequence(System.currentTimeMillis()) { it + 1 }.map { File(dir, "$it.miratheme") }.first { !it.exists() }

    /** Adds themes from a backup, as they are: an icon pack may be installed later. One with the name of a theme that is here already is left out. */
    fun add(files: List<ByteArray>) {
        val names = all().values.mapTo(HashSet()) { it.name }
        for (f in files) { val t = try { ThemeFile.read(app, f) } catch (_: IOException) { continue }; if (names.add(t.name)) { dir.mkdirs(); fresh().writeBytes(f) } }
    }
    fun drop(file: String) { File(dir, File(file).name).delete() }

    val canUndo get() = before.exists()

    /** Puts on what the user has chosen, and keeps what they wanted kept. The wallpaper comes separately: see [hang]. */
    fun use(c: Choice) {
        endTrial()
        val name = c.theme.name.ifEmpty { app.str(R.string.unnamed_theme) }
        if (c.saveFirst) keep(ThemeFile.current(app, app.str(R.string.look_before, name, java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")))).copy(wallpaper = Paper.copy(app)))
        if (c.keep && c.file == null) keep(c.theme)
        c.restyle?.let { app.prefs[P.styleOwnIcons] = it }
        apply(with(c.theme, c.mine))
    }

    /** Makes the theme's picture the wallpaper of the home screen. Not for the main thread. */
    fun hang(t: Theme): Boolean {
        if (!Paper.settable(app)) return false
        val m = android.app.WallpaperManager.getInstance(app); val home = android.app.WallpaperManager.FLAG_SYSTEM
        return try {
            if (t.wallpaper != null) Paper.keep(app, m.setStream(t.wallpaper.inputStream(), null, true, home), t.wallpaper)
            else if (t.painted != null) app.resources.displayMetrics.let { d -> Wallpapers.paint(t.painted, minOf(d.widthPixels, d.heightPixels), maxOf(d.widthPixels, d.heightPixels)).let { b -> Paper.keep(app, m.setBitmap(b, null, true, home), java.io.ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()) } }
            true
        } catch (_: IOException) { false } catch (_: SecurityException) { false }
    }

    // ---- Trying one on ----

    private val trial = File(app.filesDir, "trial-theme.json")
    /** Has the home screen look the way it would. What was there before is noted in a file, in case Mira is ended meanwhile. */
    fun tryOn(c: Choice) {
        endTrial()
        val was = app.prefs.snapshot(); val then = earlier() + with(c.theme, c.mine).settings.filterKeys { it in ThemeFile.keys } + (c.restyle?.let { mapOf(P.styleOwnIcons.key to it) } ?: emptyMap())
        trial.writeText(JSONObject().apply { then.keys.forEach { k -> put(k, JSONArray(listOf(json(was[k])))) } }.toString())
        app.prefs.restore(then); app.changed()
    }
    fun endTrial() {
        if (!trial.exists()) return
        try { val o = JSONObject(trial.readText()); app.prefs.restore(o.keys().asSequence().associateWith { value(o.getJSONArray(it).get(0)) }) } catch (_: JSONException) { }
        trial.delete(); app.changed()
    }
    private fun json(v: Any?): Any = when (v) { null -> JSONObject.NULL; is Set<*> -> JSONArray(v); else -> v }
    private fun value(v: Any): Any? = when (v) { JSONObject.NULL -> null; is JSONArray -> (0 until v.length()).map { v.getString(it) }.toSet(); else -> v }

    /** Puts a theme on. What an earlier one changed is put back first, so that looks do not pile up, except where the user has since chosen something else. */
    fun apply(t: Theme) {
        undo()
        val known = t.settings.filterKeys { it in ThemeFile.keys }
        val was = app.prefs.snapshot()
        before.writeText(JSONObject().apply { put("name", t.name); known.forEach { (k, v) -> put(k, JSONArray(listOf(json(was[k]), json(v)))) } }.toString())
        app.prefs.restore(known)
        app.changed()
    }

    /** The user's own choice for [p], whatever theme is on. Null if they have made none. */
    private fun <T : Any> own(p: Pref<T>): Any? = earlier().let { if (p.key in it) it[p.key] else app.prefs[p] }?.takeIf { it != p.default }

    /** The shapes that [t] would take from the user. */
    fun takes(t: Theme): List<Pref<String>> = listOf(P.iconShape, P.folderIconShape).filter { p -> val o = own(p); o != null && p.key in t.settings && t.settings[p.key] != o }

    /** [t], but with the user's own choice for these. */
    fun with(t: Theme, mine: List<Pref<String>>) = Theme(t.name, t.author, t.settings + mine.mapNotNull { p -> own(p)?.let { p.key to it } }, t.wallpaper, t.unknown, t.painted)

    /** The name of the theme put on last, if any. */
    val worn: String? get() = try { if (canUndo) JSONObject(before.readText()).optString("name") else null } catch (_: JSONException) { null }

    /** What the settings that a theme has changed go back to. */
    private fun earlier(): Map<String, Any?> = if (!canUndo) emptyMap() else try {
            val o = JSONObject(before.readText())
            val back = HashMap<String, Any?>()
            for (p in P.all) { val a = o.optJSONArray(p.key) ?: continue; if (app.prefs[p] == value(a.get(1))) back[p.key] = value(a.get(0)) }
            back
        } catch (_: JSONException) { emptyMap() } // cannot be read, so there is nothing to go back to

    fun undo() {
        if (!canUndo) return
        app.prefs.restore(earlier()); before.delete(); app.changed()
    }

    companion object {
        /** What is being tried on, for the page it came from to go on with. */
        var trying: Choice? = null
    }
}
