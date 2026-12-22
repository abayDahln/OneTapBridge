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

Berjalan saat kamu push **tag** (mis. `v1.0.4`) atau menjalankannya manual:
1. Checkout repo, set up JDK 17 + Gradle.
2. Menjalankan `./gradlew :app:assembleDebug`.
3. Menyalin `app-debug.apk` ke `dist/onetapbridge-release.apk`, membuat `SHA256SUMS.txt`.
4. Mempublikasikan GitHub **Release** dengan `onetapbridge-release.apk` + `SHA256SUMS.txt`.

> **Catatan:** Distribusi sengaja memakai variant **debug** (sederhana, signing debug standar).
> Tidak perlu mengatur keystore release.

### Memicu release

```bash
git tag v1.0.4
git push origin v1.0.4
```

Workflow akan membuat release dan melampirkan `onetapbridge-release.apk`.

---

## Tentang Google Play Protect

Setiap APK yang **tidak dipasang dari Google Play** bisa memicu peringatan Play Protect saat
sideload — ini wajar dan **tidak bisa dihilangkan dari sisi APK** (berapa pun cara signing-nya).
Cara memasang:

1. Saat muncul "Unsafe app blocked" → ketuk **More details** → **Install anyway**, atau
2. Matikan sementara **Play Store → Play Protect → ⚙ → Scan apps with Play Protect**, install,
   lalu nyalakan kembali.

Menerbitkan ke Play Store adalah satu-satunya cara menghilangkan peringatan sepenuhnya.

---

## Menguji APK sebelum/sesudah release

1. Install: `adb install -r onetapbridge-release.apk`
2. Persyaratan di device: Shizuku **13.5.4** berjalan, izin Shizuku diberikan.
3. Buka OneTap Bridge → **Otorisasi Shizuku** → **Tes Akses Tombol**.
4. Tekan tombol One-Tap fisik: single / double / triple / long → Toast + entri log gestur.

Lihat [`device-compatibility.md`](device-compatibility.md) untuk pengecekan per device.
