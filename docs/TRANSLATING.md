# Translating Mira

All text is in `app/src/main/res/values/strings.xml`, in English. Each translation is a file of the same name in
`app/src/main/res/values-<language>/`. Anything not translated yet appears in English, so a partial translation is
already useful.

## Languages

Mira comes in English, Arabic, Brazilian Portuguese, Chinese (simplified and traditional), Croatian, Dutch, Esperanto, French, German,
Hindi, Indonesian, Italian, Japanese, Korean, Polish, Russian, Spanish, Turkish, Ukrainian and Vietnamese.

**These translations need native speakers.** They were written by an AI and compared with the words Android itself uses in each language, run through
spelling dictionaries where there are any (not for Chinese and Japanese, and the Korean one was of no use), and translated
back into English to find mistakes. No native speaker has read them yet. Croatian and Esperanto are the least certain, and for
Esperanto there is no Android to compare with. If something sounds odd, please
[say so](https://github.com/Mira-Home/MiraLauncher/issues) or change it: one corrected line is a welcome pull request.

Countries without texts of their own get the nearest ones: Mexico the Spanish, Canada the French, Portugal the Brazilian, Hong Kong
the traditional Chinese, Singapore the simplified, and everyone who uses English outside the United States the British. On Android 13
and newer, Mira's language can also be chosen by itself, which is how to get Esperanto on phones that do not offer it.

`values-en-rUS` has the few texts that Americans spell or word differently,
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
- To see layout problems without knowing another language, use a build you made yourself and choose **English (XA)**, which makes text
  longer, or **Arabic (XB)**, which runs right to left, as the device or app language. Text that looks normal in XA was not
  put in `strings.xml`.

`TranslationTest` fails the build when a translation has a missing or wrong placeholder, since that would crash the app, when a
plural form is missing, and when a text that sends someone to a setting does not use that setting's name. `FitTest` fails it when a
title or button is cut off or becomes too small to read. Untranslated text does not fail either.
`RightToLeftTest` opens every screen in both directions and fails when one is not the exact mirror image of the other, so use
start and end in the code, never left and right.
