# Aura AI

Aura AI is an Android assistant built with Kotlin and Jetpack Compose.

## Build

Open this project in Android Studio and sync Gradle. Use JDK 17 and Android SDK 36.
On-device model support also requires Android NDK `27.2.12479018` and CMake `3.22.1`.
Build a debug APK with:

```sh
./gradlew :app:assembleDebug
```

GitHub sign-in can be configured locally with `GITHUB_CLIENT_ID` in `local.properties`.
Without the pinned NDK, debug builds remain available but on-device models are disabled;
release builds require the NDK so they cannot ship without the native engine.

## GitHub Actions APK

The **Build Aura AI Android APK** workflow builds an installable release APK on pushes to
`main`, pull requests, or manual runs. Download `aura-release-assets` from the run's Artifacts
section. Pushing a matching version tag (for example `v1.0.0`) or manually supplying that
tag publishes a prerelease with the `Aura-AI.apk`, source ZIP, and Firebase SHA fingerprint.

CI creates an ephemeral debug signing key for the alpha release APK. Installing over an
existing app requires a matching signing key, so uninstall an older build first. These
APK files are not signed for public or Play Store distribution.

## Firebase deployment

Cloud Firestore is no longer an Android runtime data store. Profiles, wallets, usage, notifications,
admin data, diagnostics, and appeals use Firebase Realtime Database. Sensitive balance and admin
mutations are handled by trusted Cloud Functions; RTDB rules deny client writes to authoritative
wallet fields and transaction history. Firebase Authentication and Storage remain enabled.

Follow [`migration/README.md`](migration/README.md) to back up, migrate, verify, deploy RTDB rules
and Functions, and roll back safely. Keep the Firestore export and source data until verification
is complete. Publish RTDB rules and Functions before installing the updated APK; building the APK
does not deploy Firebase configuration or rules.

For the Aura Firebase project, after reviewing the RTDB rules and completing any required legacy
data migration, sign in with Firebase CLI and deploy only the RTDB rules and trusted Functions:

```sh
firebase login
firebase deploy --only database,functions --project aura-harness-447b6
```

This deploy does not publish Firestore rules or delete Firestore data. Confirm that
`ensureWalletAndCheckReset` is deployed in `us-central1` before testing token access in the app.
