# Quoin Launcher

A free, open-source Android home screen for people leaving Nova Launcher. It aims to match Nova's features,
including the paid Prime ones, and it reads Nova's backup files.

- Licence: GPL-3.0-or-later (see `LICENSE`)
- Android 8.0 (API 26) or newer
- No internet permission, ads, accounts or tracking
- "Quoin" is a working name. The project is not affiliated with Nova Launcher, and none of its code, icons or
  artwork come from Nova. The backup format was worked out from backup files and public notes.

**Status: 0.1.0, an early version.** See `docs/FEATURES.md` for what works, what was tested and what is missing.

## Moving from Nova

1. In Nova: Settings → Backup & import → Back up. Save the `.novabackup` file.
2. In Quoin: Settings → Backup and import → Restore or import, and pick the file.
3. Check the summary, untick anything you do not want, and tap Import.
4. Tap each widget once to reconnect it. Android does not let one launcher hand its widgets to another.

Your previous Quoin setup is saved before every import; **Undo last import** brings it back.
Nova settings with no equivalent are listed rather than silently dropped.

## Folders

Folders can hold folders, to any depth, on the home screen and in the app drawer. An app can be in any number of
folders, and so can a folder. A shared folder is one folder shown in several places: change it once and it changes
everywhere. A folder can never end up inside itself.

- Home screen: drop a folder on another folder, or long-press it → **Show in other folders**.
- App drawer: long-press → **Show inside folders**, or Settings → App drawer → Tabs and folders.
- Drag a drawer folder to the home screen to show it there too.

## Building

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
| `backup/` | Reads Nova backups (`docs/NOVA_FORMAT.md`), reads and writes Quoin backups |
| `apps/`, `icons/` | Installed apps, icon packs, shapes |
| `ui/` | Home screen, drawer, folders, search, widgets, gestures |
| `settings/` | Settings screens, import screen, pickers |
| `service/` | Optional accessibility actions and notification badges |

## Optional permissions

Each is off until you turn it on: accessibility (lock screen, recent apps, screenshot, power menu), notification
access (badges), contacts (search).
