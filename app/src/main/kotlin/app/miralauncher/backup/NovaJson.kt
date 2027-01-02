package app.miralauncher.backup

import android.content.ComponentName
import android.content.Context
import app.miralauncher.R
import app.miralauncher.count
import app.miralauncher.model.*
import app.miralauncher.str
import app.miralauncher.ui.Feed
import app.miralauncher.ui.OwnFeed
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
        val r = Reader(c, v); r.run()
        return result(c, Snapshot(emptyList(), emptyList(), emptySet(), emptyList(), r.out), layout = false, emptyList(), r.left())
    }

    private class Reader(private val c: Context, private val v: JSONObject) {
        val out = HashMap<String, Any>()
        private val used = HashSet<String>()

        fun left() = v.keys().asSequence().filter { it !in used && !online(it) && NORMAL[it] != v.get(it) && !(v.get(it) == false && it !in NovaMapper.ALWAYS) }.associateWith { v.get(it).toString() }

        /** Belongs to services of Nova's that Mira does not have, on purpose. */
        private fun online(k: String) = k.startsWith("novanow.") || ".nova_now" in k || k.startsWith("misc.media.") || k.startsWith("misc.games_card.") || k in setOf("desktop.widgets.ai", "misc.search.ai_mode", "misc.search.ask_agent")
        /** What Mira does anyway, or what makes no difference in it. */
        private val NORMAL = mapOf<String, Any>("dock.background.corner_shape" to "round", "folder.icon.clip_to_background" to true, "folder.window.card_background" to true, "lookfeel.popup.card_background" to true,
            "search.results.folders" to true, "search.desktop_bar.assistant" to "google_assistant")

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
                word(k)?.let { set(k, p, NovaMapper.margin(it, p)) }
            choice("desktop.scroll.effect", P.scrollEffect, NovaMapper.EFFECTS); choice("drawer.scroll_effect", P.drawerEffect, NovaMapper.EFFECTS)
            choice("desktop.page_indicator.style", P.indicator, NovaMapper.INDICATORS)
            choice("desktop.wallpaper.scrolling", P.wallpaperScroll, "ON", "OFF", "REVERSE")
            num("desktop.widgets.corner_radius", P.widgetRadius, 0..28)
            bool("desktop.scroll.infinite", P.infiniteScroll); bool("desktop.new_apps.add_to_home", P.autoAddApps)
            bool("desktop.lock", P.desktopLock); bool("desktop.shadow", P.edgeShadow); bool("lookfeel.undo_bar", P.undoBar); bool("lookfeel.drop_targets", P.dropTargets); bool("desktop.wallpaper.zoom_effects", P.wallpaperZoom)
            // Nova tells apart placing and resizing, Mira does not.
            listOf("desktop.widgets.overlap", "desktop.widgets.overlap_when_placing").filter { v.opt(it) is Boolean }.takeIf { it.isNotEmpty() }?.let { k -> used += k; out[P.overlapWidgets.key] = k.any(v::getBoolean) }
            bool("dock.scroll.infinite", P.dockInfinite); num("dock.background.corner_radius", P.dockRadius, 0..32); bool("dock.background.under_nav_bar", P.dockBehindBar)
            bool("dock.overlay.enabled", P.dockOverlay); bool("dock.overlay.close_after_launch", P.dockAutoClose); bool("dock.remember_position", P.dockKeepPage)

            choice("drawer.style", P.drawerStyle, "VERTICAL", "HORIZONTAL", "LIST"); choice("drawer.animation", P.drawerAnimation, "SLIDE", "FADE", "CIRCLE", "ZOOM", "NONE")
            num("drawer.grid.portrait.rows", P.drawerRows, 1..20); num("drawer.grid.portrait.columns", P.drawerCols, 1..20)
            num("drawer.grid.landscape.rows", P.drawerRowsLand, 1..20); num("drawer.grid.landscape.columns", P.drawerColsLand, 1..20)
            bool("drawer.suggested_apps", P.drawerFrequent); bool("drawer.show_keyboard", P.drawerPersistentSearch)
            bool("drawer.fast_scroll", P.drawerFastScroll); bool("drawer.folders_first", P.drawerFoldersFirst); bool("drawer.work_tab", P.drawerWorkTab)
            bool("drawer.infinite_scroll", P.drawerInfinite); bool("drawer.close_after_launch", P.drawerCloseOnLaunch); bool("drawer.remember_position", P.drawerKeepPosition)
            bool("drawer.suggested_shortcuts", P.drawerShortcuts)
            (v.opt("drawer.pull_to_search") as? Boolean)?.let { set("drawer.pull_to_search", P.drawerPull, if (it) "SEARCH" else "CLOSE") }
            word("drawer.tabs.position")?.let { set("drawer.tabs.position", P.drawerTabs, it != "NONE") }; choice("drawer.tabs.position", P.drawerTabPosition, "TOP", "BOTTOM")
            choice("drawer.tabs.style", P.drawerTabStyle, NovaMapper.TABS); bool("drawer.tabs.isolate", P.drawerIsolate); bool("drawer.open.swipe_indicator", P.swipeArrow)
            // What else a swipe does is not in this file. If it does something else here, that stays.
            (v.opt("drawer.open.swipe") as? Boolean)?.let { on ->
                val up = P.gestures.getValue(Gesture.SWIPE_UP); val drawer = Launchable.Do(Action.APP_DRAWER).serialize()
                used += "drawer.open.swipe"; if (on) out[up.key] = drawer else if (app.miralauncher.App.of(c).prefs[up] == drawer) out[up.key] = ""
            }
            bool("misc.media.compact", P.cardMediaCompact)
            // Nova has a switch for each place, Mira has one for the card.
            if (v.opt("novanow.cards.media") == false) out[P.cardMedia.key] = false
            if (v.opt("misc.media.in_drawer") == true) { out[P.cardMedia.key] = true; out[P.cardPlaces.key] = app.miralauncher.App.of(c).prefs[P.cardPlaces] + "DRAWER" }
            val felt = mapOf("drawer.open.haptic" to "UP", "gestures.swipe_down.haptic" to "DOWN")
            if (felt.keys.any(v::has)) { used += felt.keys; out[P.swipeVibrate.key] = felt.filterKeys(v::optBoolean).values.toSet() }
            val buttons = mapOf("drawer.tabs.button.search" to "SEARCH", "drawer.tabs.button.play_store" to "STORE", "drawer.tabs.button.menu" to "MENU")
            if (buttons.keys.any(v::has)) { used += buttons.keys; out[P.drawerMenu.key] = buttons.filterKeys(v::optBoolean).values.toSet() }

            choice("folder.icon.preview", P.folderPreview, NovaMapper.PREVIEWS); choice("folder.icon.shape", P.folderIconShape, NovaMapper.FOLDER_SHAPES)
            bool("folder.icon.outline", P.folderIconOutline); choice("folder.window.style", P.folderStyle, "WINDOW", "IMMERSIVE")
            bool("folder.window.shadow", P.folderShadow); num("folder.window.corner_radius", P.folderRadius, 0..64); bool("folder.window.show_name", P.folderTitle)
            bool("folder.window.align_bottom", P.folderLow); if (word("folder.window.style") == "IMMERSIVE") bool("folder.window.card_background", P.folderCard)
            num("folder.window.grid.rows", P.folderRows, 1..9); num("folder.window.grid.columns", P.folderCols, 1..9)
            choice("folder.window.scroll_direction", P.folderScroll, "HORIZONTAL", "VERTICAL")

            choice("search.desktop_bar.placement", P.searchBar, NovaMapper.PLACEMENTS); num("search.desktop_bar.corner_radius", P.searchBarRadius, 0..28)
            choice("search.drawer_bar.position", P.drawerSearch, "TOP", "BOTTOM", "NONE")
            bool("search.desktop_bar.wireframe", P.searchBarOutline); bool("search.desktop_bar.shadow", P.searchBarShadow); bool("search.desktop_bar.monochrome", P.searchBarPlain); bool("search.drawer_bar.monochrome", P.drawerSearchPlain)
            bool("search.drawer_bar.wireframe", P.drawerSearchOutline); bool("search.drawer_bar.shadow", P.drawerSearchShadow); num("search.drawer_bar.corner_radius", P.drawerSearchRadius, 0..28)
            // Nova rounds a bar off entirely at a number that would leave some of Mira's straight.
            for (p in listOf(P.searchBarRadius, P.drawerSearchRadius)) if ((out[p.key] as? Int ?: 0) >= NovaMapper.ROUND_BAR) out[p.key] = p.default
            (v.opt("search.desktop_bar.direct_google") as? Boolean)?.let { if (!it) used += "search.desktop_bar.direct_google" else NovaMapper.google(c)?.let { set("search.desktop_bar.direct_google", P.searchBarAction, it) } }
            NovaMapper.feed(c, v.opt("novanow.enabled") == true, word("novanow.feed_provider") == "GOOGLE_FEED")?.let { out[P.feed.key] = it }
            bool("novanow.edge_swipe", P.feedAnywhere); (word("novanow.feed_transition"))?.let { if (it in setOf("PAGE", "OVERLAY")) set("novanow.feed_transition", P.feedOver, it == "OVERLAY") }
            choice("novanow.feed_theme", P.feedTheme, mapOf("LIGHT" to "LIGHT", "DARK" to "DARK", "FOLLOW_NIGHT_MODE" to "MODE"))
            if (v.opt("novanow.enabled") == true) {
                set("novanow.enabled", P.feed, OwnFeed.ID); bool("novanow.show_keyboard", P.feedKeyboard)
                val parts = P.feedParts.default.toMutableSet(); if (v.opt("novanow.suggested_apps") == false) parts -= "APPS"; if (v.opt("novanow.suggested_shortcuts") == true) parts += "SHORTCUTS"
                out[P.feedParts.key] = parts; num("novanow.suggested_apps.rows", P.feedAppRows, 1..4); num("novanow.suggested_shortcuts.rows", P.feedShortcutRows, 1..3)
                if (word("novanow.feed_provider") == "GOOGLE_FEED" && Feed.GOOGLE in Feed.providers(c)) out[P.feedNext.key] = Feed.GOOGLE
                for ((time, to) in mapOf("day" to P.feedColor, "night" to P.feedColorDark)) "lookfeel.colors.$time.nova_now".let { at -> NovaColors(c).read(v.optString("$at.background"), v.optInt("$at.opacity", 255))?.let { out[to.key] = NovaColors.set(it.color) } }
            }
            num("search.window.corner_radius", P.searchRadius, 0..40)
            used += "misc.search.immersive"; out[P.searchWindow.key] = v.opt("misc.search.immersive") != true
            bool("misc.search.save_history", P.searchHistory); bool("misc.search.contact_card_view", P.searchCards)
            word("misc.weather.units")?.let { set("misc.weather.units", P.weatherUnit, if (it == "FAHRENHEIT") it else P.weatherUnit.default) }
            bool("search.results.apps_one_row", P.searchOneRow); bool("misc.search.app_shortcuts", P.searchShortcuts)

            for ((k, cell) in mapOf("desktop" to P.desktopCell, "dock" to P.dockCell, "drawer" to P.drawerCell, "folder" to P.folderCell)) {
                num("icons.$k.size", cell.iconScale, 30..250); bool("icons.$k.size.match_desktop", cell.matchDesktop)
                bool("icons.$k.label.visible", cell.label); num("icons.$k.label.size", cell.labelSize, 6..30)
                bool("icons.$k.label.shadow", cell.labelShadow); bool("icons.$k.label.single_line", cell.singleLine)
                choice("icons.$k.label.font", cell.labelFont, mapOf("NORMAL" to "sans-serif", "CONDENSED" to "sans-serif-condensed", "LIGHT" to "sans-serif-light", "MEDIUM" to "sans-serif-medium"))
            }

            colours()
            bool("lookfeel.icons.adaptive_animation", P.iconParallax); bool("lookfeel.icons.pack_autogenerate", P.maskUnthemed); bool("lookfeel.icons.prefer_legacy", P.roundLegacy); bool("lookfeel.icons.shadow", P.iconShadow)
            bool("lookfeel.glass.surfaces", P.glass); (v.opt("lookfeel.glass.icons") as? Boolean)?.let { used += "lookfeel.glass.icons"; if (it) out[P.iconStyle.key] = "GLASS_COLOR" }
            (v.opt("lookfeel.animations.disabled") as? Boolean)?.let { used += "lookfeel.animations.disabled"; if (it) out[P.animSpeed.key] = 0 }
            bool("lookfeel.popup.group_shortcuts", P.popupGroup)
            val rows = mapOf("uninstall" to "UNINSTALL", "play_store" to "STORE", "close_app" to "CLOSE", "relaunch" to "RELAUNCH", "save_apk" to "SAVE", "hide_app" to "HIDE")
            fun menu(where: String) = rows.mapNotNull { (k, row) -> "lookfeel.popup.items.$k.$where".let { n -> (v.opt(n) as? Boolean)?.let { used += n; row to it } } }.toMap()
            used += "badges.notifications_in_popup"; NovaMapper.popup(out, v.opt("badges.notifications_in_popup") as? Boolean, menu("desktop"), menu("drawer"))
            choice("lookfeel.icons.shape", P.iconShape, NovaMapper.SHAPES); choice2("lookfeel.icons.reshape_legacy", P.reshapeLegacy, "OFF")
            choice("lookfeel.app_animation", P.appAnimation, NovaMapper.ANIMATIONS)
            choice("lookfeel.orientation", P.orientation, NovaMapper.ORIENTATIONS)
            (v.opt("lookfeel.status_bar.visible") as? Boolean)?.let { set("lookfeel.status_bar.visible", P.hideStatusBar, !it) }
            bool("lookfeel.status_bar.transparent", P.statusBarClear); bool("lookfeel.nav_bar.transparent", P.navBarClear)
            choice("lookfeel.status_bar.dark_icons", P.statusDarkIcons, mapOf("AUTO" to if (Support.wallpaperContrast) "AUTO" else "OFF", "ON" to "ON", "OFF" to "OFF"))
            num("lookfeel.popup.corner_radius", P.popupRadius, 0..32)

            choice("nightmode.mode", P.nightMode, NovaMapper.nights()); num("nightmode.schedule.day_starts", P.nightEnd, 0..1439); num("nightmode.schedule.night_starts", P.nightStart, 0..1439)
            if (v.opt("badges.enabled") == false) { set("badges.enabled", P.badgeStyle, "OFF"); used += "badges.type" }
            else if (v.opt("badges.enabled") == true) { used += "badges.enabled"; choice("badges.type", P.badgeStyle, NovaMapper.BADGES) }
            choice("badges.position", P.badgePosition, "TOP_RIGHT", "TOP_LEFT", "BOTTOM_RIGHT", "BOTTOM_LEFT")
            word("badges.size")?.let { set("badges.size", P.badgeSize, when (it) { "SMALL" -> 85; "MEDIUM" -> 100; "LARGE" -> 115; else -> null }) }
            val plain = out[P.badgeStyle.key] == "DOT" // always round
            (v.opt("badges.corner_radius") as? Number)?.let { set("badges.corner_radius", P.badgeRadius, if (plain) 100 else NovaMapper.badgeRound(it.toFloat())) }
            (v.opt("badges.outline") as? Boolean)?.let { set("badges.outline", P.badgeOutline, it && !plain) }
            bool("gestures.home_button.default_page_only", P.homeOnlyOnDefault)
        }

        private fun choice2(k: String, p: Pref<Boolean>, off: String) { word(k)?.let { set(k, p, it != off) } }

        /** There is a set of colours for the day and one for the night. */
        private fun colours() {
            val hex = Regex("#[0-9a-fA-F]{6}")
            val seed = v.optString("lookfeel.palette.seed").takeIf(hex::matches)?.drop(1)?.toInt(16)?.let { it or 0xFF000000.toInt() }
            val colors = NovaColors(c, seed, word("lookfeel.palette.source").let { it == null || it == "MATERIAL_YOU" }); used += listOf("lookfeel.palette.seed", "lookfeel.palette.source")
            val names = mapOf("drawer" to "DRAWER", "dock" to "DOCK", "folder" to "FOLDER", "popup_menu" to "POPUP", "search_window" to "SEARCH", "desktop_search_bar" to "SEARCH_BAR", "drawer_search_bar" to "DRAWER_SEARCH")
            fun set(time: String) = names.mapNotNull { (k, place) ->
                val at = "lookfeel.colors.$time.$k"; val shade = colors.read(v.optString("$at.background"), v.optInt("$at.opacity", 255)) ?: return@mapNotNull null
                used += "$at.background"; used += "$at.opacity"; place to shade
            }.toMap(HashMap())
            val day = set("day"); val night = set("night")
            val ground = v.opt("dock.background.enabled") as? Boolean; if (ground != null) used += "dock.background.enabled"
            val match = v.opt("folder.icon.match_window_color") as? Boolean; if (match != null) used += "folder.icon.match_window_color"
            for (all in listOf(day, night)) {
                if (ground == false) all["DOCK"] = NovaColors.Shade(0) // one without a background is seen through entirely
                if (match == true) all["FOLDER"]?.let { all["FOLDER_ICON"] = it }
                // Of a bar that is only an outline, nothing is filled.
                for ((k, place) in mapOf("search.desktop_bar.wireframe" to "SEARCH_BAR", "search.drawer_bar.wireframe" to "DRAWER_SEARCH")) if (v.optBoolean(k)) all[place] = NovaColors.Shade(0x00010101)
            }
            NovaColors.put(day, night, out)
        }
    }
}
