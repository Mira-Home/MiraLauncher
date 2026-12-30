# Working on Mira

The rules that are not in the code are in [the guide for coding agents](../AGENTS.md). They are just as useful to people.

## Building on your computer

You need JDK 17 or newer and the Android SDK (platform 37).
Gradle has to know where the SDK is. Android Studio sets that up when you open the project. Without it, set `ANDROID_HOME`, or
put `sdk.dir=/path/to/Android/Sdk` in a file named `local.properties`, which git ignores.

```bash
./gradlew testDebugUnitTest assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. To test the importer against your own backup:

```bash
NOVA_BACKUP=/path/to/file.novabackup ./gradlew testDebugUnitTest
```

## Tests

GitHub runs all of these; nothing needs a phone.

| What | Where it runs |
|---|---|
| Unit tests: backups, damaged backups, layout, gestures, search, translations, permissions | Simulated Android 8 to 16, every version, on every push |
| Features an Android version cannot do are not offered, and are offered where they work (`SupportTest`) | Simulated and on emulators |
| The app driven like a user would: drawer, folders inside folders, dragging, pages, search, every settings page | Emulators |
| The weather from the newest Breezy Weather, fetched from F-Droid. **If this fails without a change of ours, they have changed how they share it** (`RealBreezyTest`) | Emulators |
| 4,000 random taps and swipes without a crash or a freeze | Emulators; without trackball movements on Android 11, whose first versions lose some of them (see `device-tests.sh`) |
| Pictures of the main screens, light and dark, to compare by eye | Emulators; attached to each run |
| Android's own checks (lint) | On every push |

The emulators run every version from Android 8 to 17, for `main` and tags. Other branches and pull requests use
Android 8, 13 and 17, to be done sooner. **Run workflow** on the Actions tab runs them all.

A commit meant to be published has `[release]` in its message. Its branch then runs every version straight away, and once that
commit is on `main` (fast-forwarded, not squashed), the APK that was tested is published as it is, without a second round.

**A failure is a fault in Mira until proven otherwise**, however fast or unlikely the input was that led to it. Find the cause and fix
it in Mira. Do not add a pause, a second try or an exception to a test to get past it. Where Android itself is at fault, its source
is what shows it, and Mira should get past the fault without losing the feature (see `LongScreenshots.kt`).

To run the emulator tests yourself, put the two APKs in `apk/` and `apk-tests/` and run `.github/device-tests.sh`. It
replaces Mira's layout on that device.

## Builds and releases on GitHub

Every push and pull request is tested and built by `.github/workflows/build.yml`. To get the app, open the run on the
**Actions** tab and download `mira-launcher-apk` at the bottom of the page.

When every test passes, the APK is also published on the **Releases** page:

- Each push to `main` publishes a pre-release such as `v0.2.0-dev.25`, if a signing key is set up (below).
- What a release says about itself comes from [CHANGELOG.md](../CHANGELOG.md). Add a line there for whatever a user would notice.
- A commit on `main` with `[release 0.6.0]` in its message publishes a release, or with `[release 0.6.0-rc.1]` a pre-release of that name. The
  number has to be the one in `app/build.gradle.kts`. A tag such as `v0.6.0-rc.1` does the same.
- Do not make a release by hand on the **Releases** page. Published releases are locked, so it would stay without its APK, and its name would
  be used up. On the website, edit a file on `main` and put `[release 0.6.0]` in the commit message instead.
- None of this works on a commit that has `[skip ci]` in its message, as GitHub then starts nothing at all.

A build that GitHub does not publish, such as one of your own, is named after the last published one and the number of commits since:
`0.4.0-dev.152+13`. Settings, **Help and about** shows the name, so a screenshot tells which build it is from.

Each run also makes the bundles that Google Play takes, with and without the wallpaper zoom (`-Pzoom=false`). Mira is not there yet:
see [Getting Mira onto Google Play](PLAY_STORE.md).

The file is named `mira-launcher-<version>-<processor>.apk`. `universal` runs on every phone.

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

## Code map

| Folder in `app/src/main/kotlin/app/miralauncher` | What it does |
|---|---|
| `model/` | Settings, home items, drawer groups, storage |
| `backup/` | Reads Nova backups (`docs/NOVA_FORMAT.md`) and other launchers, reads and writes Mira backups |
| `apps/`, `icons/` | Installed apps, icon packs, shapes |
| `ui/` | Home screen, drawer, folders, search, widgets, gestures |
| `settings/` | Settings screens, import screen, pickers |
| `service/` | Optional accessibility actions and notification badges |
| `online/` | Everything that goes on the internet: the weather, maps, places by name, search suggestions, icons of websites |
| `weather/` | The weather from another app: from its widget, or from Breezy Weather |
| `src/zoom/`, `src/nozoom/` | Zooming the wallpaper, and what takes its place in a build without it |
| `Report.kt` | What "Report a problem" says about Mira and the phone |
| `Strings.kt` | Shortcuts for reading translated text |
