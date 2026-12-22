# OneTap Bridge — Build & Rilis (ID)

Dokumen ini menjelaskan cara build lokal, cara CI bekerja, dan cara mempublikasikan APK
ter-sign ke GitHub Release.

> 🇬🇧 English version: [`../releasing.md`](../releasing.md)

Terakhir diperbarui: 2026-12-22

---

## Build lokal

```bash
# APK debug (cepat, di-sign dengan debug keystore)
./gradlew :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk

# APK release
./gradlew :app:assembleRelease
# → app/build/outputs/apk/release/app-release.apk
```

Bila keystore release belum dikonfigurasi (lihat di bawah), build release di-sign dengan
**debug keystore** agar tetap bisa dipasang untuk uji coba. Ini cukup untuk pengujian internal
tapi **bukan** untuk distribusi publik (debug key bersifat bersama dan tidak aman).

---

## CI (`.github/workflows/ci.yml`)

Berjalan pada setiap push/PR ke `main`:
1. Checkout repo.
2. Set up JDK 17 + Gradle.
3. Menjalankan `./gradlew :app:assembleDebug`.
4. Mengunggah APK debug sebagai artifact build.

---

## Release (`.github/workflows/release.yml`)

Berjalan saat kamu push **tag** (mis. `v1.0.0`) atau menjalankannya manual:
1. Checkout repo, set up JDK 17 + Gradle.
2. Men-decode keystore release dari GitHub Secrets (bila dikonfigurasi).
3. Menjalankan `./gradlew :app:assembleRelease`.
4. Menyalin APK ke `dist/`, membuat `SHA256SUMS.txt`.
5. Mempublikasikan GitHub **Release** dengan `app-release.apk` + `SHA256SUMS.txt`.

### Memicu release

```bash
git tag v1.0.0
git push origin v1.0.0
```

Workflow akan membuat release dan melampirkan APK.

---

## Signing release (keystore)

Workflow release menandatangani APK dengan keystore yang kamu sediakan lewat **GitHub Secrets**.
Bila secret tidak ada, build memakai debug signing config (fallback).

### 1. Buat keystore (sekali saja)

```bash
keytool -genkeypair -v \
  -keystore release.keystore \
  -alias onetap \
  -keyalg RSA -keysize 2048 -validity 10000
```

Simpan file ini dengan aman dan **jangan pernah commit** (`.gitignore` sudah mengecualikan
`*.keystore`/`*.jks`).

### 2. Tambahkan secret di GitHub

Repo → **Settings → Secrets and variables → Actions → New repository secret**:

| Secret | Nilai |
|--------|-------|
| `RELEASE_KEYSTORE_BASE64` | hasil `base64 -w0 release.keystore` |
| `RELEASE_KEYSTORE_PASSWORD` | password keystore |
| `RELEASE_KEY_ALIAS` | `onetap` (alias yang kamu buat) |
| `RELEASE_KEY_PASSWORD` | password key |

Di Windows PowerShell, encode base64 dengan:
```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.keystore"))
```

### 3. Verifikasi build ter-sign secara lokal

```bash
# PowerShell
$env:RELEASE_KEYSTORE_PATH="release.keystore"
$env:RELEASE_KEYSTORE_PASSWORD="..."
$env:RELEASE_KEY_ALIAS="onetap"
$env:RELEASE_KEY_PASSWORD="..."
./gradlew :app:assembleRelease
```

APK yang dihasilkan di-sign dengan release key-mu.

---

## Menguji APK sebelum/sesudah release

1. Install: `adb install -r app-release.apk`
2. Persyaratan di device: Shizuku **13.5.4** berjalan, izin Shizuku diberikan.
3. Buka OneTap Bridge → **Otorisasi Shizuku** → **Tes Akses Tombol**.
4. Tekan tombol One-Tap fisik: single / double / triple / long → Toast + entri log gestur.

Lihat [`device-compatibility.md`](device-compatibility.md) untuk pengecekan per device.
