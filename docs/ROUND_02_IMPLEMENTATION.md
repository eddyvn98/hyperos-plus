# Round 02 — Notification Island (implementation, pending local verification)

Baseline: 3ed613d96ba39799764833029c16e0d4f85705a3.
This branch is not approved for merge or release until Qwen builds and tests it on Redmi K40.
No root, Shizuku, Accessibility, Internet permission, or system modifications.

## Scope
- Optional Android Notification Access via the official settings screen.
- No apps selected by default. Fixed allowlist: Zalo, Messenger, WhatsApp, Telegram, Google Messages, MIUI SMS.
- Only app label + New; never access notification extras, title, sender, body, content intents or history. Android itself delivers full notification objects; the app does not extract their contents.
- Only new alerting notifications from selected apps while RUNNING, screen interactive, unlocked and portrait. Ignore ongoing/FGS/group summaries/service/progress/transport/call/alarm/system, secret, low-importance and DND-suppressed notifications.
- Session-local bounded key deduplication; seed active keys without reading contents, no replay on start/reconnect. Stop clears keys; disconnection dismisses active notification only. Latest eligible notification replaces prior event; notification takes priority over charging. Explicit Preview overrides it. No queue or notification tap-through.
- No media, boot recovery, AI or content display in this round. Current 3-second timeout preserved.
- Reset defaults also clears app selections.

## Local verification instructions
Run ./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest.
Repeat existing charging/service regressions and report actual counts; no Compose automation claim if blocked.
Use synthetic notifications only: do not capture private content. For allowlisted app notifications, use a user-controlled test account or synthetic messages, never impersonate an installed package or bypass Android security.
N01 fresh install/upgrade: selection empty, listener access optional, Charging MVP works.
N02 grant/revoke Notification Access via Settings; connect/disconnect and no stale overlay; no auto-start.
N03 select one app; verify selected alerts display app label + New, unselected apps do not.
N04 ensure existing active notifications are not replayed when starting/reconnecting; same-key updates do not re-alert until removed.
N05 ongoing/group-summary/low-importance/DND/secret notifications ignored; mark untested categories explicitly.
N06 locked, off, landscape, stopped: no display; unlock does not replay.
N07 notify while charging, then charge while notification active; verify priority, cleanup, latest wins.
N08 stop/revoke overlay/disconnect listener during visible event; no remaining window or pending display.
N09 remove app from selection while visible; dismiss event. Reset clears selections.
N10 inspect merged manifest, no INTERNET, listener protected by BIND_NOTIFICATION_LISTENER_SERVICE; inspect logs/screenshots for absence of notification body/sender.
N11 repeat stress with synthetic alerts, back gesture, overlay cleanup; report crash/ANR and timing.
N12 verify app still runs disconnected from USB; no root/ADB dependency for normal usage.
If Notification Access is restricted by MIUI, report BLOCKED; do not bypass restrictions.
Return APK path, SHA-256, commit, actual test counts and redacted evidence. Do not merge or start Round 03.
