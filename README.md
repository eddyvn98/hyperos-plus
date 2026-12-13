# HyperOS Plus — v0.1.0-rc01

Independent, offline Android companion for Redmi K40 / Android 13 (API 33).
Not an official Xiaomi app or an operating-system upgrade. No root, bootloader unlock,
Shizuku, Accessibility, network permission, hidden API or ROM modifications.

**Status: release-candidate source; NOT an approved release.** Round 01C is the accepted
baseline. Rounds 02–05 require integrated local verification before merge or distribution.

## Features
- Charging and battery preview with measured camera-area/below-status-bar capsule.
- Optional notification island: selected app label + New only, no message/sender content.
- Optional media card: current title/artist and supported playback controls; no history.
- Optional process/boot recovery, default off; Android/HyperOS may deny recovery.
- Local preferences, explicit Start/Stop, permission setup, reduced system animation
  handling, and user-initiated privacy-limited diagnostic copy.

## Quick start
1. Grant overlay and service notification permissions in Settings.
2. Start Island or Test preview (temporary).
3. Adjust dimensions and placement. Enable optional notification/media features only
   if desired; they require Android Notification Access.
4. Background recovery is optional. Stop or disarm recovery to prevent future restoration.

## Build
JDK 17, Android SDK platform 36, Gradle wrapper. Target SDK 33 is intentionally retained
for the local Android 13 prototype; this is not a Play Store compliance claim.

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest lintRelease assembleRelease
```

Use the normal Android installation flow with user consent. Do not bypass OEM security
restrictions. A debug APK is for local tests; the release APK is unsigned unless an
authorized local signing workflow is used. Do not publish debug builds or signing keys.

## Project layout
- core/: persisted feature preferences
- island/: geometry, measured layout, overlay, charging/notification renderer
- notification/: filtered Android notification listener
- media/: active media sessions and explicit user controls
- recovery/: opt-in restart and boot policy
- diagnostics/: fixed-field privacy-limited report
- service/: event coordination and lifecycle
- ui/main/: Compose setup and feature settings

## Verification
See [Round 01C report](docs/ROUND_01C_REPORT.md), [Round 02](docs/ROUND_02_IMPLEMENTATION.md),
[Round 03](docs/ROUND_03_IMPLEMENTATION.md), [Round 04](docs/ROUND_04_IMPLEMENTATION.md),
and [Round 05 release checklist](docs/ROUND_05_RELEASE_CHECKLIST.md).
