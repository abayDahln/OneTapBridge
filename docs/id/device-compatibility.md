# OneTap Bridge — Kompatibilitas Device (ID)

Panduan memverifikasi apakah sebuah perangkat TECNO (atau MediaTek lain) kompatibel dengan
OneTap Bridge. Gunakan checklist ini per model.

Terakhir diperbarui: 2026-12-22

> 🇬🇧 English version: [`../device-compatibility.md`](../device-compatibility.md)

---

## Mengapa perlu diverifikasi per device

Ada dua syarat, dan keduanya harus terpenuhi:

1. **Chipset MediaTek** → memicu bug Shizuku UserService (butuh Shizuku 13.5.4). Bila
   chipset-nya Qualcomm/Unisoc, perilakunya bisa berbeda (mungkin justru tidak butuh downgrade).
2. **Tombol One-Tap terhubung ke Linux input device** (`gpio-keys` atau sejenis) dengan
   scan code tertentu. Nomor node (`event0`/`eventN`) dan scan code **bisa berbeda per model**.

Kode OneTap Bridge sudah dibuat fleksibel:
- Auto-detect **semua** `/dev/input/event*` (tidak hardcoded ke `event0`).
- Filter scan code sistem (volume/power/nav) dan auto-learn scan code tombol yang tak dikenal.

---

## Checklist verifikasi

### 0. Persiapan
- [ ] HP terhubung via ADB: `adb devices` menampilkan device.
- [ ] Shizuku terinstal & berjalan (versi **13.5.4** untuk MediaTek).
- [ ] OneTap Bridge terpasang: `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

### 1. Identifikasi chipset & OS
```bash
adb shell getprop ro.board.platform        # mis. mt6878 = MediaTek
adb shell getprop ro.product.model         # mis. TECNO_CM7
adb shell getprop ro.build.version.sdk     # mis. 36
```
- [ ] Catat chipset. Bila **mt6xxx / mtk / MediaTek** → gunakan Shizuku 13.5.4.

### 2. Temukan device tombol One-Tap & scan code-nya
```bash
adb shell getevent -pl
```
- [ ] Cari device `gpio-keys` (atau nama serupa) dan **catat nomor `event`-nya**.
- [ ] Catat daftar `KEY (0001)` — perhatikan kode yang "aneh" (bukan KEY_VOLUME/POWER/dll).

Contoh yang sudah terverifikasi (CAMON 40 Pro 5G):
```text
add device 6: /dev/input/event0
  name:     "gpio-keys"
    KEY (0001): 025d
```

### 3. Konfirmasi scan code dengan menekan tombol
```bash
adb shell getevent -lt /dev/input/event0      # ganti nomor event sesuai hasil langkah 2
```
- [ ] Tekan tombol One-Tap → catat baris `EV_KEY <kode> DOWN/UP`.
- [ ] Bandingkan `<kode>` dengan `TARGET_CODES` di `InputUserService.kt`.

### 4. Jalankan aplikasi
- [ ] Buka OneTap Bridge → **Otorisasi Shizuku**.
- [ ] Tekan **Tes Akses Tombol** → pastikan "UserService connected".
- [ ] Tekan tombol: single, double, triple, long → cek Toast muncul (dan entri log).
- [ ] Bila perlu, pantau log:
  ```bash
  adb logcat | grep -E "OneTapUserService|OneTapBridge"
  ```
  Cari baris: `readLoop[...]: EV_KEY code=<kode>` dan `Gesture: <GESTURE>`.

---

## Tabel hasil per model

| Model | Chipset | Android | Device node | Scan code | Status |
|-------|---------|---------|-------------|-----------|--------|
| CAMON 40 Pro 5G (CM7) | MT6878 | 16 (36) | `/dev/input/event0` (`gpio-keys`) | 605 (`0x025d`) | ✅ Terverifikasi |
| CAMON 40 | ? | ? | ? | ? | ⬜ Belum diuji |
| CAMON 40 Pro | ? | ? | ? | ? | ⬜ Belum diuji |
| CAMON 40 Premier | ? | ? | ? | ? | ⬜ Belum diuji |
| CAMON 50 | ? | ? | ? | ? | ⬜ Belum diuji |
| CAMON 50 Pro | ? | ? | ? | ? | ⬜ Belum diuji |
| CAMON 50 Ultra | ? | ? | ? | ? | ⬜ Belum diuji |

Isi tabel di atas setelah menjalankan checklist pada tiap model.

---

## Bila tombol terdeteksi tetapi gestur salah/tidak muncul

1. **Scan code berbeda** → tambahkan kodenya ke `TARGET_CODES` di `InputUserService.kt`
   (atau biarkan auto-learn mengenalinya — cek log `auto-learned One-Tap code=...`).
2. **Tombol di device non-gpio-keys** → pastikan node `event`-nya ada di daftar auto-detect
   (semua `/dev/input/event*` sudah dipindai otomatis).
3. **Chipset non-MediaTek** → coba Shizuku versi terbaru; bug di OI-1 khusus MediaTek.

Lihat [`open-issues.md`](open-issues.md) → OI-8 untuk status kompatibilitas.
