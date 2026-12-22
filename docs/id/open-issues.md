# OneTap Bridge — Open Issues (ID)

Daftar masalah yang belum terselesaikan. Setiap item mencakup: deskripsi, dampak,
status, dan rencana/next step.

Terakhir diperbarui: 2026-12-22

> 🇬🇧 English version: [`../open-issues.md`](../open-issues.md)

Legenda status: 🔴 Terbuka (blocking) · 🟡 Terbuka (non-blocking) · 🟢 Workaround aktif · ✅ Selesai

---

## 🔴 OI-1 — Shizuku 13.6.0 rusak pada perangkat MediaTek

**Status:** 🟢 Workaround aktif (downgrade ke 13.5.4) — akar masalah belum diperbaiki upstream

**Deskripsi:**
Pada Shizuku **13.6.0**, UserService gagal start di device MediaTek (termasuk TECNO CAMON 40 Pro
5G ini). Proses helper dijalankan lewat `app_process`, lalu NPE di
`LoadedApk.makeApplicationInner()` karena OEM (Transsion) memanggil
`Application.getProcessName().equals(...)` sedangkan `getProcessName()` bernilai `null`
(proses helper tidak pernah memanggil `ActivityThread.bindApplication()`).
Akibatnya `System.exit(1)` sebelum constructor UserService dijalankan →
`onServiceConnected()` tidak pernah dipanggil.

**Dampak:** Total — tanpa workaround, fitur tombol tidak berfungsi sama sekali.

**Bukti:** `docs/id/research-log.md` Log 4. Issue upstream:
[RikkaApps/Shizuku#1198](https://github.com/RikkaApps/Shizuku/issues/1198).

**Workaround (terverifikasi, aktif):** Downgrade Shizuku app ke **13.5.4**.

**Rencana / Next:**
- [ ] Jangan update Shizuku selama device ini dipakai.
- [ ] Pantau issue #1198 untuk rilis upstream yang memperbaiki.
- [ ] (Opsional) Laporkan data perangkat TECNO CAM7/MT6878 ke issue tersebut.
- [ ] (Jangka panjang) Deteksi versi Shizuku di app dan tampilkan peringatan bila ≥13.6.0.

**Catatan:** Aplikasi pada dasarnya bisa **mendeteksi** kegagalan ini lewat
`Shizuku.peekUserService()` + timeout bind, lalu menampilkan pesan yang jelas
(belum diimplementasikan — lihat OI-5).

---

## 🔴 OI-2 — Ketidakcocokan brief: device adalah Android 16 / MediaTek

**Status:** 🟡 Terbuka (dokumentasi)

**Deskripsi:** Brief menyatakan Android 15 (secara implisit non-MediaTek). Kenyataan:
Android **16 / SDK 36**, SoC **MediaTek MT6878**.

**Dampak:** Asumsi brief soal "Android 15 / TECNO-specific" menyesatkan arah investigasi awal;
faktor penentu adalah **MediaTek**.

**Rencana:** Perbarui `PROJECT_BRIEF.md` (atau catat di sini) agar konsisten. Belum dilakukan.

---

## 🟡 OI-3 — Reader tidak berjalan saat aplikasi di background

**Status:** 🟡 Terbuka

**Deskripsi:** Saat ini `startListening()` dipanggil dari `onServiceConnected`, dan reader
hidup selama proses aplikasi berjalan. Ketika aplikasi ditutup/di-background-kan lalu proses
dimatikan, reader (dan UserService) ikut berhenti.

**Dampak:** Tombol hanya berfungsi saat aplikasi terbuka.

**Rencana / Next:**
- [ ] Evaluasi foreground service untuk menjaga reader tetap hidup.
- [ ] Pertimbangkan mode daemon pada `UserServiceArgs` (`.daemon(true)`).
- [ ] Perhatikan batasan background execution Android 16.

---

## 🟡 OI-4 — Action Layer belum diimplementasikan

**Status:** 🟡 Terbuka

**Deskripsi:** Gestur hanya menampilkan Toast + entri log. Belum ada aksi nyata (buka app,
nyalakan lampu, kirim intent, dsb).

**Rencana / Next:**
- [ ] Definisikan aksi per gestur.
- [ ] Implementasi launcher/custom intent/flashlight sesuai brief §10–11.

---

## 🟡 OI-5 — Tidak ada deteksi kegagalan bind / UX hang

**Status:** 🟡 Terbuka

**Deskripsi:** Jika bind gagal (mis. Shizuku terlalu baru / bug MediaTek), UI hanya
menampilkan "Menghubungkan UserService…" tanpa batas waktu.

**Rencana / Next:**
- [ ] Tambahkan timeout pada `bindUserService`.
- [ ] Gunakan `Shizuku.peekUserService(args, conn)` untuk cek status service.
- [ ] Tampilkan pesan diagnostik yang jelas ke user.

---

## 🟡 OI-6 — Threshold gestur hardcoded

**Status:** 🟡 Terbuka

**Deskripsi:** `LONG_PRESS_MS = 500` dan `MULTI_TAP_MS = 300` di konstanta `InputUserService`.
Belum dapat dikonfigurasi.

**Rencana:** Pindahkan ke pengaturan saat UI konfigurasi dibuat (brief §11).

---

## 📱 OI-8 — Kompatibilitas antar model TECNO CAMON

**Status:** 🟡 Terbuka (butuh verifikasi per-device)

**Deskripsi:** Proyek diuji pada TECNO CAMON 40 Pro 5G. Model lain (CAMON 40, 40 Pro,
40 Premier, 50, 50 Pro, 50 Ultra) **belum diverifikasi**. Ada dua hal yang harus sama:

1. **Chipset MediaTek** → workaround Shizuku 13.5.4 berlaku (kemungkinan besar semua CAMON MediaTek).
2. **Tombol One-Tap terhubung ke Linux input** dengan scan code tertentu. Nomor device
   (`event0` vs `eventN`) dan scan code **mungkin berbeda** antar model.

**Yang sudah diatasi di kode (generalisasi):**
- Device **tidak lagi hardcoded** ke `event0` — sekarang auto-detect semua `/dev/input/event*`.
- Tombol dikenali lewat **scan code dikenal** di `TARGET_CODES` (saat ini `{605}`).
- ⚠️ Auto-learn membabi buta **dihapus** setelah ia salah menangkap touchscreen (`BTN_TOUCH=330`)
  sebagai tombol — lihat OI-10. Untuk model baru, tambahkan scan code-nya ke `TARGET_CODES`.

**Rencana / Next:**
- [ ] Verifikasi tiap model dengan perintah ADB: `getevent -pl` dan `getevent -lt`.
- [ ] Bila ada model dengan scan code berbeda, tambahkan kodenya ke `TARGET_CODES`
      atau andalkan auto-learn.
- [ ] Dokumentasikan hasil per model (lihat `docs/id/device-compatibility.md`).

**Terverifikasi berfungsi:**
- ✅ TECNO CAMON 40 Pro 5G (CM7, MT6878): `/dev/input/event0` `gpio-keys`, code `605`.

**Belum diverifikasi:** CAMON 40, 40 Pro, 40 Premier, 50, 50 Pro, 50 Ultra.

---

## 🟡 OI-9 — Gestur duplikat saat tap berdekatan (race resolver)

**Status:** ✅ Selesai (perbaikan diterapkan, menunggu verifikasi akhir)

**Deskripsi:** Pada versi awal multi-tap, `SINGLE_CLICK` sempat muncul 2× saat tap datang
sangat berdekatan. Penyebab: thread resolver lama sudah melewati `sleep` dan tetap mengirim
gestur sebelum resolver baru membatalkannya.

**Resolusi:** Ditambahkan nomor generasi (`tapGeneration`); hanya resolver terbaru yang boleh
mengirim gestur. Lihat `InputUserService.scheduleTapResolution()`.

---

## ✅ OI-7 — `bindUserService()` tidak memicu `onServiceConnected()`

**Status:** ✅ Selesai

**Deskripsi:** Masalah pemblokir awal. Penyebab: OI-1 (bug Shizuku MediaTek), **bukan** bug
kode aplikasi. Kode AIDL/`UserServiceArgs`/manifest/`ServiceConnection` sudah benar.

**Resolusi:** Downgrade Shizuku ke 13.5.4 → `onServiceConnected` jalan. Lihat research-log Log 4–5.

---

## ✅ OI-10 — Auto-learn salah menangkap touchscreen sebagai tombol One-Tap

**Status:** ✅ Selesai

**Deskripsi:** Reader hasil generalisasi memakai "auto-learn" membabi buta: setiap `EV_KEY` yang
tak dikenal dianggap tombol One-Tap. Akibatnya `code 330` (`BTN_TOUCH`, touchscreen di `event3`)
memicu gestur pada setiap sentuhan layar.

**Bukti:** `docs/id/research-log.md` Log 11.

**Resolusi:** Auto-learn dihapus. `isOneTapCode()` hanya menerima code yang eksplisit di
`TARGET_CODES` (`{605}`). Untuk mendukung model lain, tambahkan scan code-nya di sana.

---

## ✅ OI-11 — Build release crash saat diluncurkan (over-optimization R8)

**Status:** ✅ Selesai

**Deskripsi:** APK release crash dengan
`IllegalAccessError: Class kotlin.collections.b extended by class m6 is inaccessible ... androidx.fragment.app`.
Penyebab: `buildTypes.release.optimization { packageScope = androidx/kotlin/kotlinx }` (optimasi
lintas-paket agresif R8 dari AGP) menulis ulang internal koleksi Kotlin yang dipakai `androidx.fragment`.

**Bukti:** `docs/id/research-log.md` Log 12.

**Resolusi:** Blok `optimization {}` dihapus; variant release memakai konfigurasi R8 default.
Release yang sudah diperbaiki diterbitkan sebagai **v1.0.1**; **v1.0.0** yang rusak dihapus.
