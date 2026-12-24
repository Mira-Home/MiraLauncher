# Translating Mira

All text is in `app/src/main/res/values/strings.xml`, in English. Each translation is a file of the same name in
`app/src/main/res/values-<language>/`. Anything not translated yet appears in English, so a partial translation is
already useful.

Only English is included so far, in British spelling. `values-en-rUS` has the few texts that Americans spell or word differently,
`values-en-rGB` repeats the British ones, as Android would show British phones the American texts without it. A test tells you when
one is missing. To start a language, copy the English file into a new folder, translate the texts, and open a
pull request. The app and Android's own per-app language setting (Android 13 and newer) then offer it by themselves.

## For translators

- **Placeholders** such as `%1$s` and `%2$d` are replaced with names and numbers. Keep each one; you may change their order.
- **Comments** in the English file are explanations. They say where a text is used when that is unclear.
- **Plurals** have as many forms as your language needs. The form for one may leave the number out.
- Use the words Android itself uses in your language for things like "widget", "wallpaper" and "app info".

## For developers

- Put every visible text in `strings.xml`, and read it with `str(R.string.…)`, or `count(R.plurals.…, n)` for amounts.
- Never build a sentence from pieces. Use one text with numbered placeholders.
- Add a comment above a text whose meaning is unclear on its own.
- Do not rename a text's key without need: its translations would be lost.
- To see layout problems without knowing another language, use a debug build and choose **English (XA)**, which makes text
  longer, or **Arabic (XB)**, which runs right to left, as the device or app language. Text that looks normal in XA was not
  put in `strings.xml`.

`TranslationTest` fails the build when a translation has a missing or wrong placeholder, since that would crash the app.
Untranslated text does not fail it.
