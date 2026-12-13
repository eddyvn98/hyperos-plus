# Round 01/01B architecture

## Event flow

`ACTION_BATTERY_CHANGED` → `IslandStateMachine` → `IslandEventCoordinator` → cached DataStore settings → `IslandOverlayController` → measured `IslandView`.

The first sticky battery broadcast establishes a baseline. Only an unplugged-to-plugged transition opens the charging island while the service is in `RUNNING` mode. Test Preview uses the same rendering and timeout path without simulating a system broadcast.

## Event lifecycle

`IslandEventCoordinator` distinguishes `STOPPED`, `PREVIEW_ONLY`, and `RUNNING`. Every event has a generation ID and a five-second maximum pending lifetime. New events, Stop, screen-off, configuration changes, and permission loss invalidate pending generations.

The service cancels its pending show job on the same paths. Preview from `STOPPED` uses `stopSelfResult(latestStartId)` after completion so a newer Start request is not stopped by an older preview. Preview from `RUNNING` leaves the foreground service running. Explicit Stop still stops the entire service, which returns `START_NOT_STICKY`.

Settings are collected into a `StateFlow` once. Event handlers wait at most five seconds for the initial cached snapshot rather than reading DataStore separately for every event.

## Overlay geometry and rendering

`OverlayGeometryResolver` validates orientation, screen/inset bounds, dimensions, and cutout intersections before attachment. It records requested/effective placement and fallback reason. Unsafe camera geometry falls back below the status bar; invalid landscape geometry remains hidden.

`IslandLayoutCalculator` measures the available capsule and camera-reserved segments. Percent has priority over the label and icon. Text is ellipsized or omitted when space is insufficient, and the charging pulse runs only when charging animation is enabled and the icon is actually visible.

The overlay uses `TYPE_APPLICATION_OVERLAY`, `FLAG_NOT_FOCUSABLE`, and `FLAG_NOT_TOUCH_MODAL`. It starts transparent and is removed after three seconds. Add/update/remove calls are guarded, and update failures cancel animation/callbacks before cleanup. Immediately before adding the view, the controller checks overlay permission, `KeyguardManager.isKeyguardLocked`, `PowerManager.isInteractive`, and portrait orientation.

The visual treatment uses a controlled translucent capsule, a subtle highlight, and a restrained energy light inspired by official HyperOS 4 media. No official Super Island or charging-pill feature is claimed from that reference.

## State and storage

Dimensions are clamped to 120–260 dp by 28–56 dp, vertical offset to 0–32 dp. Invalid persisted enums/numbers and expected DataStore I/O failures fall back safely. Compose sliders update locally during dragging and commit DataStore once on release.

The service exposes runtime mode as `StateFlow`. `AppOpsManager.startWatchingMode` stops the service if overlay access is revoked. Restoring permission never restarts it automatically.

## Security and privacy

Round 01B requests only `SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE`, and `POST_NOTIFICATIONS`. The service is not exported, backup is disabled, and there is no Internet, Accessibility, Shizuku, root, system-package, NotificationListener, media-session, or boot-restoration integration. Android security mechanisms remain enabled.
