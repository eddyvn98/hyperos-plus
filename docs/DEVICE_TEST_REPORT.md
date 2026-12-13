# Round 01 — Device test report

Date: 2026-12-13

Status: Round 01 implemented and locally verified; awaiting ChatGPT review before Round 02.

## Scope

HyperIsland overlay and charging MVP for the stock Redmi K40 ROM. No root, bootloader unlock, Shizuku, NotificationListenerService, MediaSession, or BootReceiver was added in this round.

## Device

- Model: Redmi K40, M2012K11AC (`alioth`)
- Android: 13, API 33; ADB shell only, no root
- Screen: 1080 × 2400 px, 440 dpi
- Status bar: 80 px
- Camera cutout: `Rect(513, 0 - 567, 80)`
- During the final test pass: `mStayOn=true`, `mWakefulness=Awake`, screen timeout set to `2147483647` at the user's request

## Build

- Gradle: 9.1.0
- Android Gradle Plugin: 9.0.1
- Kotlin: 2.3.20
- JDK: 17.0.20.1
- Application: `com.hyperosplus.app`, version `0.1.0-alpha01`
- Git commit: see the Round 01 commit in the public repository history
- Final verification command: `./gradlew testDebugUnitTest assembleDebug`
- Result: `BUILD SUCCESSFUL`; all local unit tests passed
- Compose instrumentation tests exist, but `connectedAndroidTest` was not run

## Installation

The normal ADB install path was rejected by MIUI with `INSTALL_FAILED_USER_RESTRICTED`. This verified path succeeded:

```bash
adb push app/build/outputs/apk/debug/app-debug.apk /data/local/tmp/HyperOSPlus.apk
adb shell pm install --user 0 -r /data/local/tmp/HyperOSPlus.apk
adb shell am start -n com.hyperosplus.app/.MainActivity
```

## Test matrix

| Test | Result | Evidence |
|---|---|---|
| T01 Gradle build | PASS | Final `testDebugUnitTest assembleDebug`: `BUILD SUCCESSFUL` |
| T02 APK install/open | PASS | `pm install --user 0 -r` returned `Success`; MainActivity opened |
| T03 Overlay permission | PASS | AppOps allowed; settings UI showed Overlay and Notifications `Allowed` |
| T04 Foreground Service Start/Stop | PASS | Start showed foreground notification ID 41; Stop returned `(nothing)` in `dumpsys activity services` |
| T05 Overlay on Home | PASS | [`overlay-home-preview.png`](overlay-home-preview.png) |
| T06 Overlay on another app | PASS | [`overlay-other-app.png`](overlay-other-app.png): HyperIsland visible over Android Settings |
| T07 Camera/status-bar coordinates | PASS | Measured values above; camera-area and below-status placement checked on device |
| T08 Outside touch remains usable | PASS | While overlay was visible, an outside tap changed the position setting to Below status bar; next preview used that setting |
| T09 Correct battery percent | PASS | Preview matched the system battery indicator during observed 81/82/99% states; simulated charging shown below |
| T10 Animation and three-second timeout | PASS | Expand/collapse observed; overlay surface disappeared after the visible timeout |
| T11 Hidden on screen-off | PASS | Screen-off removed the overlay. Regression: a charging transition injected while the screen was off did not recreate it after wake; no overlay surface in [`post-fix-screen-off.png`](post-fix-screen-off.png) |
| T12 Runs after Home/background | PASS | Service remained running and preview appeared over Home |
| T13 No crash after permission revoke | PASS | AppOps deny/revoke produced no app crash; permission was restored afterward |
| T14 No duplicate overlays | PASS | After transition animations settled, no duplicate overlay surface remained |
| T15 Stop removes overlay and service | PASS | Both in-app Stop and the real notification `STOP` action cleaned up; [`notification-stop-after.png`](notification-stop-after.png) shows Start enabled again |
| T16 No crash/ANR in logcat | PASS | No app AndroidRuntime crash or ANR observed. MIUI theme-file warnings and startup skipped-frame logs were not app crashes |

T11 explicitly covers screen-off and the delayed-show race. Secure-keyguard behavior is guarded in code with `KeyguardManager`, but a separate secure-lock manual test was not completed.

## Camera cutout correction

The first layout placed text underneath the physical camera. `IslandView` now computes the intersection between its actual on-screen bounds and the display cutout. When they intersect, it leaves the camera region empty, removes the icon, shortens the preview label to `Island`, and only draws the percentage on the far side when there is enough space. The logic is recalculated during width animation and layout changes.

Evidence:

- [`overlay-camera-fixed.png`](overlay-camera-fixed.png): split camera-area layout
- [`overlay-below-status.png`](overlay-below-status.png): full label below the status bar
- [`overlay-charging-simulated.png`](overlay-charging-simulated.png): charging presentation

A screenshot cannot reveal light blocked by the physical lens. A local webcam/mirror setup was also checked, but its image was not sharp enough to certify individual physical pixels. The render correction is therefore supported by actual cutout geometry plus device screenshots, not by an overclaim from the blurry webcam.

## Charging simulation — not a physical cable test

The charging state transition was tested with:

```bash
adb shell dumpsys battery set ac 0
adb shell dumpsys battery set ac 1
adb shell dumpsys battery reset
```

This verifies the battery receiver, false-to-true state transition, overlay rendering, and battery percentage display. It is **not** evidence of a physical cable unplug/replug. Physical cable verification remains manual.

## Review corrections in the final build

1. **Screen-off race:** `IslandOverlayController.show()` now checks `PowerManager.isInteractive` immediately before adding the view and dismisses any current overlay when the screen is off or keyguard is locked. This also covers a coroutine that resumes after `ACTION_SCREEN_OFF`.
2. **Notification Stop/UI desynchronization:** `IslandForegroundService` exposes its runtime state as `StateFlow`; Compose collects that state instead of maintaining an independent `rememberSaveable` flag. The real notification `STOP` action was used for verification.

## Main evidence files

- [`app-initial.png`](app-initial.png) — Compose settings UI
- [`overlay-home-preview.png`](overlay-home-preview.png) — overlay over Home
- [`overlay-other-app.png`](overlay-other-app.png) — overlay over Settings
- [`overlay-camera-fixed.png`](overlay-camera-fixed.png) — camera-area correction
- [`overlay-below-status.png`](overlay-below-status.png) — below-status placement
- [`overlay-charging-simulated.png`](overlay-charging-simulated.png) — simulated charging state
- [`post-fix-screen-off.png`](post-fix-screen-off.png) — no overlay after screen-off/charging regression
- [`notification-stop-after.png`](notification-stop-after.png) — synchronized stopped UI after notification action

The raw notification-shade and webcam captures remain local because they may contain private information or unrelated content. The real notification `STOP` action was exercised on the device, but its expanded shade screenshot is intentionally not published.

## Remaining limitations

- No physical unplug/replug test yet.
- No secure-keyguard manual test yet; screen-off behavior was tested.
- No `connectedAndroidTest` run yet.
- Webcam/mirror evidence is too soft/glared to validate small physical text precisely.
- Round 02 notification/media features are intentionally not started until ChatGPT reviews this report.
