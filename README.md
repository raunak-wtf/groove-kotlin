# Groove for Android

Native Kotlin client for Groove with Jetpack Compose, Material 3 Expressive, Media3, private offline music downloads and online chat.

## Build and test

Install JDK 21 and Android SDK platform 37.2 with Build Tools 37.0.0. Set `ANDROID_HOME` or use Android Studio to configure the SDK. From the repository root run

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. A local debug build uses your own signing key. Published updates must preserve the signing lineage. See [release checks](RELEASE.md). Keep signing material outside Git.

## Backend and updates

Authentication and updates use https://groove.raunak.wtf over HTTPS. The app ignores saved server overrides. The server provides authentication, the catalog, chat and the update manifest at `/api/app/latest`. Server credentials belong on the server.

The four Kotlin files under `music-engine/shared` are a snapshot from the [Groove web repository](https://github.com/raunak-wtf/groove/tree/a022e498bd60262ea23ea38de7d3cf8fc5af5c90/music-engine/shared). Keep both copies in sync when changing the music engine. No sibling repository is required to build this app.

The updater uses releases in [raunak-wtf/groove](https://github.com/raunak-wtf/groove/releases). Update the manifest and APK redirect together when publishing a build. Verify its version code, size, signing certificate and SHA-256 before deploying the web server.
