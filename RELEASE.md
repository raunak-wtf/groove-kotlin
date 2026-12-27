# Android release checks

Build 63 introduces key rotation. Keep the package name `com.groove.music` and increase the version code for each release. Android 13 and later use the production certificate. Earlier Android versions continue to require the original signer. Never regenerate the original key or replace the lineage with an unrelated one.

## Before the first rotation

- Preserve both signing keys, the signing history, the independent release manifest key and their credentials in secure offline backup. Restore and verify the backup before distribution. Keep credentials separate from key files at rest. Never put these on the web server, in Git or in a build artifact.
- Keep the existing Android OAuth client. Register an additional Android OAuth client for the same package in the same Google project, using the production SHA-1 below. Retain the existing Web client ID and add both fingerprints to the Firebase Android app.
- Deploy [the two-certificate association](integration/games/.well-known/assetlinks.json) to both App Link hosts and verify the associations.
- Test an in-place upgrade on Android 12 or earlier and Android 13 or later. Use an isolated test device with the previous public APK installed. Check that sign-in, saved downloads, chat, game links and playback survive. Confirm fresh Google sign-in. Do not use an uninstall or data clear to resolve an upgrade failure.
- On the first upgrade, installed older clients still run their original updater. The new client enforces signed metadata for subsequent updates. Never publish a downgrade to the old signer for rotated devices.

## Public production fingerprints

SHA-1

`87:BE:E5:47:D2:E8:58:53:2D:C9:15:A8:77:0E:51:D7:D9:FB:68:AD`

SHA-256

`C7:78:57:80:03:43:0F:54:7C:54:A0:99:D7:77:FB:91:51:66:EA:2B:02:3C:96:14:7A:A6:D3:BF:7D:AA:B8:E2`

## Signing workstation

Use JDK 21 and Android Build Tools 37.0.0. Review the source and dependency changes and run the security checks first. Keep the signing workstation isolated from untrusted builds. The signing script expects a protected directory given by GROOVE_SIGNING_DIR with legacy.jks, production.p12, apk.pass and rotation.bin. Use a temporary secret mount for apk.pass. The manifest signer lives separately from the public web deployment.

```sh
./gradlew :app:testDebugUnitTest :app:assembleRelease
scripts/sign-release.sh
```

The script verifies alignment, package, version, signing lineage and per-API signer identity. Check the release hash again after uploading to a private staging area. Only promote a tested APK to the public release and signed web manifest. An emergency fix must use a higher version code and the same signing history.

## Device compatibility test

On a dedicated test device in the primary Android user, install the published v0.42.2 APK, log in with a test account, download a track and create a chat. With USB debugging authorized, run the following on the signing workstation.

```sh
scripts/test-upgrade.sh --test-device SERIAL Groove-0.42.4.apk
```

The script checks the exact published APK hash and refuses a missing or different installation. It uses an in-place update, then checks the new APK digest, app UID and first install time. Check the actual account, offline library, chat and settings separately on the device. Also run an end-to-end upgrade using the app's own update button on a staged test deployment before rollout.
