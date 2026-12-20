# InstallScope

InstallScope is an open source Android package installer written in Kotlin. It stages APKs through Android's public `PackageInstaller` API and shows the status code and message returned by Android, including conflict, invalid package, incompatible device, storage, and blocked-install failures.

## Supported inputs

- `.apk` package files
- `.xapk` and `.apks` ZIP archives containing APK files

For split packages the archive must include the base APK and all required splits for the device. InstallScope cannot bypass Android's package signature, compatibility, user consent, device policy, or Play Protect checks. It cannot truthfully promise support for every file format: formats without a public, documented APK container layout are not installable by this app.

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
