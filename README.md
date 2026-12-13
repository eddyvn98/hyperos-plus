# HyperOS Plus

Public source repository: https://github.com/eddyvn98/hyperos-plus

HyperOS Plus is a standalone Android companion app for the Redmi K40. Round 01/01B validates a HyperIsland-style overlay without root, bootloader unlock, Shizuku, Accessibility, or ROM modifications.

## Round 01B scope

- Native `WindowManager` overlay with measured camera-area and below-status-bar placements.
- Charging and battery-percent preview with expand/collapse animation and a three-second timeout.
- Lifecycle coordinator with generation IDs, bounded event lifetime, stale-event invalidation, and preview ownership.
- Foreground service with a Stop notification action, `START_NOT_STICKY`, and overlay-permission revocation handling.
- Compose Material 3 settings for service control, preview, dimensions, vertical offset, placement, and charging animation.
- Preferences stored locally with DataStore. The app has no Internet permission.
- HyperOS 4-inspired controlled transparency, restrained energy light, and continuous motion. These visuals are not presented as an official Xiaomi charging-island feature.

NotificationListener, media controls, and boot restoration remain outside Round 01B.

## Build and checks

Requirements: JDK 17, Android SDK platform 36, and the connected Android device.

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell monkey -p com.hyperosplus.app -c android.intent.category.LAUNCHER 1
```

On MIUI devices that reject direct ADB installation with `INSTALL_FAILED_USER_RESTRICTED`, the verified alternative is:

```bash
adb push app/build/outputs/apk/debug/app-debug.apk /data/local/tmp/HyperOSPlus.apk
adb shell pm install --user 0 -r /data/local/tmp/HyperOSPlus.apk
```

Install the instrumentation APK with the same method, then run:

```bash
adb push app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk /data/local/tmp/HyperOSPlusTest.apk
adb shell pm install --user 0 -r /data/local/tmp/HyperOSPlusTest.apk
adb shell am instrument -w -r com.hyperosplus.app.test/androidx.test.runner.AndroidJUnitRunner
```

The app targets Android 13 (API 33). Overlay access must be allowed from the app settings screen. Notification permission is requested separately on Android 13. MIUI may block instrumentation Activity launches from the background; do not disable that security mechanism. See the Round 01B report for the affected test count.

## Project layout

- `core/`: sanitized persisted island settings.
- `island/`: charging state machine, measured layout, geometry resolver, native view, and overlay lifecycle.
- `service/`: event coordinator, foreground service, battery/screen/configuration handling, and permission watcher.
- `ui/main/`: Compose settings and permission controls.

See `docs/ARCHITECTURE.md`, `docs/ROUND_01B_REPORT.md`, `docs/ROUND_01C_REPORT.md`, and `docs/DEVICE_TEST_REPORT.md` for implementation and device-validation details.
