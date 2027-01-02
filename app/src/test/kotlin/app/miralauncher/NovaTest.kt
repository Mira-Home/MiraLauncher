package app.miralauncher

import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import app.miralauncher.backup.*
import app.miralauncher.model.*
import app.miralauncher.online.Online
import app.miralauncher.online.Place
import app.miralauncher.ui.IconView
import app.miralauncher.ui.Look
import app.miralauncher.ui.OwnFeed
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What is set in Nova is set in Mira afterwards. The names and values are those that Nova 8 and 9 were seen to write when each thing was changed by hand. */
@RunWith(RobolectricTestRunner::class)
class NovaTest {
    private val app = App.of(ApplicationProvider.getApplicationContext())
    private operator fun <T : Any> ImportResult.get(p: Pref<T>): T = (snapshot.prefs[p.key] ?: p.default) as T
    private fun file(vararg x: Pair<String, Any>) = NovaMapper.map(app, NovaRaw(emptyMap(), mapOf(*x)))
    private fun export(vararg x: Pair<String, Any>) = NovaJson.read(app, JSONObject(mapOf("kind" to "preferences", "values" to JSONObject(mapOf(*x)))).toString().toByteArray())
    private fun <T : Any> ImportResult.has(p: Pref<T>, v: T) = apply { assertEquals(p.key, v, this[p]); assertTrue("reported: $unmapped", unmapped.isEmpty()) }

    private fun use(r: ImportResult) = app.store.apply(r.snapshot, app.prefs, layout = false, drawer = false, settings = true)

    @Test fun badges() {
        fun badge(kind: String, look: String) = file("unread_count" to true, "unread_count_provider" to kind, "unread_count_badge_style" to look)
        val a = badge("NUMERIC", "#dcffffff:#dcffffff:#ff535353:16:4")
        a.has(P.badgeStyle, "COUNT").has(P.badgeSize, 115).has(P.badgeRadius, 50).has(P.badgeOutline, true).has(P.badgeColor, 0xDCFFFFFF.toInt()).has(P.badgeText, 0xFF535353.toInt()).has(P.badgeLine, 0xDCFFFFFF.toInt())
        badge("COUNTLESS", "#0:#dcffffff:#ff535353:12:8").has(P.badgeStyle, "DYNAMIC").has(P.badgeSize, 85).has(P.badgeRadius, 100).has(P.badgeOutline, false).has(P.badgeText, 0xFF535353.toInt()).has(P.badgeLine, 0)
        badge("DOTS", "#dcffffff:#dcffffff:#ff535353:14:3").has(P.badgeStyle, "DOT").has(P.badgeSize, 100).has(P.badgeRadius, 100).has(P.badgeOutline, false)
        export("badges.enabled" to true, "badges.type" to "countless", "badges.size" to "large", "badges.corner_radius" to 4, "badges.outline" to true, "badges.position" to "bottom_left")
            .has(P.badgeStyle, "DYNAMIC").has(P.badgeSize, 115).has(P.badgeRadius, 50).has(P.badgeOutline, true).has(P.badgePosition, "BOTTOM_LEFT")
    }

    @Test fun animationsOfApps() {
        for ((nova, mira) in mapOf("SYSTEM" to "SYSTEM", "PSEUDO_PIE" to "CIRCLE", "CIRCLE" to "CIRCLE", "MARSHMALLOW" to "REVEAL", "SLIDE_UP" to "SLIDE_UP", "JELLYBEAN" to "SCALE", "ICS" to "BLINK", "SLIDE" to "SLIDE_LEFT", "NONE" to "NONE")) {
            file("activity_animation" to nova).has(P.appAnimation, mira); export("lookfeel.app_animation" to nova.lowercase()).has(P.appAnimation, mira)
        }
    }

    @Test fun marginsAndBars() {
        file("desktop_width_margin" to "XMEDIUM", "dock_width_margin" to "AUTO", "dock_height_margin" to "NONE").has(P.desktopPadW, 20).has(P.dockPadW, P.dockPadW.default).has(P.dockPadH, 0)
        for ((nova, mira) in mapOf("DOCK_BELOW_ICONS" to "DOCK_BELOW", "DOCK_ABOVE_ICONS" to "DOCK_ABOVE", "NONE" to "NONE", "WIDGET" to "WIDGET")) { file("searchbar_placement" to nova).has(P.searchBar, mira); export("search.desktop_bar.placement" to nova.lowercase()).has(P.searchBar, mira) }
    }

    @Test fun searchBars() {
        val a = file("desktop_searchbar_style" to "{false:true:#fcdde2f9:1.0}:false:{APP_SEARCH}:{{DATE}:{APP_DRAWER}:{APP_SEARCH}:{PLAY_STORE}:{VOICE_SEARCH}:{WEATHER}}", "drawer_searchbar_style" to "{false:false:#fcdae2ff:0.5}:true:{APP_SEARCH}:{ASSIST}")
        a.has(P.searchBarShadow, true).has(P.searchBarOutline, false).has(P.searchBarColor, 0xFCDDE2F9.toInt()).has(P.searchBarRadius, P.searchBarRadius.default).has(P.searchBarLogo, "SEARCH")
            .has(P.searchBarButtons, setOf("DATE", "DRAWER", "STORE", "VOICE", "WEATHER")).has(P.drawerSearchColor, 0xFCDAE2FF.toInt()).has(P.drawerSearchRadius, 11).has(P.drawerSearchButtons, setOf("ASSISTANT"))
        assertFalse("nothing goes online because of a file", Online.WEATHER.allowed(app))
        // One with a picture of its own, whose address holds colons as well.
        file("desktop_searchbar_style" to "{false:true:#ff121212:1.0}:false:{{APP_SEARCH:{android.resource://com.example/drawable/a?monochrome=true}}}:{DATE:WEATHER}").has(P.searchBarButtons, setOf("DATE", "WEATHER"))
        val bare = file("desktop_searchbar_style" to "{true:false:#fcdde2f9:0.95454544}:false:{APP_SEARCH}:{NONE}").has(P.searchBarOutline, true).has(P.searchBarShadow, false).has(P.searchBarButtons, emptySet()).has(P.searchBarRadius, 21)
        assertEquals("only the line is drawn", 0, Color.alpha(bare[P.searchBarColor]))
        export("search.desktop_bar.wireframe" to false, "search.desktop_bar.shadow" to true, "search.desktop_bar.corner_radius" to 22, "search.drawer_bar.corner_radius" to 9, "search.drawer_bar.wireframe" to true, "search.window.corner_radius" to 16)
            .has(P.searchBarShadow, true).has(P.searchBarRadius, 28).has(P.drawerSearchRadius, 9).has(P.drawerSearchOutline, true).has(P.searchRadius, 16)
    }

    @Test fun placesToSearch() {
        fun all(v: String) = file("drawer_search_providers" to v)
        all("""[["PLAY"],["WIKI"],["MAPS"],["YOUTUBE"]]""").has(P.searchMore, setOf("STORE", "WIKIPEDIA", "MAPS", "YOUTUBE")).has(P.searchProvider, P.searchProvider.default)
        all("[]").has(P.searchMore, emptySet())
        val a = all("""[["GOOGLE_WEB"],["DDG"],["YouTube Music","android.resource://com.example/1","https://music.youtube.com/search?q=%s"]]""").has(P.searchProvider, "GOOGLE")
        a.has(P.searchMore, setOf("DUCKDUCKGO")).has(P.searchOwn, setOf("YouTube Music\thttps://music.youtube.com/search?q=%s")).has(P.searchOrder, "DUCKDUCKGO\nown:YouTube Music")
        val own = all("""[["Mine","","https://example.org/?q=%s"],["PLAY"]]"""); own.has(P.searchMore, setOf("STORE"))
        use(own); assertEquals("one's own can be the main one", "Mine", Engine.of(app.prefs, app.prefs[P.searchProvider])?.name)
    }

    @Test fun folders() {
        file("folder_window_config" to "WINDOW:255:#ffffffff:24:true:true:3:4:HORIZONTAL:false:false:true").has(P.folderShadow, false); file("folder_window_config" to "WINDOW:255:#ffffffff:24:true:true:3:4:HORIZONTAL:true:false:true").has(P.folderShadow, true)
        fun shape(s: String) = file("folder_icon_config" to "$s:GRID:true:#ff202020:160:true:false")[P.folderIconShape]
        assertEquals("the shape of the icons", "SAME", shape("DEFAULT")); assertEquals("the device's own", "DEFAULT", shape("FOLDER_PLATFORM")); assertEquals("NONE", shape("NONE")); assertEquals("ROUNDED", shape("ROUNDED_SQUARE"))
        export("folder.icon.shape" to "match_icons", "folder.window.shadow" to false).has(P.folderIconShape, "SAME").has(P.folderShadow, false)
    }

    @Test fun switches() {
        file("adaptive_icon_anim" to true, "icon_normalization_shadows" to true, "dock_show_shadow" to true, "show_drop_targets" to false, "save_search_history" to true, "gesture_swipe_down_haptic" to true, "immersive_drawer_search" to true)
            .has(P.iconParallax, true).has(P.wiggle, false).has(P.iconShadow, true).has(P.edgeShadow, true).has(P.dockShadow, false).has(P.dropTargets, false).has(P.searchHistory, true).has(P.swipeVibrate, setOf("DOWN")).has(P.searchWindow, false).has(P.iconBounce, P.iconBounce.default)
        file("drawer_isolate_tabs" to true, "desktop_indicator_drawerdock_swipe" to true, "search_app_shortcuts" to false).has(P.drawerIsolate, true).has(P.swipeArrow, true).has(P.searchShortcuts, false)
        file("desktop_searchbar_style" to "{false:true:#ffdde2f9:1.0}:true:{APP_SEARCH}:{ASSIST}", "drawer_searchbar_style" to "{false:true:#ffdae2ff:1.0}:true:{APP_SEARCH}:").has(P.searchBarPlain, true).has(P.drawerSearchPlain, true)
        file("folder_window_config" to "IMMERSIVE:255:#ffffffff:24:true:true:3:4:HORIZONTAL:true:true:true").has(P.folderCard, true).has(P.folderLow, true)
        file("folder_window_config" to "WINDOW:255:#ffffffff:24:true:true:3:4:HORIZONTAL:true:false:true").has(P.folderLow, false)
        for ((theirs, ours) in mapOf("DISABLED" to "SHOW", "ALL" to "HOME", "DESKTOP" to "DESK", "HOMEPAGE" to "PAGE")) file("notification_bar_hide_clock" to theirs).has(P.hideClock, ours)
        file("nova_now" to true, "feed_page_searchbar_config" to "true:0.25:false").has(P.feedParts, P.feedParts.default + "SEARCH")
        file("nova_now" to true, "nova_now_predictive_apps" to false, "nova_now_predictive_shortcuts" to true, "nova_now_predictive_shortcuts_rows" to 3, "nova_now_show_keyboard" to true, "google_now_theme" to "DARK")
            .has(P.feedParts, P.feedParts.default - "APPS" + "SHORTCUTS").has(P.feedShortcutRows, 3).has(P.feedKeyboard, true).has(P.feedTheme, "DARK")
        export("novanow.enabled" to true, "novanow.suggested_apps" to true, "novanow.suggested_apps.rows" to 3, "novanow.suggested_shortcuts" to true, "novanow.suggested_shortcuts.rows" to 2, "novanow.show_keyboard" to true, "novanow.feed_transition" to "overlay",
            "novanow.feed_theme" to "light", "lookfeel.colors.day.nova_now.background" to "#102030", "lookfeel.colors.day.nova_now.opacity" to 127)
            .has(P.feed, OwnFeed.ID).has(P.feedParts, P.feedParts.default + "SHORTCUTS").has(P.feedAppRows, 3).has(P.feedShortcutRows, 2).has(P.feedKeyboard, true).has(P.feedOver, true).has(P.feedTheme, "LIGHT").has(P.feedColor, 0x7F102030)
        for ((theirs, ours) in mapOf("NOSENSOR" to "NOSENSOR", "UNSPECIFIED" to "SENSOR", "PORTRAIT" to "PORTRAIT", "LANDSCAPE" to "LANDSCAPE")) { file("screen_orientation" to theirs).has(P.orientation, ours); export("lookfeel.orientation" to theirs.lowercase()).has(P.orientation, ours) }
        file("qsb_date_format" to "MMMMd").has(P.dateFormat, "MMMMd")
        file("night_mode" to "AUTO").has(P.nightMode, "SUN"); export("nightmode.mode" to "auto").has(P.nightMode, "SUN")
        export("folder.window.style" to "immersive", "folder.window.card_background" to true, "folder.window.align_bottom" to true, "search.desktop_bar.monochrome" to true, "search.drawer_bar.monochrome" to true, "drawer.open.swipe_indicator" to true)
            .has(P.folderCard, true).has(P.folderLow, true).has(P.searchBarPlain, true).has(P.drawerSearchPlain, true).has(P.swipeArrow, true)
        file("drawer_swipe_haptic" to true, "gesture_swipe_down_haptic" to true).has(P.swipeVibrate, setOf("UP", "DOWN"))
        file("theme_icon_pack" to "System:BUILTIN:com.teslacoilsw.launcher:false").has(P.iconPack, "")
        file("nova_search_inline_providers" to setOf("BRANCH", "GOOGLE")).has(P.searchCalculator, false).has(P.searchUnits, false).has(P.searchParcels, false); file("nova_search_inline_providers" to setOf("MICRO")).has(P.searchCalculator, true)
        export("lookfeel.drop_targets" to false, "drawer.open.haptic" to true, "gestures.swipe_down.haptic" to false, "drawer.pull_to_search" to true, "drawer.tabs.position" to "none", "drawer.suggested_shortcuts" to true, "dock.overlay.enabled" to true,
            "dock.overlay.close_after_launch" to false, "dock.remember_position" to false, "dock.background.under_nav_bar" to true, "desktop.wallpaper.zoom_effects" to true, "desktop.widgets.overlap" to false, "desktop.widgets.overlap_when_placing" to true,
            "lookfeel.animations.disabled" to true, "lookfeel.icons.adaptive_animation" to true, "lookfeel.icons.shadow" to true, "lookfeel.icons.shape" to "system_default", "lookfeel.glass.surfaces" to true, "misc.search.immersive" to false,
            "misc.search.save_history" to true, "misc.weather.units" to "fahrenheit", "novanow.enabled" to true)
            .has(P.dropTargets, false).has(P.swipeVibrate, setOf("UP")).has(P.drawerPull, "SEARCH").has(P.drawerTabs, false).has(P.drawerShortcuts, true).has(P.dockOverlay, true).has(P.dockAutoClose, false).has(P.dockKeepPage, false).has(P.dockBehindBar, true)
            .has(P.wallpaperZoom, true).has(P.overlapWidgets, true).has(P.animSpeed, 0).has(P.iconParallax, true).has(P.wiggle, false).has(P.iconShadow, true).has(P.iconShape, "DEFAULT").has(P.glass, true).has(P.searchWindow, true).has(P.searchHistory, true).has(P.weatherUnit, "FAHRENHEIT")
            .has(P.feed, OwnFeed.ID)
    }

    /** The export says only whether a swipe opens the drawer, not what else it may do. */
    @Test fun aSwipeToTheDrawer() {
        val up = P.gestures.getValue(Gesture.SWIPE_UP); app.prefs[up] = ""
        export("drawer.open.swipe" to true).has(up, "action:APP_DRAWER"); assertNull(export("drawer.open.swipe" to false).snapshot.prefs[up.key])
        app.prefs[up] = "action:APP_DRAWER"; export("drawer.open.swipe" to false).has(up, "")
        app.prefs[P.cardPlaces] = setOf("SEARCH"); export("misc.media.in_drawer" to true).has(P.cardPlaces, setOf("SEARCH", "DRAWER")).has(P.cardMedia, true)
    }

    @Test fun theCardForWhatIsPlaying() {
        file("preference_version" to 90000).has(P.cardMediaButtons, setOf("SHARE", "SEARCH")); assertNull(file("night_mode" to "AUTO").snapshot.prefs[P.cardMediaButtons.key])
        file("media_lite_in_nova_now" to false, "media_lite_prefer_small_view" to true, "media_card_actions" to setOf("SHARE")).has(P.cardMedia, false).has(P.cardMediaCompact, true).has(P.cardMediaButtons, setOf("SHARE"))
        file("media_lite" to true, "media_lite_in_nova_now" to false).has(P.cardMedia, true).has(P.cardPlaces, setOf("DRAWER"))
        export("misc.media.compact" to true, "novanow.cards.media" to false).has(P.cardMediaCompact, true).has(P.cardMedia, false)
        export("novanow.cards.media" to false, "misc.media.in_drawer" to true).has(P.cardMedia, true)
    }

    @Test fun weatherOfAPlace() {
        val a = file("weather_fixed_location" to "123:Springfield:Oregon:US:44.046:-123.022:false", "weather_units" to "FAHRENHEIT").has(P.weatherUnit, "FAHRENHEIT")
        assertEquals(Place("Springfield, Oregon", 44.046, -123.022), Place.read(a[P.weatherPlace]))
        file("weather_fixed_location" to "nonsense").has(P.weatherPlace, "")
    }

    @Test fun menusOfIcons() {
        export("lookfeel.popup.items.uninstall.desktop" to false, "lookfeel.popup.items.uninstall.drawer" to true, "lookfeel.popup.items.play_store.desktop" to true, "lookfeel.popup.items.play_store.drawer" to false, "lookfeel.popup.items.hide_app.drawer" to false, "badges.notifications_in_popup" to false)
            .has(P.popupItems, P.popupItems.default - "UNINSTALL" - "NOTIFICATIONS" + "STORE").has(P.popupItemsDrawer, P.popupItemsDrawer.default - "HIDE" - "NOTIFICATIONS")
        file("popup_menu_include_notifications" to false).has(P.popupItems, P.popupItems.default - "NOTIFICATIONS").has(P.popupItemsDrawer, P.popupItemsDrawer.default - "NOTIFICATIONS")
    }

    /** Colours that are places in a palette: 72057598316118028 is the thirteenth, and fully solid. */
    private fun block(v: String) = "{0:$v:288230376151711744:72057598316118023:72057598316118023:40:20}"
    private fun scheme(vararg at: Pair<Int, String>) = (0..12).joinToString(":") { i -> at.toMap()[i]?.let(::block) ?: "" }

    @Test fun coloursByDayAndByNight() {
        val a = file("night_mode" to "ALWAYS", "color_scheme_day" to scheme(2 to "2584875538", 3 to "4282339765", 4 to "4279374354", 5 to "4279374354", 6 to "4294967295", 7 to "4279374354", 8 to "4294967295", 9 to "4279374354"),
            "color_scheme_night" to scheme(2 to "0", 4 to "4280295456", 8 to "4279374354"))
        a.has(P.drawerColor, 0x9A121212.toInt()).has(P.dockColor, 0xFF3F51B5.toInt()).has(P.folderBackground, 0xFF121212.toInt()).has(P.drawerSearchColor, -1).has(P.popupColor, -1).has(P.searchColor, 0xFF121212.toInt()).has(P.wallpaperColors, false)
            .has(P.nightOwn.getValue("POPUP"), 0xFF121212.toInt()).has(P.nightColor, 0xFF202020.toInt())
        use(a); val look = Look(app, app.prefs)
        assertTrue(look.night); assertEquals("seen through at night, and not taken for unset", 0, Color.alpha(look.drawer)); assertEquals(0xFF121212.toInt(), look.popup)
        assertEquals("a number that stands for nothing known is no colour", P.drawerColor.default, file("color_scheme_day" to scheme(2 to "262914", 4 to "4279374354"))[P.drawerColor])
    }

    @Test fun coloursOfTheWallpaper() {
        val palette = NovaColors(app)
        for (n in listOf(0, 12, 24, 36, 48)) assertEquals("the lightest of family ${n / 12}", Color.WHITE, palette.palette(n)); for (n in listOf(11, 23, 35, 47, 59)) assertEquals(Color.BLACK, palette.palette(n)); assertNull(palette.palette(60)); assertNull(palette.palette(-1))
        for (f in 0..4) { val light = (0..11).map { androidx.core.graphics.ColorUtils.calculateLuminance(palette.palette(f * 12 + it)!!) }; assertEquals("each darker than the one before", light.sortedDescending(), light) }
        val all = listOf(2, 4, 5, 8).associateWith { "72057598316118030" } // the palette's 14, solid
        val a = file("color_scheme_day" to scheme(*all.toList().toTypedArray())).has(P.wallpaperColors, true).has(P.drawerColor, palette.palette(14)!!)
        assertEquals(255, Color.alpha(a[P.popupColor]))
        file("color_scheme_day" to scheme(*(all + (4 to "4279374354")).toList().toTypedArray())).has(P.wallpaperColors, false).has(P.folderBackground, 0xFF121212.toInt())
        val j = export("lookfeel.palette.source" to "custom", "lookfeel.palette.seed" to "#FF0000", "lookfeel.colors.day.drawer.background" to "palette:5", "lookfeel.colors.day.drawer.opacity" to 128, "lookfeel.colors.day.popup_menu.background" to "iconPalette:12", "lookfeel.colors.day.folder.background" to "#102030")
        assertEquals("made from a colour of the user's", 0x80FF3333.toInt(), j[P.drawerColor]); assertEquals(-1, j[P.popupColor]); assertEquals(0xFF102030.toInt(), j[P.folderBackground]); assertTrue(j.unmapped.toString(), j.unmapped.isEmpty())
    }

    /** Neither the dock's background nor a folder's transparency is lost to the colours of the day. */
    @Test fun coloursAndTheRest() {
        export("dock.background.enabled" to false, "lookfeel.colors.day.dock.background" to "#3F51B5", "lookfeel.colors.night.dock.background" to "#3F51B5").has(P.dockColor, 0)
        file("folder_icon_config" to "CIRCLE:GRID:true:#40302:160:true:false", "color_scheme_day" to scheme(4 to "4279374354", 9 to "4279374354")).has(P.folderIconColor, 0xA0121212.toInt())
        file("desktop_searchbar_style" to "{true:false:#fcdde2f9:1.0}:false:{APP_SEARCH}:{NONE}", "color_scheme_day" to scheme(4 to "4279374354", 5 to "4279374354")).let { assertEquals("still only an outline", 0, Color.alpha(it[P.searchBarColor])) }
    }

    /** Nova stores only what was changed. The rest is to look like Nova as well, and not like Mira. */
    @Test fun whatIsNotStoredIsAsInNova() {
        val a = file("preference_version" to 90800)
        a.has(P.dockCell.matchDesktop, true).has(P.drawerCell.matchDesktop, true).has(P.folderCell.matchDesktop, true).has(P.desktopPadW, 0).has(P.desktopPadH, 0).has(P.dockPadH, 16).has(P.indicator, "LINE").has(P.dropTargets, false)
            .has(P.dockColor, 0).has(P.drawerTabs, false).has(P.drawerCloseOnLaunch, false).has(P.drawerMenu, emptySet()).has(P.folderIconShape, "SAME").has(P.folderScroll, "HORIZONTAL").has(P.iconShadow, true).has(P.iconParallax, true)
            .has(P.appAnimation, "CIRCLE").has(P.popupRadius, 8).has(P.popupItems, P.popupItems.default - "UNINSTALL").has(P.popupItemsDrawer, P.popupItemsDrawer.default).has(P.searchHistory, true).has(P.searchCards, true).has(P.searchOneRow, true)
            .has(P.swipeVibrate, setOf("UP", "DOWN")).has(P.searchBarShadow, true).has(P.wallpaperColors, true).has(P.badgeStyle, "OFF").has(P.feed, OwnFeed.ID).has(P.nightStart, 1320).has(P.nightEnd, 360)
        val b = file("preference_version" to 81001, "dock_cellspecs" to "1.1:false:13.0:262914:true:sans-serif-condensed:true:false", "folder_window_config" to "WINDOW:255:#ffffffff:24:true:true:3:4:VERTICAL:true:false:true", "nova_now" to false, "drawer_tabbar_position" to "TOP", "drawer_swipe_haptic" to false)
        b.has(P.dockCell.matchDesktop, false).has(P.dockCell.iconScale, 110).has(P.folderScroll, "VERTICAL").has(P.feed, "").has(P.drawerTabs, true).has(P.swipeVibrate, setOf("DOWN"))
        // Nobody has looked at how older ones do things, so nothing is made up.
        assertEquals(file().snapshot.prefs, file("preference_version" to 70057).snapshot.prefs)
    }

    /** What Nova notes down for itself is neither imported nor held against anyone. */
    @Test fun bookkeeping() = assertEquals(emptySet<String>(), file("advertisingId" to "x", "1b9d6bcd-bbfd-4b2d-9b5d-ab8dfbbd4bed" to "x", "beta_group" to "x", "has_been_opened" to true, "win_back_shown" to 4, "integrations_x" to true, "lastSessionPauseTime" to 5).unmapped.keys)

    /** The names are those that Nova 9 stores for what it offers. */
    @Test fun gesturesDoWhatTheyDidInNova() {
        fun go(name: String) = "Name\$#Intent;action=com.teslacoilsw.launcher.ACTION;launchFlags=0x10000000;extendedLaunchFlags=0x4;component=com.teslacoilsw.launcher/.NovaShortcutHandler;S.LAUNCHER_ACTION=$name;end"
        val names = mapOf("APP_DRAWER" to Action.APP_DRAWER, "EXPAND_STATUS_BAR" to Action.EXPAND_NOTIFICATIONS, "EXPAND_STATUS_SETTINGS_BAR" to Action.EXPAND_QUICK_SETTINGS, "SHOW_RECENT_APPS" to Action.RECENT_APPS,
            "SCREEN_OFF" to Action.LOCK_SCREEN, "APP_SEARCH" to Action.APP_SEARCH, "TEXT_SEARCH" to Action.WEB_SEARCH, "NOVA_NOW" to Action.FEED, "ASSIST" to Action.ASSISTANT, "TOGGLE_STATUS_BAR" to Action.TOGGLE_STATUS_BAR,
            "TOGGLE_DOCK" to Action.TOGGLE_DOCK, "GOTO_DEFAULT_SCREEN" to Action.DEFAULT_PAGE, "SHOW_PREVIEWS" to Action.SHOW_PREVIEWS)
        for ((nova, mira) in names) file("preference_version" to 90800, "gesture_double_tap" to go(nova)).run { has(P.gestures.getValue(Gesture.DOUBLE_TAP), Launchable.Do(mira).serialize()); assertTrue("$unmapped", "gesture_double_tap" !in unmapped) }
        // Nova takes away what is set to "None", and has all others in every backup.
        val off = file("preference_version" to 90800, "gesture_swipe_up" to go("APP_DRAWER"))
        off.has(P.gestures.getValue(Gesture.SWIPE_UP), Launchable.Do(Action.APP_DRAWER).serialize()); for (g in listOf(Gesture.SWIPE_DOWN, Gesture.TWO_FINGER_UP, Gesture.TWO_FINGER_DOWN, Gesture.PINCH_IN)) off.has(P.gestures.getValue(g), "")
        assertNull("not known for much older versions", file("gesture_swipe_up" to go("APP_DRAWER")).snapshot.prefs[P.gestures.getValue(Gesture.SWIPE_DOWN).key])
    }

    /** With each icon at home Nova keeps the name its app had once. It only shows that if it is marked as chosen, and otherwise what the drawer or the app says now. */
    @Test fun anOldCopyOfANameIsNotAChosenOne() {
        TestPhone.install("t.a" to "Echo", "t.b" to "Radio", "t.c" to "Song")
        fun icon(id: Int, pkg: String, name: String, vararg more: Pair<String, Any?>) = Row(mapOf<String, Any?>("_id" to id, "title" to name, "intent" to "#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;component=$pkg/.Main;end", "container" to -100, "itemtype" to 0, "cellx" to id, "celly" to 0) + more)
        val inDrawer = listOf(Row(mapOf("componentname" to "t.b/.Main", "profileid" to -1, "title" to "Tunes", "flags" to 0)), Row(mapOf("componentname" to "t.c/.Main", "profileid" to -1, "title" to null, "flags" to 0)))
        val flags = { n: Int -> arrayOf<Pair<String, Any?>>("novaflags" to n) }
        val r = NovaMapper.map(app, NovaRaw(mapOf("favorites" to listOf(icon(1, "t.a", "Old name", *flags(0)), icon(2, "t.b", "Old name too", *flags(0)), icon(3, "t.c", "Mine", *flags(2))), "allapps" to inDrawer), emptyMap()))
        assertEquals(listOf(false, false, true), r.snapshot.items.sortedBy { it.id }.map { it.customTitle })
        app.store.apply(r.snapshot, app.prefs, layout = true, drawer = true, settings = false); app.prefs[P.onboarded] = true; app.apps.reload() // as after every import
        TestPhone.launcher { a -> TestPhone.settle(); val seen = a.window.decorView.let { v -> TestPhone.run { v.all() } }.filterIsInstance<IconView>().map { it.label.toString() }; assertTrue("$seen", seen.containsAll(listOf("Echo", "Tunes", "Mine")) && seen.none { "Old" in it }) }
        // Files that know no marks leave only the comparison with what the app calls itself.
        val before = NovaMapper.map(app, NovaRaw(mapOf("favorites" to listOf(icon(1, "t.a", "Mood"), icon(2, "t.b", "Radio"))), emptyMap()))
        assertEquals(listOf(true, false), before.snapshot.items.sortedBy { it.id }.map { it.customTitle })
    }
}
