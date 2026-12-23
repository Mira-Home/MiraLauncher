package app.miralauncher.backup

import android.content.ComponentName
import android.content.Context
import app.miralauncher.R
import app.miralauncher.count
import app.miralauncher.model.*
import app.miralauncher.str
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The two files Nova 9 writes with "Export settings" and "Export home layout". They are meant to be read by people, use
 * other names than a backup does, and leave things out: gestures and the icon pack are in neither.
 */
internal object NovaJson {
    fun looksLike(b: ByteArray) = String(b, 0, minOf(b.size, 64), Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t').startsWith("{")

    fun read(c: Context, bytes: ByteArray): ImportResult = try {
        val j = JSONObject(String(bytes, Charsets.UTF_8).trimStart('\uFEFF'))
        when (j.optString("kind")) {
            "preferences" -> settings(c, j.getJSONObject("values"))
            "home" -> home(c, j)
            else -> throw BackupException(c.str(R.string.error_not_nova))
        }
    } catch (e: JSONException) {
        throw BackupException(c.str(R.string.error_not_nova), e)
    }

    private fun result(c: Context, s: Snapshot, layout: Boolean, notes: List<String>, left: Map<String, String>) =
        ImportResult(if (left.isEmpty()) s else s.with(s.prefs + (P.unmapped.key to left.entries.joinToString("\n") { "${it.key}=${it.value}" })), layout, !layout,
            notes + if (left.isEmpty()) emptyList() else listOf(c.count(R.plurals.note_unmapped, left.size)), left, hasDrawer = false, partial = true)

    private fun home(c: Context, j: JSONObject): ImportResult {
        val sub = j.optBoolean("subgrid")
        // With a subgrid, positions count half cells.
        val unit = if (sub) .5f else 1f
        val items = ArrayList<Item>(); val left = LinkedHashMap<String, String>()
        val list = j.optJSONArray("items") ?: JSONArray()
        for (n in 0 until list.length()) {
            val o = list.getJSONObject(n)
            val at = o.optJSONObject("placement"); val what = o.optJSONObject("content")
            val app = what?.optJSONObject("app"); val place = at?.optString("kind")
            // Only personal apps have been seen. Which number a work profile has on this device cannot be known from the file.
            val name = app?.takeIf { it.optString("profile", "personal") == "personal" }?.let { ComponentName.unflattenFromString(it.optString("component")) }
            if (name == null || what.optString("kind") != "app" || place != "desktop" && place != "dock") { left["home item ${n + 1}"] = o.toString(); continue }
            items += if (place == "dock") Item(id = n + 1L, container = Box.DOCK, screen = at.optInt("page"), x = at.getInt("column").toFloat(), target = Launchable.App(name, -1))
                else Item(id = n + 1L, screen = at.optInt("page"), x = at.getInt("x") * unit, y = at.getInt("y") * unit, target = Launchable.App(name, -1))
        }
        val desk = items.filter { it.container == Box.DESKTOP }; val dock = items.filter { it.container == Box.DOCK }
        fun Iterable<Item>.need(end: (Item) -> Float) = ceil((maxOfOrNull(end) ?: 1f) - .01f).toInt()
        val pages = maxOf(j.optInt("pageCount", 1), (desk.maxOfOrNull { it.screen } ?: 0) + 1)
        val prefs = mapOf<String, Any>(
            P.desktopCols.key to maxOf(j.optInt("columns", P.desktopCols.default), desk.need { it.x + it.w }),
            P.desktopRows.key to maxOf(j.optInt("rows", P.desktopRows.default), desk.need { it.y + it.h }),
            P.subgrid.key to sub, P.pageCount.key to pages, P.defaultPage.key to j.optInt("defaultPage").coerceIn(0, pages - 1),
            P.dockEnabled.key to j.optBoolean("dockEnabled", true),
            P.dockCols.key to maxOf(j.optInt("dockColumns", P.dockCols.default), dock.need { it.x + it.w }),
            P.dockPages.key to maxOf(j.optInt("dockPages", 1), (dock.maxOfOrNull { it.screen } ?: 0) + 1),
        )
        val notes = if (left.isEmpty()) emptyList() else listOf(c.count(R.plurals.note_unsupported, left.size))
        return result(c, Snapshot(items, emptyList(), emptySet(), emptyList(), prefs), layout = true, notes, left)
    }

    private fun settings(c: Context, v: JSONObject): ImportResult {
        val r = Reader(v); r.run()
        return result(c, Snapshot(emptyList(), emptyList(), emptySet(), emptyList(), r.out), layout = false, emptyList(), r.left())
    }

    private class Reader(private val v: JSONObject) {
        val out = HashMap<String, Any>()
        private val used = HashSet<String>()

        fun left() = v.keys().asSequence().filter { it !in used && !online(it) && !(v.get(it) == false && it !in NovaMapper.ALWAYS) }.associateWith { v.get(it).toString() }

        /** Belongs to services of Nova's that Mira does not have, on purpose. */
        private fun online(k: String) = k.startsWith("novanow.") || ".nova_now" in k || k.startsWith("misc.media.") || k.startsWith("misc.games_card.") || k in setOf("desktop.widgets.ai", "misc.search.ai_mode", "misc.search.ask_agent", "lookfeel.palette.seed")

        private fun <T : Any> set(k: String, p: Pref<T>, x: T?) { if (x != null) { used += k; out[p.key] = x } }
        private fun bool(k: String, p: Pref<Boolean>) = set(k, p, v.opt(k) as? Boolean)
        private fun num(k: String, p: Pref<Int>, range: IntRange) = set(k, p, (v.opt(k) as? Number)?.toFloat()?.roundToInt()?.coerceIn(range))
        private fun word(k: String) = (v.opt(k) as? String)?.uppercase()
        private fun choice(k: String, p: Pref<String>, options: Map<String, String>) {
            val w = word(k)?.replace("_", "") ?: return
            set(k, p, options.entries.find { it.key.replace("_", "") == w }?.value)
        }
        private fun choice(k: String, p: Pref<String>, vararg same: String) = choice(k, p, same.associateWith { it })

        fun run() {
            for ((k, p) in mapOf("desktop.padding.horizontal" to P.desktopPadW, "desktop.padding.vertical" to P.desktopPadH, "dock.padding.horizontal" to P.dockPadW, "dock.padding.vertical" to P.dockPadH, "drawer.padding.horizontal" to P.drawerPadW))
                word(k)?.let { set(k, p, NovaMapper.MARGINS[it.replace("_", "")]) }
            choice("desktop.scroll.effect", P.scrollEffect, NovaMapper.EFFECTS); choice("drawer.scroll_effect", P.drawerEffect, NovaMapper.EFFECTS)
            choice("desktop.page_indicator.style", P.indicator, NovaMapper.INDICATORS)
            choice("desktop.wallpaper.scrolling", P.wallpaperScroll, "ON", "OFF", "REVERSE")
            num("desktop.widgets.corner_radius", P.widgetRadius, 0..28)
            bool("desktop.scroll.infinite", P.infiniteScroll); bool("desktop.widgets.overlap", P.overlapWidgets); bool("desktop.new_apps.add_to_home", P.autoAddApps)
            bool("desktop.lock", P.desktopLock); bool("desktop.shadow", P.edgeShadow); bool("lookfeel.undo_bar", P.undoBar)
            bool("dock.scroll.infinite", P.dockInfinite); num("dock.background.corner_radius", P.dockRadius, 0..32)

            choice("drawer.style", P.drawerStyle, "VERTICAL", "HORIZONTAL", "LIST"); choice("drawer.animation", P.drawerAnimation, "SLIDE", "FADE", "CIRCLE", "ZOOM", "NONE")
            num("drawer.grid.portrait.rows", P.drawerRows, 1..20); num("drawer.grid.portrait.columns", P.drawerCols, 1..20)
            num("drawer.grid.landscape.rows", P.drawerRowsLand, 1..20); num("drawer.grid.landscape.columns", P.drawerColsLand, 1..20)
            bool("drawer.suggested_apps", P.drawerFrequent); bool("drawer.show_keyboard", P.drawerPersistentSearch)
            bool("drawer.fast_scroll", P.drawerFastScroll); bool("drawer.folders_first", P.drawerFoldersFirst); bool("drawer.work_tab", P.drawerWorkTab)
            bool("drawer.infinite_scroll", P.drawerInfinite); bool("drawer.close_after_launch", P.drawerCloseOnLaunch); bool("drawer.remember_position", P.drawerKeepPosition)
            choice("drawer.tabs.position", P.drawerTabPosition, "TOP", "BOTTOM")
            if (word("drawer.tabs.style") == "CLASSIC") set("drawer.tabs.style", P.drawerTabStyle, "CLASSIC")
            val buttons = mapOf("drawer.tabs.button.search" to "SEARCH", "drawer.tabs.button.play_store" to "STORE", "drawer.tabs.button.menu" to "MENU")
            if (buttons.keys.any(v::has)) { used += buttons.keys; out[P.drawerMenu.key] = buttons.filterKeys(v::optBoolean).values.toSet() }

            choice("folder.icon.preview", P.folderPreview, NovaMapper.PREVIEWS); choice("folder.icon.shape", P.folderIconShape, NovaMapper.SHAPES + ("NONE" to "NONE"))
            bool("folder.icon.outline", P.folderIconOutline); choice("folder.window.style", P.folderStyle, "WINDOW", "IMMERSIVE")
            bool("folder.window.shadow", P.folderShadow); num("folder.window.corner_radius", P.folderRadius, 0..64); bool("folder.window.show_name", P.folderTitle)
            num("folder.window.grid.rows", P.folderRows, 1..9); num("folder.window.grid.columns", P.folderCols, 1..9)
            choice("folder.window.scroll_direction", P.folderScroll, "HORIZONTAL", "VERTICAL")

            choice("search.desktop_bar.placement", P.searchBar, NovaMapper.PLACEMENTS); num("search.desktop_bar.corner_radius", P.searchBarRadius, 0..28)
            choice("search.drawer_bar.position", P.drawerSearch, "TOP", "BOTTOM", "NONE")
            out[P.searchWindow.key] = true // Nova knows no other way.
            bool("search.results.apps_one_row", P.searchOneRow); bool("misc.search.app_shortcuts", P.searchShortcuts)

            for ((k, cell) in mapOf("desktop" to P.desktopCell, "dock" to P.dockCell, "drawer" to P.drawerCell, "folder" to P.folderCell)) {
                num("icons.$k.size", cell.iconScale, 30..250); bool("icons.$k.size.match_desktop", cell.matchDesktop)
                bool("icons.$k.label.visible", cell.label); num("icons.$k.label.size", cell.labelSize, 6..30)
                bool("icons.$k.label.shadow", cell.labelShadow); bool("icons.$k.label.single_line", cell.singleLine)
                choice("icons.$k.label.font", cell.labelFont, mapOf("NORMAL" to "sans-serif", "CONDENSED" to "sans-serif-condensed", "LIGHT" to "sans-serif-light", "MEDIUM" to "sans-serif-medium"))
            }

            colours()
            choice("lookfeel.icons.shape", P.iconShape, NovaMapper.SHAPES); choice2("lookfeel.icons.reshape_legacy", P.reshapeLegacy, "OFF")
            choice("lookfeel.app_animation", P.appAnimation, NovaMapper.ANIMATIONS)
            choice("lookfeel.orientation", P.orientation, NovaMapper.ORIENTATIONS)
            (v.opt("lookfeel.status_bar.visible") as? Boolean)?.let { set("lookfeel.status_bar.visible", P.hideStatusBar, !it) }
            bool("lookfeel.status_bar.transparent", P.statusBarClear); bool("lookfeel.nav_bar.transparent", P.navBarClear)
            choice("lookfeel.status_bar.dark_icons", P.statusDarkIcons, mapOf("AUTO" to if (Support.wallpaperContrast) "AUTO" else "OFF", "ON" to "ON", "OFF" to "OFF"))
            num("lookfeel.popup.corner_radius", P.popupRadius, 0..32)

            choice("nightmode.mode", P.nightMode, NovaMapper.nights()); num("nightmode.schedule.day_starts", P.nightEnd, 0..1439); num("nightmode.schedule.night_starts", P.nightStart, 0..1439)
            if (v.opt("badges.enabled") == false) set("badges.enabled", P.badgeStyle, "OFF")
            else if (v.opt("badges.enabled") == true) { used += "badges.enabled"; choice("badges.type", P.badgeStyle, NovaMapper.BADGES) }
            choice("badges.position", P.badgePosition, "TOP_RIGHT", "TOP_LEFT", "BOTTOM_RIGHT", "BOTTOM_LEFT")
            bool("gestures.home_button.default_page_only", P.homeOnlyOnDefault)
        }

        private fun choice2(k: String, p: Pref<Boolean>, off: String) { word(k)?.let { set(k, p, it != off) } }

        /** There is a set of colours for the day and one for the night. The one in use is taken; Mira darkens the day's by itself. */
        private fun colours() {
            val time = if (word("nightmode.mode") in setOf("ALWAYS", "ON")) "night" else "day"
            for ((k, p) in mapOf("drawer" to P.drawerColor, "dock" to P.dockColor, "folder" to P.folderBackground, "popup_menu" to P.popupColor, "desktop_search_bar" to P.searchBarColor)) {
                val names = listOf("day", "night").flatMap { listOf("lookfeel.colors.$it.$k.background", "lookfeel.colors.$it.$k.opacity") }
                // Colours like palette:22 come from the wallpaper and cannot be looked up here.
                val rgb = v.optString("lookfeel.colors.$time.$k.background").takeIf { Regex("#[0-9a-fA-F]{6}").matches(it) }?.drop(1)?.toInt(16) ?: continue
                used += names
                out[p.key] = rgb or (v.optInt("lookfeel.colors.$time.$k.opacity", 255).coerceIn(0, 255) shl 24)
            }
            // Here a dock without a background is one that is fully transparent.
            (v.opt("dock.background.enabled") as? Boolean)?.let { used += "dock.background.enabled"; if (!it) out[P.dockColor.key] = 0 }
            if (v.optBoolean("folder.icon.match_window_color")) out[P.folderBackground.key]?.let { used += "folder.icon.match_window_color"; out[P.folderIconColor.key] = it }
            if (time == "night") Regex("#[0-9a-fA-F]{6}").matchEntire(v.optString("lookfeel.colors.night.folder.background"))?.let { out[P.nightColor.key] = it.value.drop(1).toInt(16) or 0xFF000000.toInt() }
        }
    }
}
