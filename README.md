# InstallScope Android

InstallScope is an open-source Kotlin Android installer for APK, XAPK, APKS, and APKM packages. It uses Android PackageInstaller and displays the status code and system message when an install fails.

## Source

Download [InstallScope-source.zip](InstallScope-source.zip) and extract it to get the Android Studio project. The source archive includes the Kotlin app, Gradle configuration, MIT license, and a GitHub Actions release workflow.

## Storage and permissions

The app uses Android’s Storage Access Framework to read only the file you choose. It does not request broad storage access. The only install permission is `REQUEST_INSTALL_PACKAGES`, which Android requires and the user grants in system settings.

## Supported package files

APK files and ZIP-based XAPK, APKS, and APKM archives containing APKs. Android remains responsible for signature checks, compatibility, user consent, device policy, and Play Protect. XAPK OBB files are not installed. Archives containing multiple device variants may fail because all included APKs are staged.

## Build

Requires JDK 17, Gradle 8.13, and Android SDK Platform 36. Run `gradle assembleDebug`.

Developer: Kevin Hakizimana · License: MIT
