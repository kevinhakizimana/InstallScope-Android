# InstallScope

InstallScope is an open source Android package installer written in Kotlin. It stages APKs through Android's public `PackageInstaller` API and shows the status code and message returned by Android, including conflict, invalid package, incompatible device, storage, and blocked-install failures.

## Supported inputs

- `.apk` package files
- `.xapk`, `.apks`, and `.apkm` ZIP archives containing APK files

For split packages the archive must include the base APK and all required splits for the device. The current archive reader stages every APK it finds; archives containing multiple device variants may therefore fail with Android's exact incompatibility or conflict reason. XAPK OBB expansion files are not copied to shared storage. InstallScope cannot bypass Android's package signature, compatibility, user consent, device policy, or Play Protect checks. It cannot truthfully promise support for every file format: formats without a public, documented APK container layout are not installable by this app.

## Storage and permissions

InstallScope requests only `REQUEST_INSTALL_PACKAGES`, which Android requires for a user initiated package install. The user grants it per-app in system settings. File selection uses Android's Storage Access Framework; there is no broad storage permission and the app reads only the file the user selects. A temporary copy is kept in the app cache, capped at 1 GiB, and deleted after staging.

## Build

Install Android Studio or the Android SDK, JDK 17, and Android SDK Platform 36. Then run:

```sh
gradle assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Developer

Kevin Hakizimana

## License

MIT. See [LICENSE](LICENSE).
