# Working on Mira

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
| 4,000 random taps and swipes without a crash | Emulators |
| Pictures of the main screens, light and dark, to compare by eye | Emulators; attached to each run |
| Android's own checks (lint) | On every push |

The emulators run every version from Android 8 to 17, except 11, for `main` and tags. Other branches and pull requests use
Android 8, 13 and 17, to be done sooner. **Run workflow** on the Actions tab runs them all.

**Android 11 is not tested on an emulator for now.** That emulator stalls under the random taps, in Android's own Contacts app
as well as in Mira, so a failure there says little. Mira still supports Android 11, its unit tests still run as Android 11, and
the last full run on its emulator (`v0.3.0-dev.26`) passed. To bring it back, add `"30"` to the list in `build.yml`.

To run the emulator tests yourself, put the two APKs in `apk/` and `apk-tests/` and run `.github/device-tests.sh`. It
replaces Mira's layout on that device.

## Builds and releases on GitHub

Every push and pull request is tested and built by `.github/workflows/build.yml`. To get the app, open the run on the
**Actions** tab and download `mira-launcher-apk` at the bottom of the page.

When every test passes, the APK is also published on the **Releases** page:

- Each push to `main` publishes a pre-release such as `v0.2.0-dev.25`, if a signing key is set up (below).
- What a release says about itself comes from [CHANGELOG.md](../CHANGELOG.md). Add a line there for whatever a user would notice.
- A tag publishes a release, or a pre-release if it has a hyphen, such as `v0.3.0-beta.1`:

```bash
git tag v0.3.0-beta.1 && git push origin v0.3.0-beta.1
```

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
| `Strings.kt` | Shortcuts for reading translated text |
