# Getting Mira onto Google Play

Mira is not on Google Play yet. This is what it takes, what is ready, and the answers to Google's forms. The rules were read in
December 2026 and change often, so follow the links again before sending anything in.

## Ready

- **The bundle.** Every run of `build.yml` attaches `google-play-bundles`: one with the wallpaper zoom and one without (kept for 90 days
  for a version tag, otherwise for 3). They are made from the same code, with the same key and version number, as that run's APK.
- **Android version.** Mira targets Android 16 (API 36), which [new apps and updates need](https://support.google.com/googleplay/android-developer/answer/11926878).
- **Privacy policy**, [required on the listing and in the app](https://support.google.com/googleplay/android-developer/answer/10144311):
  <https://miralauncher.app/privacy>, and under Settings, Help and about.
- **Consent in the app** before Android's own switch for accessibility and for notification access. Google wants to see it, in the
  app and not only in the policy.
- **The listing** is in `fastlane/metadata/android/en-GB`: name, short and full description, icon and
  [feature graphic](https://support.google.com/googleplay/android-developer/answer/9866151).

## Still to do

1. **An account.** A personal one that is new has to
   [run a closed test with at least 12 people for 14 days without a break](https://support.google.com/googleplay/android-developer/answer/14151465)
   before the app can go public. Find them early.
2. **The signing key.** When you set up Play App Signing, choose to upload the key that signs the releases on GitHub, not to have Google make
   one. Otherwise nobody can update from the one to the other. This cannot be changed afterwards.
3. **Screenshots**: two to eight of a phone, each side 320 to 3,840 pixels, the long side at most 2.3 times the short one. Use apps, icons
   and a wallpaper that may be shown: no logos of others.
4. **A way to reach you.** The listing shows an email address to everyone.
5. **A video** of the accessibility service at work: turning it on, with Mira's own question first, and then a gesture that locks the
   screen.
6. **The forms**, with the answers below.

## With or without the wallpaper zoom

Zooming the wallpaper uses a call that Android does not offer to apps, through a library (AndroidHiddenApiBypass). Google's policies do not
forbid this as such; the [pre-launch report may warn about it](https://developer.android.com/guide/app-compatibility/restrictions-non-sdk-interfaces).
Send in the full bundle first. If Google objects, the one without is ready: it lacks the library as well as the setting.

## Answers to the forms

### Data safety

[Google's explanation](https://support.google.com/googleplay/android-developer/answer/10787469). "Collected" means that it leaves the phone,
whoever receives it.

| Question | Answer |
|---|---|
| Does the app collect or share any of the listed data? | Yes, only with features the user turns on |
| Approximate location | The place that the user types for the weather and the map, sent to Open-Meteo and OpenStreetMap. Optional, for app functionality. Not where the phone is |
| In-app search history, or other user-made content | What is typed into the search, sent to the search engine for suggestions. Optional, for app functionality |
| Is it encrypted on the way? | Yes, all of it |
| Can users ask for deletion? | The project holds nothing. Say so, and point to the privacy policy |
| Installed apps, contacts, calendar, notifications, places saved in Breezy Weather | Not collected: they never leave the phone |

### Permissions

| Permission | Reason |
|---|---|
| `QUERY_ALL_PACKAGES` | A launcher has to show and search all apps. [Permitted for that purpose](https://support.google.com/googleplay/android-developer/answer/10158779), but it has to be declared |
| Accessibility service | Not an accessibility tool, so do not mark it as one. It locks the screen, opens recent apps, notifications, quick settings and the power menu, and takes screenshots, each only when the user asks. It cannot read the screen (`canRetrieveWindowContent` is off). With "Let glass see your wallpaper", which is off at first, it takes a picture of the home screen while only the wallpaper is there (`canTakeScreenshot`), and keeps it on the phone. [Needs a declaration, consent in the app and a video](https://support.google.com/googleplay/android-developer/answer/10964491) |
| `org.breezyweather.READ_PROVIDER` | Belongs to the app Breezy Weather, for whoever wants the weather from there. Without that app it means nothing |
| `READ_CONTACTS` | Search finds contacts. See "Android 17" below |
| `READ_CALENDAR`, `CALL_PHONE` | Search finds events; a shortcut can call someone |

### The rest

No ads. No account, so nothing to log in to for the reviewer. Not aimed at children. Everything works without the internet, apart from what
the README lists. Category: Personalisation.

## Android 17

Once Mira targets API 37, Google [restricts reading all contacts](https://support.google.com/googleplay/android-developer/answer/16935362).
Search needs them all, so either that is declared and accepted, or searching for contacts has to go from the Play version. Stay on 36
until Google asks for more, and decide then.
