# Round 03 — Media Island (implementation pending local verification)

Parent: 6d07f22b3f4a1a36b443458526527e9e06ef8aa3 (Round 02, not yet accepted).
This is a stacked feature branch. Do not merge before both rounds have passed local verification.

## Scope and architecture
- Default OFF. Explicit opt-in in settings and existing Notification Access required.
- Framework MediaSessionManager + MediaController; no new manifest permission, no global media key injection, no new media session, root, accessibility, Internet, or system modifications.
- Observer runs only when service RUNNING, opted in, listener connected, interactive, unlocked and portrait. No polling or playback history. Metadata held only in RAM; clear on stop, disable, screen-off, disconnect or rotation.
- Select playing session first, then previously selected paused session, then Android priority order. No automatic control commands.
- Track/state/session changes can open an 8-second card; initial baseline does not auto-display. Explicit Show current media button opens the current session when eligible. No artwork, lyrics, network, progress polling or volume controls.
- Fixed 304 x 112 dp card below status bar; hide if unsafe geometry. Native accessible buttons Previous, Play/Pause, Next, Close. Unsupported controls disabled. Clicks target the original token only, with fresh session and capability checks.
- Notification, charging and explicit Preview take precedence over media; no queue or replay after a higher-priority event. Existing capsule settings are unchanged.
- Artist metadata is kept in RAM and exposed alongside title in the card accessibility description; no metadata in logs or persistent settings.

## Local verification
Build and run existing Round 01C + Round 02 regression first. Then:
M01 upgrade/default OFF, enable/disable, reset clears opt-in.
M02 grant/revoke Notification Access; no media on deny or disconnected listener; no auto-start.
M03 play a local synthetic track (or user-controlled test track); title and controls visible below status bar; no sensitive captures.
M04 tap previous, pause, play and next; verify actual player state; unsupported actions disabled.
M05 change track / pause from player; card updates, no continuous replay on position changes.
M06 two active sessions; playing session chosen; stale card never controls another token.
M07 close button and 8-second timeout; no overlay leaks.
M08 notification and charging preempt media; media does not interrupt active higher-priority event.
M09 screen-off/lock, unlock, landscape, disable, Stop and access revoke; no stale replay.
M10 verify outside touch, shade, gestures, keyboard; no full-screen overlay.
M11 20 synthetic track/state changes, session destruction, no crash/ANR/leaks.
M12 verify merged manifest unchanged from Round 02 and no media title/artist in logs or persistence.
M13 unplug USB; normal media and controls work without ADB.
Report BLOCKED/PARTIAL honestly, actual test counts, screenshots using synthetic data, APK hash and commit. No merge or Round 04 until independent review.
