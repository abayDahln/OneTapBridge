# OneTap Bridge

<div align="center">

<img src="assets/logo/onetap-logo.png" alt="OneTap Bridge logo" width="140" height="140" />

# OneTap Bridge

[![CI](https://github.com/abayDahln/OneTapBridge/actions/workflows/ci.yml/badge.svg)](https://github.com/abayDahln/OneTapBridge/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/abayDahln/OneTapBridge)](https://github.com/abayDahln/OneTapBridge/releases/latest)

</div>

Membuat tombol fisik **One-Tap** (oranye) pada **TECNO CAMON 40 Pro 5G** dapat diprogram oleh
aplikasi pihak ketiga — **tanpa root**, tanpa modifikasi firmware, dan tanpa mengubah partisi
sistem.

Tombol ini tidak terekspos sebagai `KeyEvent` Android biasa. Investigasi menunjukkan event-nya
hanya ada di Linux input layer (`/dev/input/event0`, device `gpio-keys`, scan code `605`).
Aplikasi ini memakai **Shizuku UserService** untuk membaca device tersebut dengan identitas
`shell` (UID 2000, anggota grup `input`).

> 🇬🇧 [Read the English version here](README.md)

## Status

✅ **Prototype berhasil.** Tombol terbaca dan 4 gestur dikenali (single / double / triple /
long click), ditampilkan sebagai Toast sekaligus masuk ke daftar Log Gestur di aplikasi.

> ⚠️ **PENTING:** Proyek ini **membutuhkan Shizuku 13.5.4**. Shizuku 13.6.0 memiliki bug pada
> perangkat MediaTek yang membuat UserService gagal start (lihat
> [RikkaApps/Shizuku#1198](https://github.com/RikkaApps/Shizuku/issues/1198)).
> **Jangan update Shizuku.** Detail di [`docs/id/open-issues.md`](docs/id/open-issues.md).

Terverifikasi pada: TECNO CAMON 40 Pro 5G (CM7), MediaTek MT6878, Android 16 (SDK 36), Shizuku 13.5.4.

## Latar Belakang

TECNO CAMON 40 Pro 5G punya tombol fisik **One-Tap** di sisi kanannya. Aplikasi pengaturan bawaan
TECNO memungkinkan kamu menetapkan aksi Single Press / Long Press untuknya:

<div align="center">

<img src="assets/images/one-tap_button_setting.jpeg" alt="Layar pengaturan One-Tap Button TECNO" width="300" />

<sub>Pengaturan One-Tap Button bawaan TECNO (Single Press / Long Press).</sub>

</div>

Tombol itulah yang proyek ini buat dapat diprogram dari aplikasi pihak ketiga.

## Unduh

APK siap pakai dilampirkan di halaman
[Releases](https://github.com/abayDahln/OneTapBridge/releases). Setiap release berisi:
- `onetapbridge-release.apk` — aplikasi yang bisa dipasang.
- `SHA256SUMS.txt` — checksum untuk verifikasi.

Atau build sendiri dari sumber (lihat di bawah).

## Cara Kerja

```
Tombol One-Tap  →  /dev/input/event0 (EV_KEY, code 605)
                        │
                        ▼  (dibaca oleh proses UserService, UID 2000 / shell)
                InputUserService : deteksi gestur
                        │
                        ▼  (AIDL callback: IGestureListener)
                MainActivity : Toast + daftar Log Gestur
```

Tombol hanya bisa dibuka oleh proses yang berada di grup `input`. Backend ADB Shizuku berjalan
sebagai `shell` (UID 2000) yang sudah ada di grup itu — jadi tidak perlu root.

## Persyaratan

- Perangkat: TECNO CAMON 40 Pro 5G (dan kemungkinan perangkat MediaTek lain dengan tombol
  `gpio-keys` serupa — lihat [`docs/id/device-compatibility.md`](docs/id/device-compatibility.md))
- Android 16 (SDK 36)
- [Shizuku](https://shizuku.rikka.app/) **versi 13.5.4**, dijalankan via ADB / wireless debugging
- Android SDK, JDK 17+ (untuk build)

## Build & Jalankan

```bash
# Build
./gradlew :app:assembleDebug

# Install
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Lalu:
1. Jalankan Shizuku (wireless debugging).
2. Buka OneTap Bridge → **Otorisasi Shizuku**.
3. Tekan **Tes Akses Tombol** → tunggu "UserService connected".
4. Tekan tombol One-Tap fisik: sekali, dua kali, tiga kali, atau tahan → muncul Toast dan
   gestur masuk ke daftar Log Gestur.

## Struktur Proyek

```
app/src/main/
├── aidl/com/example/onetapbridge/
│   ├── IInputService.aidl        # kontrak IPC utama
│   └── IGestureListener.aidl     # callback UserService → aplikasi
├── java/com/example/onetapbridge/
│   ├── MainActivity.kt           # UI Material 3, Shizuku, ServiceConnection
│   ├── GestureLogAdapter.kt      # adapter daftar Log Gestur
│   ├── InputUserService.kt       # pembaca event + deteksi gestur (proses shell)
│   └── OneTapAccessibilityService.kt  # legacy (tidak dipakai untuk tombol ini)
└── res/layout/
    ├── activity_main.xml         # UI utama (Material 3 cards)
    └── item_gesture_log.xml      # baris daftar log
```

## Dokumentasi

Bahasa Inggris (utama):
- [`docs/research-log.md`](docs/research-log.md) — seluruh temuan riset + bukti
- [`docs/architecture.md`](docs/architecture.md) — arsitektur teknis
- [`docs/open-issues.md`](docs/open-issues.md) — masalah terbuka & workaround
- [`docs/device-compatibility.md`](docs/device-compatibility.md) — panduan verifikasi per model
- [`docs/releasing.md`](docs/releasing.md) — build, CI, signing & GitHub Release

Bahasa Indonesia:
- [`docs/id/research-log.md`](docs/id/research-log.md)
- [`docs/id/architecture.md`](docs/id/architecture.md)
- [`docs/id/open-issues.md`](docs/id/open-issues.md)
- [`docs/id/device-compatibility.md`](docs/id/device-compatibility.md)
- [`docs/id/releasing.md`](docs/id/releasing.md)

Juga: [`PROJECT_BRIEF.md`](PROJECT_BRIEF.md) — brief proyek asli.

## Batasan

- Tombol hanya berfungsi saat aplikasi berjalan (belum ada background monitoring).
- Bergantung pada Shizuku 13.5.4; Shizuku harus dijalankan ulang tiap reboot.
- Saat ini gestur hanya menampilkan Toast + entri Log Gestur (Action Layer belum diimplementasikan).

## Lisensi

Belum ditentukan.
