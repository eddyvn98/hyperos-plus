# Round 04 — HyperOS compatibility (pending local verification)

Parent: b52442c987402000e6da810dd9f36f6981ef80a6. Stacked on unverified Round 02/03.
Do not merge until all predecessor regressions and this round are reviewed.

## Policy
- Both process recovery and reboot recovery default OFF, separately opt-in.
- Explicit Start arms recovery; explicit Stop and overlay permission loss disarm it. Preview does not arm it. App opening does not start a service. When the service is stopped but recovery remains armed, a Disarm recovery button is available.
- START_STICKY only for armed, opted-in RUNNING service with allowed overlay and notifications and no Android background restriction. Null intent is never treated as explicit Start.
- BOOT_COMPLETED receiver (not direct-boot aware, not exported) attempts recovery only when opted in and armed, with current permissions and Android restrictions checked both in receiver and service.
- No retry loop, alarm, WorkManager, wake lock, battery optimization exemption request, hidden MIUI API, root, Accessibility, Internet, or system modification.
- Android/MIUI may deny or defer recovery, including background-restricted apps. Force-stop, Task Manager Stop and OEM kills are not circumvented. An OS stop that does not deliver a callback cannot reliably be recorded as an in-app Stop; user should disable recovery or use Island Stop before intentionally stopping it long term. No guarantee of survival.
- Recovery stores only three booleans in private SharedPreferences. No notification/media data persisted. Reset clears both opt-ins; it does not stop an already running service.
- Diagnostics show Android's public background-restricted and battery exemption flags, not PowerKeeper internals. Buttons only open system settings.

## Local verification
Build lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest. Run prior rounds first.
R04-01 defaults OFF, fresh install/upgrade; no auto-start on app launch.
R04-02 Start/Stop/Preview and persistence; Preview never arms; Stop disarms; reset clears opt-ins.
R04-03 process-only/boot-only independently toggle; service returns appropriate restart policy.
R04-04 genuine process interruption if safely reproducible: recovery opted in vs opted out; distinguish adb force-stop from a system kill. Do not treat force-stop as expected recovery. No security bypass or unsupported kill.
R04-05 physical reboot only with user consent, verify opted-in armed vs stopped/off; no stale overlay on lock/unlock. If unavailable, BLOCKED.
R04-06 revoke overlay or notification access, revoke POST_NOTIFICATIONS, restrict background through user-approved settings if practical; recovery fails closed. Restore original device settings; do not auto-start on permission restoration.
R04-07 UI diagnostics match public API flags, settings navigation works. Do not claim PowerKeeper state from these flags.
R04-08 observe 15–30 min idle/background with screen off then wake; record actual duration, battery and service state. No artificial stay-awake claim.
R04-09 confirm charging, notification and media regression, no replay after restart, no duplicate FGS/window, actual cleanup.
R04-10 merged manifest audit: only new permission RECEIVE_BOOT_COMPLETED, receiver non-exported, no network or privileged permission.
R04-11 verify USB-disconnected operation; report limitations and evidence.
Do not automatically reboot or change battery settings. Record build/test counts, commit, APK hash and any OEM limitations. No merge or release until reviewed.
