# HyperOS Plus

Public source repository: https://github.com/eddyvn98/hyperos-plus

HyperOS Plus is a standalone Android companion app for the Redmi K40. Round 01 validates a HyperIsland-style overlay without root, bootloader unlock, Shizuku, Accessibility, or ROM modifications.

## Round 01 scope

- Native `WindowManager` overlay with camera-area and below-status-bar placements.
- Charging and battery-percent preview with expand/collapse animation and a three-second timeout.
- Foreground service with a Stop notification action.
- Compose Material 3 settings for service control, preview, dimensions, vertical offset, placement, and charging animation.
- Preferences stored locally with DataStore. The app has no Internet permission.

NotificationListener, media controls, and boot restoration are intentionally deferred to later rounds.

## Build

Requirements: JDK 17, Android SDK platform 36, and the connected Android device.

```bash
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell monkey -p com.hyperosplus.app -c android.intent.category.LAUNCHER 1
```

On MIUI devices that reject direct ADB installation with `INSTALL_FAILED_USER_RESTRICTED`, the verified alternative is:

```bash
adb push app/build/outputs/apk/debug/app-debug.apk /data/local/tmp/HyperOSPlus.apk
adb shell pm install --user 0 -r /data/local/tmp/HyperOSPlus.apk
```

The app targets Android 13 (API 33). Overlay access must be allowed from the app settings screen. Notification permission is requested separately on Android 13.

## Project layout

- `core/`: persisted island settings.
- `island/`: charging state machine, native view, and overlay lifecycle.
- `service/`: foreground service and battery/screen event handling.
- `ui/main/`: Compose settings and permission controls.

See `docs/ARCHITECTURE.md` and `docs/DEVICE_TEST_REPORT.md` for implementation and device-validation details.
