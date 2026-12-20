# APK King All APK Installer

APK King is an open-source Android app written in Kotlin. It stages APK files and APKs found in XAPK, APKS, APKM, or ZIP archives through Android's `PackageInstaller`, then reports Android's install status and system message.

## Storage and permissions

APK King uses Android's Storage Access Framework to read only the file selected by the user. It does not request broad storage access. `REQUEST_INSTALL_PACKAGES` is required to hand an install to Android; the user controls this permission in system settings. Android keeps responsibility for signature checks, compatibility, confirmation, device policy, and Play Protect.

## Supported files and limitations

APK files and ZIP-based XAPK, APKS, and APKM archives containing APKs are supported. XAPK OBB data is not installed. The installer stages APK entries in an archive, so archives containing multiple device variants or unrelated packages can fail validation in Android. Diagnostics include the platform status code and message.

## Build

Requires JDK 17, Gradle 8.13, and Android SDK Platform 36. Run `gradle assembleDebug`.

Developer: Kevin Hakizimana · License: MIT
