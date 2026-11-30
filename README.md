# BandBadge (clean rebuild)

Shows your cell network in the status bar as a small text badge (5G UC, 5G UW, 5G+, LTE, or the raw band like n41 / B2).

## What's in it
- Status bar badge styles: Classic, Band, Stacked
- Carrier label (TMO / VZW / ATT) inside the icon or as its own icon
- "AOD: 5G / LTE only" mode for the always-on display
- Live tab with carrier, band, channel, signal, SINR
- Accent color palettes

## Privacy
- No INTERNET permission, so it cannot send anything off the phone
- No Google Play licensing check, no analytics, no ads, no libraries at all (not even AndroidX)
- Permissions: Phone state + Location (Android only gives out band info with these), Notifications, Foreground service

## Build the APK

**A) GitHub (works from a browser, no PC software)**
1. Make a free GitHub repo and upload this whole folder (keep the `.github` folder).
2. Open the Actions tab -> "Build APK" -> Run workflow.
3. When it finishes, download the `BandBadge-APK` artifact, unzip it, install `app-debug.apk`.

**B) Android Studio**
1. Open this folder in Android Studio and let it sync.
2. Build -> Build APK(s). The file is at `app/build/outputs/apk/debug/app-debug.apk`.

## Install on the Pixel
Open the APK from Files/Downloads. If asked, allow "Install unknown apps" for that app. Then open BandBadge, tap Start badge, and allow the permissions.
