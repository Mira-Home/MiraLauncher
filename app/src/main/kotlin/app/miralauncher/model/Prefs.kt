package app.miralauncher.model

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import androidx.annotation.StringRes
import app.miralauncher.R

/**
 * A typed setting. The key and the default live in exactly one place. A number is never read as anything outside of [range], whatever a
 * file from elsewhere says: with a page of no columns, or a million, there would be no home screen left to put it right on.
 */
class Pref<T : Any>(val key: String, val default: T, val range: IntRange? = null)

/** Every user-visible setting. */
object P {
    private val registry = LinkedHashMap<String, Pref<*>>()
    val all: Collection<Pref<*>> get() = registry.values
    fun byKey(key: String): Pref<*>? = registry[key]

    private val GRID = 1..24
    private val PAGES = 0 until Store.MAX_PAGES
    private val SPACE = 0..200
    private val LINE = 25..400
    private val SPEED = 0..1000

    private fun <T : Any> pref(key: String, default: T, range: IntRange? = null) = Pref(key, default, range).also {
        check(registry.put(key, it) == null) { "duplicate pref $key" }
    }

    /** Icon size and label settings, one set per surface. */
    class Cell(prefix: String, labels: Boolean, labelColor: Int = Color.WHITE, shadow: Boolean = true) {
        val iconScale = pref("${prefix}_icon_scale", 100, 10..400)
        val label = pref("${prefix}_label", labels)
        val labelSize = pref("${prefix}_label_size", 13, 1..100)
        val labelColor = pref("${prefix}_label_color", labelColor)
        val labelShadow = pref("${prefix}_label_shadow", shadow)
        val labelFont = pref("${prefix}_label_font", "sans-serif-condensed")
        val singleLine = pref("${prefix}_label_single_line", true)
        /** Icons as large as on the home screen, whatever [iconScale] says. */
        val matchDesktop = pref("${prefix}_icon_match_desktop", false)
    }

    // Home screen
    val desktopRows = pref("desktop_rows", 5, GRID)
    val desktopCols = pref("desktop_cols", 5, GRID)
    /** A grid of its own for landscape, on which things have places of their own. */
    val sideGrid = pref("landscape_grid", false)
    val sideRows = pref("landscape_rows", 0, 0..24)
    val sideCols = pref("landscape_cols", 0, 0..24)
    val subgrid = pref("desktop_subgrid", false)
    val desktopCell = Cell("desktop", true)
    val desktopPadW = pref("desktop_padding_width", 8, SPACE)
    val desktopPadH = pref("desktop_padding_height", 8, SPACE)
    val pageCount = pref("desktop_pages", 2, 1..Store.MAX_PAGES)
    val defaultPage = pref("desktop_default_page", 0, PAGES)
    val scrollEffect = pref("desktop_scroll_effect", "SIMPLE")
    val infiniteScroll = pref("desktop_infinite_scroll", false)
    val wallpaperScroll = pref("wallpaper_scroll", "ON")
    val wallpaperZoom = pref("wallpaper_zoom", true)
    /** Whether glass may have a picture of the screen while only the wallpaper is there. */
    val wallpaperSeen = pref("wallpaper_seen", false)
    val indicator = pref("page_indicator", "DOTS")
    val indicatorColor = pref("page_indicator_color", Color.WHITE)
    val desktopLock = pref("desktop_lock", false)
    val overlapWidgets = pref("widget_overlap", false)
    /** What widgets of other apps look like: OWN is as their apps made them, THEME goes with everything else. */
    val widgetStyle = pref("widget_style", "OWN")
    val autoAddApps = pref("auto_add_apps", false)
    val widgetRadius = pref("widget_corner_radius", 16, SPACE)
    val edgeShadow = pref("desktop_edge_shadow", false)
    val undoBar = pref("desktop_undo_bar", true)
    /** Places at the top to drop something on while it is dragged. */
    val dropTargets = pref("drag_targets", true)
    val searchBar = pref("search_bar_placement", "WIDGET")
    val searchBarColor = pref("search_bar_color", 0xF2FFFFFF.toInt())
    val searchBarRadius = pref("search_bar_radius", 28, SPACE)
    val searchBarOutline = pref("search_bar_outline", false)
    val searchBarShadow = pref("search_bar_shadow", false)
    /** Even what has colours of its own takes that of the words. */
    val searchBarPlain = pref("search_bar_one_color", false)
    val searchBarLogo = pref("search_bar_logo", "NONE")
    val searchBarButtons = pref("search_bar_buttons", emptySet<String>())
    /** What the date in the search bars has, in Android's letters. The order and the rest is up to the language. */
    val dateFormat = pref("search_bar_date", "EEEMMMd")
    /** What tapping the bar opens, as a serialized [Launchable]. */
    val searchBarAction = pref("search_bar_action", "action:APP_SEARCH")

    /** Package of the app that draws the page before the first one, or empty for none. */
    val feed = pref("feed_provider", "")
    val feedAnywhere = pref("feed_edge_swipe", false)
    /** The feed of another app that comes after Mira's own page. */
    val feedNext = pref("feed_provider_next", "")
    /** The page slides over the home screen, which stays where it is. */
    val feedOver = pref("feed_over_home", false)
    /** What the feed of another app is told: "MODE" for the one that Mira is in, "LIGHT" or "DARK". */
    val feedTheme = pref("feed_theme", "MODE")
    /** 0 means as the app drawer. */
    val feedColor = pref("feed_color", 0)
    val feedColorDark = pref("feed_color_dark", 0)
    val feedAppRows = pref("feed_app_rows", 2, 1..4)
    val feedShortcutRows = pref("feed_shortcut_rows", 1, 1..3)
    val feedKeyboard = pref("feed_search_at_once", false)
    /** What is on Mira's own such page. */
    val feedParts = pref("feed_parts", setOf("CLOCK", "CARDS", "APPS", "NOTICES"))

    // Dock
    val dockEnabled = pref("dock_enabled", true)
    val dockCols = pref("dock_cols", 5, GRID)
    val dockPages = pref("dock_pages", 1, 1..Store.MAX_PAGES)
    val dockCell = Cell("dock", false)
    val dockInfinite = pref("dock_infinite_scroll", false)
    val dockColor = pref("dock_background", 0x00000000)
    val dockRadius = pref("dock_corner_radius", 0, SPACE)
    val dockCorners = pref("dock_rounded_corners", setOf("TOP_LEFT", "TOP_RIGHT", "BOTTOM_RIGHT", "BOTTOM_LEFT"))
    val dockBehindBar = pref("dock_behind_nav_bar", false)
    val dockShadow = pref("dock_shadow", false)
    val dockOverlay = pref("dock_overlay", false)
    val dockAutoClose = pref("dock_close_on_launch", true)
    val dockKeepPage = pref("dock_remember_page", true)
    /** The edge that the dock is at while a phone is on its side: RIGHT, LEFT or BOTTOM. */
    val dockSide = pref("dock_landscape", "RIGHT")
    val dockPadW = pref("dock_padding_width", 8, SPACE)
    val dockPadH = pref("dock_padding_height", 4, SPACE)

    // Drawer
    val drawerStyle = pref("drawer_style", "VERTICAL")
    val drawerCols = pref("drawer_cols", 5, GRID)
    val drawerRows = pref("drawer_rows", 6, GRID)
    val drawerColsLand = pref("drawer_cols_landscape", 7, GRID)
    val drawerRowsLand = pref("drawer_rows_landscape", 4, GRID)
    val drawerCell = Cell("drawer", true, 0xFF202124.toInt(), false)
    val drawerColor = pref("drawer_background", 0xF5FFFFFF.toInt())
    val drawerCards = pref("drawer_cards", false)
    /** Each app on a card of its own, instead of all of them on one. */
    val drawerCardEach = pref("drawer_card_each", false)
    val drawerCardColor = pref("drawer_card_color", Color.WHITE)
    val drawerPadW = pref("drawer_padding_width", 8, SPACE)
    val drawerSearch = pref("drawer_search_bar", "TOP")
    /** The drawer's search field. Fully clear means that it goes by the drawer's own colour. */
    val drawerSearchColor = pref("drawer_search_color", 0)
    val drawerSearchRadius = pref("drawer_search_radius", 23, SPACE)
    val drawerSearchOutline = pref("drawer_search_outline", false)
    val drawerSearchShadow = pref("drawer_search_shadow", false)
    val drawerSearchPlain = pref("drawer_search_one_color", false)
    val drawerSearchButtons = pref("drawer_search_buttons", emptySet<String>())
    val drawerPersistentSearch = pref("drawer_search_autofocus", false)
    val drawerTabs = pref("drawer_tabs", true)
    val drawerTabStyle = pref("drawer_tab_style", "PLAIN")
    val drawerTabPosition = pref("drawer_tab_position", "TOP")
    val drawerFastScroll = pref("drawer_fast_scroll", true)
    val drawerFrequent = pref("drawer_frequent_row", false)
    val drawerShortcuts = pref("drawer_shortcuts_row", false)
    val drawerSmart = pref("drawer_smart_folders", false)
    /** Where cards show. */
    val cardPlaces = pref("card_places", emptySet<String>())
    val cardMedia = pref("card_media", true)
    val cardMediaCompact = pref("card_media_compact", false)
    val cardMediaButtons = pref("card_media_buttons", emptySet<String>())
    /** Apps whose media is left out, by key. */
    val cardMediaSkip = pref("card_media_skip", emptySet<String>())
    /** The user's own cards, as [Card] writes them. */
    val cards = pref("cards", "")
    /** Places chosen for the online cards, as [app.miralauncher.online.Place] writes them. Whether Mira may go online for them is not kept here. */
    val weatherPlace = pref("weather_place", "")
    /** The name of a [app.miralauncher.weather.WeatherFrom]. */
    val weatherFrom = pref("weather_from", "ONLINE")
    /** The name of a [app.miralauncher.online.Degrees]. */
    val weatherUnit = pref("weather_unit", "CELSIUS")
    /** The same for what is on a widget, or nothing for the unit that it has there. */
    val widgetUnit = pref("weather_widget_unit", "")
    val mapPlace = pref("map_place", "")
    val drawerPull = pref("drawer_pull_down", "CLOSE")
    val drawerWidgets = pref("drawer_widgets_tab", false)
    val drawerMenu = pref("drawer_menu_buttons", setOf("MENU"))
    /** What its menu has, in this order: names of [app.miralauncher.ui.DrawerEntry], where one with a minus before it is left out. */
    val drawerEntries = pref("drawer_menu_entries", "DRAWER GROUPS SETTINGS")
    val drawerFollow = pref("drawer_follow_finger", true)
    /** Shows apps from a backup that are not installed as shortcuts to install them. */
    val drawerMissing = pref("drawer_missing_apps", true)
    val drawerDismissed = pref("drawer_dismissed_apps", emptySet<String>())
    /** Apps that stay in the main list although a folder or tab that hides its apps holds them. */
    val drawerKeep = pref("drawer_keep_in_main", emptySet<String>())
    /** Folders taken off the main list although nothing hides them there. */
    val drawerAway = pref("drawer_away", emptySet<String>())
    /** Folders the user hid from the main list. Other folders and tabs still show them, and searching still finds what is in them. */
    val drawerHide = pref("drawer_hidden_folders", emptySet<String>())
    val drawerWorkTab = pref("drawer_work_tab", true)
    val drawerFoldersFirst = pref("drawer_folders_first", true)
    val drawerSort = pref("drawer_sort", "NAME")
    val drawerAnimation = pref("drawer_animation", "SLIDE")
    val drawerEffect = pref("drawer_scroll_effect", "SIMPLE")
    val drawerInfinite = pref("drawer_infinite_scroll", false)
    /** Swiping turns the pages of a tab, and never leads to another tab. */
    val drawerIsolate = pref("drawer_isolate_tabs", false)
    val drawerKeepPosition = pref("drawer_remember_position", false)
    val drawerCloseOnLaunch = pref("drawer_close_on_launch", true)

    // Folders
    /** What an open folder is: a WINDOW, IMMERSIVE if it fills the screen, or SPLIT if it lies between two halves of it. */
    val folderStyle = pref("folder_window_style", "WINDOW")
    val folderPreview = pref("folder_preview", "GRID")
    val folderIconShape = pref("folder_icon_shape", "CIRCLE")
    val folderIconColor = pref("folder_icon_color", 0xCCFFFFFF.toInt())
    val folderMatch = pref("folder_icon_match_window", false)
    val folderGrey = pref("folder_grey_behind", true)
    val folderIconOutline = pref("folder_icon_outline", false)
    /** How thick that outline is, in percent of a thin line. */
    val folderIconLine = pref("folder_icon_outline_width", 100, LINE)
    /** Whether the small icons are cut off where the folder's own shape ends. */
    val folderInside = pref("folder_icon_inside", true)
    val folderCell = Cell("folder", true, 0xFF202124.toInt(), false)
    val folderCols = pref("folder_cols", 4, GRID)
    val folderRows = pref("folder_rows", 3, GRID)
    val folderBackground = pref("folder_background", 0xF5FFFFFF.toInt())
    val folderRadius = pref("folder_corner_radius", 24, SPACE)
    /** Only for folders that fill the screen: whether they lie on a card with the home screen behind it, and whether they are near its lower end. */
    val folderCard = pref("folder_card", false)
    val folderLow = pref("folder_low", false)
    val folderShadow = pref("folder_shadow", true)
    /** Only for folders between two halves of the screen: the lines along their edges. 0: a colour that suits. */
    val folderEdge = pref("folder_edge", true)
    val folderEdgeColor = pref("folder_edge_color", 0)
    val folderTitle = pref("folder_show_title", true)
    /** Where in the window the name is: TOP or BOTTOM. */
    val folderTitleAt = pref("folder_title_position", "BOTTOM")
    val folderScroll = pref("folder_scroll", "VERTICAL")
    val folderAnimation = pref("folder_animation", "ZOOM")
    /** How long a folder takes to open, in milliseconds. It closes a little faster. */
    val folderAnimationMs = pref("folder_animation_ms", 340, 0..10000)

    // Look and feel
    val iconPack = pref("icon_pack", "")
    val iconShape = pref("icon_shape", "DEFAULT")
    /** For apps that are not installed: a shape, or SAME. */
    val missingShape = pref("icon_shape_missing", "HEXAGON")
    val corners = listOf("top_left", "top_right", "bottom_right", "bottom_left").map { pref("icon_corner_$it", "ROUNDED") }
    /** How large each of them is, in percent of half the icon. 0: as the custom shape is set as a whole. */
    val cornerSizes = listOf("top_left", "top_right", "bottom_right", "bottom_left").map { pref("icon_corner_size_$it", 0, 0..100) }
    private fun dials(of: String) = Shapes.dials.mapValues { (name, d) -> pref("${of}_amount_${name.lowercase()}", d.usual, d.low..d.high) }
    /** What else can be changed about a shape. */
    class Shaping internal constructor(of: String) {
        val counts = Shapes.counts.mapValues { (name, d) -> pref("${of}_count_${name.lowercase()}", d.usual, d.low..d.high) }
        /** How far the notches of a star go in, in percent. */
        val depth = pref("${of}_star_depth", 45, 10..75)
        /** In degrees, clockwise. */
        val turn = pref("${of}_turn", 0, 0..180)
        /** Which corner of the teardrop is its point: top left, top right, bottom right, bottom left. */
        val tip = pref("${of}_tip", 2, 0..3)
        /** Which of many pebbles it is. */
        val pebble = pref("${of}_pebble", 0, 0..100)
    }
    val iconShaping = Shaping("icon_shape")
    val folderShaping = Shaping("folder_icon_shape")
    /** How each adjustable shape is set, for icons and for folders. */
    val iconDials = dials("icon_shape")
    val folderDials = dials("folder_icon_shape")
    /** The outline measured from the icon pack: which pack it was, a line break, and the outline, which is empty if its icons share none. */
    val packShape = pref("icon_pack_outline", "")
    /** The shapes from before they were to match the pack, for when there is none any more. */
    val iconShapeBefore = pref("icon_shape_before", iconShape.default)
    val folderIconShapeBefore = pref("folder_icon_shape_before", "CIRCLE")
    val iconShadow = pref("icon_shadow", false)
    val roundLegacy = pref("icon_prefer_round", false)
    val clockSeconds = pref("icon_clock_seconds", true)
    val iconBounce = pref("icon_press_animation", false)
    val wiggle = pref("drag_wiggle", false)
    val iconParallax = pref("drag_layers", true)
    val iconPulse = pref("press_layers", false)
    val wallpaperColors = pref("colors_from_wallpaper", false)
    /** The settings of colours that were chosen since, and so are not taken from the wallpaper. */
    val wallpaperExcept = pref("colors_from_wallpaper_except", emptySet<String>())
    /** A colour that surfaces take on in the same way, instead of the one of the wallpaper. 0: none. */
    val oneColor = pref("colors_from_one", 0)
    /** What the palettes of the theme studio are made from. 0: the main colour of the wallpaper. */
    val paletteFrom = pref("palette_from", 0)
    val hideClock = pref("status_bar_clock", "SHOW")
    /** Whether Mira is what took the clock away, so that it only puts back what it removed. */
    val clockHidden = pref("status_bar_clock_hidden", false)
    val reshapeLegacy = pref("icon_reshape_legacy", true)
    val maskUnthemed = pref("icon_mask_unthemed", true)
    /** FILL, CONTINUE, MATCH, NONE or PACK: what becomes of the frames that an icon pack has for the icons of other apps. */
    val iconFrames = pref("icon_frames", "FILL")
    /** How an icon is continued past its edges: how large it stays, of 100, then what becomes of a border of its own, how much grain is added and what is behind an icon that has no background. */
    val fillSize = pref("icon_fill_size", 90, 10..100)
    val fillBorder = pref("icon_fill_border", "KEEP")
    val fillGrain = pref("icon_fill_grain", "FULL")
    val fillPaper = pref("icon_fill_paper", "PALE")
    val fillColor = pref("icon_fill_color", 0xFFFFFFFF.toInt())
    /** The apps whose icons are not. */
    val fillNot = pref("icon_fill_not", emptySet<String>())
    val normalizeIcons = pref("icon_normalize", true)
    /** Android's themed icons. Only for the style NORMAL. */
    val monochrome = pref("icon_monochrome", false)
    /** Whether apps that bring no themed icon get one as well. */
    val themeAll = pref("icon_monochrome_all", true)
    /** NORMAL, GLYPH (one colour on a plain tile), LIQUID (white on clear glass), GLASS (white on smoky glass), GLASS_COLOR or STUDIO (made by the user). */
    val iconStyle = pref("icon_style", "NORMAL")
    /** Which of its icons Mira itself has, by the name of one in OwnIcon. */
    val ownIcon = pref("own_icon", "MIRA")
    /** Whether icons that the user has picked take on the style too. */
    val styleOwnIcons = pref("icon_style_own", true)
    val iconTile = pref("icon_tile_color", 0xFFF4F2EC.toInt())
    val iconGlyph = pref("icon_glyph_color", 0xFF202124.toInt())
    /** Tiles have one of [iconTiles] each, the one closest to the icon's own colour, instead of all having [iconTile]. */
    val iconManyTiles = pref("icon_many_tiles", false)
    val iconTiles = listOf(0xFFD9552F, 0xFFE98A3C, 0xFFF0B445, 0xFF4E9A8E, 0xFF2F6072, 0xFF6A3B2A).mapIndexed { i, c -> pref("icon_tile_color_${i + 1}", c.toInt()) }
    /** What icons of the style STUDIO are made of: see [app.miralauncher.icons.Studio]. Their colours are [iconTile], [iconGlyph] and [iconTiles]. */
    val studioTile = pref("studio_tile", "COLOR")
    /** The background lets the wallpaper through, by as much as it is not opaque, in percent. */
    val studioGlass = pref("studio_glass", false)
    val studioDense = pref("studio_glass_opacity", 40, 5..95)
    /** As in [GlassOf]. */
    val studioBlur = pref("studio_glass_blur", 50, 0..100)
    val studioBend = pref("studio_glass_bend", 50, 0..100)
    val studioShine = pref("studio_glass_shine", 50, 0..100)
    val studioInk = pref("studio_symbol", "COLOR")
    val studioLines = pref("studio_lines", false)
    val studioLine = pref("studio_line_width", 7, 2..16)
    val studioSize = pref("studio_symbol_size", 100, 50..160)
    val studioRelief = pref("studio_relief", "FLAT")
    val studioDepth = pref("studio_relief_depth", 50, 0..100)
    val studioEdge = pref("studio_edge", "NONE")
    val studioEdgeWidth = pref("studio_edge_width", 4, 1..12)
    /** 0: that of the symbol. */
    val studioEdgeColor = pref("studio_edge_color", 0)
    val studioTexture = pref("studio_texture", "NONE")
    val studioTextureOn = pref("studio_texture_on", "BOTH")
    val studioGrain = pref("studio_texture_size", 50, 0..100)
    val studioStrength = pref("studio_texture_strength", 60, 0..100)
    val studioFilter = pref("studio_filter", "NONE")
    val studioFilterOn = pref("studio_filter_on", "BOTH")
    val studioMuch = pref("studio_filter_strength", 100, 0..100)
    val studio = listOf(studioTile, studioGlass, studioDense, studioBlur, studioBend, studioShine, studioInk, studioLines, studioLine, studioSize, studioRelief, studioDepth, studioEdge, studioEdgeWidth, studioEdgeColor, studioTexture, studioTextureOn, studioGrain, studioStrength, studioFilter, studioFilterOn, studioMuch)
    /** Panels get the bright edge and sheen of glass. */
    val glass = pref("surface_glass", false)
    /** What glass is like: everywhere, or in one of the [PANES], which is as everywhere until something else is said there. */
    class GlassOf internal constructor(private val name: String?) {
        /** CLEAR, SMOKY or COLOR, which is the colour that the part has anyway. One part can also be SAME, or NONE for no glass. */
        val kind = pref(if (name == null) "surface_glass_kind" else "${name}_glass", if (name == null) "COLOR" else "SAME")
        private val at = if (name == null) "surface_glass" else "${name}_glass"
        private fun part(what: String) = pref("${at}_$what", if (name == null) 50 else SAME, (if (name == null) 0 else SAME)..100)
        /** How much is seen through it, in percent. Less than nothing: as much as its colour lets through, or for one part, as everywhere. */
        val clear = pref("${at}_clear", SAME, SAME..100)
        /** How far what is behind it is out of focus, how far that is bent, and how much light there is on it. 50 is usual. */
        val blur = part("blur"); val bend = part("bend"); val shine = part("shine")
        val all: List<Pref<*>> = listOf(kind, clear, blur, bend, shine)
    }
    private const val SAME = -1
    val glassAll = GlassOf(null)
    /** What can have glass of its own. CARD: widgets and cards in the style of the theme. */
    val PANES = listOf("SEARCH_BAR", "SEARCH", "FOLDER", "FOLDER_ICON", "CARD", "POPUP", "DRAWER", "DOCK")
    val glassOf = PANES.associateWith { GlassOf(it.lowercase()) }
    /** A line around something, in dp. Its colour 0: one that suits. */
    class BorderOf internal constructor(name: String) { val width = pref("${name}_border", 0, 0..8); val color = pref("${name}_border_color", 0) }
    val borders = listOf("FOLDER", "CARD", "POPUP", "DOCK").associateWith { BorderOf(it.lowercase()) }
    /** The colour of cards. 0: that of folders. */
    val cardColor = pref("card_color", 0)
    /** The line around folder icons. 0: white that lets a lot through. */
    val folderIconLineColor = pref("folder_icon_outline_color", 0)
    val hideStatusBar = pref("status_bar_hide", false)
    val statusBarClear = pref("status_bar_transparent", true)
    val navBarClear = pref("nav_bar_transparent", true)
    val statusDarkIcons = pref("status_bar_dark_icons", if (Support.wallpaperContrast) "AUTO" else "OFF")
    val hideNavBar = pref("nav_bar_hide", false)
    val scrollSpeed = pref("speed_scroll", 100, SPEED)
    val animSpeed = pref("speed_animation", 100, SPEED)
    val appAnimation = pref("app_open_animation", "SYSTEM")
    val orientation = pref("orientation", "NOSENSOR")
    val popupRadius = pref("popup_radius", 16, SPACE)
    val popupColor = pref("popup_background", 0xFFFFFFFF.toInt())
    val popupItems = pref("popup_items", setOf("NOTIFICATIONS", "SHORTCUTS", "WIDGETS", "EDIT", "REMOVE", "INFO", "UNINSTALL"))

    /** The same for the drawer, where nothing can be removed, but apps can be hidden. */
    val popupItemsDrawer = pref("popup_items_drawer", inDrawer(popupItems.default))
    internal fun inDrawer(home: Set<String>) = home - "REMOVE" + "HIDE"
    val popupGroup = pref("popup_group_shortcuts", false)

    // Night mode
    /** Where the settings take their colours from: THEME, WALLPAPER or MIRA. */
    val settingsColors = pref("settings_colors", "THEME")
    val nightMode = pref("night_mode", if (Support.systemNight) "SYSTEM" else "OFF")
    val nightColor = pref("night_background", 0xFF121212.toInt())
    val nightStart = pref("night_start_minutes", 20 * 60, 0 until 24 * 60)
    val nightEnd = pref("night_end_minutes", 7 * 60, 0 until 24 * 60)
    val nightTargets = pref("night_targets", setOf("SEARCH_BAR", "DRAWER", "DRAWER_ICON", "FOLDER", "SEARCH", "POPUP"))

    /** What dark mode applies to is black, whatever its colours: where a screen lights each point by itself, it lights none there. */
    val nightBlack = pref("night_pure_black", false)
    /** The settings of colours that were chosen since, and so are seen all the same. */
    val blackExcept = pref("night_pure_black_except", emptySet<String>())

    /** A colour of its own at night for each surface. Fully clear means that [nightColor] does. */
    val nightOwn = listOf("DOCK", "SEARCH_BAR", "DRAWER", "DRAWER_CARD", "DRAWER_SEARCH", "FOLDER_ICON", "FOLDER", "POPUP").associateWith { pref("night_color_${it.lowercase()}", 0) }

    // Search
    val searchProvider = pref("search_provider", "DUCKDUCKGO")
    /** Only older versions set this, and backups made with them. See [Engines.tidy]. */
    val searchProviderUrl = pref("search_provider_url", "https://example.com/search?q=%s")
    val searchContacts = pref("search_contacts", false)
    val searchCalendar = pref("search_calendar", false)
    val searchHidden = pref("search_hidden_apps", true)
    val searchShortcuts = pref("search_shortcuts", true)
    val searchOriginal = pref("search_original_names", true)
    val searchPhone = pref("search_phone_settings", true)
    val searchCalculator = pref("search_calculator", true)
    val searchUnits = pref("search_units", true)
    val searchOneRow = pref("search_one_row", false)
    val searchPrivate = pref("search_private_keyboard", false)
    val searchMore = pref("search_more_providers", setOf("STORE"))
    val searchColor = pref("search_background", 0xFFF6F6F8.toInt())
    /** The same at night. A little lighter than black, so that cards and shadows still show. */
    val searchNightColor = pref("search_background_night", 0xFF16181D.toInt())
    val searchWindow = pref("search_window", false)
    val searchRadius = pref("search_corner_radius", 24, SPACE)
    /** Whether the last searches are offered again. They themselves are kept by [app.miralauncher.ui.Searches]. */
    val searchHistory = pref("search_history", false)
    val searchCards = pref("search_cards", false)
    val searchParcels = pref("search_parcels", true)
    /** Places to search the user added, each a name and an address with %s, with a tab between. */
    val searchOwn = pref("search_own_providers", emptySet<String>())
    /** Those of them that are not offered below what was found. For the others, [searchMore] says that they are. */
    val searchOff = pref("search_own_off", emptySet<String>())
    /** Icons that the user chose for places to search that Mira brings: the key of each and its picture, with a tab between. */
    val searchIcons = pref("search_icons", emptySet<String>())
    /** Whether the user searches Kagi with Privacy Pass, so without being known to it. */
    val searchKagiPass = pref("search_kagi_pass", false)
    /** The keys of all [Engines], a line for each. */
    val searchOrder = pref("search_order", "")
    val searchTab = pref("search_default_tab", "FREQUENT")
    val searchTabRows = pref("search_tab_rows", 3, GRID)

    // Badges
    val badgeStyle = pref("badge_style", "OFF")
    val badgePosition = pref("badge_position", "TOP_RIGHT")
    val badgeSize = pref("badge_size", 100, 10..400)
    /** In percent of a circle. */
    val badgeRadius = pref("badge_corner_radius", 100, 0..100)
    val badgeOutline = pref("badge_outline", false)
    val badgeColor = pref("badge_color", 0xFFD93025.toInt())
    val badgeAutoColor = pref("badge_auto_color", true)
    /** What is written on badges, and their outline. 0: whatever stands out from the badge. */
    val badgeText = pref("badge_text_color", 0)
    val badgeLine = pref("badge_outline_color", 0)
    val badgeLineWidth = pref("badge_outline_width", 100, LINE)
    val badgeOngoing = pref("badge_ongoing", false)

    // Gestures. Values are serialized Launchables.
    val gestures: Map<Gesture, Pref<String>> =
        Gesture.entries.associateWith { pref("gesture_${it.name.lowercase()}", it.default) }
    /** Which swipes on the home screen can be felt: UP and DOWN. */
    /** A small arrow above the dock, for those who may not know that there is something to swipe up. */
    val swipeArrow = pref("swipe_arrow", false)
    val swipeVibrate = pref("swipe_vibrate", emptySet<String>())
    val homeOnlyOnDefault = pref("home_button_default_page_only", true)

    // Advanced
    val automation = pref("allow_automation", false)
    val onboarded = pref("onboarded", false)
    /** Settings from an imported backup with no equivalent yet, kept so they are not lost. */
    val unmapped = pref("import_unmapped", "")
}

enum class Gesture(@StringRes val label: Int, val default: String) {
    HOME(R.string.gesture_home, ""),
    LONG_MENU(R.string.gesture_menu, ""),
    DOUBLE_TAP(R.string.gesture_double_tap, ""),
    SWIPE_UP(R.string.gesture_swipe_up, "action:APP_DRAWER"),
    SWIPE_DOWN(R.string.gesture_swipe_down, "action:EXPAND_NOTIFICATIONS"),
    DOUBLE_TAP_SWIPE_UP(R.string.gesture_double_tap_swipe_up, ""),
    DOUBLE_TAP_SWIPE_DOWN(R.string.gesture_double_tap_swipe_down, ""),
    SWIPE_LEFT(R.string.gesture_swipe_left, ""),
    SWIPE_RIGHT(R.string.gesture_swipe_right, ""),
    TWO_FINGER_UP(R.string.gesture_two_finger_up, "action:SETTINGS"),
    TWO_FINGER_DOWN(R.string.gesture_two_finger_down, "action:APP_SEARCH"),
    PINCH_IN(R.string.gesture_pinch_in, "action:SHOW_PREVIEWS"),
    PINCH_OUT(R.string.gesture_pinch_out, ""),
    ROTATE_CW(R.string.gesture_rotate_cw, ""),
    ROTATE_CCW(R.string.gesture_rotate_ccw, ""),
}

/** The settings of the user. With [over], they are as they would be if these were set as well, and null in there stands for one that is not set. Such ones are only for looking at. */
class Prefs(context: Context, private val over: Map<String, Any?> = emptyMap()) {
    val sp: SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    init { if (over.isEmpty()) catchUp() }

    private fun catchUp() {
        // Both menus used to be one. Whoever chose what is in that finds the same in both.
        if (sp.contains(P.popupItems.key) && !sp.contains(P.popupItemsDrawer.key)) this[P.popupItemsDrawer] = P.inDrawer(this[P.popupItems])
        // Fahrenheit used to be on or off, before there were other units.
        if (sp.contains(FAHRENHEIT)) { if (!sp.contains(P.weatherUnit.key) && sp.all[FAHRENHEIT] == true) this[P.weatherUnit] = "FAHRENHEIT"; sp.edit().remove(FAHRENHEIT).apply() }
        Engines.tidy(this)
    }

    @Suppress("UNCHECKED_CAST")
    operator fun <T : Any> get(p: Pref<T>): T {
        if (p.key !in over) return read(sp, p)
        val v = over[p.key]?.takeIf { sameType(p.default, it) } ?: return p.default
        return (if (v is Int) p.range?.let(v::coerceIn) ?: v else v) as T
    }
    /** Whether it has been set at all. */
    fun has(p: Pref<*>) = if (p.key in over) over[p.key] != null else sp.contains(p.key)

    operator fun <T : Any> set(p: Pref<T>, value: T) {
        val e = sp.edit(); if (value == "PACK") before(p)?.let { b -> (this[p] as String).let { if (it != "PACK") put(e, b.key, it) } }
        put(e, p.key, value); e.apply()
    }
    private fun before(p: Pref<*>) = when (p) { P.iconShape -> P.iconShapeBefore; P.folderIconShape -> P.folderIconShapeBefore; else -> null }

    /** Without an icon pack there is no shape to match, so those that did are again what they were before. */
    fun packGone() = listOf(P.iconShape, P.folderIconShape).forEach { if (this[it] == "PACK") this[it] = this[before(it)!!] }

    /** An icon shape by name, with everything needed to draw it: see [app.miralauncher.icons.IconShapes.path]. */
    fun shape(p: Pref<String>, /** Instead of the one chosen there. */ name: String = this[p]): String {
        if (name == "SAME") return shape(P.iconShape)
        if (name == "PACK") return this[P.packShape].substringAfter('\n', "").ifEmpty { "DEFAULT" }
        val dial = (if (p === P.folderIconShape) P.folderDials else P.iconDials)[name]; val more = if (p === P.folderIconShape) P.folderShaping else P.iconShaping
        val full = if (name == "CUSTOM") "CORNERS=" + P.corners.zip(P.cornerSizes).joinToString(",") { (kind, size) -> this[kind] + if (this[size] > 0) "*${this[size]}" else "" } else name
        fun more(key: String, x: Pref<Int>?) = if (x == null || this[x] == x.default) "" else ";$key=${this[x]}"
        return (if (dial == null || this[dial] == dial.default) full else "$full:${this[dial]}") + more("n", more.counts[name]) + more("deep", more.depth.takeIf { name == "STAR" }) +
            more("tip", more.tip.takeIf { name == "TEARDROP" }) + more("stone", more.pebble.takeIf { name == "PEBBLE" }) + more("turn", more.turn.takeIf { name in Shapes.turns })
    }

    /** Only known keys whose type matches are accepted. Returns whether Android could store that. If not, all of it counts only until Mira is started again. */
    fun putAll(values: Map<String, Any>, clearFirst: Boolean): Boolean {
        val e = sp.edit()
        // What Mira has done to the status bar of this phone is no setting. Without that note, the clock would stay away for good.
        if (clearFirst) { val hidden = this[P.clockHidden]; e.clear(); put(e, P.clockHidden.key, hidden) }
        for ((k, v) in values) {
            val p = P.byKey(k)?.takeIf { it !== P.clockHidden } ?: continue
            if (sameType(p.default, v)) put(e, k, v)
        }
        if (values[FAHRENHEIT] == true && P.weatherUnit.key !in values) { put(e, FAHRENHEIT, true); e.remove(P.weatherUnit.key) }
        return e.commit().also { catchUp() }
    }

    /** Sets these as they are, and takes back to the default those that are null. */
    fun restore(values: Map<String, Any?>) {
        val e = sp.edit()
        for ((k, v) in values) { val p = P.byKey(k) ?: continue; if (v == null) e.remove(k) else if (sameType(p.default, v)) put(e, k, v) }
        e.commit()
    }

    fun snapshot(): Map<String, Any> = P.all.filter { sp.contains(it.key) && it !== P.clockHidden }.associate { it.key to read(sp, it) }

    companion object {
        const val FILE = "mira"
        private const val FAHRENHEIT = "weather_fahrenheit"

        private fun sameType(a: Any, b: Any) = when (a) {
            is Int -> b is Int
            is Boolean -> b is Boolean
            is String -> b is String
            is Set<*> -> b is Set<*>
            else -> false
        }

        @Suppress("UNCHECKED_CAST")
        private fun <T : Any> read(sp: SharedPreferences, p: Pref<T>): T = try {
            when (val d = p.default) {
                is Int -> sp.getInt(p.key, d).let { n -> p.range?.let(n::coerceIn) ?: n } as T
                is Boolean -> sp.getBoolean(p.key, d) as T
                is String -> (sp.getString(p.key, d) ?: d) as T
                is Set<*> -> (sp.getStringSet(p.key, null)?.toSet() ?: d) as T
                else -> d
            }
        } catch (_: ClassCastException) {
            p.default
        }

        @Suppress("UNCHECKED_CAST")
        private fun put(e: SharedPreferences.Editor, key: String, v: Any) {
            when (v) {
                is Int -> e.putInt(key, v)
                is Boolean -> e.putBoolean(key, v)
                is String -> e.putString(key, v)
                is Set<*> -> e.putStringSet(key, v as Set<String>)
                else -> error("unsupported pref type for $key")
            }
        }
    }
}
