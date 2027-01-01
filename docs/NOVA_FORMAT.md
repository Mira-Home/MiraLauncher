# Nova backup format, as understood by Mira

Nova publishes no specification. This comes from public notes and from looking at backup files.

A `.novabackup` file is a zip holding `nova.db` (SQLite) and `nova.xml` (Android SharedPreferences), sometimes with
`supportDetails.txt`. Mira also accepts either file alone and decides by content, not by name.

## nova.db

`favorites`: everything on the home screen.

| Column | Meaning |
|---|---|
| `container` | -100 home, -101 dock (`screen` = dock page, `cellX` = slot), 0 or more = inside that folder id, -200 - N = drawer group N |
| `itemType` | 0 app, 1 shortcut, 2 folder, 4 and 5 widget, 6 app shortcut (`S.shortcut_id` in the intent), 1001 search bar, -1 placeholder |
| `novaFlags` | 1 custom icon, 2 custom title, 4 swipe to open |
| `flingUpIntent`, `flingDownIntent` | Per-icon swipes |

- `workspaceScreens`: page order (`_id`, `screenRank`). Absent in Nova 8.
- `drawer_groups`: `groupType` is `TAB_APPS`, `TAB_APP_GROUP` or `FOLDER_APP_GROUP`.
  `tabOrder` counts for tabs only: folders are shown by name.
- `appgroups`: members as `package/.Class#profile`. Group -1 is the hidden apps.
- `allapps`, `customIcons`: stored icons, linked as `…/customIcons/<id>`. When `adaptivefg` is present, `icon` holds only the
  background and `adaptivefg` the foreground.

## nova.xml

- `desktop_grid` is `ROWSxCOLS`, optionally followed by ` subgrid`. It overrides older separate row and column keys.
- Gestures are `Label$#Intent;…;S.LAUNCHER_ACTION=NAME;end`.
  Nova 8 and 9 store their own defaults from the start and take away what is set to "None", so a gesture that is missing is off. Some names are not
  what the settings call them: `SCREEN_OFF` locks the screen, `EXPAND_STATUS_SETTINGS_BAR` opens the quick settings.
- Cell specs are `scale:label:size:color:shadow:font:singleLine:…`.
- `folder_window_config` is `style:alpha:color:radius:on a card:title:rows:cols:scroll:shadow:low on the screen`, with one more at the end.
- `folder_icon_config` is `shape:preview:clip:color:alpha:outline:first`.
  With more apps than the preview has room for, it is the top left corner of the open folder: three by three places, or two by two for `GRID`.

## Nova 9

Seen in a backup from 9.0.8:

- A drawer folder inside another is a member called `com.teslacoilsw.launcher/FOLDER:-200-N` written as one number, so
  `FOLDER:-213` is group 13. In `favorites` the colon is `%3A`. The same name in group -1 is a folder hidden from the main list.
- `appgroups` lists the members, `favorites` the same ones in order. Group -100 is not understood and ignored.
- `drawer_groups.flags & 128`: a folder Nova filled by app category, shown only when `drawer_smart_folders` is on.
- `allapps.title` is only filled in for renamed apps, whatever the flags say.
- `favorites.title` is the name an app had when Nova last wrote it. Nova shows it only if `novaFlags & 2` is set, and otherwise the
  name in `allapps` or the app's own.
- Colours that follow the theme are small numbers, such as `#40302` or `262914`. The real ones are in the colour schemes, see below.
- `adaptive_icon_shape` is `{SHAPE:{4:SQUIRCLE}:…}`, once per corner. `theme_icon_pack` is `name:GO:package:…`.
- `drawer_background_color` holds its own transparency; `drawer_transparency` is left over from before.
- `unread_count_badge_style` is `outline:colour:text colour:size:corner radius`. The size is 12, 14 or 16, and an outline of `#0` is none.
- `popup_menu_item_visibility`: seven pairs of `{home:drawer}`, for *Uninstall*, *Play Store*, *Close app*, *Relaunch*, *Save APK*, one that
  has not been seen to change, and *Hide*. `popup_menu_style_config` is `card background:grouped shortcuts:corner radius:colour:sign colour`.
- `desktop_searchbar_style` and `drawer_searchbar_style` are `{outline only:shadow:colour:roundness}:monochrome:{logo}:{buttons}`. The
  roundness goes from 0 to 1. The logo can be a picture of its own, whose address holds colons too, so split only outside of braces.
- `dock_background` is `on:{{radius:shape}:…:…}:padding at the sides:behind the navigation bar`, one `{radius:shape}` for each corner.
- `drawer_search_providers` is a JSON list, such as `[["PLAY"],["DDG"],["name","picture","https://…%s"]]`.
- `weather_fixed_location` is `id:town:region:country:latitude:longitude:…`.
- Two names mislead: `icon_normalization_shadows` is the switch for shadows behind icons, and `dock_show_shadow` is the one for the shadows
  at the top and bottom of the screen.

### Colour schemes

`color_scheme_day` and `color_scheme_night` are blocks of `{kind:background:…:padding:radius}`, separated by colons. Some are empty. Counted
from 0, block 2 is the drawer, 3 the dock, 4 the folder window, 5 the search bar on the home screen, 6 the one in the drawer, 7 the search
window, 8 the popup menu and 9 the folder icon. A colour is one long number: the top byte is 0 for a plain ARGB colour and 1 for a place in
the palette. For the latter, the fourth byte from the right is the opacity and the last three are the place, from 0 to 59: five families of
twelve tones each, from white to black. The families are accent 1, 2 and 3 and neutral 1 and 2 of Android's own wallpaper colours. The JSON
export writes the same as `palette:14`.

### What is not in the file

Nova stores only what was changed, apart from a few settings that a new installation writes by itself. So what is missing is as Nova has it,
which is often not how Mira has it: icons in the dock, the drawer and folders follow the size on the home screen, there are no margins, and
colours come from the wallpaper. `NovaMapper.USUAL` lists these values, as seen in Nova 8.1.1 and 9.0.8. It is used from
`preference_version` 80000 on. What was usual before that has not been looked at, so there Mira's own values stay.
- Cell spec field 8: same icon size as the home screen.

## JSON exports

Nova 9 also writes two JSON files. Mira accepts both.

- "Export settings": `{"kind": "preferences", "version": 1, "values": {"drawer.grid.portrait.rows": 9, …}}`. Gestures, the icon
  pack and hidden apps are not in it, so Mira leaves those as they are. The one exception is `drawer.open.swipe`, which only says
  whether swiping up opens the drawer. Colours come as a day set and a night set.
- "Export home layout": `{"kind": "home", "columns": 5, "rows": 5, "subgrid": true, "items": […]}`. With `subgrid`, positions
  count half cells. Only personal apps have been seen as items; folders, widgets and shortcuts are reported, not guessed at.

Nova 9.0.8 can write these files, but not read them: its *Import* shows a preview of the file, and changes nothing.

A `.novabackup` holds everything in both, and the drawer as well.

## Guesses

Corrections from anyone with a real backup are welcome.

- `drawer_transparency`: 255 is taken as fully transparent.
- Cell spec fields 5 (shadow) and 7 (single line).
- `allapps.flags & 2`: custom title. Real backups have renamed apps without it, so a stored name that differs from what the app
  calls itself also counts, unless `allapps_locale` is another language.
- Action names other than `APP_DRAWER`, `APP_SEARCH`, `TEXT_SEARCH`, `EXPAND_STATUS_BAR`, `SHOW_RECENT_APPS`, `SHOW_PREVIEWS`,
  `GOTO_SCREEN` and `GOTO_DEFAULT_SCREEN`, which are the only ones that Nova has been seen to write. `GOTO_SCREEN` has the page in
  `PAGE_NUMBER`, counted from 0.
- How versions before 9 store nested *drawer* folders. Likely forms are handled; anything else is listed under "Nova
  settings not carried over", with the folder it was in.
- `drawer_menu_action_set`: a set of `MARKET`, `SEARCH` and `MENU`, shown as buttons beside the drawer's search bar.
- `folder_icon_config`: field 5 as an alpha from 0 to 255 and field 6 as whether there is an outline.
- `search_window_style`: meaning unknown, so it is reported and not imported.
- `desktop_indicator_drawerdock_swipe` is the small arrow above the dock. `drawer_isolate_tabs` keeps swiping within a tab.
- `qsb_date_format` is what the date in the search bar has, such as `MMMMd`, in the letters of Android's `getBestDateTimePattern`.
- `screen_orientation`: `NOSENSOR` is "Allow Home screen rotation" turned off, `UNSPECIFIED` is on. `PORTRAIT` and `LANDSCAPE` hold it that way.
- `night_mode`: `DEFAULT` follows the system, `NEVER`, `ALWAYS`, and `AUTO` is from sunset to sunrise.
- `nova_now` is Nova's own page beside the home screen. If `feed_page` names a feed as well, that one comes after it. `nova_now_predictive_apps` and
  `nova_now_predictive_shortcuts` are what it shows, `nova_now_predictive_shortcuts_rows` in how many rows, and `nova_now_show_keyboard` opens the search at once.
  `google_now_theme` (`LIGHT`, `DARK`, `FOLLOW_NIGHT_MODE`) is for the feed. The readable export has the same as `novanow.*`, and `novanow.feed_transition` (`page`,
  `overlay`).
- The card for what is playing: `media_lite` shows it in the app drawer, `media_lite_in_nova_now` on Nova's own
  page, `media_lite_prefer_small_view` is the compact view, and `media_card_actions` has
  the buttons that are on, `SHARE` and `SEARCH`. Both are on if it is missing. The readable export has `novanow.cards.media`, `misc.media.in_drawer` and
  `misc.media.compact`, but not the buttons.
- `feed_page_searchbar_config` is `there at all:roundness:shadow`, for the search bar on the page beside the home screen.
