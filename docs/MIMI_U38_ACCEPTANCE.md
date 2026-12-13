# Mimi U38 – Computer Use and Vision acceptance

Baseline: 286344f, Qwen reported normal build/JVM and K40 startup PASS. One feature batch, same branch.

## Build first

- ./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest
- Run ComputerPolicyTest, AgentGraphTest and existing history/recovery unit tests.
- Existing MIUI experimental Compose internals tests remain opt-in. Record BLOCKED, not PASS.
- Verify default APK; optional Koog lane is separate and unchanged.

## Device acceptance (public/synthetic screens only)

1. Install debug APK preserving app data. Verify previous chat, Browser, Skills and Agent Graph.
2. Check Android Accessibility > Mobile Agent. The updated service requests screenshot capability and interactive windows; Android/MIUI may require toggling the service off/on manually. No automated appops/grant or disabling security controls.
3. Enter "computer: Tìm video hướng dẫn vẽ" in chat. Select YouTube or Morphe, supply a literal search phrase, leave Vision OFF. Confirm. Check actual node-based open search, exact text entry and search submit if supported by the visible controls. Verify each step is observed again.
4. Repeat with Vision ON, a non-sensitive public screen, and a configured vision model. Confirm that an actual image is passed only if the active application window is verified and there are no intersecting other windows. If capture is unavailable or an overlay/keyboard intersects, report tree-only fallback. No screenshot bytes are written to disk.
5. Select two installed supported apps in order (e.g. Morphe and Chrome). Check NEXT_APP transition, per-app result notes, and the final model assessment. Chrome/Maps support reading and semantic scrolling, not arbitrary DOM taps or typing.
6. While a model is planning, manually change screen, tap or scroll. Verify pause on observable unexpected event or app switch. Test notification "Tiếp quản", opening Mimi, screen lock, accessibility revocation and notification permission/channel loss. Input events not reported by Android may not be detected; this is not a substitute for supervision.
7. Kill the app process after a pre-action checkpoint or after a verified action. Reopen Mimi. Confirm paused task, original app/goal/progress, uncertainty of in-flight action, and explicit re-consent. No automatic replay or launch at boot. Verify new observation before further action; model may choose a new action after user review. Raw screen findings are not restored after process death.
8. Inspect result in Mimi, then "Gửi Agent Graph". Confirm approved text enters existing device-only Graph path, with no web or unrelated recall. Results are model assessment, not proof of external completion.
9. Try invalid goals (sending messages/payment/login), coordinates, generated typing, unknown clickable nodes, out-of-scope app, stale node and denied screen. Verify no action; takeover if uncertain.
10. Test encrypted checkpoint write/read failure and discard, chat deletion, settings disable, and restart. Do not wipe production data, keys or existing conversations.

## Known scope

- Public-oriented supported apps: YouTube, Morphe, Chrome, Google Maps. User chooses exact app order and optional screenshot transfer.
- Safe semantic actions: recognized YouTube/Morphe search/navigation controls, exact user-supplied search input, supported semantic scrolling. No arbitrary coordinate tapping, private inbox clicking, sending, payment or account changes. Other actions need human takeover.
- Accessibility tree and cropped screenshot can still contain user-visible private material, so use non-sensitive pages. Vision is opt-in; no bypass of protected windows.
- 24 actions/waits/transitions total per task; 4-minute execution window per resume. Persist encrypted task metadata, not raw screen images or model screen notes. Report actual device observations; do not mark integration PASS from build alone.
- Agent Graph bridge is user-approved result analysis, not automatic Graph-initiated device execution.
