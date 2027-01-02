# Features compared with Nova Launcher

For Nova's settings one by one, see `NOVA_COMPARISON.md`.

**Tested** means it was seen working on an emulator (Android 11 at first, Android 16 since; some things also on others). **Built** means the
code is there but nobody has watched it work yet. **Missing** means it is not there. **Unit tests** means automatic tests cover it, without a
real device. Every page of the settings has been opened on an emulator too, upright and on its side.

| Feature | State |
|---|---|
| Home grid size, half-cell positioning, padding | Tested |
| Dock | Tested, also with several pages; dock background: Built |
| Page scrolling | Tested (Simple effect, infinite scroll); the other effects: Built |
| Page before the first (feed) | Tested with a stand-in app; Google Discover itself: only if Mira is part of the system |
| Page previews and page editing | Previews tested; reorder, add, delete: Built |
| Widgets: connect, resize | Tested; overlap: Built |
| Widgets of other apps in the look of the theme or as clear or coloured glass, with their weather pictures, for all of them or for single ones | Unit tests, and emulators with real widgets |
| Widget list by app, with previews | Tested; live previews (Android 12+): Built |
| Icons move aside while dragging, on pages and in folders | Tested |
| Sorting folders by dragging, at any depth, on the home screen and in the drawer, or by name | Unit tests |
| Dragging one app onto another makes a folder, in open folders too, with a ring that shows it first | Unit tests |
| Widgets that other apps ask to pin | Tested |
| Shortcuts that other apps make, chosen from the list of widgets | Unit tests |
| Search bar on the home screen | Tested; dock placement: Built |
| Desktop lock, add new apps automatically | Tested |
| App drawer: vertical, cards, tabs, landscape grid | Tested; a card for each app: Unit tests |
| App drawer: horizontal pages, list, fast scrollbar, frequent row, sort orders | Built |
| Drawer follows the finger, both ways | Tested (Slide); Fade, Zoom: Built |
| Widgets tab, buttons beside the drawer's search bar | Tested |
| Hidden apps | Import tested by unit test; hiding in settings: Built |
| Folders on the home screen and in the drawer | Tested |
| Folders inside folders | Tested |
| Apps in several folders | Tested |
| Folders in several folders | Tested |
| Folder previews, full-screen style (also on a card or lower on the screen), tap opens first app | Built (grid preview tested) |
| Icon shapes | Squircle tested; the rest: Built |
| Icons that show the date or the time | Unit tests, and a test with an app that has them |
| Icon packs, per-app icons and names, themed icons, also for apps that bring none | Built; icons stored in a Nova backup: Tested |
| The icon picker shows the icons that a pack has for the app first, and moving ones move | Unit tests |
| Another icon for Mira itself: ten that come with it, or one of your own | Unit tests, and emulators, which check that the settings stay open |
| Icon styles: one colour, with backgrounds in one or several colours, glass; glass panels | Unit tests |
| Icon studio: background, symbol, relief, edge, texture and colour filter of all icons, shown in layers, with designs to start from, comparing and undo | Unit tests |
| Theme studio: everything about the look on one page, with a preview of your own apps, themes and random looks to start from, colour palettes, and undo; one colour for everything | Unit tests |
| Themes: one after the other or all at once, in light and dark, with or without their colours, icons or wallpaper | Unit tests, and emulators |
| Themes: save, switch, share, undo; Nova's `.novatheme` files | Unit tests, and read with the six themes that come with Nova 9 |
| Themes with variants, versions, a dark side and an icon pack, in [a format that people can write](THEME_FORMAT.md) | Unit tests |
| Dark mode, also in pure black | Always-on tested; sunset to sunrise: Unit tests; schedule and follow-system: Built; pure black: Unit tests |
| Gestures | Swipes, double taps, pinches, turns and the Home button: Tested; Menu button: Built |
| Per-icon swipe actions | Built |
| Actions needing accessibility (lock, recents, screenshot, power) | Tested |
| An icon for one of Mira's actions or for a screen inside an app | Unit tests |
| Notification badges: number, dot, notification icon | Number tested; dot, notification icon: Built |
| Search: apps, folders, web, app store | Tested, also contacts, calendar events, sums, units and typing slips; app shortcuts: Built |
| Search engines of your own, sorting them, swiping them away | Unit tests |
| Long-press menu with app shortcuts | Tested |
| Search bar with buttons, a dock that slides in, search in a window, cards | Unit tests |
| Media controls, own cards, Mira's own feed page, another app's feed behind it | Unit tests |
| Guided setup | Tested |
| Smart folders, frequent shortcuts, parcel numbers, clock hidden, saving an app as a file | Unit tests |
| Wallpaper colours, wiggling icons, blink and circle animations, notifications in the menu | Built |
| Rows and columns of its own for landscape, where things have places of their own | Unit tests |
| Backups of only the layout or only the settings, sharing a backup | Unit tests |
| Weather and map cards, weather in the search bar, weather icons, search suggestions | Unit tests with a stand-in for the internet |
| The weather from Breezy Weather instead (experimental) | Unit tests with a stand-in made from its library, and emulators with the newest Breezy Weather |
| The temperature and picture from the widget of a weather app instead | Unit tests, and emulators with a widget of the newest Breezy Weather. Tried once with 50 widgets of 11 open-source weather apps |
| Widgets on cards | Unit tests |
| Choosing a wallpaper: built-in ones, a photo that you place in a frame (move, zoom, turn) and then see behind your icons, for the home screen, the lock screen or both | Unit tests, and emulators, which check what is on the screen and on the next page |
| Mira's own live wallpaper: thirteen painted ones that move, which the themes bring along if wanted, a video, a GIF or WebP (Android 9 and newer) | Unit tests, and emulators for one that is painted; video and GIF: Built |
| A picture of a wallpaper that Mira does not know, for glass (Android 13 and newer) | Unit tests, and emulators, which compare it with what is on the screen |
| Wallpaper zoom (Android 11 and newer) | Tested on emulators, which ask Android whether the wallpaper is zoomed |
| Landscape, with the dock at the right, at the left or along the bottom | Every screen is tested on its side, and turning the phone there and back |
| Right-to-left layout | Every screen is tested to be the mirror image of the other direction |
| Automation (Tasker and similar) | Tested with commands from outside Mira; not with Tasker itself |
| Nova import: layout, dock, folders, drawer, icons, settings | Tested with one real backup and one made by hand; settings: unit tests, written after changing each option in Nova 9 |
| Liquid glass: clear icons and panels with lit edges, blur behind open folders and the long-press menu (Android 12 and newer), and edges that bend what is behind them (Android 13 and newer) | Unit tests that draw as a graphics chip does; emulator tests of where the wallpaper is |
| Icons bounce in the direction of a swipe on them | Unit tests |
| Folders that split the screen and open between the two halves, with a color and lines of their own | Unit tests |
| Folder animations: grow, pop, circle, fade, slide, unfold, flip, with an adjustable length | Unit tests |
| Report a problem: a summary for bug reports without private details | Unit tests |
| Apps that are not installed have a shape of their own (hexagon, or your choice) | Unit tests |
| Lawnchair import (`.lawnchairbackup`): layout, folders, names, hidden apps, settings | Unit tests with a made-up backup; not tried with a real one |
| Import straight from another launcher | Tested with a stand-in launcher, and with one that refuses |
| Own backup, restore, undo last import | Tested; unit tests take every setting and every kind of thing in the layout there and back, also from damaged files |

## Not possible, or not there

- **Google Discover** in a release build. Google's app refuses launchers that are neither part of the system nor debug
  builds. Mira speaks the same protocol, and any other app that offers such a page works too.
- **Sesame's shortcuts in search and in the long-press menu.** Sesame 3.7.0 answers only the launchers on a list built into it, such as Nova,
  Lawnchair and Niagara. Its user cannot add one. Tried with the real app on Android 11 and 14: it connects, then turns every request down.
  The code for it is kept on the branch `claude/sesame`, should Sesame ever let Mira in.
- **[Quick Search](https://github.com/teja2495/quick-search)** can be the search provider or one of the other places to search. It
  takes over what you typed; it has no way to give its results to a launcher.
- **Importing from a launcher that keeps its layout private.** Android gives no way around that; use its backup file.
- Translations that a native speaker has read. There are 20 besides English (`TRANSLATING.md`), checked by machine only.

## Import: what is uncertain

See the end of `NOVA_FORMAT.md`. In short: drawer folders nested inside drawer folders could not be confirmed against a
real backup.
