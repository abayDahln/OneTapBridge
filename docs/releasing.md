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
2. Runs `./gradlew :app:assembleDebug`.
3. Copies `app-debug.apk` to `dist/onetapbridge-release.apk`, generates `SHA256SUMS.txt`.
4. Publishes a GitHub **Release** with `onetapbridge-release.apk` + `SHA256SUMS.txt` attached.

> **Note:** Distribution uses the **debug** variant on purpose (simple, standard debug
> signing). There is no release-keystore setup required.

### Triggering a release

```bash
git tag v1.0.4
git push origin v1.0.4
```

The workflow creates the release and attaches `onetapbridge-release.apk`.

---

## About Google Play Protect

Every APK that is **not installed from Google Play** can trigger a Play Protect warning when
sideloaded — this is expected and **cannot be removed from the APK side** (regardless of how it
is signed). To install:

1. When you see "Unsafe app blocked" → tap **More details** → **Install anyway**, or
2. Temporarily disable **Play Store → Play Protect → ⚙ → Scan apps with Play Protect**, install,
   then re-enable it.

Publishing to the Play Store is the only way to remove the warning entirely.

---

## Testing the APK before/after release

1. Install: `adb install -r app-release.apk`
2. Requirements on device: Shizuku **13.5.4** running, Shizuku permission granted.
3. Open OneTap Bridge → **Authorize Shizuku** → **Test Button Access**.
4. Press the physical One-Tap button: single / double / triple / long → Toast + gesture log entry.

See [`device-compatibility.md`](device-compatibility.md) for per-device checks.
