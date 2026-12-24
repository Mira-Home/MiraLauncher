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
- `appgroups`: members as `package/.Class#profile`. Group -1 is the hidden apps.
- `allapps`, `customIcons`: stored icons, linked as `…/customIcons/<id>`. When `adaptivefg` is present, `icon` holds only the
  background and `adaptivefg` the foreground.

## nova.xml

- `desktop_grid` is `ROWSxCOLS`, optionally followed by ` subgrid`. It overrides older separate row and column keys.
- Gestures are `Label$#Intent;…;S.LAUNCHER_ACTION=NAME;end`.
- Cell specs are `scale:label:size:color:shadow:font:singleLine:…`.
- `folder_window_config` is `style:alpha:color:radius:cards:title:rows:cols:scroll`.
- `folder_icon_config` is `shape:preview:clip:color:alpha:outline:first`.

## Nova 9

Seen in a backup from 9.0.8:

- A drawer folder inside another is a member called `com.teslacoilsw.launcher/FOLDER:-200-N` written as one number, so
  `FOLDER:-213` is group 13. In `favorites` the colon is `%3A`. The same name in group -1 is a folder hidden from the main list.
- `appgroups` lists the members, `favorites` the same ones in order. Group -100 is not understood and ignored.
- `drawer_groups.flags & 128`: a folder Nova filled by app category, shown only when `drawer_smart_folders` is on.
- `allapps.title` is only filled in for renamed apps, whatever the flags say.
- Colours that follow the theme are small numbers, such as `#40302` or `262914`. What they stand for is not in the file.
- `adaptive_icon_shape` is `{SHAPE:{4:SQUIRCLE}:…}`, once per corner. `theme_icon_pack` is `name:GO:package:…`.
- `drawer_background_color` holds its own transparency; `drawer_transparency` is left over from before.
- `unread_count_badge_style` is `border:colour:text colour:size:text size`.
- Cell spec field 8: same icon size as the home screen.

## JSON exports

Nova 9 also writes two JSON files. Mira accepts both.

- "Export settings": `{"kind": "preferences", "version": 1, "values": {"drawer.grid.portrait.rows": 9, …}}`. Gestures, the icon
  pack and hidden apps are not in it, so Mira leaves those as they are. Colours come as a day set and a night set.
- "Export home layout": `{"kind": "home", "columns": 5, "rows": 5, "subgrid": true, "items": […]}`. With `subgrid`, positions
  count half cells. Only personal apps have been seen as items; folders, widgets and shortcuts are reported, not guessed at.

A `.novabackup` holds everything in both, and the drawer as well.

## Guesses

Corrections from anyone with a real backup are welcome.

- `drawer_transparency`: 255 is taken as fully transparent.
- Cell spec fields 5 (shadow) and 7 (single line).
- `allapps.flags & 2` and `novaFlags & 2`: custom title. Real backups have renamed apps without it, so a stored name that
  differs from what the app calls itself also counts, unless `allapps_locale` is another language.
- Action names other than `APP_DRAWER`, `APP_SEARCH`, `TEXT_SEARCH`, `EXPAND_STATUS_BAR`, `SHOW_RECENT_APPS`, `SHOW_PREVIEWS`,
  `GOTO_SCREEN` and `GOTO_DEFAULT_SCREEN`, which are the only ones that Nova has been seen to write. `GOTO_SCREEN` has the page in
  `PAGE_NUMBER`, counted from 0.
- `popup_menu_item_visibility`: seven pairs of `{home:drawer}`. The first is *Uninstall*; the order of the others is not known, so
  it is listed as not carried over.
- `drawer_searchbar_style`: `{false:true:#ffdae2ff:1.0}:false:{APP_SEARCH}:`, of which only the colour is clear.
- How versions before 9 store nested *drawer* folders. Likely forms are handled; anything else is listed under "Nova
  settings not carried over", with the folder it was in.
- `drawer_menu_action_set`: a set of `MARKET`, `SEARCH` and `MENU`, shown as buttons beside the drawer's search bar.
- `folder_icon_config`: field 5 as an alpha from 0 to 255 and field 6 as whether there is an outline.
- `search_window_style` and `desktop_indicator_drawerdock_swipe`: meaning unknown, so they are reported and not imported.
