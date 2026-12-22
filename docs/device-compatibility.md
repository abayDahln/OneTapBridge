# OneTap Bridge — Device Compatibility

A guide to verifying whether a TECNO (or other MediaTek) device is compatible with OneTap Bridge.
Use this checklist per model.

Last updated: 2026-12-22

---

## Why verify per device

There are two conditions, and both must be met:

1. **MediaTek chipset** → triggers the Shizuku UserService bug (needs Shizuku 13.5.4). If the
   chipset is Qualcomm/Unisoc, behavior may differ (it might not need the downgrade at all).
2. **The One-Tap button is connected to a Linux input device** (`gpio-keys` or similar) with a
   particular scan code. The node number (`event0`/`eventN`) and the scan code **may differ per
   model**.

OneTap Bridge is already flexible:
- It auto-detects **all** `/dev/input/event*` (not hardcoded to `event0`).
- It filters system scan codes (volume/power/nav) and auto-learns unknown button scan codes.

---

## Verification checklist

### 0. Preparation
- [ ] Device connected via ADB: `adb devices` lists the device.
- [ ] Shizuku installed & running (version **13.5.4** for MediaTek).
- [ ] OneTap Bridge installed: `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

### 1. Identify chipset & OS
```bash
adb shell getprop ro.board.platform        # e.g. mt6878 = MediaTek
adb shell getprop ro.product.model         # e.g. TECNO_CM7
adb shell getprop ro.build.version.sdk     # e.g. 36
```
- [ ] Record the chipset. If **mt6xxx / mtk / MediaTek** → use Shizuku 13.5.4.

### 2. Find the One-Tap device & its scan code
```bash
adb shell getevent -pl
```
- [ ] Look for a `gpio-keys` device (or similarly named) and **record its `event` number**.
- [ ] Record the `KEY (0001)` list — watch for the "odd" code (not KEY_VOLUME/POWER/etc.).

Already verified example (CAMON 40 Pro 5G):
```text
add device 6: /dev/input/event0
  name:     "gpio-keys"
    KEY (0001): 025d
```

### 3. Confirm the scan code by pressing the button
```bash
adb shell getevent -lt /dev/input/event0      # replace the event number with step 2's result
```
- [ ] Press the One-Tap button → note the `EV_KEY <code> DOWN/UP` lines.
- [ ] Compare `<code>` with `TARGET_CODES` in `InputUserService.kt`.

### 4. Run the app
- [ ] Open OneTap Bridge → **Authorize Shizuku**.
- [ ] Tap **Test Button Access** → confirm "UserService connected".
- [ ] Press the button: single, double, triple, long → check that a Toast appears (and a log entry).
- [ ] If needed, watch the log:
  ```bash
  adb logcat | grep -E "OneTapUserService|OneTapBridge"
  ```
  Look for: `readLoop[...]: EV_KEY code=<code>` and `Gesture: <GESTURE>`.

---

## Per-model results table

| Model | Chipset | Android | Device node | Scan code | Status |
|-------|---------|---------|-------------|-----------|--------|
| CAMON 40 Pro 5G (CM7) | MT6878 | 16 (36) | `/dev/input/event0` (`gpio-keys`) | 605 (`0x025d`) | ✅ Verified |
| CAMON 40 | ? | ? | ? | ? | ⬜ Not tested |
| CAMON 40 Pro | ? | ? | ? | ? | ⬜ Not tested |
| CAMON 40 Premier | ? | ? | ? | ? | ⬜ Not tested |
| CAMON 50 | ? | ? | ? | ? | ⬜ Not tested |
| CAMON 50 Pro | ? | ? | ? | ? | ⬜ Not tested |
| CAMON 50 Ultra | ? | ? | ? | ? | ⬜ Not tested |

Fill in the table after running the checklist on each model.

---

## If the button is detected but gestures are wrong/missing

1. **Different scan code** → add it to `TARGET_CODES` in `InputUserService.kt`
   (or let auto-learn recognize it — check the log for `auto-learned One-Tap code=...`).
2. **Button on a non-gpio-keys device** → make sure its `event` node is in the auto-detect list
   (all `/dev/input/event*` are already scanned automatically).
3. **Non-MediaTek chipset** → try the latest Shizuku; the bug in OI-1 is MediaTek-specific.

See [`open-issues.md`](open-issues.md) → OI-8 for the compatibility status.
