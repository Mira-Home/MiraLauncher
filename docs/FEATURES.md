# Features compared with Nova Launcher

For Nova's settings one by one, see `NOVA_COMPARISON.md`.

**Tested** means it was seen working on an emulator (Android 11; the home screen, drawer and settings
also on Android 15). **Built** means the code is there but nobody has watched it work yet. **Missing** means it is not there.
**Unit tests** means automatic tests cover it, without a real device.

| Feature | State |
|---|---|
| Home grid size, half-cell positioning, padding | Tested |
| Dock | Tested; several dock pages and dock background: Built |
| Page scrolling | Tested (Simple effect); the other 10 effects, infinite scroll: Built |
| Page before the first (feed) | Tested with a stand-in app; Google Discover itself: not tested |
| Page previews and page editing | Previews tested; reorder, add, delete: Built |
| Widgets: connect, resize | Tested; overlap: Built |
| Widget list by app, with previews | Tested; live previews (Android 12+): Built |
| Icons move aside while dragging, on pages and in folders | Tested |
| Widgets that other apps ask to pin | Tested |
| Search bar on the home screen | Tested; dock placement: Built |
| Desktop lock, add new apps automatically | Built |
| App drawer: vertical, cards, tabs, landscape grid | Tested |
| App drawer: horizontal pages, list, fast scrollbar, frequent row, sort orders | Built |
| Drawer follows the finger, both ways | Tested (Slide); Fade, Zoom: Built |
| Widgets tab, buttons beside the drawer's search bar | Tested |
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
| Search: apps, folders, web, app store | Tested; contacts, app shortcuts: Built; sums: unit tests |
| Long-press menu with app shortcuts | Tested |
| Search bar with buttons, a dock that slides in, search in a window, cards | Unit tests |
| Media controls, own cards, Mira's own feed page, guided setup | Unit tests |
| Smart folders, frequent shortcuts, parcel numbers, clock hidden, saving an app as a file | Unit tests |
| Wallpaper colours, wiggling icons, blink and circle animations, notifications in the menu | Built |
| Landscape | Tested |
| Right-to-left layout | Tested with the test language Arabic (XB) |
| Automation (Tasker and similar) | Built |
| Nova import: layout, dock, folders, drawer, icons, settings | Tested with one real backup and one made by hand |
| Import straight from another launcher | Tested with a stand-in launcher, and with one that refuses |
| Own backup, restore, undo last import | Tested |

## Not possible, or not there

- **Google Discover** in a release build. Google's app refuses launchers that are neither part of the system nor debug
  builds. Mira speaks the same protocol, and any other app that offers such a page works too.
- **Sesame shortcuts** came from a separate app and service, not from Nova. Mira's search finds the shortcuts that apps
  offer themselves (contacts, chats, playlists), which covers part of it.
- **Importing from a launcher that keeps its layout private.** Android gives no way around that; use its backup file.
- Translations. The app is ready for them (`TRANSLATING.md`), but only English is written.

## Import: what is uncertain

See the end of `NOVA_FORMAT.md`. In short: drawer folders nested inside drawer folders could not be confirmed against a
real backup, and notification badge settings are not carried over.
