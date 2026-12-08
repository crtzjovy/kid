# Vyrel for Android

Android (Kotlin + Jetpack Compose) port of the Vyrel iPhone music player. Same features, same look.

## Build the APK (no Android Studio needed)
1. Push this folder to a GitHub repository (branch `main`).
2. Open the **Actions** tab, run **Build Vyrel (APK)** (it also runs on every push).
3. Download the `Vyrel-apk` artifact, unzip, copy `app-release.apk` to the phone and install it
   (allow "Install unknown apps" for your browser / file manager).
   If the build fails, download the `build-log` artifact and read the first `e:` line.

Or locally: open the folder in Android Studio and press Run (JDK 17, Android SDK 35).

## What maps to what
| iPhone | Android |
|---|---|
| AVPlayer + lock-screen controls | Media3 ExoPlayer + MediaSessionService (notification / lock screen) |
| Import from Files / Music app | Document picker / "Import music on this phone" (MediaStore) |
| NWListener share server + QR | NanoHTTPD server on port 8080 + ZXing QR |
| AVAudioRecorder (Listen) | AudioRecord -> WAV -> AudD |
| data.json in App Support | data.json in app files folder |
| "Vyrel Library" folder | `Android/data/com.vyrel.app/files/Vyrel Library` |

Accounts, library and playlists are stored per phone; data from the iPhone app is not migrated.
The release APK is signed with the debug key so it installs directly; use your own keystore for Play Store.
