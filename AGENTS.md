# Guide for coding agents

Mira is a free launcher for Android 8 and newer. It is a remake of Nova Launcher: it does what Nova does, free or paid, and imports whatever
Nova exports. This page has the rules that the code does not tell you. For the rest, see:

- [Working on Mira](docs/DEVELOPING.md): building, tests, releases, and a map of the code
- [Features](docs/FEATURES.md) and [Nova compared with Mira](docs/NOVA_COMPARISON.md): what there is, and what is known to be missing
- [Nova's file format](docs/NOVA_FORMAT.md), [the theme format](docs/THEME_FORMAT.md), [translating](docs/TRANSLATING.md) and
  [what differs between Android versions](docs/ANDROID_VERSIONS.md)

## Ask the owner first

- **Anything that lands on `main` can be published to users.** Do not push to `main`, push a tag or merge a pull request unless you were told to.
- `[release]` or `[release 0.6.0]` in a commit message publishes too, also in the title of a pull request that is squashed. A published release
  cannot be changed or taken back.
- Changes to `.github/workflows/`, to signing, or to what a user has saved (settings, layouts, backups).
- A new permission, a new library, or a new reason to go online.

## Working beside others

- Start from the newest `main`, and use a branch for each task, such as `your-name/folder-outline`. Leave other people's branches alone. Those
  that start with `claude/` belong to another agent.
- Before you begin, look through the open pull requests and the newest branches for someone who is on the same thing already.
- Give each agent on the same computer its own copy, with `git worktree add`. Two builds in one folder break each other.
- Four files are changed by almost everything: `SettingsScreen.kt`, `LauncherActivity.kt`, `values/strings.xml` and `CHANGELOG.md`. Keep your
  changes there small, do not reformat or reorder them, and rebase often.
- Finish with a pull request that says what changes for the user and how you checked it.

## Building and testing

```bash
./gradlew assembleDebug
```

A few tests on one version of Android take a minute or two:

```bash
./gradlew testDebugUnitTest -Pandroid=36 --tests 'app.miralauncher.NoticesTest'
```

Before you push, run everything on the oldest and the newest simulated version, and Android's own checks:

```bash
./gradlew testDebugUnitTest lintDebug -Pandroid=26,36
```

GitHub then runs all the simulated versions, and emulators too. The tests alone can take 4 GB of memory, so do not start two runs at once.

- **A failing test is a fault in Mira until proven otherwise**, however fast or unlikely the input was. Fix the cause. Do not add a pause, a
  second try or an exception, and do not change a test only because it is in the way.
- Every fix comes with a test that fails without it. Try that: take the fix out, see the test fail, and put it back.
- Do not blame Android, the emulator or another app without proof, such as Android's source.
- In unit tests, `TestPhone` stands for the phone. Install its apps before you open the launcher: `TestPhone.install("t.a" to "A")`, then
  `TestPhone.launcher { … }`. Both need `-Pandroid=36`, and tests that use them are skipped on older versions.
- GitHub runs several Android versions in one process, so what a test leaves behind reaches the next one. Close every screen you open, and put
  back what is `static`.
- **Test what is seen on the way, not only how it ends.** `Watch.changes(launcher, "A1") { … }` does something and looks at every frame after it: whatever is
  not named must stay the same view, in the same place and just as visible. Use it for anything that changes the home screen, the drawer or a folder, and add new
  kinds of changes to the list in `WatchTest`.
- `LauncherActivity.rebuild()` finds out by itself what is different, and only touches that. Never throw views away to get them up to date. If the look of
  something depends on something new, that belongs into `sight()` (for one icon) or `groundNow()` (for everything).
- What can be seen has to be looked at. Take a picture (`picture("name")` in a unit test, or an emulator) in light and dark, in landscape, with
  large text and from right to left.
- Before each release, `leaks.py` on the branch `claude/mira-walkthrough-2` looks for memory that is not given back. `MemoryTest` runs with all other tests: it drags every slider
  in the settings, opens and closes each part of Mira again and again, and fails if work piles up or something stays. Add new parts to its list. It cannot see
  what Android or the graphics chip keeps for Mira, which is what `leaks.py` is for.
  A push to that branch runs the parts that its `walk.yml` lists.

## What Mira should be like

- **It works by itself.** No "clear cache" or "refresh" buttons. If someone has to step in, the fault is still there.
- **It is private.** Mira goes online only for features that need it, only after the user has turned one on, and says beforehand who is asked
  for what. It never asks where the phone is. The README lists every server and every permission with its reason, and `PrivacyTest` checks that.
- **It offers only what works.** If an Android version cannot do something, the option is hidden there, not greyed out. If only old versions can,
  it is still built, for them. Those limits are in `Support.kt`.
- **It shows instead of explaining.** Shapes, styles and animations are chosen from pictures of them. Previews move at the same time, and stay the
  same size whatever is chosen.
- **Everything fits.** Test temperatures with `-888°`: whatever has room for that has room for all of them. A window that scrolls has to look
  like it does.
- Portrait and landscape have settings of their own where that makes sense, as the grid of the home screen does.

### A new setting

1. Add it to `model/Prefs.kt`. The key and the default are only there.
2. Add it to its page in `settings/SettingsScreen.kt`, next to what it belongs to.
3. If Nova has it, import it: `backup/NovaMapper.kt`, `backup/NovaJson.kt` and `docs/NOVA_FORMAT.md`.
4. If it is part of the look, themes should be able to carry it: `backup/Theme.kt` and `docs/THEME_FORMAT.md`.
5. Add its texts in every language, and a line in the changelog.

## Words

- Every visible text is in `values/strings.xml`, in American English. If it is written differently in British English, that is in
  `values-en-rGB`, which has nothing else. A test tells you when one is missing.
- Mira is complete in all of its languages, so a new or changed text is translated into each of them in the same commit. Keep the placeholders, and
  put it in the same place in each file. No test notices a missing one, as people may start a new language bit by bit. This lists them:

```bash
cd app/src/main/res; for f in values-*/strings.xml; do case $f in values-en-*) continue;; esac; grep -v 'translatable="false"' values/strings.xml | grep -oE '<(string|plurals) name="[^"]+"' | grep -vFf <(grep -oE '<(string|plurals) name="[^"]+"' $f) | sed "s#^#$f: #"; done
```

- The changelog is for the people who use Mira, in American English: plain, short and full sentences that say what changes for them. New lines go
  under "Unreleased".
- Mira is "it", never "she" or "he".

## Not in this repository

- Anything taken from Nova, Lawnchair or any other launcher or app: code, icons, pictures or texts. Do not decompile Nova, and do not get around its
  license check. Mira only copies what can be seen from outside. Code under a license that fits the GPLv3 needs the owner's yes and a mention.
- Other apps' icons, and pictures that show them.
- Anything of a real person: backups, layouts, screenshots, names, places, or which apps they have. Make up what tests and examples need.
- Keys and passwords.
- In commits and pull requests: links to your conversation, or anything private that was said there.

## Commits

One change each. The first line says what is different for the user, such as "Folders keep their place when the phone is turned". Below that comes why, if it
is not obvious. Add `[skip ci]` if GitHub does not have to test it yet, but not on the last commit of a pull request.
