# Features compared with Nova Launcher

**Tested** means it was seen working on an emulator (Android 11; the home screen, drawer and settings
also on Android 15). **Built** means the code is there but nobody has watched it work yet. **Missing** means it is not there.

| Feature | State |
|---|---|
| Home grid size, half-cell positioning, padding | Tested |
| Dock | Tested; several dock pages and dock background: Built |
| Page scrolling | Tested (Simple effect); the other 10 effects, infinite scroll: Built |
| Page previews and page editing | Previews tested; reorder, add, delete: Built |
| Widgets: connect, resize | Tested; overlap: Built |
| Search bar on the home screen | Tested; dock placement: Built |
| Desktop lock, add new apps automatically | Built |
| App drawer: vertical, cards, tabs, landscape grid | Tested |
| App drawer: horizontal pages, list, fast scrollbar, frequent row, sort orders | Built |
| Hidden apps | Import tested by unit test; hiding in settings: Built |
| Folders on the home screen and in the drawer | Tested |
| Folders inside folders | Tested |
| Apps in several folders | Tested |
| Folders in several folders | Tested |
| Folder previews, full-screen style, tap opens first app | Built (grid preview tested) |
| Icon shapes | Squircle tested; the rest: Built |
| Icon packs, per-app icons and names, themed icons | Built; icons stored in a Nova backup: Tested |
| Night mode | Always-on tested; schedule and follow-system: Built |
| Gestures | Swipe up tested; other touch gestures: unit tests; Home and Menu buttons: Built |
| Per-icon swipe actions | Built |
| Actions needing accessibility (lock, recents, screenshot, power) | Built |
| Notification badges: number, dot, notification icon | Number tested; dot, notification icon: Built |
| Search: apps, web, app store | Tested; contacts, app shortcuts: Built; sums: unit tests |
| Long-press menu with app shortcuts | Tested |
| Landscape | Tested |
| Automation (Tasker and similar) | Built |
| Nova import: layout, dock, folders, drawer, icons, settings | Tested with one real backup and one made by hand |
| Own backup, restore, undo last import | Tested |

## Missing

- Google Discover page. Google only allows it for system apps or through a separate companion app.
- Sesame shortcuts, which depended on a separate app and service.
- Importing straight from another installed launcher (without a backup file).
- Icons moving aside while you drag. A dropped item takes the nearest free space instead.
- A drawer that follows your finger as you swipe; it opens once the swipe is recognised.
- A widgets tab in the drawer, and the drawer's configurable menu actions.
- Finding folders by name in search.
- In landscape, the home search bar slightly overlaps the row below it.
- Accepting a widget another app asks to pin (app shortcuts can be pinned).
- Translations and right-to-left page order. All text is English.

## Import: what is uncertain

See the end of `NOVA_FORMAT.md`. In short: drawer folders nested inside drawer folders could not be confirmed against a
real backup, and notification badge settings are not carried over.
