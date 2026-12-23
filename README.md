# Mira Launcher

*A star that fades and comes back.*

A free, open-source Android home screen for people leaving Nova Launcher. It aims to match Nova's features,
including the paid Prime ones, and it reads Nova's backup files.

- Licence: GPL-3.0-or-later (see `LICENSE`)
- Android 8.0 (API 26) or newer
- No internet permission, ads, accounts or tracking
- Mira is a star that dims until the eye cannot see it, then returns, about every eleven months.
- Not affiliated with Nova Launcher. None of its code, icons or artwork come from Nova. The backup format was worked out
  from backup files and public notes.

**Status: 0.3.0, an early version.** See `docs/FEATURES.md` for what works, what was tested and what is missing.

## Moving from Nova

1. In Nova: Settings → Backup & import → Back up. Save the `.novabackup` file.
2. In Mira: Settings → Backup and import → Restore or import, and pick the file.
3. Check the summary, untick anything you do not want, and tap Import.
4. Tap each widget once to reconnect it. Android does not let one launcher hand its widgets to another.

No backup file? Settings → Backup and import → **Import from another launcher** asks a launcher on the same device
for its layout. Many refuse, so a backup is the surer way.

Your previous Mira setup is saved before every import; **Undo last import** brings it back.
Nova settings with no equivalent are listed rather than silently dropped.

## Folders

Folders can hold folders, to any depth, on the home screen and in the app drawer. An app can be in any number of
folders, and so can a folder. A shared folder is one folder shown in several places: change it once and it changes
everywhere. A folder can never end up inside itself.

- Home screen: drop a folder on another folder, or long-press it → **Show in other folders**.
- App drawer: long-press → **Show inside folders**, or Settings → App drawer → Tabs and folders.
- Drag a drawer folder to the home screen to show it there too.

## Page before the first (Google Discover)

Settings → Home screen → **Show page from** lists installed apps that can fill the page left of the first one. Google's
app only works with launchers that are part of the system or are debug builds. The APKs built here are debug builds; a
release build would need a free feed app instead. The chosen app draws the page and uses its own internet access.

## Translations

The app is ready for Weblate: see `docs/TRANSLATING.md`. Only English exists so far.

## Building on GitHub

Every push and pull request is tested and built by `.github/workflows/build.yml`. To get the app, open the run on the
**Actions** tab and download `mira-launcher-apk` at the bottom of the page.

When every test passes, the APK is also published on the **Releases** page:

- Each push to `main` publishes a pre-release such as `v0.2.0-dev.25`, if a signing key is set up (below).
- A tag publishes a release, or a pre-release if it has a hyphen, such as `v0.3.0-beta.1`:

```bash
git tag v0.3.0-beta.1 && git push origin v0.3.0-beta.1
```

The file is named `mira-launcher-<version>-<processor>.apk`. `universal` runs on every phone.

**Updates with Obtainium.** On your phone, open this link:

**[Add to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium%3A%2F%2Fapp%2F%257B%2522id%2522%253A%2522app.miralauncher%2522%252C%2522url%2522%253A%2522https%253A%252F%252Fgithub.com%252FMira-Home%252FMiraLauncher%2522%252C%2522author%2522%253A%2522Mira-Home%2522%252C%2522name%2522%253A%2522Mira%2520Launcher%2522%252C%2522additionalSettings%2522%253A%2522%257B%255C%2522includePrereleases%255C%2522%253Atrue%252C%255C%2522apkFilterRegEx%255C%2522%253A%255C%2522-universal%255C%255C%255C%255C.apk%2524%255C%2522%257D%2522%257D)**

It turns on pre-releases and only takes files that end in `-universal.apk` (filter: `-universal\.apk$`). While the
repository is private, first create a fine-grained GitHub token for this repository only, with **Contents: Read-only**,
and enter it in Obtainium's settings under GitHub.

**Signing.** Android installs an update only if it is signed with the same key as the installed app. Without a key of your
own, GitHub signs each build with a new one, and you must uninstall the old version first, which deletes its settings
(make a Mira backup before that). To avoid it, create a key once and keep a copy somewhere safe:

```bash
keytool -genkeypair -keystore mira.jks -alias mira -keyalg RSA -keysize 4096 -validity 10000
```

Then add these under the repository's Settings → Secrets and variables → Actions:

| Secret | Value |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | the output of `base64 -w0 mira.jks` (on a Mac: `base64 -i mira.jks`) |
| `SIGNING_PASSWORD` | the password you chose |
| `SIGNING_KEY_ALIAS` | `mira` |

Do not commit the key file.

## Tests

GitHub runs all of these; nothing needs a phone.

| What | Where it runs |
|---|---|
| Unit tests: backups, damaged backups, layout, gestures, search, translations, permissions | Simulated Android 8 to 16, every version, on every push |
| Features an Android version cannot do are not offered, and are offered where they work (`SupportTest`) | Simulated and on emulators |
| The app driven like a user would: drawer, folders inside folders, dragging, pages, search, every settings page | Emulators |
| 4,000 random taps and swipes without a crash | Emulators |
| Pictures of the main screens, light and dark, to compare by eye | Emulators; attached to each run |
| Android's own checks (lint) | On every push |

The emulators run every version from Android 8 to 17, except 11, for `main` and tags. Other branches and pull requests use
Android 8, 13 and 17, because a private repository has a monthly limit on minutes. **Run workflow** on the Actions tab runs them all.

**Android 11 is not tested on an emulator for now.** That emulator stalls under the random taps, in Android's own Contacts app
as well as in Mira, so a failure there says little. Mira still supports Android 11, its unit tests still run as Android 11, and
the last full run on its emulator (`v0.3.0-dev.26`) passed. To bring it back, add `"30"` to the list in `build.yml`.

To run the emulator tests yourself, put the two APKs in `apk/` and `apk-tests/` and run `.github/device-tests.sh`. It
replaces Mira's layout on that device.

## Building on your computer

You need JDK 17 or newer and the Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. To test the importer against your own backup:

```bash
NOVA_BACKUP=/path/to/file.novabackup ./gradlew testDebugUnitTest
```

## Code map

| Folder in `app/src/main/kotlin/app/miralauncher` | What it does |
|---|---|
| `model/` | Settings, home items, drawer groups, storage |
| `backup/` | Reads Nova backups (`docs/NOVA_FORMAT.md`) and other launchers, reads and writes Mira backups |
| `apps/`, `icons/` | Installed apps, icon packs, shapes |
| `ui/` | Home screen, drawer, folders, search, widgets, gestures |
| `settings/` | Settings screens, import screen, pickers |
| `service/` | Optional accessibility actions and notification badges |
| `Strings.kt` | Shortcuts for reading translated text |

## Optional permissions

Each is off until you turn it on: accessibility (lock screen, recent apps, screenshot, power menu), notification
access (badges), contacts (search).

Notification access also shows notifications in the long-press menu and on Mira's own feed page, and what is playing on a
card. Hiding the clock needs `WRITE_SECURE_SETTINGS`, which can only be granted with a command from a computer.
