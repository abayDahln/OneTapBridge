# OneTap Bridge

Membuat tombol fisik **One-Tap** (oranye) pada **TECNO CAMON 40 Pro 5G** dapat diprogram
oleh aplikasi pihak ketiga — **tanpa root**, tanpa modifikasi firmware, dan tanpa mengubah
partisi sistem.

Tombol ini tidak terekspos sebagai `KeyEvent` Android biasa. Investigasi menunjukkan event-nya
hanya ada di Linux input layer (`/dev/input/event0`, device `gpio-keys`, scan code `605`).
Aplikasi ini memakai **Shizuku UserService** untuk membaca device tersebut dengan identitas
`shell` (UID 2000, anggota grup `input`).

## Status

✅ **Prototype berhasil.** Tombol terbaca dan 4 gestur dikenali (single / double / triple /
long click), ditampilkan sebagai Toast.

> ⚠️ **PENTING:** Proyek ini **membutuhkan Shizuku 13.5.4**. Shizuku 13.6.0 memiliki bug pada
> perangkat MediaTek yang membuat UserService gagal start (lihat
> [RikkaApps/Shizuku#1198](https://github.com/RikkaApps/Shizuku/issues/1198)).
> **Jangan update Shizuku.** Detail di [`docs/open-issues.md`](docs/open-issues.md).

## Cara Kerja

```
Tombol One-Tap  →  /dev/input/event0 (EV_KEY, code 605)
                        │
                        ▼  (dibaca oleh proses UserService, UID 2000 / shell)
                InputUserService : deteksi gestur
                        │
                        ▼  (AIDL callback: IGestureListener)
                MainActivity : tampilkan Toast
```

## Persyaratan

- Perangkat: TECNO CAMON 40 Pro 5G (dan perangkat MediaTek lain dengan tombol gpio-keys serupa)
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
2. Buka OneTap Bridge → **Authorize Shizuku**.
3. Tekan **Test Hardware Input Access** → tunggu "UserService connected".
4. Tekan tombol One-Tap fisik: sekali, dobel, tripel, atau tahan lama → muncul Toast.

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

- [`docs/research-log.md`](docs/research-log.md) — seluruh temuan riset + bukti
- [`docs/architecture.md`](docs/architecture.md) — arsitektur teknis
- [`docs/open-issues.md`](docs/open-issues.md) — masalah terbuka & workaround
- [`PROJECT_BRIEF.md`](PROJECT_BRIEF.md) — brief proyek asli

## Batasan

- Tombol hanya berfungsi saat aplikasi berjalan (belum ada background monitoring).
- Bergantung pada Shizuku 13.5.4; Shizuku harus dijalankan ulang tiap reboot.
- Saat ini gestur hanya menampilkan Toast + daftar Log Gestur (Action Layer belum diimplementasikan).

## Lisensi

Belum ditentukan.
