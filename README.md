<div align="center">

<img src="assets/logo/onetap-logo.png" alt="OneTap Bridge logo" width="140" height="140" />

# OneTap Bridge

[![CI](https://github.com/abayDahln/OneTapBridge/actions/workflows/ci.yml/badge.svg)](https://github.com/abayDahln/OneTapBridge/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/abayDahln/OneTapBridge)](https://github.com/abayDahln/OneTapBridge/releases/latest)

Make the physical orange **One-Tap button** on the **TECNO CAMON 40 Pro 5G** programmable by
third-party apps — **without root**, without firmware modification, and without touching system
partitions.

</div>

The button is not exposed as a normal Android `KeyEvent`. Investigation shows the event only
exists at the Linux input layer (`/dev/input/event0`, device `gpio-keys`, scan code `605`).
This app uses a **Shizuku UserService** to read that device with the identity of `shell`
(UID 2000, member of the `input` group).

> 🇮🇩 [Baca versi Bahasa Indonesia di sini](README.id.md)

## Status

✅ **Working prototype.** The button is read and 4 gestures are detected (single / double /
triple / long click), shown both as a Toast and in an in-app log list.

> ⚠️ **IMPORTANT:** This project **requires Shizuku 13.5.4**. Shizuku 13.6.0 has a bug on
> MediaTek devices that makes the UserService fail to start (see
> [RikkaApps/Shizuku#1198](https://github.com/RikkaApps/Shizuku/issues/1198)).
> **Do not update Shizuku.** Details in [`docs/open-issues.md`](docs/open-issues.md).

Verified on: TECNO CAMON 40 Pro 5G (CM7), MediaTek MT6878, Android 16 (SDK 36), Shizuku 13.5.4.

## Background

The TECNO CAMON 40 Pro 5G has a dedicated physical **One-Tap button** on its right edge. TECNO's
own settings app lets you assign a Single Press / Long Press action to it:

<div align="center">

<img src="assets/images/one-tap_button_setting.jpeg" alt="TECNO One-Tap Button settings screen" width="300" />

<sub>TECNO's built-in One-Tap Button settings (Single Press / Long Press).</sub>

</div>

That button is what this project makes programmable from a third-party app.

## Download

Prebuilt APKs are attached to the [Releases](https://github.com/abayDahln/OneTapBridge/releases)
page. Each release includes:
- `onetapbridge-release.apk` — the installable app.
- `SHA256SUMS.txt` — checksums for verification.

Or build from source (see below).

## How it works

```
One-Tap button  →  /dev/input/event0 (EV_KEY, code 605)
                        │
                        ▼  (read by the UserService process, UID 2000 / shell)
                InputUserService : gesture detection
                        │
                        ▼  (AIDL callback: IGestureListener)
                MainActivity : Toast + gesture log list
```

The button can only be opened by a process in the `input` group. Shizuku's ADB backend runs as
`shell` (UID 2000), which is already in that group — so no root is required.

## Requirements

- Device: TECNO CAMON 40 Pro 5G (and possibly other MediaTek devices with a similar `gpio-keys`
  button — see [`docs/device-compatibility.md`](docs/device-compatibility.md))
- Android 16 (SDK 36)
- [Shizuku](https://shizuku.rikka.app/) **version 13.5.4**, started via ADB / wireless debugging
- Android SDK, JDK 17+ (to build)

## Build & Run

```bash
# Build
./gradlew :app:assembleDebug

# Install
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then:
1. Start Shizuku (wireless debugging).
2. Open OneTap Bridge → **Authorize Shizuku**.
3. Tap **Test Button Access** → wait for "UserService connected".
4. Press the physical One-Tap button: once, twice, three times, or hold it → a Toast appears and
   the gesture is added to the gesture log.

## Project structure

```
app/src/main/
├── aidl/com/example/onetapbridge/
│   ├── IInputService.aidl        # main IPC contract
│   └── IGestureListener.aidl     # UserService → app callback
├── java/com/example/onetapbridge/
│   ├── MainActivity.kt           # Material 3 UI, Shizuku, ServiceConnection
│   ├── GestureLogAdapter.kt      # gesture log list adapter
│   ├── InputUserService.kt       # event reader + gesture detection (shell process)
│   └── OneTapAccessibilityService.kt  # legacy (unused for this button)
└── res/layout/
    ├── activity_main.xml         # main UI (Material 3 cards)
    └── item_gesture_log.xml      # log row
```

## Documentation

English (primary):
- [`docs/research-log.md`](docs/research-log.md) — all research findings + evidence
- [`docs/architecture.md`](docs/architecture.md) — technical architecture
- [`docs/open-issues.md`](docs/open-issues.md) — open issues & workarounds
- [`docs/device-compatibility.md`](docs/device-compatibility.md) — per-model verification guide
- [`docs/releasing.md`](docs/releasing.md) — build, CI, signing & GitHub Release

Bahasa Indonesia:
- [`README.id.md`](README.id.md)
- [`docs/id/research-log.md`](docs/id/research-log.md)
- [`docs/id/architecture.md`](docs/id/architecture.md)
- [`docs/id/open-issues.md`](docs/id/open-issues.md)
- [`docs/id/device-compatibility.md`](docs/id/device-compatibility.md)
- [`docs/id/releasing.md`](docs/id/releasing.md)

Also: [`PROJECT_BRIEF.md`](PROJECT_BRIEF.md) — the original project brief.

## Limitations

- The button only works while the app is running (no background monitoring yet).
- Depends on Shizuku 13.5.4; Shizuku must be restarted after every reboot.
- Currently gestures only show a Toast + a log entry (the Action Layer is not implemented).

## License

Not decided yet.
