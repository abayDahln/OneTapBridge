# OneTap Bridge — Building & Releasing

This document explains how to build locally, how CI works, and how to publish a signed APK to a
GitHub Release.

> 🇮🇩 Versi Bahasa Indonesia: [`id/releasing.md`](id/releasing.md)

Last updated: 2026-12-22

---

## Local build

```bash
# Debug APK (fast, signed with the debug keystore)
./gradlew :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk

# Release APK
./gradlew :app:assembleRelease
# → app/build/outputs/apk/release/app-release.apk
```

If no release keystore is configured (see below), the release build is signed with the **debug
keystore** so it still installs for testing. This is fine for internal testing but **not** for
public distribution (the debug key is shared and insecure).

---

## CI (`.github/workflows/ci.yml`)

Runs on every push/PR to `main`:
1. Checks out the repo.
2. Sets up JDK 17 + Gradle.
3. Runs `./gradlew :app:assembleDebug`.
4. Uploads the debug APK as a build artifact.

---

## Release (`.github/workflows/release.yml`)

Runs when you push a **tag** (e.g. `v1.0.0`) or trigger it manually:
1. Checks out the repo, sets up JDK 17 + Gradle.
2. Decodes the release keystore from GitHub Secrets (if configured).
3. Runs `./gradlew :app:assembleRelease`.
4. Copies the APK into `dist/`, generates `SHA256SUMS.txt`.
5. Publishes a GitHub **Release** with `app-release.apk` + `SHA256SUMS.txt` attached.

### Triggering a release

```bash
git tag v1.0.0
git push origin v1.0.0
```

The workflow creates the release and attaches the APK.

---

## Release signing (keystore)

The release workflow signs the APK with a keystore you provide via **GitHub Secrets**. If the
secrets are absent, the build falls back to the debug signing config.

### 1. Create a keystore (once)

```bash
keytool -genkeypair -v \
  -keystore release.keystore \
  -alias onetap \
  -keyalg RSA -keysize 2048 -validity 10000
```

Keep this file safe and **never commit it** (`.gitignore` already excludes `*.keystore`/`*.jks`).

### 2. Add the secrets in GitHub

Repo → **Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Value |
|--------|-------|
| `RELEASE_KEYSTORE_BASE64` | `base64 -w0 release.keystore` output |
| `RELEASE_KEYSTORE_PASSWORD` | the keystore password |
| `RELEASE_KEY_ALIAS` | `onetap` (the alias you created) |
| `RELEASE_KEY_PASSWORD` | the key password |

On Windows PowerShell, base64-encode with:
```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.keystore"))
```

### 3. Verify a signed build locally

```bash
# PowerShell
$env:RELEASE_KEYSTORE_PATH="release.keystore"
$env:RELEASE_KEYSTORE_PASSWORD="..."
$env:RELEASE_KEY_ALIAS="onetap"
$env:RELEASE_KEY_PASSWORD="..."
./gradlew :app:assembleRelease
```

The resulting APK is signed with your release key.

---

## Testing the APK before/after release

1. Install: `adb install -r app-release.apk`
2. Requirements on device: Shizuku **13.5.4** running, Shizuku permission granted.
3. Open OneTap Bridge → **Authorize Shizuku** → **Test Button Access**.
4. Press the physical One-Tap button: single / double / triple / long → Toast + gesture log entry.

See [`device-compatibility.md`](device-compatibility.md) for per-device checks.
