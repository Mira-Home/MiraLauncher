<div align="center">

<img src="docs/logo.svg" width="112" alt="">

# Mira Launcher

*A star that fades and comes back.*

[![Build](https://github.com/Mira-Home/MiraLauncher/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/Mira-Home/MiraLauncher/actions/workflows/build.yml)
[![Latest release](https://img.shields.io/github/v/release/Mira-Home/MiraLauncher?label=release&color=E08A3C)](https://github.com/Mira-Home/MiraLauncher/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Mira-Home/MiraLauncher/total?color=1B2340)](https://github.com/Mira-Home/MiraLauncher/releases)
[![Android 8.0 or newer](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](#download)
[![License: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](#license)

**The home screen you had made your own, back in your hands.**

</div>

Mira is a free, open-source Android launcher for people who loved Nova Launcher. Bring your Nova backup and keep your home
screen, dock, drawer, folders and most of your settings. The features Nova kept for Prime cost nothing here, and there
are no ads, accounts or tracking.

> [!NOTE]
> Mira is young, and most of it has been tried on emulators rather than on many different phones. Keep your Nova backup safe, and
> [say so](https://github.com/Mira-Home/MiraLauncher/issues) if something is off: Settings, Help and about, "Report a problem" gathers what is needed.
>
> See [what works and how it was tested](docs/FEATURES.md), and [what Nova has that Mira does not](docs/NOVA_COMPARISON.md).

## Why Mira

- **Your Nova setup comes with you.** Mira reads `.novabackup` files and shows a summary before it changes anything.
  Settings it has no match for are listed, not silently dropped, and one tap undoes the import.
- **Themes.** Pick a built-in one, or save your own look, switch between looks and share them. A theme can have variants and a dark side,
  and [its file is easy to read and change](docs/THEME_FORMAT.md). Nova's `.novatheme` files work too.
- **Flexible folders.** A folder can hold other folders. An app or a folder can be in any number of
  places: change it once, and it changes everywhere.
- **A drawer that works your way.** Tabs, folders, hidden apps, and vertical, horizontal or list layouts. Apps can sort
  themselves into folders.
- **Icons just so.** Icon packs, 16 ready-made shapes you can pick from, many with a slider, a shape of your own corner by
  corner, or one matched to your icon pack. Mira itself has a choice of icons too.
- **Gestures for everything.** Swipes, double taps, pinches and turns, plus a swipe of its own for every icon.
- **Search that knows your apps.** Finds an app by the name you gave it or its original one, along with shortcuts and
  contacts. It also does sums and converts units.
- **Private by design.** No ads, no accounts, no tracking, and a [plain list](#internet-access) of what Mira goes online for.

Coming from Nova? See [how the two compare, setting by setting](docs/NOVA_COMPARISON.md).

## Moving from Nova

1. In Nova: Settings → Backup & import → Back up. Save the `.novabackup` file.
2. In Mira: choose **Import backup** when it first starts, or Settings → Backup and import → Restore or import.
3. Check the summary, untick anything you do not want, and tap Import.
4. Tap each widget once to reconnect it. Android does not let one launcher hand its widgets to another.

Coming from **Lawnchair**? A `.lawnchairbackup` file works the same way: layout, folders, hidden apps and most settings.

No backup file? Settings → Backup and import → **Import from another launcher** asks a launcher on the same phone for its
layout. Many refuse, so a backup is the surer way.

Your previous Mira setup is saved before every import, and **Undo last import** brings it back.

## Good to know

- **Permissions** are optional, and off until you turn them on. The first setup goes through them, and "Permissions" in the settings
  shows what each is for and whether it is on:
  - Accessibility: lock the screen, open recent apps, notifications, quick settings and the power menu, and take screenshots. It does not
    look at what is on your screen, with one exception: if you turn on "Let glass see your wallpaper", it takes a picture of the home screen
    while only the wallpaper is there. That picture stays on your phone.
  - Notification access: badges, notifications in menus and on Mira's feed page, and media controls.
  - Contacts: finding people in search, with their photos.
  - Calendar: finding your upcoming events in search. Mira reads them when you open the search, forgets them when you close it,
    and never changes your calendar.
  - Phone: calling someone straight from a shortcut on the home screen.
  - Breezy Weather: the weather from that app, if you choose to have it from there. The permission is Breezy Weather's own, and covers the
    places you have saved in it. Mira looks for the one that follows your phone and stores none of them.
  - Notifications (Android 13 and newer): only for the test notification that shows you what a badge looks like. Mira sends no others.
  - Hiding the status bar clock needs a command from a computer. Mira shows you which.
- **Granted automatically**: going online (only for what is [listed below](#internet-access)), seeing whether the phone is on Wi-Fi
  (for cards that are only shown then; not which Wi-Fi), seeing installed apps (for the app drawer), asking to uninstall an app, opening the
  notification shade, setting the wallpaper (one that you choose in Mira, or that comes with a theme you use), vibrating, closing apps
  (Android 13 and older), and reading the layout of other launchers when you import from one.
- **Google Discover** only accepts launchers that are part of the system, so Mira has a feed page of its own instead.

## Internet access

**Mira goes online only for what is listed below.** Each is off until you turn it on in the settings, where Mira first tells you what
will be sent and to whom. This is everything the internet permission is used for:

| Used for | What it does | Who is asked | What they learn |
|---|---|---|---|
| Weather: the card, the search bar on the home screen, weather icons, and cards that wait for certain weather | Gets the forecast for a place you choose, at most once an hour | [Open-Meteo](https://open-meteo.com/): `api.open-meteo.com` | The place, to about a kilometre |
| Map card | Gets the pictures of the map around a place you choose, and keeps them for a month | [OpenStreetMap](https://www.openstreetmap.org/copyright): `tile.openstreetmap.org` | The area shown |
| Choosing a place for a card | Looks up the name you typed, when you press "Search" | [Open-Meteo](https://open-meteo.com/en/docs/geocoding-api): `geocoding-api.open-meteo.com` | What you typed, and the language of your phone |
| Search suggestions | Shows what your search engine suggests, while you type into the search | The one you use for the web: `duckduckgo.com`, `www.google.com` (for YouTube too), `search.brave.com`, `ac.ecosia.org`, `www.startpage.com`, `www.bing.com`, `en.wikipedia.org`, `kagi.com` (`kagisuggest.com` if you use Privacy Pass), or the address you gave for a search engine of your own | What you type into the search, apart from what looks like a phone or parcel number or an address |
| Icon of a search engine you add | Gets the site's icon once, when you tap "Get it from the site" | The site of that search engine | That somebody wants its icon |

- All of them see your IP address, as every website does. Nothing else is sent: no account, no identifier, and nothing about your phone or your apps.
- OpenStreetMap and Wikipedia require apps to say who they are, so they learn that it is Mira asking, and so does Open-Meteo. Search engines and the sites that
  Mira gets an icon from don't. None of them learns which version you have.
- Mira never asks your phone where you are. You type the place yourself.
- The weather can also come from an app on your phone, and then Mira doesn't ask Open-Meteo at all: from Breezy Weather (experimental), or
  just the temperature from the widget of another weather app. What those apps go online for is up to them.
- A card gets something new only while you look at it, and a weather icon only while the home screen is open. Nothing happens in the background.
- Turning a card off deletes what it had fetched. Your yes is not part of a backup: on a new phone Mira asks again.
- Anything new that needs the internet will be added to this list first.

Weather data by Open-Meteo.com ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/)), places from
[GeoNames](https://www.geonames.org), maps © OpenStreetMap contributors.

Links and web searches open in your browser or another app, which uses its own internet access. If you give Mira your Kagi session link,
it goes into the address of your Kagi searches, so your browser passes it on to Kagi. Mira itself sends it to nobody, and keeps it on your phone:
it is in no backup and no report. With Privacy Pass turned on, it is left out.

The [privacy policy](https://miralauncher.app/privacy) puts all of this together.

## Download

Mira needs Android 8.0 or newer. Not all features are available to all Android versions: see
[what depends on the version](docs/ANDROID_VERSIONS.md).

### Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) installs Mira and keeps it up to date. With Obtainium on your phone, open
the link there:

| | Universal |
|---|---|
| **Release** | [Download](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522app.miralauncher%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252FMira-Home%252FMiraLauncher%2522%252C%2522author%2522%253A%2522Mira-Home%2522%252C%2522name%2522%253A%2522Mira%2520Launcher%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522includePrereleases%255C%2522%253Afalse%252C%255C%2522apkFilterRegEx%255C%2522%253A%255C%2522-universal%255C%255C%255C%255C.apk%2524%255C%2522%257D%2522%257D) |
| **Pre-release**, newer and less tested | [Download](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522app.miralauncher%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252FMira-Home%252FMiraLauncher%2522%252C%2522author%2522%253A%2522Mira-Home%2522%252C%2522name%2522%253A%2522Mira%2520Launcher%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522includePrereleases%255C%2522%253Atrue%252C%255C%2522apkFilterRegEx%255C%2522%253A%255C%2522-universal%255C%255C%255C%255C.apk%2524%255C%2522%257D%2522%257D) |

Universal runs on every phone.

### APK

Download the APK of the [latest release](https://github.com/Mira-Home/MiraLauncher/releases/latest) and open it on your phone. Android
may ask you to allow installing apps from your browser. To update, do the same again; your setup stays.

## Building

You need JDK 17 or newer and the Android SDK (platform 37).
Gradle has to know where the SDK is. Android Studio sets that up when you open the project. Without it, set `ANDROID_HOME`, or
put `sdk.dir=/path/to/Android/Sdk` in a file named `local.properties`, which git ignores.

```bash
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. It is signed with your own key, so Android will not install it over a
downloaded Mira: make a backup in Mira, then uninstall that one first.

Zooming the wallpaper takes a call that Android does not offer to apps, and a small library to reach it. To build Mira without either, add
`-Pzoom=false`.

[Working on Mira](docs/DEVELOPING.md) covers tests, releases and where things are in the code.

## Help out

- **Questions, ideas or a home screen to show off?** Come to
  [Discussions](https://github.com/Mira-Home/MiraLauncher/discussions).
- **Found a bug?** [Report it](https://github.com/Mira-Home/MiraLauncher/issues/new/choose). In Mira's settings, "Report a problem"
  puts together a summary for you: versions, your phone, settings, icon pack and recent crashes, but no names of other apps, folders or
  people. You see all of it before you share it, and Mira itself sends nothing. Backups hold a list of your apps, so do not attach one.
- **Missing a feature?** [Ask for it](https://github.com/Mira-Home/MiraLauncher/issues/new/choose). If Nova has it, say where to
  find it there.
- **Speak another language?** Mira comes in 21, but native speakers have not read most of them yet: see [Translating](docs/TRANSLATING.md).
- **Write code?** [Working on Mira](docs/DEVELOPING.md) has what you need to get started.

## License

Mira Launcher is free software under the [GNU General Public License](LICENSE), version 3 or later. You may use, study, share
and change it. If you pass on a changed version, it must stay under the same license, with its source code.

Mira uses [AndroidHiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass) by LSPosed (Apache License 2.0) to zoom the wallpaper, and
the [data sharing library](https://github.com/breezy-weather/breezy-weather-data-sharing-lib) of Breezy Weather (GNU Lesser General Public License 3.0).
The places in `res/raw/zones.txt`, which tell when the sun sets, are from the [time zone database](https://www.iana.org/time-zones), which is in the public domain.

The logos of search engines were drawn by [Simple Icons](https://simpleicons.org/) (CC0). They are trademarks of their owners and only show
whose search you are using; none of them has anything to do with Mira.

Mira is not affiliated with Nova Launcher. None of its code, icons or artwork come from Nova; the formats of its
backups and themes were worked out from the files themselves and public notes.
