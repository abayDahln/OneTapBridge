# OneTap Bridge — Arsitektur (ID)

Dokumen ini menjelaskan arsitektur teknis aktual (bukan target), apa yang sudah berjalan,
dan rencana lapisan berikutnya.

Terakhir diperbarui: 2026-12-22

> 🇬🇧 English version: [`../architecture.md`](../architecture.md)

---

## 1. Gambaran Umum

OneTap Bridge adalah aplikasi Android eksperimental yang membaca tombol fisik **One-Tap**
(oranye) pada TECNO CAMON 40 Pro 5G. Tombol ini **tidak** terekspos sebagai `KeyEvent` Android
biasa, melainkan hanya sebagai event Linux input di `/dev/input/event0` (device `gpio-keys`,
scan code `605`).

Karena `/dev/input/event0` dimiliki `root:input` mode `0660`, aplikasi biasa tidak bisa
membukanya. Aplikasi memakai **Shizuku UserService** untuk menjalankan kode dengan identitas
`shell` (UID 2000) yang merupakan anggota grup `input` — **tanpa root**.

---

## 2. Alur Data Aktual (yang sudah berjalan)

```
┌──────────────────────────────────────────────────────────────┐
│ Perangkat keras tombol One-Tap                                 │
│   /dev/input/event0 (gpio-keys, code 0x025d=605)              │
└───────────────────────────┬──────────────────────────────────┘
                            │ EV_KEY: type=1 code=605 value=0|1
                            ▼
┌──────────────────────────────────────────────────────────────┐
│ Proses UserService (com.example.onetapbridge:input)           │
│ identitas: UID 2000 (shell), SELinux u:r:shell:s0, grup input │
│                                                                │
│   InputUserService (IInputService.Stub)                        │
│     ├─ testInputAccess()   : cek akses device (diagnostik)    │
│     ├─ startListening()    : buka device + spawn reader thread │
│     ├─ readLoop()          : baca 24-byte input_event          │
│     ├─ parseEvent()        : ByteBuffer LITTLE_ENDIAN          │
│     └─ gesture detector    : single/double/triple/long         │
└───────────────────────────┬──────────────────────────────────┘
                            │ AIDL callback: IGestureListener.onGesture(String)
                            ▼
┌──────────────────────────────────────────────────────────────┐
│ Proses Aplikasi Utama (com.example.onetapbridge)              │
│                                                                │
│   MainActivity                                                 │
│     ├─ ServiceConnection → inputService                        │
│     ├─ gestureListener : IGestureListener.Stub                 │
│     └─ runOnUiThread { Toast + daftar Log Gestur }            │
└──────────────────────────────────────────────────────────────┘
```

**Kenapa callback?** Proses UserService dijalankan lewat `app_process`; ia bukan proses
aplikasi Android normal dan tidak punya window/looper aplikasi, sehingga `Toast`,
`registerReceiver`, dan `getContentResolver` tidak reliable di sana. Karena itu UserService
hanya **mendeteksi** gestur, lalu **mengirim** hasilnya ke aplikasi utama untuk ditampilkan.

---

## 3. Komponen

### 3.1 Shizuku Layer
| File | Peran |
|------|-------|
| `MainActivity.kt` | Init Shizuku, cek izin, `Shizuku.bindUserService()`, `ServiceConnection` |
| `InputUserService.kt` | Implementasi `IInputService.Stub`; berjalan di proses terpisah sebagai shell |
| `IInputService.aidl` | Kontrak IPC utama + method `destroy()` reserved |
| `IGestureListener.aidl` | Kontrak callback (`oneway`) UserService → aplikasi |

### 3.2 Hardware Layer (di dalam UserService)
- Membuka semua `/dev/input/event*`, membaca `struct input_event` 24-byte (arm64, little-endian).
- Filter `type == EV_KEY (0x01)`; mengidentifikasi code One-Tap di antara tombol sistem.

### 3.3 Gesture Layer (di dalam UserService)
- Ukur durasi tekan saat `value == 1` (DOWN) → `value == 0` (UP).
- `duration >= 500ms` → **LONG_CLICK** (langsung).
- `duration < 500ms` → tambah hitungan tap; tunggu jendela **300ms** untuk klik berikutnya.
  - 1 tap → SINGLE_CLICK
  - 2 tap → DOUBLE_CLICK
  - 3 tap → TRIPLE_CLICK
  - >3 tap → MULTI_CLICK_<n>
- Hanya resolver terbaru yang mengirim (generation counter) untuk mencegah gestur duplikat.

### 3.4 UI Layer (aplikasi utama)
- `MainActivity` (berbasis `AppCompatActivity`, tema Material 3 `Theme.OneTapBridge`).
- Layout `activity_main.xml`: toolbar + 3 kartu Material (`Status Shizuku`, `Akses Hardware`,
  `Log Gestur`).
- `GestureLogAdapter` + `item_gesture_log.xml`: daftar log gestur (RecyclerView) — tiap gestur
  pada barisnya sendiri (tidak saling menimpa).
- Hasil gestur ditampilkan sebagai **Toast** sekaligus entri di **daftar Log Gestur**.

---

## 4. Keputusan Desain

| Keputusan | Alasan |
|-----------|--------|
| Shizuku UserService (bukan root) | Memenuhi batasan brief #1–5 (tanpa root/firmware/SELinux) |
| Callback AIDL, Toast di MainActivity | Toast tidak reliable dari proses `app_process` |
| Threshold long=500ms, multi-tap=300ms | Standar Android, terasa natural |
| Reader: satu thread per device input | `read()` blocking; satu loop tak bisa menshare device |
| Parsing 24-byte byte-exact | arm64: `timeval` 16 + `type` 2 + `code` 2 + `value` 4 |
| Auto-detect device & scan code | Mendukung banyak model TECNO tanpa compile ulang |

---

## 5. Ketergantungan & Versi

| Komponen | Versi | Catatan |
|----------|-------|---------|
| `dev.rikka.shizuku:api` | 13.1.5 | Rilis terbaru; tidak bisa di-bump |
| `dev.rikka.shizuku:provider` | 13.1.5 | — |
| Shizuku app (device) | **13.5.4** | ⚠️ WAJIB. 13.6.0 rusak di SoC MediaTek (lihat research-log Log 4) |
| compileSdk / targetSdk | 37 | — |
| minSdk | 26 | — |
| Android device | 16 / SDK 36 | MediaTek MT6878, arm64-v8a |

---

## 6. Rencana Lapisan Berikutnya (belum diimplementasikan)

Sesuai brief §10:

```
├── Action Layer     (App Launcher, Custom Intent, Flashlight, Custom App Actions)
├── Application Profiles (aksi tergantung app foreground)
├── Background Monitoring (reader tetap jalan saat app tidak terlihat)
└── Configuration UI  (status hardware/Shizuku/izin + konfigurasi gestur)
```

Saat ini yang berjalan: UI Layer, Shizuku Layer, Hardware Layer, Gesture Layer.
**Action Layer belum ada** — gestur hanya menampilkan Toast + entri log.

---

## 7. Batasan yang Diketahui

1. **Ketergantungan pada Shizuku 13.5.4.** Update ke versi lebih baru akan mematikan fitur di
   device MediaTek ini.
2. **Shizuku harus dijalankan ulang tiap reboot** (ADB wireless debugging).
3. **Reader hanya berjalan saat aplikasi hidup** (belum ada background service).
4. **Hanya tombol One-Tap** (scan code terdeteksi otomatis) yang ditangani saat ini.
