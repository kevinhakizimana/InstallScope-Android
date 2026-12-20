# InstallScope Android

InstallScope is an open-source Kotlin Android installer for APK, XAPK, APKS, and APKM packages. It uses Android PackageInstaller and displays status codes and system messages returned by Android.

## Source

Download the [corrected rc.3 source archive](InstallScope-source-v0.1.0-rc3.zip) and extract it to open the project in Android Studio. The [MIT license](InstallScope-source-v0.1.0-rc3.zip) is included.

## Storage and permissions

The app uses Android’s Storage Access Framework to read only the file you select. It does not request broad storage access. `REQUEST_INSTALL_PACKAGES` is required for installation requests and is granted by the user in Android system settings. A temporary copy is stored in private cache and deleted after APK staging.

## Supported package files

APK files and ZIP-based XAPK, APKS, and APKM archives containing APKs. Android remains responsible for signature checks, compatibility, user consent, device policy, and Play Protect. XAPK OBB files are not installed; archives with multiple device variants may fail because all included APKs are staged.

## Build

The release workflow builds with JDK 17, Gradle 8.13, and Android SDK Platform 36. The rc.3 debug-signed APK is available on the [releases page](https://github.com/kevinhakizimana/InstallScope-Android/releases). This preview has not been tested on physical devices.

Developer: Kevin Hakizimana · License: MIT
