# OneTap Bridge — Research Log (ID)

Dokumen ini mencatat setiap temuan riset dengan format:
**Objective · Command/Experiment · Observed Output · Interpretation · Confidence · Next Experiment.**

Terakhir diperbarui: 2026-12-22

> 🇬🇧 English version: [`../research-log.md`](../research-log.md)

---

## Ringkasan Status

| Area | Status |
|------|--------|
| Deteksi hardware tombol One-Tap | ✅ Terkonfirmasi (`/dev/input/event0`, code `605`) |
| Shizuku UserService binding | ✅ Berfungsi (setelah downgrade Shizuku 13.6.0 → 13.5.4) |
| Akses `/dev/input/event0` tanpa root | ✅ Berhasil dari dalam UserService (UID 2000) |
| Pembacaan event tombol | ✅ Berfungsi (`code=605`) |
| Deteksi gestur (single/double/triple/long) | ✅ Berfungsi |
| Callback ke aplikasi + Toast + daftar log | ✅ Berfungsi |

**Milestone brief tercapai:** *"Successfully start a Shizuku UserService and open `/dev/input/event0`
from inside that process without root."*

---

## Log 1 — Fingerprint device & environment

- **Objective:** Menetapkan baseline perangkat (bertentangan dengan asumsi brief).
- **Command:**
  ```bash
  adb shell getprop ro.board.platform      # mt6878
  adb shell getprop ro.product.model       # TECNO CM7
  adb shell getprop ro.build.version.sdk   # 36
  adb shell getprop ro.build.display.id    # CM7-16.3.0.155SP08(OP005PF001AZ)
  adb shell getprop ro.product.cpu.abi     # arm64-v8a
  ```
- **Observed output:**
  - SoC: **MediaTek MT6878** (Dimensity)
  - Model: TECNO CM7 (TECNO CAMON 40 Pro 5G)
  - Android: **16 / SDK 36** (bukan Android 15 seperti tertulis di brief)
  - ABI: `arm64-v8a` (64-bit)
- **Interpretation:** Perangkat adalah **MediaTek** dan berjalan **Android 16**. Keduanya relevan:
  MediaTek memicu bug Shizuku (Log 4); arm64v8a menentukan alignment `input_event` (Log 6).
- **Confidence:** Tinggi (output langsung dari `getprop`).
- **Next:** Verifikasi input device dan Shizuku.

---

## Log 2 — Input device discovery

- **Objective:** Mengonfirmasi tombol One-Tap pada Linux input layer.
- **Command:**
  ```bash
  adb shell getevent -pl
  adb shell ls -la /dev/input/
  ```
- **Observed output:**
  ```text
  add device 6: /dev/input/event0
    name:     "gpio-keys"
      KEY (0001): 025d

  crw-rw---- 1 root input 13, 64 event0
  ```
- **Interpretation:** Tombol One-Tap = `gpio-keys` di `/dev/input/event0`, kode `0x025d`
  (desimal **605**). Device dimiliki `root:input` mode `0660`, jadi hanya user dengan grup `input`
  (atau root) yang bisa membukanya.
- **Confidence:** Tinggi.
- **Next:** Cek apakah proses Shizuku UserService punya grup `input`.

---

## Log 3 — Shizuku environment

- **Objective:** Menetapkan status Shizuku dan identitas privileged.
- **Command:**
  ```bash
  adb shell ps -A -o PID,USER,NAME | grep -i shizuku
  adb shell dumpsys package moe.shizuku.privileged.api | grep -E "versionName|versionCode"
  adb shell id
  ```
- **Observed output:**
  - `shizuku_server` berjalan sebagai user `shell` (UID 2000).
  - Awalnya Shizuku **13.6.0** (versionCode 1086); setelah downgrade menjadi **13.5.4**
    (versionCode 1049).
  - ADB shell: `uid=2000(shell) ... groups=...,1004(input),... context=u:r:shell:s0`
- **Interpretation:** Backend ADB Shizuku berjalan sebagai UID 2000 dengan grup `input`, secara
  teori mampu membuka device input. Namun UserService gagal start (Log 4).
- **Confidence:** Tinggi.
- **Next:** Uji bind UserService dan baca logcat.

---

## Log 4 — Shizuku UserService gagal start (ROOT CAUSE, Shizuku 13.6.0)

- **Objective:** Menjelaskan kenapa `bindUserService()` tidak pernah memanggil `onServiceConnected()`.
- **Command:**
  ```bash
  adb logcat -c
  # tekan "Tes Akses Tombol" di app, lalu:
  adb logcat -d -v time | Select-String "ShizukuServiceStarter|LoadedApk|System.exit"
  ```
- **Observed output:**
  ```text
  I/OneTapBridge: Calling Shizuku.bindUserService()
  I/UserServiceManager: New service record com.example.onetapbridge:onetap-input ... version=4, daemon=false
  I/OneTapBridge: Shizuku.bindUserService returned without exception
  I/ShizukuServiceStarter: starting service com.example.onetapbridge/...InputUserService...
  W/ShizukuServiceStarter: unable to start service com.example.onetapbridge/...InputUserService...
  W/ShizukuServiceStarter: java.lang.reflect.InvocationTargetException
  W/ShizukuServiceStarter:   at rikka.shizuku.Vr.a(SourceFile:209)
  W/ShizukuServiceStarter:   at moe.shizuku.starter.ServiceStarter.main(SourceFile:14)
  W/ShizukuServiceStarter: Caused by: java.lang.NullPointerException: Attempt to invoke
      virtual method 'boolean java.lang.Object.equals(java.lang.Object)' on a null object reference
  W/ShizukuServiceStarter:   at android.app.LoadedApk.makeApplicationInner(LoadedApk.java:1536)
  W/ShizukuServiceStarter:   at android.app.LoadedApk.makeApplication(LoadedApk.java:1433)
  I/com.example.onetapbridge:input: System.exit called, status: 1
  I/AndroidRuntime: VM exiting with result code 1.
  ```
- **Interpretation:** Ini adalah bug MediaTek/Transsion yang sudah dilaporkan resmi
  ([RikkaApps/Shizuku#1198](https://github.com/RikkaApps/Shizuku/issues/1198)).
  OEM memodifikasi `LoadedApk.makeApplicationInner()` untuk memanggil
  `Application.getProcessName().equals(mPackageName)` sebagai optimasi preload resource.
  Proses helper UserService dijalankan lewat `app_process` dan **tidak pernah memanggil
  `ActivityThread.bindApplication()`**, sehingga `ActivityThread.mBoundApplication == null`
  → `Application.getProcessName()` mengembalikan `null` → panggilan `.equals()` NPE →
  `System.exit(1)` **sebelum constructor `InputUserService` dijalankan**.
  Karena itu `onServiceConnected()` tidak pernah dipanggil.
- **Confidence:** **Tinggi** — direproduksi langsung di perangkat, stack trace persis sama dengan
  laporan upstream. Bukan dugaan.
- **Catatan:** Bukan bug aplikasi OneTap Bridge. Kode AIDL, `UserServiceArgs`, manifest, dan
  `ServiceConnection` sudah benar (diverifikasi terhadap AAR `api-13.1.5` dan README resmi).
- **Next:** Cari versi Shizuku yang belum terpengaruh.

---

## Log 5 — Verifikasi versi Shizuku & WORKAROUND (downgrade ke 13.5.4)

- **Objective:** Memastikan tidak ada rilis resmi yang membawa perbaikan; menemukan workaround.
- **Command / Experiment:**
  - Cek Maven Central: `dev.rikka.shizuku:api` versi terbaru = **13.1.5** (Sept 2023) — sudah dipakai proyek.
  - Cek GitHub tags `RikkaApps/Shizuku`: tag terbaru = **v13.6.0** (versi yang rusak).
  - Cek history `server-shared/.../UserService.java`: **tidak ada commit perbaikan MediaTek**.
  - **Downgrade Shizuku app ke 13.5.4**, lalu tes ulang.
- **Observed output:**
  - API client library tidak bisa di-bump (sudah versi terbaru) → perbaikan hanya bisa di sisi
    server Shizuku.
  - Setelah downgrade ke 13.5.4:
    ```text
    I/OneTapUserService: Constructor (Context) executed. UID=2000
    I/OneTapBridge: onServiceConnected: ComponentInfo{.../InputUserService}
    I/OneTapUserService: readLoop: device opened, waiting for events...
    I/OneTapBridge: OPEN /dev/input/event0: SUCCESS
    I/OneTapBridge: Groups: 1004 1007 1011 1015 1028 1078 1079 3001 3002 3003 3006 3009 3011 3012
    I/OneTapBridge: SELinux: u:r:shell:s0
    ```
- **Interpretation:** **Shizuku 13.5.4 tidak memiliki bug MediaTek ini.** UserService berhasil
  start, `onServiceConnected` jalan, dan `/dev/input/event0` bisa dibuka dari proses shell
  (UID 2000) **tanpa root**. Ini workaround yang terverifikasi.
- **Confidence:** Tinggi (berhasil direproduksi oleh user & diverifikasi ulang via ADB).
- **Risiko:** Workaround ini rapuh — jangan update Shizuku selama device ini dipakai.
- **Next:** Implementasi pembaca event & deteksi gestur.

---

## Log 6 — Struktur `input_event` arm64

- **Objective:** Memastikan parsing event byte-exact (brief Task 5).
- **Analysis:** Pada arm64 (little-endian), struktur:
  ```c
  struct input_event {
      struct timeval time;   // dua long 8-byte = 16 byte
      __u16 type;            // 2 byte
      __u16 code;            // 2 byte
      __s32 value;           // 4 byte
  };
  ```
  Total = **24 byte**.
- **Interpretation:** Parsing di Kotlin: lompati 16 byte pertama (timeval), lalu baca
  `short` type, `short` code, `int` value dengan `ByteOrder.LITTLE_ENDIAN`.
- **Confidence:** Tinggi (diverifikasi dengan data nyata, lihat Log 7).
- **Next:** Implementasi reader.

---

## Log 7 — Pembacaan event tombol & deteksi gestur (BERHASIL)

- **Objective:** Membuktikan event tombol terbaca aplikasi dan 4 gestur dikenali.
- **Command / Experiment:** Tekan tombol fisik One-Tap sekali, dobel, tripel, lalu tahan lama;
  pantau logcat.
- **Observed output:**
  ```text
  I/OneTapUserService: EV_KEY code=605 value=1
  I/OneTapUserService: EV_KEY code=605 value=0
  I/OneTapUserService: Gesture: SINGLE_CLICK
  I/OneTapBridge: Gesture received: SINGLE_CLICK

  I/OneTapUserService: EV_KEY code=605 value=1 / value=0   (2× cepat)
  I/OneTapUserService: Gesture: DOUBLE_CLICK
  I/OneTapBridge: Gesture received: DOUBLE_CLICK

  I/OneTapUserService: EV_KEY code=605 value=1 / value=0   (3× cepat)
  I/OneTapUserService: Gesture: TRIPLE_CLICK
  I/OneTapBridge: Gesture received: TRIPLE_CLICK

  I/OneTapUserService: EV_KEY code=605 value=1   (@24.005)
  I/OneTapUserService: EV_KEY code=605 value=0   (@25.088, durasi ~1.08s)
  I/OneTapUserService: Gesture: LONG_CLICK
  I/OneTapBridge: Gesture received: LONG_CLICK
  ```
- **Interpretation:** Reader event berfungsi penuh. Gestur single/double/triple/long semuanya
  terdeteksi dan callback AIDL sampai ke MainActivity (Toast ditampilkan).
- **Confidence:** Tinggi.
- **Next:** Implementasi Action Layer (jalankan aksi nyata per gestur) dan/atau background monitoring.

---

## Log 8 — Generalisasi auto-detect device & scan code

- **Objective:** Membuat kode tidak hardcoded ke `/dev/input/event0` + code 605, agar
  berpotensi jalan di model TECNO lain (CAMON 40/50 series).
- **Experiment:** `InputUserService` ditulis ulang: memindai **semua** `/dev/input/event*`,
  membuka tiap device yang bisa dibaca, dan menjalankan satu reader thread per device.
  Scan code sistem (volume/power/nav) difilter lewat `SYSTEM_KEY_CODES`; scan code tak dikenal
  di-*auto-learn*. Sysfs (`/sys/class/input/...`) dan `/proc/bus/input/devices` terbukti
  **tidak dapat diakses** dari UID 2000 (SELinux), jadi deteksi nama device via sysfs tidak dipakai.
- **Observed output:**
  ```text
  I/OneTapUserService: startListening: started 7 reader thread(s) for [event0..event6]
  I/OneTapBridge: Openable devices: 7
  I/OneTapUserService: readLoop[/dev/input/event0]: EV_KEY code=605 value=1
  I/OneTapUserService: Gesture: SINGLE_CLICK / DOUBLE_CLICK / LONG_CLICK
  ```
- **Interpretation:** Auto-detect berfungsi di CAMON 40 Pro 5G. Reader menerima event dari
  device yang benar tanpa hardcode. Membuka 7 device sekaligus aman (satu FD per device).
- **Confidence:** Tinggi (terverifikasi di device).
- **Catatan:** Verifikasi model lain masih perlu (lihat `docs/id/device-compatibility.md`, OI-8).
- **Next:** Perbaikan race multi-tap (lihat Log 9).

---

## Log 9 — Perbaikan race gestur duplikat

- **Objective:** Menghilangkan `SINGLE_CLICK` ganda saat tap datang berdekatan.
- **Observed output (sebelum):** `Gesture: SINGLE_CLICK` muncul 2× dalam ~0.4 detik.
- **Interpretation:** Resolver multi-tap lama sudah melewati `sleep` dan tetap mengirim gestur
  sebelum resolver baru membatalkannya.
- **Fix:** Ditambahkan nomor generasi (`tapGeneration`); hanya resolver terbaru yang boleh emit.
- **Confidence:** Sedang (perbaikan logis; verifikasi akhir menunggu tes lapangan).
- **Next:** Verifikasi bahwa satu tap → tepat satu `SINGLE_CLICK`.

---

## Log 10 — Perombakan UI Material 3

- **Objective:** UI yang lebih ramah pengguna, layout rapi, output jelas & tidak saling menimpa.
- **Experiment:** Ganti UI programatik dengan layout XML Material 3:
  `activity_main.xml` (3 kartu: Status Shizuku, Akses Hardware, Log Gestur),
  `item_gesture_log.xml` + `GestureLogAdapter` (RecyclerView). Tema pindah dari
  `Theme.Material.Light.NoActionBar` ke `Theme.OneTapBridge` (Material3), dan `MainActivity`
  menjadi `AppCompatActivity`.
- **Observed output:**
  - Awalnya **crash**: `InflateException: CoordinatorLayout ... Failed to resolve attribute`
    karena layout memakai atribut Material3 tapi manifest memakai tema Android polos.
  - Setelah tema diperbaiki: UI tampil benar (toolbar, 3 kartu terpisah, teks tidak menimpa).
- **Interpretation:** Komponen Material3 (`MaterialCardView`, `?attr/colorPrimary`) **wajib**
  pakai tema Material3 + `AppCompatActivity`. Ini akar penyebab crash UI.
- **Confidence:** Tinggi (terverifikasi via screenshot UI).
- **Next:** Verifikasi log gestur muncul di daftar & tombol Hapus berfungsi.

---

## Log 11 — Bug auto-learn: sentuhan layar disalahartikan sebagai tombol (ditemukan via logcat)

- **Objective:** Memverifikasi auto-detect yang digeneralisasi di device nyata dalam jendela panjang.
- **Experiment:** Merekam logcat beberapa lama (`gesture_watch.log`), lalu menekan/menahan tombol.
- **Observed output:**
  ```text
  I/OneTapUserService: isOneTapCode: auto-learned One-Tap code=330 (0x14a)
  I/OneTapUserService: readLoop[/dev/input/event3]: EV_KEY code=330 value=1
  I/OneTapUserService: Gesture: SINGLE_CLICK
  ...
  I/OneTapUserService: readLoop[/dev/input/event0]: EV_KEY code=605 value=1   (18×)
  ```
- **Interpretation:** Auto-learn membabi buta salah: `code 330` adalah **`BTN_TOUCH`** (jari di
  touchscreen, `event3` = `mtk-tpd`). Code itu ikut di-auto-learn dan dianggap tombol One-Tap,
  sehingga setiap sentuhan layar memicu gestur. Tombol asli (`code 605`, `event0`) memang bekerja
  (18 kemunculan), tapi auto-learn mengotori hasil.
- **Fix:** Auto-learn dihapus total. `isOneTapCode()` sekarang hanya menerima code yang eksplisit
  ada di `TARGET_CODES`. Untuk model lain, tambahkan scan code-nya di sana (dipandu
  `docs/id/device-compatibility.md`).
- **Confidence:** Tinggi (terbukti dari log yang terekam).
- **Next:** Verifikasi ulang di device bahwa hanya `event0`/`605` yang memicu gestur.

---

## Log 12 — Crash build release (R8) dan CI/CD GitHub Actions

- **Objective:** Menghasilkan APK release yang bisa dipasang lewat GitHub Actions dan Release.
- **Experiment:**
  - Menambahkan `.github/workflows/ci.yml` (build APK debug + artifact) dan
    `.github/workflows/release.yml` (build APK release ter-sign saat tag, publish GitHub Release).
  - Signing release berbasis env di `app/build.gradle.kts` (fallback ke debug signing).
  - Mempublikasikan `v1.0.0`, mengunduh dan memasang APK di device.
- **Observed output:**
  - Unduhan + checksum terverifikasi (SHA256 cocok). Install OK.
  - Tapi APK release **crash saat diluncurkan**:
    ```text
    FATAL EXCEPTION: main
    java.lang.IllegalAccessError: Class kotlin.collections.b extended by class m6
      is inaccessible ... androidx.fragment.app...
      at com.example.onetapbridge.MainActivity.onCreate(MainActivity.kt:93)
    ```
- **Interpretation:** Blok `buildTypes.release.optimization { packageScope = androidx/kotlin/kotlinx }`
  (optimasi lintas-paket agresif R8 dari AGP) menulis ulang internal koleksi Kotlin yang dipakai
  `androidx.fragment`, sehingga aplikasi rusak — **hanya di release**, bukan di debug. Over-optimization R8 klasik.
- **Fix:** Blok `optimization {}` dihapus; variant release kini memakai konfigurasi R8 default
  (`isMinifyEnabled = false`). Terverifikasi: APK release berjalan tanpa crash.
- **CI:** Action diperbarui ke versi terkini (checkout v5, setup-java v6, upload-artifact v7,
  setup-gradle v6) — CI hijau.
- **Confidence:** Tinggi (crash direproduksi + fix diverifikasi di device).
- **Next:** Tag ulang sebagai `v1.0.1`; hapus `v1.0.0` yang rusak.

---

## Pertanyaan Riset yang Masih Terbuka
1. Kenapa TECNO mengekspos tombol One-Tap sebagai scan code `605` yang tidak ter-map di keylayout?
2. Apakah event ini sengaja dikecualikan dari dispatch KeyEvent Android normal?
3. Apakah TECNO punya system service proprietary untuk tombol ini?
4. Bisakah reader tetap jalan saat aplikasi di background (batasan eksekusi background Android 16)?
5. Apakah tombol berperilaku beda saat fitur One-Tap orisinal TECNO aktif?

Lihat juga `docs/id/open-issues.md`.
