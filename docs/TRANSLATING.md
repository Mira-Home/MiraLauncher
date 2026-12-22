# Translating Quoin

All text is in `app/src/main/res/values/strings.xml`, in English. Each translation is a file of the same name in
`app/src/main/res/values-<language>/`. Anything not translated yet appears in English, so a partial translation is
already useful.

Only English is included so far.

## Setting up Weblate

Add the repository as a component on [Hosted Weblate](https://hosted.weblate.org) (free for open-source projects,
which must be public) or on your own Weblate server, with these settings:

| Weblate setting | Value |
|---|---|
| File format | Android String Resource |
| File mask | `app/src/main/res/values-*/strings.xml` |
| Monolingual base language file | `app/src/main/res/values/strings.xml` |
| Edit base file | Off, so that English text changes only through the code |
| Template for new translations | leave empty |
| Source language | English |
| Language code style | Android style |
| Translation licence | GPL-3.0-or-later |

To let Weblate deliver translations, give it push access, or choose "GitHub pull request" as the version control
system. The build then checks every pull request.

Nothing else needs changing when a language is added: the app and Android's own per-app language setting (Android 13
and newer) pick it up from the folder.

## For translators

- **Placeholders** such as `%1$s` and `%2$d` are replaced with names and numbers. Keep each one; you may change their order.
- **Comments** in the source file appear in Weblate as explanations. They say where a text is used when that is unclear.
- **Plurals** have as many forms as your language needs. The form for one may leave the number out.
- Use the words Android itself uses in your language for things like "widget", "wallpaper" and "app info".

## For developers

- Put every visible text in `strings.xml`, and read it with `str(R.string.…)`, or `count(R.plurals.…, n)` for amounts.
- Never build a sentence from pieces. Use one text with numbered placeholders.
- Add a comment above a text whose meaning is unclear on its own.
- Do not rename a text's key without need: Weblate treats it as a new text.
- To see layout problems without knowing another language, use a debug build and choose **English (XA)**, which makes text
  longer, or **Arabic (XB)**, which runs right to left, as the device or app language. Text that looks normal in XA was not
  put in `strings.xml`.

`TranslationTest` fails the build when a translation has a missing or wrong placeholder, since that would crash the app.
Untranslated text does not fail it.
