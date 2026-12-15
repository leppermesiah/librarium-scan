# Librarium Scan

Android app (Kotlin, Jetpack Compose, Material 3) for scanning book barcodes and adding them to a self-hosted [Librarium](https://librarium.press). No backend of its own: the app talks only to your Librarium server (reach it over Tailscale).

## Status
- **Stage 1 (this release):** settings (server + token, token stored encrypted), barcode scan (CameraX + ML Kit) or manual ISBN, details screen, add to library (duplicate check → lookup → create → cover).
- Core logic for the "To buy" list (`/me/wishlist`, auto-removed on add) is in `core/`; UI comes in stage 2.
- Next: offline queue + series/arc suggestions, design polish.

## Install (debug APK)
1. GitHub → Actions → latest **Build** run → artifact `librarium-scan-debug` → unzip → `app-debug.apk`.
2. Copy to the phone, allow "install unknown apps", open the APK.
3. In the app: Settings → server URL, API token (Librarium → profile → API tokens), *Test connection*, pick the library, *Save*.

## Build locally
JDK 17 + Android SDK 35: `./gradlew :core:test :app:assembleDebug`.

`core/` is plain Kotlin/JVM (API client, ISBN logic, tests with a mock server); `app/` is the UI.
`app/debug.keystore` is the standard public debug key, kept so updates install over older builds.
