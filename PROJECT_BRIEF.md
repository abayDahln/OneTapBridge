# OneTap Bridge
## Project Brief & Technical Research Handoff

**Project type:** Android Application + Hardware Reverse Engineering  
**Status:** Research / Prototype  
**Platform:** Android  
**Primary language:** Kotlin  
**Device:** TECNO CAMON 40 Pro 5G  
**Android version:** Android 15  
**Package:** `com.example.onetapbridge`  
**Privilege approach:** Shizuku / ADB Shell (non-root)

---

# 1. Project Overview

OneTap Bridge is an experimental Android application designed to detect and utilize the dedicated orange physical One-Tap Button found on the TECNO CAMON 40 Pro 5G.

The main objective is to enable third-party Android applications to capture hardware button events and assign custom actions to them.

Unlike conventional shortcut applications, OneTap Bridge focuses on accessing the underlying Linux input subsystem to detect hardware events that may not be exposed through the standard Android KeyEvent or Accessibility APIs.

The project also involves researching TECNO's proprietary hardware input implementation, Android InputReader behavior, Linux input devices, SELinux restrictions, and Shizuku-based privilege delegation.

**Primary objective:** Make the physical One-Tap Button programmable by third-party applications without requiring root access, firmware modification, or bootloader unlocking.

# 2. Research Background

The TECNO CAMON 40 Pro has a dedicated orange physical button.

Initial investigation suggests that the button is not exposed as a conventional Android key event.

The investigation began with Android AccessibilityService, but the button could not be detected even though volume buttons were successfully captured.

Further investigation using ADB revealed that the button generates a Linux input event.

This suggests that the hardware event exists at the kernel input layer but may not be translated into a standard Android KeyEvent.

The research therefore shifted toward direct Linux input event monitoring.

# 3. Hardware Investigation Results

## 3.1 Input Device Discovery

Command:

```bash
adb shell getevent -pl
```

Relevant output:

```text
add device 7: /dev/input/event0

name: "gpio-keys"

events:
    KEY (0001): 025d
```

Important findings:

- The orange button is associated with `gpio-keys`.
- Its Linux input event device is `/dev/input/event0`.
- The reported event code is `0x025d`.
- Decimal equivalent: `605`.

## 3.2 Raw Event Detection

Command:

```bash
adb shell getevent -lt /dev/input/event0
```

Observed output:

```text
EV_KEY 025d DOWN
EV_SYN SYN_REPORT

EV_KEY 025d UP
EV_SYN SYN_REPORT
```

This confirms that pressing and releasing the physical button generates Linux input events.

The event can be observed through ADB shell.

## 3.3 Input Framework Investigation

Command:

```bash
adb shell dumpsys input
```

Relevant information:

```text
Device: gpio-keys

Path: /dev/input/event0

KeyLayoutFile:
/system/usr/keylayout/Generic.kl

Sources: KEYBOARD
```

The device is recognized by Android InputReader.

The reported key state also showed scan code 605 when the button was held.

## 3.4 Keylayout Investigation

The following directories were investigated:

```text
/system/usr/keylayout/
/odm/usr/keylayout/
/product/usr/keylayout/
/system_ext/usr/keylayout/
/vendor/usr/keylayout/
```

Searches for `025d` and `605` did not return a matching mapping.

The available evidence suggests that the scan code has no mapping in the inspected Generic.kl file.

However, the absence of a mapping across every possible Android configuration has not been conclusively established.

## 3.5 InputDispatcher Investigation

Command:

```bash
adb logcat -c

adb logcat -v time \
  -s InputReader:V InputDispatcher:V
```

Observed behavior:

- Volume buttons generate InputDispatcher messages.
- The orange button generates no corresponding InputDispatcher log in the tested scenarios.

This supports the hypothesis that the orange button is not being delivered as a conventional Android KeyEvent.

It does not yet establish exactly where Android discards or handles the event.

# 4. Permission Investigation

Device permissions:

```text
crw-rw---- root input /dev/input/event0
```

ADB shell identity:

```text
uid=2000(shell)
gid=2000(shell)
groups=2000(shell),1004(input),...
context=u:r:shell:s0
```

Supplementary groups:

```text
Groups:
1004 1007 1011 1015 1028 ...
```

Effective capabilities:

```text
CapEff: 0000000000000000
```

Important finding:

ADB shell belongs to the Linux `input` group, which matches the group ownership of `/dev/input/event0`.

ADB shell successfully executes:

```bash
adb shell getevent -lt /dev/input/event0
```

This demonstrates that the ADB shell environment can observe the device events.

However, successful execution of getevent does not yet prove that a Shizuku UserService can open the same device.

The actual access must be tested inside the UserService process.

# 5. Shizuku Investigation

Shizuku was installed and successfully started using Wireless Debugging.

Current observed status:

```text
Shizuku: Running
Backend: ADB
Authorized applications: OneTap Bridge
Permission: Granted
UID: 2000
```

The application successfully initializes the Shizuku API.

The following APIs have been integrated or attempted:

```kotlin
Shizuku.pingBinder()

Shizuku.checkSelfPermission()

Shizuku.requestPermission()
```

The application reports:

```text
Shizuku connected
Permission: Granted
UID: 2000
Backend: ADB Shell
```

Important distinction:

`Shizuku.getUid()` reports the UID associated with the Shizuku server. It does not independently prove the UID or permissions of a running UserService.

A separate UserService process must be inspected.

# 6. Current Development Environment

## Android Development

- Android Studio
- Kotlin
- Gradle Kotlin DSL
- Android SDK
- Shizuku API

## Current package

```text
com.example.onetapbridge
```

## Current project components

```text
app/
└── src/
    └── main/
        ├── aidl/
        │   └── com/example/onetapbridge/
        │       └── IInputService.aidl
        │
        ├── java/com/example/onetapbridge/
        │   ├── MainActivity.kt
        │   ├── InputUserService.kt
        │   └── OneTapAccessibilityService.kt
        │
        └── AndroidManifest.xml
```

Note: The exact source tree should be inspected before modifying anything. The structure above represents the intended organization, not a verified complete listing.

# 7. Current Implementation

## MainActivity

Responsibilities:

- Initialize Shizuku.
- Check Shizuku connection.
- Request Shizuku permission.
- Bind the UserService.
- Receive the Binder connection.
- Execute hardware access tests.
- Display diagnostic results.

## InputUserService

Current intended responsibilities:

- Run using Shizuku UserService.
- Inspect its actual UID.
- Inspect supplementary groups.
- Inspect SELinux context.
- Check `/dev/input/event0` accessibility.
- Test opening the input device.

## AIDL

Current interface:

```java
package com.example.onetapbridge;

interface IInputService {
    void destroy() = 16777114;

    String testInputAccess();
}
```

This interface has been modified during debugging and must be verified against the installed Shizuku API version and official UserService implementation.

# 8. Current Blocking Issue

**Shizuku UserService does not appear to complete the binding process.**

When the application button is pressed, the UI remains at:

```text
Binding UserService...
```

The following expected logs have not appeared:

```text
OneTapUserService:
Constructor executed
```

```text
OneTapBridge:
onServiceConnected
```

The latest Logcat only showed:

- Application initialization.
- ShizukuApplication attachApplication.
- Normal UI MotionEvent logs.
- Some unrelated Android and TECNO system warnings.
- An unrelated FinalizerDaemon SELinux warning.

No conclusive UserService startup error has been identified.

Potential investigation areas:

1. Incorrect UserServiceArgs configuration.
2. Incorrect component class name.
3. UserService process creation failure.
4. AIDL generation or interface mismatch.
5. Binder lifecycle or ServiceConnection implementation.
6. Shizuku API integration or version incompatibility.
7. Android 15 / TECNO-specific restrictions.

Do not assume any of these is the confirmed root cause.

# 9. Immediate Research Tasks

The next AI agent should prioritize the following tasks in order.

## Task 1: Audit the existing project

Inspect:

- `MainActivity.kt`
- `InputUserService.kt`
- `IInputService.aidl`
- `AndroidManifest.xml`
- `app/build.gradle.kts`
- Root Gradle configuration.

Identify compile errors, incorrect lifecycle management, incorrect API usage, and inconsistencies.

Do not rewrite the project before understanding its existing implementation.

## Task 2: Fix Shizuku UserService binding

Use the official Shizuku API documentation and demo implementation:

https://github.com/RikkaApps/Shizuku-API

Verify:

- UserServiceArgs configuration.
- ComponentName.
- AIDL interface.
- Binder implementation.
- ServiceConnection.
- UserService lifecycle.
- Permission requirements.
- API version compatibility.

Add diagnostic logging to every stage.

Expected lifecycle:

```text
MainActivity
    |
    v
Check Shizuku
    |
    v
Check Permission
    |
    v
bindUserService()
    |
    v
UserService Process Created
    |
    v
InputUserService Constructor
    |
    v
Binder Returned
    |
    v
onServiceConnected()
```

Do not proceed until the actual callback is confirmed.

## Task 3: Verify UserService privileges

Inside the UserService, collect:

```text
Process.myUid()
```

```text
/proc/self/status
```

```text
/proc/self/attr/current
```

Specifically inspect:

- UID
- GID
- Supplementary groups
- SELinux context
- Effective capabilities

Do not infer these values from `Shizuku.getUid()`.

## Task 4: Test hardware access

Attempt to open:

```text
/dev/input/event0
```

Test:

```kotlin
File("/dev/input/event0").exists()
```

```kotlin
File("/dev/input/event0").canRead()
```

Then perform an actual read-open test.

Distinguish:

- Unix permission denial.
- SELinux denial.
- Missing device.
- Device busy.
- Successful open.

Do not modify SELinux policies or system files.

## Task 5: Implement Linux Input Event Reader

If access succeeds, implement a dedicated input reader.

The Linux `input_event` structure must be parsed correctly.

Expected structure on this Android device:

```c
struct input_event {
    struct timeval time;
    unsigned short type;
    unsigned short code;
    int value;
};
```

Expected target event:

```text
type  = EV_KEY (1)
code  = 605
value = 1 or 0
```

Values:

```text
1 = DOWN
0 = UP
2 = REPEAT
```

Use the correct ABI structure alignment and verify it against the target device.

Do not assume that arbitrary byte offsets work across Android architectures.

## Task 6: Implement Gesture Recognition

After successfully reading the hardware events, implement:

- Single press.
- Double press.
- Long press.
- Press and release.
- Configurable timing thresholds.

The reader must run in a background thread and must not block the UI.

Use appropriate lifecycle management to prevent duplicate readers and leaked file descriptors.

# 10. Intended Application Architecture

Target architecture:

```text
OneTap Bridge
│
├── UI Layer
│   ├── MainActivity
│   ├── Settings
│   └── Permission Status
│
├── Shizuku Layer
│   ├── ShizukuManager
│   ├── UserService
│   └── Binder Interface
│
├── Hardware Layer
│   ├── InputDeviceManager
│   ├── InputEventReader
│   └── InputEventParser
│
├── Gesture Layer
│   ├── SinglePress
│   ├── DoublePress
│   └── LongPress
│
└── Action Layer
    ├── App Launcher
    ├── Custom Intent
    ├── Flashlight
    └── Custom App Actions
```

Keep the architecture modular.

Avoid putting hardware reading, gesture recognition, and UI logic into MainActivity.

# 11. Future Features

After the hardware detection prototype works, consider implementing:

### Custom Button Actions

Allow users to configure what happens when the orange button is pressed.

### Gesture Profiles

Different actions for:

- Single press.
- Double press.
- Long press.

### Application Profiles

Allow different actions depending on the foreground application.

### Background Monitoring

Keep the input reader running while the application is not visible, subject to Android background execution restrictions.

### Custom Intent Integration

Allow other applications to trigger actions through documented interfaces.

### Configuration Interface

Provide a clean settings screen with:

- Hardware detection status.
- Shizuku connection status.
- Permission status.
- Gesture configuration.
- Action configuration.

# 12. Technical Constraints

The project must prioritize:

1. No root requirement.
2. No bootloader unlocking.
3. No firmware modification.
4. No modifications to system keylayout files.
5. No SELinux policy modifications.
6. No unnecessary Accessibility permissions.
7. Compatibility with Android 15.
8. Minimal battery consumption.
9. Stable background execution.
10. Proper error handling.

Shizuku authorization may need to be restored after reboot.

Do not claim that the solution works without root until the actual hardware event has been captured inside the application.

# 13. Research Questions

These questions remain open:

1. Why does TECNO expose the orange button as Linux scan code `605`?
2. Is the event intentionally excluded from normal Android KeyEvent dispatch?
3. Does TECNO have a proprietary system service that handles the button?
4. Can a Shizuku UserService read `/dev/input/event0` on this firmware?
5. Are there SELinux restrictions specific to `gpio-keys`?
6. Can the input device be monitored reliably while the application is in the background?
7. Does the button behave differently when TECNO's original One-Tap feature is enabled?

Do not assume that the absence of a standard KeyEvent means the button is inaccessible to third-party applications.

# 14. Instructions for the AI Coding Agent

You are continuing an existing Android reverse engineering and application development project.

Your role is to act as:

- Senior Android Engineer.
- Kotlin Developer.
- Linux Input Subsystem Researcher.
- Android System Integration Researcher.

Follow these rules:

1. Inspect the existing repository before making changes.
2. Read the official Shizuku documentation before implementing UserService.
3. Never invent API methods or signatures.
4. Verify dependency versions and compatibility.
5. Preserve working code.
6. Explain the root cause before applying major changes.
7. Work incrementally.
8. Compile after each meaningful implementation stage.
9. Never assume that an operation succeeded without checking its actual result.
10. Do not recommend root as the default solution.
11. Never modify system partitions or SELinux policies.
12. Clearly distinguish confirmed findings from hypotheses.
13. Keep implementation understandable and maintainable.
14. Do not create unnecessary abstractions or dependencies.

For every research finding, record:

- Objective.
- Command or experiment.
- Observed output.
- Interpretation.
- Confidence level.
- Next experiment.

Maintain a research log in:

```text
docs/research-log.md
```

Maintain the technical architecture in:

```text
docs/architecture.md
```

Maintain unresolved issues in:

```text
docs/open-issues.md
```

# 15. First Assignment

Start by auditing the existing Android Studio project.

Do not immediately implement new features.

Your first response should include:

1. A summary of the current project structure.
2. An audit of the Shizuku integration.
3. Potential causes of the missing `onServiceConnected()` callback.
4. Any incorrect AIDL or UserService implementation.
5. A prioritized debugging plan.
6. The smallest code changes needed to establish a working UserService connection.

The immediate milestone is:

**Successfully start a Shizuku UserService and open `/dev/input/event0` from inside that process without root.**

Only after achieving this milestone should development proceed to Linux input event monitoring and gesture recognition.

---

**End of Project Brief**