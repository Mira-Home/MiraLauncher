# Quoin Launcher

A free, open-source Android home screen for people leaving Nova Launcher. It aims to match Nova's features,
including the paid Prime ones, and it reads Nova's backup files.

- Licence: GPL-3.0-or-later (see `LICENSE`)
- Android 8.0 (API 26) or newer
- No internet permission, ads, accounts or tracking
- "Quoin" is a working name. The project is not affiliated with Nova Launcher, and none of its code, icons or
  artwork come from Nova. The backup format was worked out from backup files and public notes.

**Status: 0.2.0, an early version.** See `docs/FEATURES.md` for what works, what was tested and what is missing.

## Moving from Nova

1. In Nova: Settings → Backup & import → Back up. Save the `.novabackup` file.
2. In Quoin: Settings → Backup and import → Restore or import, and pick the file.
3. Check the summary, untick anything you do not want, and tap Import.
4. Tap each widget once to reconnect it. Android does not let one launcher hand its widgets to another.

No backup file? Settings → Backup and import → **Import from another launcher** asks a launcher on the same device
for its layout. Many refuse, so a backup is the surer way.

Your previous Quoin setup is saved before every import; **Undo last import** brings it back.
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
**Actions** tab and download `quoin-launcher-apk` at the bottom of the page.

Pushing a tag that starts with `v` also makes a release with the APK attached:

```bash
git tag v0.2.0 && git push origin v0.2.0
```

**Signing.** Android installs an update only if it is signed with the same key as the installed app. Without a key of your
own, GitHub signs each build with a new one, and you must uninstall the old version first, which deletes its settings
(make a Quoin backup before that). To avoid it, create a key once and keep a copy somewhere safe:

```bash
keytool -genkeypair -keystore quoin.jks -alias quoin -keyalg RSA -keysize 4096 -validity 10000
```

Then add these under the repository's Settings → Secrets and variables → Actions:

| Secret | Value |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | the output of `base64 -w0 quoin.jks` (on a Mac: `base64 -i quoin.jks`) |
| `SIGNING_PASSWORD` | the password you chose |
| `SIGNING_KEY_ALIAS` | `quoin` |

Do not commit the key file.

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

| Folder in `app/src/main/kotlin/org/quoinlauncher` | What it does |
|---|---|
| `model/` | Settings, home items, drawer groups, storage |
| `backup/` | Reads Nova backups (`docs/NOVA_FORMAT.md`) and other launchers, reads and writes Quoin backups |
| `apps/`, `icons/` | Installed apps, icon packs, shapes |
| `ui/` | Home screen, drawer, folders, search, widgets, gestures |
| `settings/` | Settings screens, import screen, pickers |
| `service/` | Optional accessibility actions and notification badges |
| `Strings.kt` | Shortcuts for reading translated text |

## Optional permissions

Each is off until you turn it on: accessibility (lock screen, recent apps, screenshot, power menu), notification
access (badges), contacts (search).
