# Round 01 architecture

## Event flow

`ACTION_BATTERY_CHANGED` → `IslandStateMachine` → `IslandForegroundService` → DataStore settings snapshot → `IslandOverlayController` → `IslandView`.

The first sticky battery broadcast establishes a baseline. Only an unplugged-to-plugged transition opens the charging island. Test Preview uses the same rendering and timeout path without simulating a system broadcast.

## Overlay lifecycle

The overlay uses `TYPE_APPLICATION_OVERLAY`, `FLAG_NOT_FOCUSABLE`, and `FLAG_NOT_TOUCH_MODAL`. It is added only for preview or charging, then removed after three seconds. A new event replaces the previous window and cancels its callbacks. Stop, service destruction, and screen-off remove the window immediately. Immediately before adding the view, the controller checks both `KeyguardManager.isKeyguardLocked` and `PowerManager.isInteractive`, preventing a delayed settings coroutine from recreating the overlay after screen-off.

Camera placement uses display-cutout short-edge layout mode. Below-status-bar placement adds the current status-bar inset to the configured vertical offset. No coordinate is hardcoded for the Redmi K40.

## State and storage

Dimensions, vertical offset, placement, and charging-animation preference are stored in Preferences DataStore. The service exposes its runtime status as `StateFlow`, so Compose reflects Stop actions from either the UI or notification. `IslandStateMachine` is pure Kotlin and unit-tested independently of Android.

## Security and privacy

Round 01 requests only `SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE`, and `POST_NOTIFICATIONS`. It does not request Internet, Accessibility, Shizuku, root, or system-package privileges, and it does not alter Android security mechanisms.
