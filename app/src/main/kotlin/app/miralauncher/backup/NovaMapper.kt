package app.miralauncher.backup

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import java.net.URISyntaxException
import kotlin.math.ceil
import kotlin.math.roundToInt
import app.miralauncher.R
import app.miralauncher.count
import app.miralauncher.model.*
import app.miralauncher.str

/** [partial]: the file does not claim to hold every setting, so the others stay as they are. */
class ImportResult(val snapshot: Snapshot, val hasLayout: Boolean, val hasSettings: Boolean, val notes: List<String>, val unmapped: Map<String, String>, val hasDrawer: Boolean = hasLayout, val partial: Boolean = false,
    /** The files of the themes that the user kept. */ val themes: List<ByteArray> = emptyList())

/** Translates Nova's schema and settings into Mira's. See docs/NOVA_FORMAT.md for the format. */
object NovaMapper {
    private const val NOVA = "com.teslacoilsw.launcher"
    private const val FLAG_CUSTOM_ICON = 1
    private const val FLAG_CUSTOM_TITLE = 2
    private const val FLAG_SWIPE_TO_OPEN = 4
    private const val FLAG_AUTOMATIC = 128

    internal val MARGINS = mapOf("NONE" to 0, "SMALL" to 8, "MEDIUM" to 16, "LARGE" to 24, "XLARGE" to 32)
    internal val INDICATORS = mapOf("LINE" to "LINE", "DOTS" to "DOTS", "DOT" to "DOTS", "CIRCLE" to "CIRCLE", "NONE" to "NONE", "OFF" to "NONE")
    internal val EFFECTS = Effects.names.associateWith { it } + mapOf("CARDSTACK" to "CARD_STACK", "REVOLVINGDOOR" to "REVOLVING_DOOR", "NONE" to "SIMPLE")
    internal val PLACEMENTS = mapOf("WIDGET" to "WIDGET", "DOCK" to "DOCK_ABOVE", "ABOVE_DOCK" to "DOCK_ABOVE", "BELOW_DOCK" to "DOCK_BELOW", "NONE" to "NONE")
    internal val SHAPES = Shapes.names.associateWith { it } + mapOf("ROUNDED_SQUARE" to "ROUNDED")
    internal val PREVIEWS = mapOf("GRID" to "GRID", "GRID_PLATFORM" to "GRID", "GRID_9" to "GRID_9", "RADIAL_5" to "RADIAL_5", "RADIAL_9" to "RADIAL_9", "LINE" to "LINE",
        "STACK" to "STACK", "FAN" to "FAN", "FAN_PLATFORM" to "FAN", "FIRST_ITEM_ICON" to "FIRST", "DISABLED" to "NONE")
    internal val ORIENTATIONS = mapOf("NOSENSOR" to "NOSENSOR", "SENSOR" to "SENSOR", "PORTRAIT" to "PORTRAIT", "LANDSCAPE" to "LANDSCAPE", "AUTO" to "SENSOR", "UNSPECIFIED" to "NOSENSOR")
    internal val ANIMATIONS = mapOf("DEFAULT" to "SYSTEM", "SYSTEM" to "SYSTEM", "NONE" to "NONE", "PSEUDO_PIE" to "CIRCLE", "CIRCLE" to "CIRCLE", "BLINK" to "BLINK", "SLIDE_UP" to "SLIDE_UP", "ZOOM" to "SCALE", "REVEAL" to "REVEAL")
    internal val BADGES = mapOf("NUMERIC" to "DOT", "DOTS" to "DOT", "DOT" to "DOT", "DYNAMIC" to "DYNAMIC")
    internal fun nights() = (if (Support.systemNight) "SYSTEM" else "TIME").let { mapOf("AUTO" to "TIME", "CUSTOM" to "TIME", "SCHEDULE" to "TIME", "DEFAULT" to it, "SYSTEM" to it, "ALWAYS" to "ALWAYS", "ON" to "ALWAYS", "NEVER" to "OFF", "OFF" to "OFF") }

    /** Things Mira always does. Having had one switched off in Nova is worth a mention; for anything else unknown, "off" is what Mira does too. */
    internal val ALWAYS = setOf("show_drop_targets", "lookfeel.drop_targets", "folder.window.card_background", "lookfeel.popup.card_background", "misc.search.save_history", "badges.outline", "search.desktop_bar.shadow")

    /** What Mira does anyway, so nothing is lost. */
    private val NORMAL = mapOf<String, Any>("show_drop_targets" to true, "color_palette_mode" to 0, "notification_bar_hide_clock" to "DISABLED")
    private val ENGINES = mapOf("DDG" to "DUCKDUCKGO", "DUCKDUCKGO" to "DUCKDUCKGO", "GOOGLE" to "GOOGLE", "BING" to "BING", "STARTPAGE" to "STARTPAGE", "BRAVE" to "BRAVE", "ECOSIA" to "ECOSIA")
    private val PLACES = mapOf("PLAY" to "STORE", "GOOGLE" to "GOOGLE", "WIKIPEDIA" to "WIKIPEDIA", "MAPS" to "MAPS", "YOUTUBE" to "YOUTUBE", "SPOTIFY" to "SPOTIFY")

    private val ACTIONS = mapOf(
        "APP_DRAWER" to Action.APP_DRAWER,
        "APP_SEARCH" to Action.APP_SEARCH,
        "TEXT_SEARCH" to Action.WEB_SEARCH,
        "VOICE_SEARCH" to Action.VOICE_SEARCH,
        "EXPAND_STATUS_BAR" to Action.EXPAND_NOTIFICATIONS,
        "EXPAND_QUICK_SETTINGS" to Action.EXPAND_QUICK_SETTINGS,
        "SHOW_RECENT_APPS" to Action.RECENT_APPS,
        "SHOW_PREVIEWS" to Action.SHOW_PREVIEWS,
        "SHOW_DEFAULT_PAGE" to Action.DEFAULT_PAGE,
        "GOTO_DEFAULT_PAGE" to Action.DEFAULT_PAGE,
        "DEFAULT_PAGE" to Action.DEFAULT_PAGE,
        "GOTO_DEFAULT_SCREEN" to Action.DEFAULT_PAGE,
        "GOTO_SCREEN" to Action.GO_TO_PAGE,
        "GOTO_PAGE" to Action.GO_TO_PAGE,
        "GO_TO_PAGE" to Action.GO_TO_PAGE,
        "TOGGLE_DOCK" to Action.TOGGLE_DOCK,
        "TOGGLE_STATUS_BAR" to Action.TOGGLE_STATUS_BAR,
        "TOGGLE_NOTIFICATION_BAR" to Action.TOGGLE_STATUS_BAR,
        "TOGGLE_NIGHT_MODE" to Action.TOGGLE_NIGHT_MODE,
        "LOCK_SCREEN" to Action.LOCK_SCREEN,
        "SCREEN_LOCK" to Action.LOCK_SCREEN,
        "PREVIOUS_APP" to Action.PREVIOUS_APP,
        "POWER_DIALOG" to Action.POWER_MENU,
        "RESTART" to Action.RESTART,
    )

    fun map(c: Context, raw: NovaRaw): ImportResult {
        val notes = ArrayList<String>()
        val prefs = HashMap<String, Any>()
        val unmapped = LinkedHashMap(PrefMapper(raw.prefs, prefs).run())

        val customIcons = raw.rows("customIcons").mapNotNull { r -> (r.long("_id") ?: return@mapNotNull null) to (layered(r.blob("icon"), r.blob("adaptivefg")) ?: return@mapNotNull null) }.toMap()
        fun iconOf(r: Row): ByteArray? =
            r.str("customIconSource")?.let { Regex("/customIcons/(\\d+)$").find(it) }?.let { customIcons[it.groupValues[1].toLong()] } ?: r.blob("icon")

        // Names are compared with what the apps call themselves, unless Nova stored them in another language.
        val installed = (c.applicationContext as? app.miralauncher.App)?.apps
        val sameLanguage = raw.prefs["allapps_locale"]?.toString()?.let { java.util.Locale.forLanguageTag(it.replace('_', '-')).language }.let { it.isNullOrEmpty() || it == java.util.Locale.getDefault().language }
        fun renamed(t: Launchable.App, title: String?) = sameLanguage && !title.isNullOrBlank() && installed?.find(t)?.let { it.info.label.toString().trim() != title.trim() } == true

        val items = ArrayList<Item>()
        val groupItems = HashMap<Long, ArrayList<Item>>()
        var unsupported = 0
        for (r in raw.rows("favorites")) {
            val container = r.long("container") ?: continue
            val type = r.int("itemType") ?: continue
            if (type == -1) continue // placeholder row
            val item = toItem(r, type, container, iconOf(r))
            if (item == null) {
                unsupported++
                if (Box.groupId(container) != null) unmapped["drawer folder ${Box.groupId(container)}, entry ${r.long("_id")}"] = "type $type ${r.str("intent").orEmpty()}"
                continue
            }
            Box.groupId(container)?.let { groupItems.getOrPut(it) { ArrayList() } += item } ?: run { items += item }
        }
        if (unsupported > 0) notes += c.count(R.plurals.note_unsupported, unsupported)

        val groups = mapGroups(c, raw, groupItems, items, unmapped, ::iconOf)
        val lost = GroupTree.repair(groups)
        if (lost > 0) notes += c.count(R.plurals.note_lost_links, lost)

        val folders = items.filter { it.type == ItemType.FOLDER }.associateBy { it.id }
        val orphans = items.filter { it.container >= 0 && it.container !in folders }
        if (orphans.isNotEmpty()) {
            notes += c.count(R.plurals.note_orphans, orphans.size)
            items.removeAll { o -> orphans.any { it === o } }
        }
        for (f in folders.values) items.filter { it.container == f.id }
            .sortedWith(compareBy({ it.rank }, { it.y }, { it.x })).forEachIndexed { i, it -> it.rank = i }

        if (items.isNotEmpty()) placeScreens(raw, items, prefs)

        if (raw.rows("drawer_groups").any { "WIDGET" in it.str("groupType").orEmpty().uppercase() }) prefs[P.drawerWidgets.key] = true

        val hidden = raw.rows("appgroups").filter { it.long("groupId") == -1L && folderRef(it.str("component")) == null }.mapNotNull { appKey(it.str("component")) }.toSet()
        // Newer versions store a name only if the user chose it, so there some rows have none.
        val onlyChosen = raw.rows("allapps").any { it.str("title") == null }
        val overrides = raw.rows("allapps").mapNotNull { r ->
            val key = appKey(r.str("componentName"), r.long("profileId")) ?: return@mapNotNull null
            val icon = if (r.str("customIconSource") != null) iconOf(r) else null
            val title = r.str("title").takeIf { (r.int("flags") ?: 0) and FLAG_CUSTOM_TITLE != 0 || onlyChosen || renamed(Launchable.App(ComponentName.unflattenFromString(key.substringBefore('#'))!!, key.substringAfter('#').toLong()), it) }
            if (icon == null && title == null) null else AppOverride(key, title, icon)
        }.distinctBy { it.key }
        // Nova does not mark every renamed icon as such. One that shares its name with the drawer follows that instead.
        val names = overrides.associate { it.key to it.title }
        for (i in items) (i.target as? Launchable.App)?.let { t -> if (!i.customTitle && renamed(t, i.title) && names[appKey(t)] != i.title) i.customTitle = true }

        // Folders keep a copy of each app's name and icon, which is all there is to go by for apps this phone does not have.
        val remembered = (groupItems.values.flatten() + items).filter { it.target is Launchable.App && it.title.isNotBlank() }
            .groupBy { (it.target as Launchable.App).component.packageName }.map { (pkg, all) ->
                val title = all.groupingBy { it.title.trim() }.eachCount().maxByOrNull { it.value }!!.key
                AppOverride(AppOverride.memory(pkg), title, all.firstNotNullOfOrNull { it.icon })
            }

        val widgets = items.count { it.type == ItemType.WIDGET }
        if (widgets > 0) notes += c.count(R.plurals.note_widgets, widgets)
        if (unmapped.isNotEmpty()) {
            notes += c.count(R.plurals.note_unmapped, unmapped.size)
            prefs[P.unmapped.key] = unmapped.entries.joinToString("\n") { "${it.key}=${it.value}" }
        }
        return ImportResult(Snapshot(items, groups, hidden, overrides + remembered, prefs), "favorites" in raw.tables, raw.prefs.isNotEmpty(), notes, unmapped, "drawer_groups" in raw.tables || "appgroups" in raw.tables)
    }

    private fun toItem(r: Row, type: Int, container: Long, icon: ByteArray?): Item? {
        val flags = r.int("novaFlags") ?: 0
        val profile = profile(r.long("profileId"))
        val dock = container == Box.DOCK
        val item = Item(
            id = r.long("_id") ?: return null,
            container = container,
            screen = r.int("screen") ?: 0,
            x = (r.num("cellX") ?: r.num("hotseatRank") ?: 0.0).toFloat(),
            y = if (dock) 0f else (r.num("cellY") ?: 0.0).toFloat(),
            w = (r.num("spanX") ?: 1.0).toFloat().coerceAtLeast(0.5f),
            h = (r.num("spanY") ?: 1.0).toFloat().coerceAtLeast(0.5f),
            rank = r.int("rank") ?: 0,
            title = r.str("title").orEmpty(),
            customTitle = flags and FLAG_CUSTOM_TITLE != 0,
            icon = icon,
            customIcon = icon != null && (flags and FLAG_CUSTOM_ICON != 0 || r.str("customIconSource") != null),
            swipeUp = gesture(r.str("flingUpIntent")),
            swipeDown = gesture(r.str("flingDownIntent")),
            swipeToOpen = flags and FLAG_SWIPE_TO_OPEN != 0 || r.bool("flingAsTap"),
            profile = profile,
        )
        // Among the contents of a drawer folder, another drawer folder is an "app" of Nova's own.
        val sub = if (container <= -200) folderRef(r.str("intent")) else null
        if (sub != null) { item.type = ItemType.FOLDER; item.link = -sub; return item }
        when (type) {
            0, 1, 6 -> {
                item.target = target(r.str("intent"), item.title, profile) ?: return null
                // A shortcut has no app icon of its own to fall back on, so its stored one is always wanted.
                if (item.target !is Launchable.App && icon != null) item.customIcon = true
            }
            2 -> item.type = ItemType.FOLDER
            4, 5 -> {
                item.type = ItemType.WIDGET
                item.provider = r.str("appWidgetProvider")?.substringBefore('#')?.let(ComponentName::unflattenFromString) ?: return null
                // Widget ids belong to the old launcher on the old install; they are never valid here.
                item.widgetId = -1
            }
            1001 -> item.type = ItemType.SEARCH_BAR
            else -> return null
        }
        return item
    }

    /** Screen ids can be sparse and unordered; turn them into page numbers. Then make the grid hold every item. */
    private fun placeScreens(raw: NovaRaw, items: List<Item>, prefs: MutableMap<String, Any>) {
        val desk = items.filter { it.container == Box.DESKTOP }
        val rank = raw.rows("workspaceScreens").mapNotNull { r -> (r.int("_id") ?: return@mapNotNull null) to (r.int("screenRank") ?: 0) }.toMap()
        val ids = (rank.keys + desk.map { it.screen }).distinct().sortedWith(compareBy({ rank[it] ?: Int.MAX_VALUE }, { it }))
        val page = ids.withIndex().associate { it.value to it.index }
        desk.forEach { it.screen = page.getValue(it.screen) }

        val pages = maxOf(ids.size, prefs[P.pageCount.key] as? Int ?: 1, 1)
        prefs[P.pageCount.key] = pages
        (prefs[P.defaultPage.key] as? Int)?.let { prefs[P.defaultPage.key] = it.coerceIn(0, pages - 1) }

        fun need(sel: (Item) -> Float) = ceil((desk.maxOfOrNull(sel) ?: 1f) - 0.01f).toInt()
        prefs[P.desktopCols.key] = maxOf(prefs[P.desktopCols.key] as? Int ?: P.desktopCols.default, need { it.x + it.w })
        prefs[P.desktopRows.key] = maxOf(prefs[P.desktopRows.key] as? Int ?: P.desktopRows.default, need { it.y + it.h })
        if (desk.any { it.x % 1f != 0f || it.y % 1f != 0f || it.w % 1f != 0f || it.h % 1f != 0f }) prefs[P.subgrid.key] = true

        val dockPages = prefs[P.dockPages.key] as? Int ?: 1
        val dock = items.filter { it.container == Box.DOCK && it.screen < dockPages }
        dock.maxOfOrNull { ceil(it.x + it.w - 0.01f).toInt() }?.let {
            prefs[P.dockCols.key] = maxOf(prefs[P.dockCols.key] as? Int ?: P.dockCols.default, it)
        }
    }

    /**
     * Drawer tabs and folders. A folder row inside a group becomes a folder of its own, at any depth. Its contents
     * are stored like those of a home folder, so they are taken out of [items] here.
     */
    private fun mapGroups(c: Context, raw: NovaRaw, groupItems: Map<Long, List<Item>>, items: MutableList<Item>, unread: MutableMap<String, String>, icon: (Row) -> ByteArray?): List<Group> {
        val members = raw.rows("appgroups").groupBy({ it.long("groupId") ?: -1 }, { it.str("component") })
        val nested = ArrayList<Group>()
        var nextId = (raw.rows("drawer_groups").mapNotNull { it.long("_id") }.maxOrNull() ?: 0) + 1
        val known = raw.rows("drawer_groups").mapNotNull { it.long("_id") }.toSet()

        fun entry(i: Item): String? {
            (i.target as? Launchable.App)?.let { return appKey(it) }
            if (i.type != ItemType.FOLDER) return null
            if (i.link < 0) return Group.ref(-i.link).takeIf { -i.link in known }
            val g = Group(nextId++, i.title.ifEmpty { c.str(R.string.unnamed_folder) }, GroupType.FOLDER, nested.size, hideFromAll = false)
            nested += g
            val inside = items.filter { it.container == i.id }.sortedBy { it.rank }
            items.removeAll { o -> inside.any { it === o } }
            g.apps = inside.mapNotNull(::entry).distinct()
            return g.ref
        }
        val folderIds = raw.rows("drawer_groups").filter { "FOLDER" in it.str("groupType").orEmpty().uppercase() }.mapNotNull { it.long("_id") }.toSet()
        /**
         * A folder in a folder is anything that is not an app and names another folder's number, whether as it is or as
         * the container that folder's contents are kept in. What makes no sense is reported.
         */
        fun member(s: String?, group: String): String? {
            s ?: return null
            folderRef(s)?.takeIf { it in known }?.let { return Group.ref(it) }
            s.toLongOrNull()?.takeIf { it in known }?.let { return Group.ref(it) }
            val app = ComponentName.unflattenFromString(s.substringBefore('#'))
            val ours = app == null || app.packageName.startsWith(NOVA) && (s.substringBefore('#').any(Char::isDigit) || "older" in s)
            if (!ours) return appKey(s)
            Regex("-?\\d+").findAll(s).mapNotNull { it.value.toLongOrNull() }.map { Box.groupId(it) ?: it }.firstOrNull { it in folderIds }?.let { return Group.ref(it) }
            unread["in drawer folder “$group”"] = listOfNotNull(unread["in drawer folder “$group”"], s).joinToString(", ")
            return null
        }

        // Nova also keeps folders it filled by itself, one per app category. They are only shown if that option is on.
        val automatic = raw.prefs["drawer_smart_folders"] == true
        return raw.rows("drawer_groups").filter { automatic || (it.int("flags") ?: 0) and FLAG_AUTOMATIC == 0 }.mapNotNull { r ->
            val id = r.long("_id") ?: return@mapNotNull null
            val kind = r.str("groupType").orEmpty().uppercase()
            val type = when {
                kind == "TAB_APPS" -> GroupType.ALL_APPS
                // Mira makes this tab itself, and only when there are work apps.
                "WIDGET" in kind || "WORK" in kind -> return@mapNotNull null
                "FOLDER" in kind -> GroupType.FOLDER
                else -> GroupType.TAB
            }
            val placed = groupItems[id].orEmpty().sortedBy { it.rank }.mapNotNull(::entry)
            Group(id, r.str("title") ?: c.str(R.string.apps), type, r.int("tabOrder") ?: 0, r.bool("hideApps"), (placed + members[id].orEmpty().mapNotNull { member(it, r.str("title").orEmpty()) }).distinct(), if (type == GroupType.FOLDER) icon(r) else null)
        } + nested
    }

    /** Nova keeps some icons as a background and a foreground, like Android's own: 108 units wide, of which the middle 72 are seen. */
    private fun layered(back: ByteArray?, front: ByteArray?): ByteArray? {
        if (back == null || front == null) return back ?: front
        val b = android.graphics.BitmapFactory.decodeByteArray(back, 0, back.size) ?: return front
        val f = android.graphics.BitmapFactory.decodeByteArray(front, 0, front.size) ?: return back
        val n = 192
        val out = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out); val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        val all = android.graphics.Rect(-n / 4, -n / 4, n + n / 4, n + n / 4)
        canvas.drawBitmap(b, null, all, paint); canvas.drawBitmap(f, null, all, paint)
        return java.io.ByteArrayOutputStream().also { out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /** `com.teslacoilsw.launcher/FOLDER:-213` is drawer folder 13: folders are named by the container their contents are in. */
    private fun folderRef(s: String?): Long? = s?.let { Regex("$NOVA/FOLDER(?::|%3A)(-\\d+)").find(it) }?.let { Box.groupId(it.groupValues[1].toLong()) }

    fun appKey(t: Launchable.App) = "${t.component.flattenToString()}#${t.profile}"

    private fun profile(p: Long?) = if (p == null || p <= 0) -1L else p

    /** `pkg/.Cls#profile`, as used by Nova, to `pkg/pkg.Cls#profile`. */
    private fun appKey(s: String?, profile: Long? = null): String? {
        s ?: return null
        val c = ComponentName.unflattenFromString(s.substringBefore('#')) ?: return null
        return "${c.flattenToString()}#${profile(profile ?: s.substringAfter('#', "").toLongOrNull())}"
    }

    /** Gesture settings look like `Label$#Intent;...;end`. */
    fun gesture(s: String?): Launchable? {
        s ?: return null
        val at = s.indexOf("#Intent;")
        if (at < 0) return null
        return target(s.substring(at), s.substring(0, at).removeSuffix("$"), -1)
    }

    fun target(uri: String?, label: String, profile: Long): Launchable? {
        uri ?: return null
        val intent = try {
            // Newer Android versions write a field that older ones refuse to parse.
            Intent.parseUri(uri.replace(Regex("extendedLaunchFlags=0x[0-9a-fA-F]+;"), ""), 0)
        } catch (_: URISyntaxException) {
            return null
        } catch (_: NumberFormatException) {
            return null
        }
        intent.getStringExtra("LAUNCHER_ACTION")?.let { name ->
            val action = ACTIONS[name] ?: Action.entries.find { it.name == name } ?: return null
            val arg = if (action != Action.GO_TO_PAGE) 0 else intent.extras?.let { e ->
                // Nova counts pages from 0, Mira from 1.
                @Suppress("DEPRECATION") e.get("PAGE_NUMBER")?.toString()?.toIntOrNull()?.plus(1)
            } ?: 0
            return Launchable.Do(action, arg)
        }
        val c = intent.component
        if (c?.packageName == NOVA) return if ("Settings" in c.className) Launchable.Do(Action.SETTINGS) else null
        val user = (intent.extras?.let { @Suppress("DEPRECATION") it.get("profile") } as? Long)?.takeIf { it > 0 } ?: profile
        intent.getStringExtra("shortcut_id")?.let { id ->
            return Launchable.Shortcut(intent.`package` ?: c?.packageName ?: return null, id, user, label, c?.className)
        }
        if (c != null && intent.action == Intent.ACTION_MAIN && intent.data == null) return Launchable.App(c, user)
        return Launchable.Launch(intent, label)
    }

    /** Settings translation. Whatever is not consumed ends up in the unmapped list, never silently dropped. */
    private class PrefMapper(private val src: Map<String, Any>, private val out: MutableMap<String, Any>) {
        private val used = HashSet<String>()

        private fun str(k: String): String? { used += k; return src[k]?.toString() }
        private fun int(k: String): Int? { used += k; return (src[k] as? Number)?.toInt() }
        private fun <T : Any> set(p: Pref<T>, v: T?) { if (v != null) out[p.key] = v }
        private fun bool(k: String, p: Pref<Boolean>) { used += k; set(p, src[k] as? Boolean) }
        private fun num(k: String, p: Pref<Int>, range: IntRange) = set(p, int(k)?.coerceIn(range))
        private fun choice(k: String, p: Pref<String>, options: Map<String, String>) {
            val v = src[k]?.toString() ?: return
            val n = v.uppercase().replace("_", "").replace(" ", "")
            options.entries.find { it.key.replace("_", "") == n }?.let { used += k; set(p, it.value) }
        }
        private fun choice(k: String, p: Pref<String>, vararg same: String) = choice(k, p, same.associateWith { it })

        fun run(): Map<String, String> {
            grid("desktop_grid", P.desktopRows, P.desktopCols, "desktop_grid_rows", "desktop_grid_cols", P.subgrid)
            bool("desktop_grid_subgrid", P.subgrid)
            grid("drawer_grid", P.drawerRows, P.drawerCols, "drawer_app_grid_rows", "drawer_app_grid_cols", null)
            grid("drawer_grid_land", P.drawerRowsLand, P.drawerColsLand, "drawer_app_grid_land_rows", "drawer_app_grid_land_cols", null)
            num("dock_grid_cols", P.dockCols, 1..12)
            num("dock_pages_count", P.dockPages, 1..5)
            num("workspace_screen_count", P.pageCount, 1..30)
            num("desktop_default_page", P.defaultPage, 0..29)
            cell("desktop_cellspecs", P.desktopCell); cell("drawer_cellspecs", P.drawerCell)
            cell("folder_cellspecs", P.folderCell); cell("dock_cellspecs", P.dockCell)

            for ((k, p) in listOf("desktop_width_margin" to P.desktopPadW, "desktop_height_margin" to P.desktopPadH, "dock_width_margin" to P.dockPadW,
                "dock_height_margin" to P.dockPadH, "drawer_width_margin" to P.drawerPadW)) src[k]?.toString()?.let { v ->
                MARGINS[v.uppercase().replace("_", "")]?.let { used += k; set(p, it) }
            }

            bool("dock_enable", P.dockEnabled); bool("dock_infinite_scroll", P.dockInfinite)
            bool("desktop_infinite_scroll", P.infiniteScroll);
            bool("drawer_infinite_scroll", P.drawerInfinite)
            choice("wallpaper_scrolling", P.wallpaperScroll, "ON", "OFF", "REVERSE"); bool("wallpaper_zoom_effects", P.wallpaperZoom)
            choice("desktop_scroll_indicator", P.indicator, INDICATORS)
            choice("scroll_effect", P.scrollEffect, EFFECTS); choice("drawer_scroll_effect", P.drawerEffect, EFFECTS)
            choice("searchbar_placement", P.searchBar, PLACEMENTS)
            for (k in listOf("qsb_style", "desktop_searchbar_style")) {
                val v = src[k]?.toString() ?: continue
                Regex("#[0-9a-fA-F]{8}").find(v)?.let { used += k; set(P.searchBarColor, color(it.value)) }
            }

            choice("drawer_style", P.drawerStyle, "VERTICAL", "HORIZONTAL", "LIST")
            (src["drawer_menu_action_set"] as? Set<*>)?.let { s ->
                val known = mapOf("MARKET" to "STORE", "SEARCH" to "SEARCH", "MENU" to "MENU")
                // Reported as not carried over only if it holds something unknown.
                if (s.all { it in known }) used += "drawer_menu_action_set"
                set(P.drawerMenu, s.mapNotNull { known[it] }.toSet())
            }
            choice("drawer_searchbar_position", P.drawerSearch, "TOP", "BOTTOM", "NONE")
            choice("drawer_tabbar_position", P.drawerTabPosition, "TOP", "BOTTOM")
            bool("drawer_enable_tabs", P.drawerTabs); bool("drawer_fastscroll", P.drawerFastScroll)
            bool("drawer_persistent_search", P.drawerPersistentSearch); bool("drawer_show_keyboard_by_default", P.drawerPersistentSearch)
            bool("drawer_predictive_apps", P.drawerFrequent); bool("drawer_predictive_shortcuts", P.drawerShortcuts)
            (src["drawer_user_reset"] as? Boolean)?.let { used += "drawer_user_reset"; set(P.drawerKeepPosition, !it) }
            if (src["drawer_tab_style"] == "CLASSIC") { used += "drawer_tab_style"; set(P.drawerTabStyle, "CLASSIC") }
            bool("icon_normalization_shadows", P.normalizeIcons)
            bool("drawer_work_tab", P.drawerWorkTab); bool("drawer_autoclose", P.drawerCloseOnLaunch)
            bool("drawer_folders_before_apps", P.drawerFoldersFirst); bool("drawer_cards", P.drawerCards)
            set(P.drawerCardColor, int("drawer_card_color"))
            choice("drawer_animation", P.drawerAnimation, mapOf("SLIDE" to "SLIDE", "FADE" to "FADE", "CIRCLE" to "CIRCLE", "ZOOM" to "ZOOM", "NONE" to "NONE"))
            val bg = int("drawer_background_color")
            val transparency = int("drawer_transparency")
            // Newer versions keep the transparency in the colour, and leave the old setting behind.
            if (bg != null) set(P.drawerColor, if (bg ushr 24 in 1..254) bg else bg and 0xFFFFFF or ((255 - (transparency ?: 0).coerceIn(0, 255)) shl 24))

            folderWindow(); folderIcon()
            choice("folder_animation", P.folderAnimation, "CIRCLE", "ZOOM", "FADE", "NONE")

            str("theme_icon_pack")?.split(':')?.firstOrNull { Regex("[a-zA-Z]\\w*(\\.\\w+)+").matches(it) }?.let { set(P.iconPack, it) }
            bool("icon_theme_masking", P.maskUnthemed)
            choice("adaptive_icon_shape", P.iconShape, SHAPES)
            // Newer versions: {SHAPE:{4:SQUIRCLE}:{4:SQUIRCLE}:…}, one for each corner.
            src["adaptive_icon_shape"]?.toString()?.let { v ->
                val corners = Regex("\\{\\d+:([A-Z_]+)\\}").findAll(v).map { it.groupValues[1].let { s -> if (s == "ROUNDED_SQUARE") "ROUNDED" else s } }.toSet()
                val each = Regex("\\{\\d+:([A-Z_]+)\\}").findAll(v).map { it.groupValues[1].let { s -> if (s == "ROUNDED_SQUARE") "ROUNDED" else s } }.toList()
                if (corners.size > 1 && each.size == 4 && each.all { it in Shapes.corners }) { used += "adaptive_icon_shape"; set(P.iconShape, "CUSTOM"); each.forEachIndexed { i, s -> set(P.corners[i], s) } }
                corners.singleOrNull()?.takeIf { it in Shapes.names }?.let { used += "adaptive_icon_shape"; set(P.iconShape, it) }
            }
            str("adaptive_icon_reshape")?.let { set(P.reshapeLegacy, it != "OFF") }
            bool("adaptive_icon_anim", P.iconBounce); bool("adaptive_icon_prefer_legacy", P.roundLegacy); bool("drawer_smart_folders", P.drawerSmart); bool("dock_show_shadow", P.dockShadow)
            (src["popup_menu_include_notifications"] as? Boolean)?.let { used += "popup_menu_include_notifications"; set(P.popupItems, if (it) P.popupItems.default else P.popupItems.default - "NOTIFICATIONS") }
            badges()
            choice("screen_orientation", P.orientation, ORIENTATIONS)
            choice("notification_bar_dark_icons", P.statusDarkIcons, mapOf("AUTO" to if (Support.wallpaperContrast) "AUTO" else "OFF", "ON" to "ON", "OFF" to "OFF"))
            choice("activity_animation", P.appAnimation, ANIMATIONS)
            (src["show_notification_bar"] as? Boolean)?.let { used += "show_notification_bar"; set(P.hideStatusBar, !it) }
            bool("desktop_lock", P.desktopLock); bool("auto_add_shortcuts", P.autoAddApps); bool("google_now_bezel_swipe", P.feedAnywhere); set(P.widgetRadius, int("widget_corner_radius")?.coerceIn(0, 32))
            // Nova tells apart placing and resizing, Mira does not.
            listOf("widget_overlap", "widget_overlap_when_placing").filter { src[it] is Boolean }.takeIf { it.isNotEmpty() }?.let { k -> used += k; set(P.overlapWidgets, k.any { src[it] == true }) }
            bool("search_limit_apps_to_one_row", P.searchOneRow); bool("enable_card_view", P.searchCards); bool("drawer_search_keyboard_incognito", P.searchPrivate); bool("notification_bar_transparency", P.statusBarClear)
            bool("navigation_bar_transparency", P.navBarClear); bool("show_undo_bar", P.undoBar)
            (src["disable_animations"] as? Boolean)?.let { used += "disable_animations"; if (it) set(P.animSpeed, 0) }
            // Cards, grouping, corners, background and the colour of the signs: false:true:8:#ffffffff:#40302. Mira picks that last one by itself.
            str("popup_menu_style_config")?.split(':')?.takeIf { it.size >= 4 }?.let { v ->
                set(P.popupGroup, v[1].toBooleanStrictOrNull()); set(P.popupRadius, v[2].toIntOrNull()?.coerceIn(0, 32))
                set(P.popupColor, v[3].removePrefix("#").toLongOrNull(16)?.toInt())
            }

            choice("night_mode", P.nightMode, nights())
            set(P.nightColor, int("night_mode_bg_color"))
            val targets = mapOf("night_mode_auto_searchbar" to "SEARCH_BAR", "night_mode_auto_drawer" to "DRAWER", "night_mode_auto_folder" to "FOLDER", "night_mode_auto_search_window" to "SEARCH", "night_mode_auto_drawer_icon" to "DRAWER_ICON")
            if (targets.keys.any { it in src }) {
                used += targets.keys
                // Newer versions leave all of these off, whatever is dark. Then everything is, as usual in Mira.
                val dark = targets.filterKeys { src[it] == true }.values.toSet()
                if (dark.isNotEmpty()) set(P.nightTargets, dark + "POPUP" + "SEARCH") // A bright search page in dark mode helps nobody.
            }
            set(P.searchWindow, true) // Nova knows no other way.
            set(P.searchColor, int("appsearch_background")); searchProviders(); bool("branch_search_contacts", P.searchContacts)
            choice("appsearch_default_tab", P.searchTab, mapOf("FREQUENT" to "FREQUENT", "RECENT" to "RECENT", "NEW_UPDATED" to "NEW", "NONE" to "NONE"))

            for ((k, g) in mapOf(
                "gesture_swipe_up" to Gesture.SWIPE_UP, "gesture_swipe_down" to Gesture.SWIPE_DOWN, "gesture_double_tap" to Gesture.DOUBLE_TAP,
                "gesture_swipe_left" to Gesture.SWIPE_LEFT, "gesture_swipe_right" to Gesture.SWIPE_RIGHT,
                "gesture_double_tap_swipe_up" to Gesture.DOUBLE_TAP_SWIPE_UP, "gesture_double_tap_swipe_down" to Gesture.DOUBLE_TAP_SWIPE_DOWN,
                "gesture_two_finger_scroll_up" to Gesture.TWO_FINGER_UP, "gesture_two_finger_scroll_down" to Gesture.TWO_FINGER_DOWN,
                "gesture_pinch" to Gesture.PINCH_IN, "gesture_pinch_out" to Gesture.PINCH_OUT,
                "gesture_rotate_cw" to Gesture.ROTATE_CW, "gesture_rotate_ccw" to Gesture.ROTATE_CCW,
                "home_button_intent" to Gesture.HOME, "long_menu_intent" to Gesture.LONG_MENU,
            )) {
                val v = src[k]?.toString() ?: continue
                val t = gesture(v)
                // An empty value means "nothing"; a non-empty one we cannot translate is reported instead.
                if (t != null || "#Intent" !in v) { used += k; set(P.gestures.getValue(g), t?.serialize().orEmpty()) }
            }
            bool("home_button_action_default_page_only", P.homeOnlyOnDefault)

            return src.filter { (k, v) -> k !in used && !isInternal(k) && !(v == false && k !in ALWAYS) && NORMAL[k] != v }.mapValues { it.value.toString() }
        }

        /** Bookkeeping that is not a user preference. */
        private fun isInternal(k: String) = k.all(Char::isDigit) || k.startsWith("google_now_") || k.endsWith("_version") || k.endsWith("_update_time") ||
            k in setOf("system_build_prop_md5", "system_dpi", "did_quickstart", "nova_prime", "allapps_locale", "backup_location", "preset_dock_add_allapps",
                "analytics_enabled", "first_install_version", "launcher_default_state", "launcher_default_retry_count", "smart_folder_submission_setting", "weather_fixed_location", "weather_units", "qsb_date_format", "nova_search_inline_providers", "drawer_swipe_from_dock", "color_scheme_day", "color_scheme_night") ||
            Regex("^(last|win_back|user_tier_status|themes_home_icon|nova_agents|agent_os|nova_now|integrations|launcher_last|default_launcher)_.*|.*(_did_initial_load|_eligibility_checked|_icon_added)$").matches(k)

        /** The combined string is `ROWSxCOLS[ subgrid]`. It wins, because the separate ints can be stale. */
        private fun grid(k: String, rows: Pref<Int>, cols: Pref<Int>, rowsKey: String, colsKey: String, sub: Pref<Boolean>?) {
            num(rowsKey, rows, 1..20); num(colsKey, cols, 1..20)
            val v = str(k) ?: return
            val m = Regex("(\\d+)x(\\d+)").find(v) ?: return
            set(rows, m.groupValues[1].toInt().coerceIn(1, 20)); set(cols, m.groupValues[2].toInt().coerceIn(1, 20))
            if (sub != null) set(sub, "subgrid" in v)
        }

        /** `iconScale:label:labelSize:labelColor:shadow:font:singleLine:sameIconSizeAsDesktop` */
        private fun cell(k: String, c: P.Cell) {
            val f = str(k)?.split(':') ?: return
            f.getOrNull(0)?.toFloatOrNull()?.let { set(c.iconScale, (it * 100).roundToInt().coerceIn(30, 250)) }
            f.getOrNull(1)?.toBooleanStrictOrNull()?.let { set(c.label, it) }
            f.getOrNull(2)?.toFloatOrNull()?.let { set(c.labelSize, it.roundToInt().coerceIn(6, 30)) }
            set(c.labelColor, f.getOrNull(3)?.let { s -> color(s) ?: s.toIntOrNull()?.takeIf { it ushr 24 != 0 } })
            f.getOrNull(4)?.toBooleanStrictOrNull()?.let { set(c.labelShadow, it) }
            f.getOrNull(5)?.takeIf { it.startsWith("sans") }?.let { set(c.labelFont, it) }
            f.getOrNull(6)?.toBooleanStrictOrNull()?.let { set(c.singleLine, it) }
            if (k != "desktop_cellspecs") f.getOrNull(7)?.toBooleanStrictOrNull()?.let { set(c.matchDesktop, it) }
        }

        /** `[["DDG"],["PLAY"]]`: the first web search becomes the main one, the rest are further places to search. */
        private fun searchProviders() {
            val k = "drawer_search_providers"
            val all = Regex("\"([A-Z_]+)\"").findAll(src[k]?.toString() ?: return).map { it.groupValues[1] }.toList()
            if (all.isEmpty()) return
            val main = all.firstOrNull { it in ENGINES }
            set(P.searchProvider, ENGINES[main]); set(P.searchMore, (all - setOfNotNull(main)).mapNotNull { PLACES[it] }.toSet())
            // Reported as not carried over only if it holds something unknown.
            if (all.all { it == main || it in PLACES }) used += k
        }

        /** `border:colour:text colour:size:text size` */
        private fun badges() {
            val on = src["unread_count"] as? Boolean ?: return
            used += "unread_count"
            if (!on) return set(P.badgeStyle, "OFF")
            choice("unread_count_provider", P.badgeStyle, BADGES)
            choice("unread_count_position", P.badgePosition, "TOP_RIGHT", "TOP_LEFT", "BOTTOM_RIGHT", "BOTTOM_LEFT")
            str("unread_count_badge_style")?.split(':')?.getOrNull(1)?.let { color(it) }?.let { set(P.badgeColor, it); set(P.badgeAutoColor, false) }
        }

        /** Newer versions write colours that follow the theme as small numbers. In night mode those are Nova's dark grey. */
        private fun theme(s: String): Int? {
            val n = s.toIntOrNull() ?: s.removePrefix("#").toIntOrNull(16) ?: return null
            return if (n in 1..0xFFFFFF && s.length < 7 && src["night_mode"].toString() in setOf("ALWAYS", "ON")) src["night_mode_bg_color"] as? Int ?: 0xFF121212.toInt() else null
        }

        /** `style:alpha:color:radius:cards:title:rows:cols:scroll[:...]` */
        private fun folderWindow() {
            val f = str("folder_window_config")?.split(':') ?: return
            f.getOrNull(0)?.let { set(P.folderStyle, if (it == "IMMERSIVE") "IMMERSIVE" else "WINDOW") }
            val rgb = f.getOrNull(2)?.let { it.toIntOrNull() ?: color(it) }
            val alpha = f.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 255)
            if (rgb != null && alpha != null) set(P.folderBackground, rgb and 0xFFFFFF or (alpha shl 24))
            set(P.folderRadius, f.getOrNull(3)?.toFloatOrNull()?.toInt()?.coerceIn(0, 64))
            set(P.folderTitle, f.getOrNull(5)?.toBooleanStrictOrNull())
            set(P.folderRows, f.getOrNull(6)?.toIntOrNull()?.coerceIn(1, 9))
            set(P.folderCols, f.getOrNull(7)?.toIntOrNull()?.coerceIn(1, 9))
            f.getOrNull(8)?.let { if (it == "HORIZONTAL" || it == "VERTICAL") set(P.folderScroll, it) }
        }

        /** `shape:preview:clip:color:alpha:outline:firstItemLarge` */
        private fun folderIcon() {
            val f = str("folder_icon_config")?.split(':') ?: return
            f.getOrNull(0)?.trim('{', '}')?.let { s ->
                when (s) { "NONE" -> "NONE"; "ROUNDED_SQUARE" -> "ROUNDED"; in Shapes.names -> s; else -> null }?.let { set(P.folderIconShape, it) }
            }
            f.getOrNull(1)?.let { set(P.folderPreview, PREVIEWS[it]) }
            val alpha = f.getOrNull(4)?.toIntOrNull()?.takeIf { it in 0..255 }
            val solid = f.getOrNull(3)?.let { s -> color(s) ?: theme(s) ?: s.toIntOrNull()?.takeIf { it ushr 24 != 0 } }
            // A colour with its own transparency keeps it.
            if (solid != null) set(P.folderIconColor, if (alpha != null && solid ushr 24 == 255) solid and 0xFFFFFF or (alpha shl 24) else solid)
            else if (f.size > 3) used -= "folder_icon_config" // so that it is reported
            set(P.folderIconOutline, f.getOrNull(5)?.toBooleanStrictOrNull())
        }

        /** Accepts #RRGGBB and #AARRGGBB. Shorter values are theme references, which cannot be resolved here. */
        private fun color(s: String?): Int? {
            if (s == null || !Regex("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})").matches(s)) return null
            val v = s.drop(1).toLong(16)
            return (if (s.length == 7) v or 0xFF000000 else v).toInt()
        }
    }
}
