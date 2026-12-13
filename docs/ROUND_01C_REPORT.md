# HyperOS Plus — Round 01C report

Date: 2026-12-13
Implementation commit: `7386c1db8b49d48e0f13cb5e7384094685dc0379`
Baseline reviewed by ChatGPT: `9c82ba07e2d8ea3197e5b616db0ccf977fefda1b`
Device: Redmi K40 (`M2012K11AC`), Android 13/API 33
Round 02/03 features: **not started**

## Delivery

APK: `app/build/outputs/apk/debug/app-debug.apk`
APK SHA-256: `db1a2f91172e546d1f7aed5de32f85f1ce82f439dc8b39aa5bb6586cf7aa25e9`

All reviewer patches B01–B07 were applied without changing package names, architecture, build tools, visual direction, or security restrictions. No integration deviation was required for compilation. Round 01C does not claim full acceptance for cases that remain PARTIAL or BLOCKED below.

At the user's latest direction, lock-screen and physical-charging checks are informational rather than the remaining acceptance focus. Compose interaction and back-gesture verification are reported separately below.

## Applied patches

| ID | Applied correction | Verification |
|---|---|---|
| B01 | Battery/Preview admission checks overlay permission, interactive state, keyguard, and portrait before ticket creation. Battery baseline still updates. | Source review; secure-keyguard user observation. |
| B02 | Expired/current Preview tickets complete instead of silently returning. | New coordinator regression; service self-stop regression. |
| B03 | Compose exposes `Previewing`; Start remains enabled and Stop is available during Preview. | Device capture `r01c-previewing-camera.png`; Stop cleanup PASS. |
| B04 | Camera requires exactly one safe intersecting cutout; below-status rejects cutout intersection. | Three new geometry tests; 11/11 resolver tests PASS. |
| B05A | Collapse uses a fixed center from initial layout params. | Source review; 20-event final stress. |
| B05B | Icon collision radius includes pulse/stroke margin; label/percent measurement uses correct typefaces. | Layout 7/7 and device Preview. |
| B06 | Service start validates overlay permission; transition to RUNNING cancels obsolete Preview. | Three service instrumentation tests PASS. |
| B07 | View becomes invisible before `removeViewImmediate`; expected detach errors are handled separately. | Stop/stress WindowManager cleanup checks. |

The R01-01…R01-13 mapping in `ROUND_01B_REPORT.md` was corrected to match the original review: event lifecycle, geometry fallback, WindowManager exceptions, Preview lifecycle, orientation, permission, restart policy, DataStore, measured rendering, backup/privacy, touch, test quality, and instrumentation runner.

## Build and test counts

Commands:

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest
```

Result: `BUILD SUCCESSFUL`.

| Environment / suite | Executed | Passed | Failed | Skipped | Status |
|---|---:|---:|---:|---:|---|
| JVM unit tests | 38 | 38 | 0 | 0 | PASS |
| Redmi K40 service instrumentation | 3 | 3 | 0 | 0 | PASS |
| Redmi K40 Compose instrumentation | 1 attempted / 8 total | 0 verified | 0 completed | 0 | BLOCKED |
| Android 13 AOSP emulator Compose | 0 | 0 | 0 | 0 | BLOCKED: emulator/AVD unavailable |

Unit suite totals:

- `IslandEventCoordinatorTest`: 8/8, including expired Preview completion.
- `OverlayGeometryResolverTest`: 11/11, including missing/multiple/fallback-intersecting cutouts.
- `IslandLayoutCalculatorTest`: 7/7.
- `IslandSettingsStoreTest`: 6/6.
- `IslandStateMachineTest`: 6/6.

Service instrumentation on the final APK:

- `previewFromStopped_stopsTemporaryService`: PASS.
- `previewFromRunning_preservesService`: PASS.
- `startNearPreviewCompletion_preservesNewStartRequest`: PASS.

The Compose suite retains the standard `createAndroidComposeRule` and now includes eight tests, including Previewing Start/Stop. One Previewing case was attempted but stalled and was terminated; no result is counted for it. No MIUI background-start restriction was bypassed. No emulator binary or AVD was available, so Compose automation is not represented as PASS.

## Manual Compose and back-gesture verification

These checks were performed directly on the real Redmi K40 instead of repeatedly retrying the stalled instrumentation suite:

- Previewing UI shows `Previewing`, enabled Start and Stop; Stop removed the service/window.
- A Compose slider changed vertical offset from 4 to 17 dp.
- Reset defaults restored width/height/vertical offset to 160/32/4 dp.
- Right-edge back gesture returned to Home.
- Left-edge gesture opened the MIUI sidebar; this is recorded as OEM navigation behavior, not an app failure.

## Final-device regression

| Case | Status | Evidence |
|---|---|---|
| Previewing UI / Stop | PASS | Capture shows `Previewing`, enabled Start/Stop, and actual camera overlay. Stop left no service/window. |
| Compose slider / Reset | PASS (manual) | Offset changed 4→17 dp; Reset restored 160/32/4 dp. |
| H07 secure keyguard | PASS (informational user observation) | No HyperIsland on lock screen and no old-event replay after unlock. Credentials were not shared or changed. |
| H13 font scale | PARTIAL | Min/max/font JVM tests and earlier font-1.3 diagnostics passed; no satisfactory final font-1.3 visual capture. |
| H14 100% clipping | PASS | Final camera capture retains 100% outside the reserved camera gap. |
| H15 20-event stress | PASS | Twenty final Preview requests completed. Exiting records were transient; after timeout no overlay, service, or crash remained. |
| H16 back gesture | PASS | Right-edge gesture returned Home; left edge opened the MIUI sidebar. |
| H16 direct overlay tap | PARTIAL | Direct overlay-tap dismissal was not conclusively verified. |
| H17 physical charging | PASS (informational user observation) | Physical unplug/replug produced the island. MIUI's default charging visual subsequently covered it. |
| H18 USB/ADB disconnected | PASS (informational user observation) | Island appeared while charging from a wall outlet, disconnected from the computer. |
| H19 Compose automation | BLOCKED | One case stalled; seven cases were not run. No emulator was available. |
| H20 crash/ANR/cleanup | PARTIAL | Executed service/Stop/stress checks left no crash or window. Not claimed for unexecuted Compose cases. |

## Merged Manifest audit

- Permissions: `SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE`, `POST_NOTIFICATIONS`, and the signature-protected AndroidX dynamic-receiver permission.
- No Internet, NotificationListener, Accessibility, MediaSession, or boot permission/component was added.
- `IslandForegroundService`: `exported=false`; PendingIntents remain immutable.
- `MainActivity`: exported as the launcher entry point.
- Debug-library `PreviewActivity` and `ComponentActivity`: exported in the debug merged Manifest; no sensitive data is placed in them.
- AndroidX `ProfileInstallReceiver`: exported but guarded by `android.permission.DUMP`.
- `allowBackup=false`; `START_NOT_STICKY` remains unchanged.

## Device state and privacy

- Service stopped and device returned to Home after testing.
- Settings restored to 160/32/4 dp; `font_scale=1.0`, `user_rotation=0`; overlay AppOps remains allowed.
- Stay-awake remains enabled at the user's explicit request.
- Physical charging observations are identified separately from synthetic Preview tests.
- No PIN/password, private notification capture, or credential is included.

## Remaining limitations

1. MIUI's default charging animation can cover HyperIsland after physical connection; this is an informational OEM visual conflict.
2. Eight Compose instrumentation tests still need an Android 13 AOSP emulator or another compatible test environment.
3. Final font-scale visual evidence and direct overlay-tap dismissal remain incomplete.
4. Round 02 remains on hold pending independent review of this result.
