# OneTap Bridge — Research Log

This document records every research finding in the format:
**Objective · Command/Experiment · Observed Output · Interpretation · Confidence · Next Experiment.**

Last updated: 2026-12-22

---

## Status Summary

| Area | Status |
|------|--------|
| One-Tap button hardware detection | ✅ Confirmed (`/dev/input/event0`, code `605`) |
| Shizuku UserService binding | ✅ Working (after downgrading Shizuku 13.6.0 → 13.5.4) |
| `/dev/input/event0` access without root | ✅ Succeeds from inside the UserService (UID 2000) |
| Button event reading | ✅ Working (`code=605`) |
| Gesture detection (single/double/triple/long) | ✅ Working |
| Callback to app + Toast + log list | ✅ Working |

**Brief milestone reached:** *"Successfully start a Shizuku UserService and open
`/dev/input/event0` from inside that process without root."*

---

## Log 1 — Device & environment fingerprint

- **Objective:** Establish the device baseline (which contradicts the brief's assumptions).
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
  - Android: **16 / SDK 36** (not Android 15 as the brief stated)
  - ABI: `arm64-v8a` (64-bit)
- **Interpretation:** The device is **MediaTek** and runs **Android 16**. Both matter:
  MediaTek triggers the Shizuku bug (see Log 4); arm64v8a determines the `input_event`
  struct alignment (see Log 6).
- **Confidence:** High (direct `getprop` output).
- **Next:** Verify the input device and Shizuku.

---

## Log 2 — Input device discovery

- **Objective:** Confirm the One-Tap button at the Linux input layer.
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
- **Interpretation:** The One-Tap button = `gpio-keys` at `/dev/input/event0`, code `0x025d`
  (decimal **605**). The device is owned by `root:input` mode `0660`, so only a user in the
  `input` group (or root) can open it.
- **Confidence:** High.
- **Next:** Check whether the Shizuku UserService process has the `input` group.

---

## Log 3 — Shizuku environment

- **Objective:** Establish Shizuku status and the privileged identity.
- **Command:**
  ```bash
  adb shell ps -A -o PID,USER,NAME | grep -i shizuku
  adb shell dumpsys package moe.shizuku.privileged.api | grep -E "versionName|versionCode"
  adb shell id
  ```
- **Observed output:**
  - `shizuku_server` runs as user `shell` (UID 2000).
  - Shizuku was **13.6.0** (versionCode 1086) initially; after downgrade it is **13.5.4**
    (versionCode 1049).
  - ADB shell: `uid=2000(shell) ... groups=...,1004(input),... context=u:r:shell:s0`
- **Interpretation:** The Shizuku ADB backend runs as UID 2000 with the `input` group, so in
  theory it can open the input device. However, the UserService failed to start (Log 4).
- **Confidence:** High.
- **Next:** Test the UserService bind and read logcat.

---

## Log 4 — Shizuku UserService fails to start (ROOT CAUSE, Shizuku 13.6.0)

- **Objective:** Explain why `bindUserService()` never calls `onServiceConnected()`.
- **Command:**
  ```bash
  adb logcat -c
  # tap "Test Button Access" in the app, then:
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
- **Interpretation:** This is a MediaTek/Transsion bug already reported upstream
  ([RikkaApps/Shizuku#1198](https://github.com/RikkaApps/Shizuku/issues/1198)).
  The OEM modified `LoadedApk.makeApplicationInner()` to call
  `Application.getProcessName().equals(mPackageName)` as a resource-preload optimization.
  The UserService helper process is started via `app_process` and **never calls
  `ActivityThread.bindApplication()`**, so `ActivityThread.mBoundApplication == null`
  → `Application.getProcessName()` returns `null` → the `.equals()` call throws an NPE →
  `System.exit(1)` **before the `InputUserService` constructor runs**.
  That is why `onServiceConnected()` is never called.
- **Confidence:** **High** — reproduced directly on the device; the stack trace is identical to
  the upstream report. Not a hypothesis.
- **Note:** This is not an OneTap Bridge bug. The AIDL, `UserServiceArgs`, manifest, and
  `ServiceConnection` are all correct (verified against the `api-13.1.5` AAR and the official README).
- **Next:** Look for a Shizuku version not affected by this.

---

## Log 5 — Shizuku version verification & WORKAROUND (downgrade to 13.5.4)

- **Objective:** Confirm no official release carries the fix; find a workaround.
- **Command / Experiment:**
  - Check Maven Central: `dev.rikka.shizuku:api` latest = **13.1.5** (Sep 2023) — already used by the project.
  - Check GitHub tags of `RikkaApps/Shizuku`: latest tag = **v13.6.0** (the broken version).
  - Check the history of `server-shared/.../UserService.java`: **no MediaTek fix commit**.
  - **Downgrade the Shizuku app to 13.5.4**, then re-test.
- **Observed output:**
  - The client API library cannot be bumped (already the newest) → the fix can only be on the
    Shizuku server side.
  - After downgrading to 13.5.4:
    ```text
    I/OneTapUserService: Constructor (Context) executed. UID=2000
    I/OneTapBridge: onServiceConnected: ComponentInfo{.../InputUserService}
    I/OneTapUserService: readLoop: device opened, waiting for events...
    I/OneTapBridge: OPEN /dev/input/event0: SUCCESS
    I/OneTapBridge: Groups: 1004 1007 1011 1015 1028 1078 1079 3001 3002 3003 3006 3009 3011 3012
    I/OneTapBridge: SELinux: u:r:shell:s0
    ```
- **Interpretation:** **Shizuku 13.5.4 does not have this MediaTek bug.** The UserService starts,
  `onServiceConnected` fires, and `/dev/input/event0` can be opened from the shell process
  (UID 2000) **without root**. This is a verified workaround.
- **Confidence:** High (reproduced by the user and re-verified via ADB).
- **Risk:** This workaround is fragile — do not update Shizuku while using this device.
- **Next:** Implement the event reader & gesture detection.

---

## Log 6 — `input_event` struct on arm64

- **Objective:** Ensure byte-exact event parsing (brief Task 5).
- **Analysis:** On arm64 (little-endian), the struct is:
  ```c
  struct input_event {
      struct timeval time;   // two 8-byte longs = 16 bytes
      __u16 type;            // 2 bytes
      __u16 code;            // 2 bytes
      __s32 value;           // 4 bytes
  };
  ```
  Total = **24 bytes**.
- **Interpretation:** Parsing in Kotlin: skip the first 16 bytes (timeval), then read
  `short` type, `short` code, `int` value with `ByteOrder.LITTLE_ENDIAN`.
- **Confidence:** High (verified with real data, see Log 7).
- **Next:** Implement the reader.

---

## Log 7 — Button event reading & gesture detection (SUCCESS)

- **Objective:** Prove the button event is read by the app and all 4 gestures are recognized.
- **Command / Experiment:** Press the physical One-Tap button once, twice, three times, then
  hold it; watch logcat.
- **Observed output:**
  ```text
  I/OneTapUserService: EV_KEY code=605 value=1
  I/OneTapUserService: EV_KEY code=605 value=0
  I/OneTapUserService: Gesture: SINGLE_CLICK
  I/OneTapBridge: Gesture received: SINGLE_CLICK

  I/OneTapUserService: EV_KEY code=605 value=1 / value=0   (2× fast)
  I/OneTapUserService: Gesture: DOUBLE_CLICK
  I/OneTapBridge: Gesture received: DOUBLE_CLICK

  I/OneTapUserService: EV_KEY code=605 value=1 / value=0   (3× fast)
  I/OneTapUserService: Gesture: TRIPLE_CLICK
  I/OneTapBridge: Gesture received: TRIPLE_CLICK

  I/OneTapUserService: EV_KEY code=605 value=1   (@24.005)
  I/OneTapUserService: EV_KEY code=605 value=0   (@25.088, ~1.08s hold)
  I/OneTapUserService: Gesture: LONG_CLICK
  I/OneTapBridge: Gesture received: LONG_CLICK
  ```
- **Interpretation:** The event reader works fully. Single/double/triple/long gestures are all
  detected and the AIDL callback reaches MainActivity (Toast shown).
- **Confidence:** High.
- **Next:** Implement the Action Layer (run real actions per gesture) and/or background monitoring.

---

## Log 8 — Generalizing device & scan-code auto-detection

- **Objective:** Remove the hardcoded `/dev/input/event0` + code 605 so it can potentially run
  on other TECNO models (CAMON 40/50 series).
- **Experiment:** `InputUserService` was rewritten: it scans **all** `/dev/input/event*`, opens
  every readable device, and runs one reader thread per device. System scan codes
  (volume/power/nav) are filtered out via `SYSTEM_KEY_CODES`; unknown scan codes are
  *auto-learned*. Sysfs (`/sys/class/input/...`) and `/proc/bus/input/devices` proved to be
  **inaccessible** from UID 2000 (SELinux), so device-name detection via sysfs is not used.
- **Observed output:**
  ```text
  I/OneTapUserService: startListening: started 7 reader thread(s) for [event0..event6]
  I/OneTapBridge: Openable devices: 7
  I/OneTapUserService: readLoop[/dev/input/event0]: EV_KEY code=605 value=1
  I/OneTapUserService: Gesture: SINGLE_CLICK / DOUBLE_CLICK / LONG_CLICK
  ```
- **Interpretation:** Auto-detection works on the CAMON 40 Pro 5G. The reader receives events
  from the correct device without hardcoding. Opening 7 devices at once is safe (one FD per device).
- **Confidence:** High (verified on device).
- **Note:** Verification on other models is still pending (see `docs/device-compatibility.md`, OI-8).
- **Next:** Fix the duplicate multi-tap race (see Log 9).

---

## Log 9 — Duplicate gesture race fix

- **Objective:** Eliminate the doubled `SINGLE_CLICK` when taps arrive close together.
- **Observed output (before):** `Gesture: SINGLE_CLICK` appeared 2× within ~0.4s.
- **Interpretation:** The old multi-tap resolver had already passed its `sleep` and still sent a
  gesture before the new resolver cancelled it.
- **Fix:** Added a generation counter (`tapGeneration`); only the newest resolver may emit.
- **Confidence:** Medium (logically correct fix; final verification pending a field test).
- **Next:** Verify that one tap → exactly one `SINGLE_CLICK`.

---

## Log 10 — Material 3 UI overhaul

- **Objective:** A more user-friendly UI with a clean layout and clear, non-overlapping output.
- **Experiment:** Replaced the programmatic UI with Material 3 XML layouts:
  `activity_main.xml` (3 cards: Status Shizuku, Hardware Access, Gesture Log),
  `item_gesture_log.xml` + `GestureLogAdapter` (RecyclerView). Theme moved from
  `Theme.Material.Light.NoActionBar` to `Theme.OneTapBridge` (Material3), and `MainActivity`
  became an `AppCompatActivity`.
- **Observed output:**
  - Initially **crashed**: `InflateException: CoordinatorLayout ... Failed to resolve attribute`
    because the layout used Material3 attributes while the manifest used a plain Android theme.
  - After fixing the theme: the UI renders correctly (toolbar, 3 separate cards, no overlapping text).
- **Interpretation:** Material3 components (`MaterialCardView`, `?attr/colorPrimary`) **require**
  a Material3 theme + `AppCompatActivity`. This was the UI crash's root cause.
- **Confidence:** High (verified via UI screenshot).
- **Next:** Verify the gesture log appears in the list & the Clear button works.

---

## Log 11 — Auto-learn bug: touchscreen misread as the button (found via logcat)

- **Objective:** Verify the generalized auto-detect on the real device over a long window.
- **Experiment:** Recorded logcat for a while (`gesture_watch.log`), then pressed/held the button.
- **Observed output:**
  ```text
  I/OneTapUserService: isOneTapCode: auto-learned One-Tap code=330 (0x14a)
  I/OneTapUserService: readLoop[/dev/input/event3]: EV_KEY code=330 value=1
  I/OneTapUserService: Gesture: SINGLE_CLICK
  ...
  I/OneTapUserService: readLoop[/dev/input/event0]: EV_KEY code=605 value=1   (18×)
  ```
- **Interpretation:** The blind auto-learn was wrong: `code 330` is **`BTN_TOUCH`** (finger on the
  touchscreen, `event3` = `mtk-tpd`). It was auto-learned and treated as the One-Tap button, so
  every screen touch fired a gesture. The real button (`code 605`, `event0`) did work (18 hits),
  but the auto-learn polluted the results.
- **Fix:** Removed auto-learn entirely. `isOneTapCode()` now accepts **only** codes explicitly in
  `TARGET_CODES`. For a different model, add its scan code there (guided by
  `docs/device-compatibility.md`).
- **Confidence:** High (proven from a captured log).
- **Next:** Re-verify on device that only `event0`/`605` triggers gestures.

---

## Log 12 — Release build crash (R8) and GitHub Actions CI/CD

- **Objective:** Produce an installable release APK via GitHub Actions and Release.
- **Experiment:**
  - Added `.github/workflows/ci.yml` (build debug APK + artifact) and
    `.github/workflows/release.yml` (build signed release APK on tag, publish GitHub Release).
  - Env-driven release signing in `app/build.gradle.kts` (falls back to debug signing).
  - Published `v1.0.0`, downloaded and installed the APK on the device.
- **Observed output:**
  - Download + checksum verified (SHA256 matched). Install OK.
  - But the release APK **crashed at launch**:
    ```text
    FATAL EXCEPTION: main
    java.lang.IllegalAccessError: Class kotlin.collections.b extended by class m6
      is inaccessible ... androidx.fragment.app...
      at com.example.onetapbridge.MainActivity.onCreate(MainActivity.kt:93)
    ```
- **Interpretation:** The `buildTypes.release.optimization { packageScope = androidx/kotlin/kotlinx }`
  block (AGP aggressive cross-package R8 optimization) rewrote Kotlin collection internals used by
  `androidx.fragment`, breaking the app — **only in release**, not in debug. Classic R8 over-optimization.
- **Fix:** Removed the `optimization {}` block; the release variant now uses the default R8 config
  (`isMinifyEnabled = false`). Verified: the release APK launches without crashing.
- **CI:** Updated actions to current versions (checkout v5, setup-java v6, upload-artifact v7,
  setup-gradle v6) — CI passes green.
- **Confidence:** High (reproduced crash + verified fix on device).
- **Next:** Re-tag as `v1.0.1`; delete the broken `v1.0.0`.

---

## Open Research Questions
1. Why does TECNO expose the One-Tap button as scan code `605`, which has no keylayout mapping?
2. Is the event intentionally excluded from normal Android KeyEvent dispatch?
3. Does TECNO have a proprietary system service handling this button?
4. Can the reader keep running while the app is in the background (Android 16 background limits)?
5. Does the button behave differently when TECNO's original One-Tap feature is enabled?

See also `docs/open-issues.md`.
