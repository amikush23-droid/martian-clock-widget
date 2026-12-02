# Martian Clock Widget (Android)

Widget-only Android project (hidden from the app launcher/drawer, stored internally as an AppWidget package) with a **transparent background**, **Home Screen + Lock Screen** support, **no sound effects**, and **exact Mars Prime Meridian (Airy-0 / MTC) & NASA Mars24 solar-position synchronization**.

## Build an Installable `.apk`
1. **In Android Studio (PC/Mac):** Open the unzipped `MartianClockWidget` folder → **Build → Build Bundle(s) / APK(s) → Build APK(s)** → copy `app/build/outputs/apk/debug/app-debug.apk` to your phone and install.
2. **Without a PC (GitHub Actions Cloud Build):** Upload this folder to a GitHub repository, open the **Actions** tab → **Build Martian Clock Widget APK** → **Run workflow**, and download `MartianClockWidget-debug-apk` directly on your phone.
