# Nova backup format, as understood by Quoin

Nova publishes no specification. This comes from public notes and from looking at backup files.

A `.novabackup` file is a zip holding `nova.db` (SQLite) and `nova.xml` (Android SharedPreferences), sometimes with
`supportDetails.txt`. Quoin also accepts either file alone and decides by content, not by name.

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
- `allapps`, `customIcons`: stored icons, linked as `…/customIcons/<id>`.

## nova.xml

- `desktop_grid` is `ROWSxCOLS`, optionally followed by ` subgrid`. It overrides older separate row and column keys.
- Gestures are `Label$#Intent;…;S.LAUNCHER_ACTION=NAME;end`.
- Cell specs are `scale:label:size:color:shadow:font:singleLine:…`.
- `folder_window_config` is `style:alpha:color:radius:cards:title:rows:cols:scroll`.
- `folder_icon_config` is `shape:preview:clip:color:alpha:outline:first`.

## Guesses

Corrections from anyone with a real backup are welcome.

- `drawer_transparency`: 255 is taken as fully transparent.
- Cell spec fields 5 (shadow) and 7 (single line).
- `allapps.flags & 2`: custom title.
- Action names other than `APP_DRAWER`, `APP_SEARCH`, `TEXT_SEARCH`, `EXPAND_STATUS_BAR`, `SHOW_RECENT_APPS` and
  `SHOW_PREVIEWS`, which are the only ones seen in samples.
- `PAGE_NUMBER`: whether it counts from 0 or 1.
- How nested *drawer* folders are stored. Likely forms are handled and unresolved links are reported.
- Notification badge keys are unknown, so they are not imported.
- `drawer_menu_action_set`: a set of `MARKET`, `SEARCH` and `MENU`, shown as buttons beside the drawer's search bar.
- `search_window_style` and `desktop_indicator_drawerdock_swipe`: meaning unknown, so they are reported and not imported.
