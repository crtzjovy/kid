# Vyrel for Android

Kotlin / Jetpack Compose port of the Vyrel iPhone music player. GitHub builds an installable `.apk` for you.

1. Create a new GitHub repository and upload everything in this folder (keep the `.github` folder).
2. Open the **Actions** tab. The build starts by itself (or press "Run workflow").
3. When it is green, open the run and download the **Vyrel-apk** artifact (unzip it to get `app-release.apk`). If it is red, download **build-log**.
4. Copy the APK to the phone and open it (allow "Install unknown apps" when asked).

The first account you create becomes the admin and can add songs.
Songs you copy into `Android/data/com.vyrel.app/files/Vyrel Library` are found with + > Scan Vyrel Library folder.
