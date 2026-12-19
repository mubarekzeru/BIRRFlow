# BirrFlow — Ethiopian Personal Finance Manager

An offline-first native Android multi-bank and multi-wallet personal finance application built with **Kotlin**, **Jetpack Compose**, **Material 3**, and **Room**, supporting Ethiopian banks and digital wallets with offline bundled institution logos.

## Application Identity & Seamless Updates

To ensure Android recognizes every new APK as an **in-place update** (preserving all Room database data, accounts, balances, transactions, categories, reasons, and settings):

- **Package ID (`applicationId`):** `com.aistudio.cbemoneytracker.kfxpzm` *(never change this)*
- **Current Version:** `versionName = "1.0.1"`, `versionCode = 2` *(increment `versionCode` for every release)*
- **Database:** `cbe_money_tracker.db` (Room schema v6, explicit lossless migrations `1→2→3→4→5→6`, zero destructive fallbacks)
- **Debug/Preview Persistent Signing Key:** `debug.keystore` (restored from `debug.keystore.base64` on clean CI runners by `ensureDebugKeystore`)
  - SHA-256 fingerprint: `3F:DC:C8:5D:8B:EB:E9:CE:4A:F1:66:33:7F:7B:BE:01:C9:8A:7D:84:F8:FF:54:5F:76:DF:0D:A5:B3:FB:40:29`

> **Important:** Android refuses to install an APK signed with a *different* certificate over an existing installation (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`). If your phone currently has BirrFlow installed from the persistent debug key above, future in-place updates must continue using that same key. Always export a local backup (`Settings → Export Backup`) before ever migrating to a new release upload keystore.

## Build, Test & Standalone APK Export

```bash
# Run all unit and Robolectric tests
./gradlew :app:testDebugUnitTest

# Build default debug APK (app/build/outputs/apk/debug/app-debug.apk)
./gradlew :app:assembleDebug

# Build and export named standalone APK (dist/BirrFlow-v1.0.1.apk)
./gradlew :app:exportNamedDebugApk

# Strictly verify APK integrity, package ID, versionCode, and signing SHA-256
./scripts/verify_apk.sh
```

## Direct APK Download (GitHub Releases)

GitHub Actions **Artifacts** are always wrapped in a `.zip` file by GitHub. To receive a **direct, unzipped `.apk` download link** (`BirrFlow-v1.0.1.apk`):

1. Configure repository secrets under **Settings → Secrets and variables → Actions**:
   - `DEBUG_KEYSTORE_BASE64` — base64-encoded contents of your original `debug.keystore` (prevents CI from ever generating a random throwaway key).
   - *(Optional)* `EXPECTED_SIGNING_SHA256` — override the pinned certificate SHA-256 fingerprint if migrating keys.
   - *(Optional variable)* `PREVIOUS_VERSION_CODE` — minimum prior `versionCode` to enforce increments (defaults to `1`).
2. Push a version tag (e.g. `git tag v1.0.1 && git push origin v1.0.1`), **or**
3. Trigger **Build & Verify BirrFlow APK** manually with `publish_release = true`.

The workflow restores the persistent keystore (failing fast if missing rather than regenerating), runs `./scripts/verify_apk.sh`, and attaches the standalone `.apk` directly to a GitHub Release.

## Creating a Dedicated Release Upload Keystore (Optional)

For Play Store distribution or migrating to a private release signing identity:

```bash
keytool -genkeypair -v -keystore my-upload-key.jks \
  -keyalg RSA -keysize 2048 -validity 10000 -alias upload
```

Store the keystore file and passwords **outside Git** (never commit `*.jks` or secrets):
- Set `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` in your CI Secrets / environment.
- Back up `my-upload-key.jks` and its passwords securely—losing it prevents updating Play Store or release-signed installs.
- Run `./gradlew :app:assembleRelease` once those variables are configured.
