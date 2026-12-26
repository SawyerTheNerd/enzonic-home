# Enzonic Home

A home screen app for Android phones. It puts your apps, widgets, calendar, weather, news, notifications and search in one place, and you
choose how it looks: a simple list with an alphabet bar, or a grid with a dock and pages.

## Install

1. On your phone, open the [latest release](../../releases/latest) and download the `.apk` file.
2. Open the file. Android asks whether your browser may install apps. Allow it, then tap Install.
3. Open Home and follow the short setup. Press the Home button to use it.

You need Android 10 or newer.

If Android says a setting is restricted when you allow notifications or screen control, open App info for Home, tap the menu in the top
corner and choose "Allow restricted settings". Android does this for every app installed from a file.

To go back to your old home screen, open Android settings, search for "Home app" and pick the other one.

## Good to know

- This is an early version. Expect some rough edges.
- Every permission is optional. Home works without them and shows less.
- Weather comes from MET Norway. Home sends them a rounded location and nothing else about you.
- News comes from the feeds you add yourself.
- You can keep your layout in an Enzonic account and use it on another phone. It is off until you sign in and turn it on in Home's settings.
  This is new, so save a backup file too.

## Check the file

Each release lists the SHA-256 of the file.

## Build it yourself

The code here starts at version 0.3.2. Older versions were published as an `.apk` only.

You need JDK 21 and the Android SDK with platform 37. Android Studio brings both. Open this folder in Android Studio, or set `ANDROID_HOME`
to your SDK and run:

```
./gradlew assembleDebug
./gradlew testDebugUnitTest lintDebug
```

The app is then in `app/build/outputs/apk/debug`. It is signed with your own key, so Android won't install it over the published app.
Uninstall that one first, or change `applicationId` in `app/build.gradle.kts`. Uninstalling removes your layout, so save a backup file first.

If you share a changed version, please give it its own:

- `applicationId`, in `app/build.gradle.kts`
- account server, in `AccountApi.kt`. The one in the code is Enzonic's
- `User-Agent`, in `Http.kt`. MET Norway uses it to tell apps apart

## Licence

Copyright (C) 2026 Enzonic

Enzonic Home is free software under the GNU General Public License, version 3 only (`GPL-3.0-only`). You may use, study, change and share it.
If you share it, changed or not, share the source under the same licence. It comes with no warranty. The full text is in [LICENSE](LICENSE).

The licence covers the code. It gives no rights to the Enzonic name or logo, so please use your own for a changed version.

Home also uses:

- The Onest typeface, under the [SIL Open Font License 1.1](licenses/Onest-OFL.txt)
- AndroidX, Kotlin and OkHttp, under the Apache License 2.0
- The Public Suffix List, which comes with OkHttp, under the Mozilla Public License 2.0
