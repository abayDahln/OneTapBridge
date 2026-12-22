# OneTap Bridge — Architecture

This document describes the actual (not target) technical architecture, what already works, and
the plan for the next layers.

Last updated: 2026-12-22

---

## 1. Overview

OneTap Bridge is an experimental Android app that reads the physical orange **One-Tap** button on
the TECNO CAMON 40 Pro 5G. This button is **not** exposed as a normal Android `KeyEvent`; it only
exists as a Linux input event at `/dev/input/event0` (device `gpio-keys`, scan code `605`).

Because `/dev/input/event0` is owned by `root:input` mode `0660`, a normal app cannot open it.
The app uses a **Shizuku UserService** to run code with the identity of `shell` (UID 2000), which
is a member of the `input` group — **without root**.

---

## 2. Actual Data Flow (what already works)

```
┌──────────────────────────────────────────────────────────────┐
│ One-Tap button hardware                                        │
│   /dev/input/event0 (gpio-keys, code 0x025d=605)              │
└───────────────────────────┬──────────────────────────────────┘
                            │ EV_KEY: type=1 code=605 value=0|1
                            ▼
┌──────────────────────────────────────────────────────────────┐
│ UserService process (com.example.onetapbridge:input)          │
│ identity: UID 2000 (shell), SELinux u:r:shell:s0, input group │
│                                                                │
│   InputUserService (IInputService.Stub)                        │
│     ├─ testInputAccess()   : check device access (diagnostics)│
│     ├─ startListening()    : open devices + spawn reader threads│
│     ├─ readLoop()          : read 24-byte input_event          │
│     ├─ parseEvent()        : ByteBuffer LITTLE_ENDIAN          │
│     └─ gesture detector    : single/double/triple/long         │
└───────────────────────────┬──────────────────────────────────┘
                            │ AIDL callback: IGestureListener.onGesture(String)
                            ▼
┌──────────────────────────────────────────────────────────────┐
│ Main app process (com.example.onetapbridge)                   │
│                                                                │
│   MainActivity                                                │
│     ├─ ServiceConnection → inputService                        │
│     ├─ gestureListener : IGestureListener.Stub                 │
│     └─ runOnUiThread { Toast + gesture log list }             │
└──────────────────────────────────────────────────────────────┘
```

**Why a callback?** The UserService process is started via `app_process`; it is not a normal
Android application process and has no app window/looper, so `Toast`, `registerReceiver`, and
`getContentResolver` are not reliable there. Therefore the UserService only **detects** gestures
and **sends** the result to the main app for display.

---

## 3. Components

### 3.1 Shizuku Layer
| File | Role |
|------|------|
| `MainActivity.kt` | Init Shizuku, check permission, `Shizuku.bindUserService()`, `ServiceConnection` |
| `InputUserService.kt` | `IInputService.Stub` implementation; runs in a separate process as shell |
| `IInputService.aidl` | Main IPC contract + reserved `destroy()` method |
| `IGestureListener.aidl` | Callback contract (`oneway`) UserService → app |

### 3.2 Hardware Layer (inside the UserService)
- Opens all `/dev/input/event*`, reads `struct input_event` 24 bytes (arm64, little-endian).
- Filters `type == EV_KEY (0x01)`; identifies the One-Tap code among system-coded keys.

### 3.3 Gesture Layer (inside the UserService)
- Measures press duration from `value == 1` (DOWN) → `value == 0` (UP).
- `duration >= 500ms` → **LONG_CLICK** (immediate).
- `duration < 500ms` → count the tap; wait a **300ms** window for the next click.
  - 1 tap → SINGLE_CLICK
  - 2 taps → DOUBLE_CLICK
  - 3 taps → TRIPLE_CLICK
  - >3 taps → MULTI_CLICK_<n>
- Only the newest tap resolver emits (generation counter) to avoid duplicate gestures.

### 3.4 UI Layer (main app)
- `MainActivity` (based on `AppCompatActivity`, Material 3 theme `Theme.OneTapBridge`).
- Layout `activity_main.xml`: toolbar + 3 Material cards (`Status Shizuku`, `Hardware Access`,
  `Gesture Log`).
- `GestureLogAdapter` + `item_gesture_log.xml`: gesture log list (RecyclerView) — each gesture on
  its own row (no overlap).
- Gesture results are shown as both a **Toast** and an entry in the **Gesture Log** list.

---

## 4. Design Decisions

| Decision | Reason |
|----------|--------|
| Shizuku UserService (not root) | Meets brief constraints #1–5 (no root/firmware/SELinux) |
| AIDL callback, Toast in MainActivity | Toast is unreliable from the `app_process` |
| Long=500ms, multi-tap=300ms | Android standard, feels natural |
| Scanner thread: one per input device | `read()` blocks; a device can't be shared by one loop |
| Byte-exact 24-byte parsing | arm64: `timeval` 16 + `type` 2 + `code` 2 + `value` 4 |
| Auto-detect devices & scan code | Supports multiple TECNO models without recompiling |

---

## 5. Dependencies & Versions

| Component | Version | Note |
|-----------|---------|------|
| `dev.rikka.shizuku:api` | 13.1.5 | Latest release; cannot be bumped |
| `dev.rikka.shizuku:provider` | 13.1.5 | — |
| Shizuku app (device) | **13.5.4** | ⚠️ REQUIRED. 13.6.0 is broken on MediaTek (see research-log Log 4) |
| compileSdk / targetSdk | 37 | — |
| minSdk | 26 | — |
| Android device | 16 / SDK 36 | MediaTek MT6878, arm64-v8a |

---

## 6. Planned Next Layers (not implemented)

Per brief §10:

```
├── Action Layer     (App Launcher, Custom Intent, Flashlight, Custom App Actions)
├── Application Profiles (action depends on the foreground app)
├── Background Monitoring (reader keeps running while the app is not visible)
└── Configuration UI  (hardware/Shizuku/permission status + gesture configuration)
```

Currently implemented: UI Layer, Shizuku Layer, Hardware Layer, Gesture Layer.
**The Action Layer does not exist yet** — gestures only show a Toast + a log entry.

---

## 7. Known Limitations

1. **Depends on Shizuku 13.5.4.** Updating to a newer version will break the feature on this
   MediaTek device.
2. **Shizuku must be restarted after every reboot** (ADB wireless debugging).
3. **The reader only runs while the app is alive** (no background service yet).
4. **Only the One-Tap button** (auto-detected scan code) is handled today.
