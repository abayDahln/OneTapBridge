# OneTap Bridge — Open Issues

A list of unresolved issues. Each item includes: description, impact, status, and plan/next step.

Last updated: 2026-12-22

Status legend: 🔴 Open (blocking) · 🟡 Open (non-blocking) · 🟢 Workaround active · ✅ Done

---

## 🔴 OI-1 — Shizuku 13.6.0 is broken on MediaTek devices

**Status:** 🟢 Workaround active (downgrade to 13.5.4) — root cause not fixed upstream

**Description:**
On Shizuku **13.6.0**, the UserService fails to start on MediaTek devices (including this TECNO
CAMON 40 Pro 5G). The helper process is started via `app_process`, then NPEs in
`LoadedApk.makeApplicationInner()` because the OEM (Transsion) calls
`Application.getProcessName().equals(...)` while `getProcessName()` is `null`
(the helper process never calls `ActivityThread.bindApplication()`).
As a result `System.exit(1)` runs before the UserService constructor →
`onServiceConnected()` is never called.

**Impact:** Total — without the workaround, the button feature does not work at all.

**Evidence:** `docs/research-log.md` Log 4. Upstream issue:
[RikkaApps/Shizuku#1198](https://github.com/RikkaApps/Shizuku/issues/1198).

**Workaround (verified, active):** Downgrade the Shizuku app to **13.5.4**.

**Plan / Next:**
- [ ] Do not update Shizuku while using this device.
- [ ] Watch issue #1198 for an upstream fix release.
- [ ] (Optional) Report TECNO CAM7/MT6878 device data to that issue.
- [ ] (Long term) Detect the Shizuku version in the app and warn when ≥ 13.6.0.

**Note:** The app can in principle **detect** this failure via `Shizuku.peekUserService()` +
a bind timeout, then show a clear message (not implemented — see OI-5).

---

## 🔴 OI-2 — Brief mismatch: the device is Android 16 / MediaTek

**Status:** 🟡 Open (documentation)

**Description:** The brief states Android 15 (implicitly non-MediaTek). Reality:
Android **16 / SDK 36**, SoC **MediaTek MT6878**.

**Impact:** The brief's assumption of "Android 15 / TECNO-specific" misled the early investigation;
the deciding factor is **MediaTek**.

**Plan:** Update `PROJECT_BRIEF.md` (or keep this note) so it stays consistent. Not done yet.

---

## 🟡 OI-3 — Reader does not run while the app is in the background

**Status:** 🟡 Open

**Description:** Currently `startListening()` is called from `onServiceConnected`, and the reader
lives while the app process runs. When the app is closed/backgrounded and the process is killed,
the reader (and the UserService) stop too.

**Impact:** The button only works while the app is open.

**Plan / Next:**
- [ ] Evaluate a foreground service to keep the reader alive.
- [ ] Consider the daemon mode of `UserServiceArgs` (`.daemon(true)`).
- [ ] Mind Android 16 background execution limits.

---

## 🟡 OI-4 — Action Layer not implemented

**Status:** 🟡 Open

**Description:** Gestures only show a Toast + a log entry. There are no real actions yet
(launch app, turn on the flashlight, send an intent, etc.).

**Plan / Next:**
- [ ] Define an action per gesture.
- [ ] Implement launcher/custom intent/flashlight per brief §10–11.

---

## 🟡 OI-5 — No bind-failure detection / hanging UX

**Status:** 🟡 Open

**Description:** If a bind fails (e.g. Shizuku too new / MediaTek bug), the UI just shows
"Connecting UserService…" indefinitely.

**Plan / Next:**
- [ ] Add a timeout to `bindUserService`.
- [ ] Use `Shizuku.peekUserService(args, conn)` to check the service status.
- [ ] Show a clear diagnostic message to the user.

---

## 🟡 OI-6 — Gesture thresholds hardcoded

**Status:** 🟡 Open

**Description:** `LONG_PRESS_MS = 500` and `MULTI_TAP_MS = 300` are constants in
`InputUserService`. Not configurable yet.

**Plan:** Move them to settings when the configuration UI is built (brief §11).

---

## 📱 OI-8 — Cross-model compatibility (TECNO CAMON)

**Status:** 🟡 Open (needs per-device verification)

**Description:** The project was tested on the TECNO CAMON 40 Pro 5G. Other models (CAMON 40,
40 Pro, 40 Premier, 50, 50 Pro, 50 Ultra) are **not verified**. Two things must match:

1. **MediaTek chipset** → the Shizuku 13.5.4 workaround applies (likely most MediaTek CAMONs).
2. **The One-Tap button connected to the Linux input** with a specific scan code. The device node
   (`event0` vs `eventN`) and the scan code **may differ** per model.

**Already handled in code (generalization):**
- The device is **no longer hardcoded** to `event0` — it now auto-detects all `/dev/input/event*`.
- The button is identified by its **known scan code** in `TARGET_CODES` (currently `{605}`).
- ⚠️ Blind "auto-learn" was **removed** after it misread the touchscreen (`BTN_TOUCH=330`) as the
  button — see OI-10. For a new model, add its scan code to `TARGET_CODES`.

**Plan / Next:**
- [ ] Verify each model with ADB: `getevent -pl` and `getevent -lt`.
- [ ] If a model uses a different scan code, add it to `TARGET_CODES` or rely on auto-learn.
- [ ] Document per-model results (see `docs/device-compatibility.md`).

**Verified working:**
- ✅ TECNO CAMON 40 Pro 5G (CM7, MT6878): `/dev/input/event0` `gpio-keys`, code `605`.

**Not yet verified:** CAMON 40, 40 Pro, 40 Premier, 50, 50 Pro, 50 Ultra.

---

## 🟡 OI-9 — Duplicate gesture when taps arrive close together (resolver race)

**Status:** ✅ Done (fix applied; final field verification pending)

**Description:** In the early multi-tap version, `SINGLE_CLICK` appeared 2× when taps arrived very
close together. Cause: the old resolver thread had already passed `sleep` and still emitted a
gesture before the new resolver cancelled it.

**Resolution:** Added a generation counter (`tapGeneration`); only the newest resolver may emit.
See `InputUserService.scheduleTapResolution()`.

---

## ✅ OI-7 — `bindUserService()` does not trigger `onServiceConnected()`

**Status:** ✅ Done

**Description:** The original blocking issue. Cause: OI-1 (the MediaTek Shizuku bug), **not** an
app code bug. The AIDL/`UserServiceArgs`/manifest/`ServiceConnection` were already correct.

**Resolution:** Downgrade Shizuku to 13.5.4 → `onServiceConnected` fires. See research-log Log 4–5.

---

## ✅ OI-10 — Auto-learn misread the touchscreen as the One-Tap button

**Status:** ✅ Done

**Description:** The generalized reader used a blind "auto-learn": any unknown `EV_KEY` code was
treated as the One-Tap button. This made `code 330` (`BTN_TOUCH`, the touchscreen on `event3`)
fire gestures on every screen touch.

**Evidence:** `docs/research-log.md` Log 11.

**Resolution:** Auto-learn removed. `isOneTapCode()` accepts only codes explicitly listed in
`TARGET_CODES` (`{605}`). To support another model, add its scan code there.

---

## ✅ OI-11 — Release build crashed at launch (R8 over-optimization)

**Status:** ✅ Done

**Description:** The release APK crashed with
`IllegalAccessError: Class kotlin.collections.b extended by class m6 is inaccessible ... androidx.fragment.app`.
Cause: `buildTypes.release.optimization { packageScope = androidx/kotlin/kotlinx }` (AGP aggressive
cross-package R8 optimization) rewrote Kotlin collection internals used by `androidx.fragment`.

**Evidence:** `docs/research-log.md` Log 12.

**Resolution:** The `optimization {}` block was removed; the release variant uses the default R8
configuration. Fixed release published as **v1.0.1**; the broken **v1.0.0** was deleted.
