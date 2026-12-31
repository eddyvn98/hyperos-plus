# HyperOS Plus

> **A Redmi K40 Dynamic Island overlay built in Kotlin + Jetpack Compose — zero root, zero Shizuku, zero Accessibility permission, zero Internet permission.**

![Platform](https://img.shields.io/badge/Android-API%2033%2B-3DDC84?logo=android&logoColor=white)
![Language](https://img.shields.io/badge/Kotlin-Compose%20M3-7F52FF?logo=kotlin&logoColor=white)
![Permissions](https://img.shields.io/badge/Internet%20Permission-NONE-10B981)
![Root](https://img.shields.io/badge/Root%20Required-NO-06B6D4)

Public repository: [github.com/eddyvn98/hyperos-plus](https://github.com/eddyvn98/hyperos-plus) · Detailed validation: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) · [`docs/DEVICE_TEST_REPORT.md`](docs/DEVICE_TEST_REPORT.md)

---

## Why I Built This (and Trade-Offs)

Most "Dynamic Island" Android apps ask for **Accessibility Service** (huge privacy blast radius) or **Internet access** (unnecessary telemetry risk). I wanted to prove a clean, measured camera-cutout overlay is possible using only standard `WindowManager` + a bounded foreground service:

| Decision | Chosen Approach | Trade-Off Accepted |
|---|---|---|
| Overlay surface | Native `WindowManager` view | More careful layout measurement vs. Compose overlay convenience |
| Permissions | Overlay + Notification only (**no Internet, no Accessibility**) | Cannot scrape arbitrary third-party app UIs in Round 01B |
| Event safety | Generation IDs + bounded TTL + stale-event invalidation | Extra coordinator logic to guarantee no stuck/ghost animations |
| Persistence | Local Jetpack DataStore (sanitized bounds) | Device-local settings only (intentional for privacy) |

---

## Architecture

```mermaid
flowchart LR
    SYS["Battery / Screen / Config Events"] --> COORD["Lifecycle Coordinator\n(Generation IDs + TTL)"]
    UI["Compose Material 3 Settings\n(ui/main/)"] --> DS["DataStore Settings\n(core/ sanitized)"]
    DS --> GEOM["Geometry Resolver\n(camera cutout / below bar)"]
    COORD --> FSM["Charging State Machine\n(island/)"]
    GEOM --> VIEW["Native WindowManager Overlay"]
    FSM --> VIEW
    SVC["Foreground Service\n(START_NOT_STICKY + Stop action)"] --> COORD
    PERM["Overlay Permission Watcher"] --> SVC
```

### Project Layout
- `core/` — sanitized DataStore settings and geometry bounds.
- `island/` — charging state machine, measured layout, geometry resolver, native view, overlay lifecycle.
- `service/` — event coordinator, foreground service (`START_NOT_STICKY`), battery/screen/config receivers, permission revocation watcher.
- `ui/main/` — Jetpack Compose Material 3 controls for preview, dimensions, offset, placement, and charging animation.

---

## Reliability & Scope Boundaries
- **Permission revocation handling:** If overlay access is revoked mid-session, the watcher tears down safely instead of crashing.
- **Bounded event lifetime:** Preview animations auto-collapse after a 3-second timeout with stale-event invalidation via generation IDs.
- **Not yet in Round 01B (roadmap):** `NotificationListener`, media controls, and boot restoration.
- **Visual disclaimer:** HyperOS-inspired transparency/motion; not an official Xiaomi feature.

---

## Quickstart (Build & Verify)

Requirements: **JDK 17**, **Android SDK platform 36**, connected Android device (tested on Redmi K40 / API 33).

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell monkey -p com.hyperosplus.app -c android.intent.category.LAUNCHER 1
```

On MIUI devices blocking direct ADB install (`INSTALL_FAILED_USER_RESTRICTED`):

```bash
adb push app/build/outputs/apk/debug/app-debug.apk /data/local/tmp/HyperOSPlus.apk
adb shell pm install --user 0 -r /data/local/tmp/HyperOSPlus.apk
```

Run instrumentation tests:

```bash
adb push app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk /data/local/tmp/HyperOSPlusTest.apk
adb shell pm install --user 0 -r /data/local/tmp/HyperOSPlusTest.apk
adb shell am instrument -w -r com.hyperosplus.app.test/androidx.test.runner.AndroidJUnitRunner
```

> Note: MIUI blocks background instrumentation Activity launches by policy; do not disable that security mechanism. Exact test counts are documented in [`docs/ROUND_01B_REPORT.md`](docs/ROUND_01B_REPORT.md).

---

## Documentation
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- [`docs/ROUND_01B_REPORT.md`](docs/ROUND_01B_REPORT.md)
- [`docs/ROUND_01C_REPORT.md`](docs/ROUND_01C_REPORT.md)
- [`docs/DEVICE_TEST_REPORT.md`](docs/DEVICE_TEST_REPORT.md)
