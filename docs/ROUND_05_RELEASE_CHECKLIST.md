# Round 05 — Polish and release candidate

Version 0.1.0-rc01, versionCode 5.
Parent: c9d5e624770363b99981815d8ea3b13dec2a8523.
The branch stacks unverified Round 02–04; it is not a published release.

## Changes
- Start/Stop and Appearance ahead of optional features; numbered basic onboarding guidance.
- Guard unavailable OEM settings pages with a user-visible error.
- User-initiated Copy diagnostics, using only a fixed set of non-content fields.
- Respect system animator-disabled state; skip width/pulse animations when disabled.
- Cache measured label and gradients, recompute when actual position, dimensions, state, density or font scale changes. No layout measurement or shader allocation per steady pulse frame. Verify camera collision during animation.
- Explicit Start/Preview recheck service notification permission. Recovery remains opt-in.
- No extra permissions, root, Internet, system modifications, or new feature scope.
- Debug and release builds separate; release minification intentionally unchanged until tested.

## Build gate
```bash
./gradlew lintDebug testDebugUnitTest assembleDebug assembleDebugAndroidTest lintRelease assembleRelease
```
Expected JVM count: 55, report actual counts; Compose cases may remain blocked on MIUI.
Run actual device regressions from Round 01C, N01–N12, M01–M13, R04-01–R04-11.

## Additional RC tests
P01 fresh install and upgrade preserve intended defaults/settings. Onboarding, Start, Stop, Preview, reset.
P02 Android animator duration scale disabled (only with user consent), charging/notification/preview still render and disappear. Restore original setting.
P03 verify moving camera cutout, min/max dimensions, font scales and actual 100% charge; no clipped text or stuck pulse.
P04 compare render/profile before and after steady pulse; no performance guarantee without measurement.
P05 open all settings pages; report unavailable OEM pages without crash.
P06 copy diagnostics explicitly, inspect exact keys; no notification body/sender, track/title, app names, device IDs, account, raw logs or secrets. Do not publish private clipboard data.
P07 repeated Start/Stop, screen off/lock, rotation, permissions revoked, 20-event stress and cleanup; no crash/ANR/leak.
P08 inspect debug and release merged manifests; release has no debug test Activity, INTERNET, privileged permissions or exported unprotected service.
P09 run release build on device with authorized signing only; compare behavior to debug, include signer certificate digest and APK SHA-256. If signing unavailable, BLOCKED.
P10 install/upgrade and uninstall with user consent; do not delete user data or uninstall existing builds to resolve signature mismatch without approval.
P11 actual unplugged/idle test, document OEM restrictions and limitations.

## Signing and distribution (local only)
The release build intentionally has no repository signing secrets. If an authorized existing
release key is available, use Android SDK zipalign and apksigner locally. Never transmit
keys/passwords, commit them or put credentials on command lines. Example with interactive
password prompt and explicit local paths:
```bash
mkdir -p release-artifacts
zipalign -p -f 4 app/build/outputs/apk/release/app-release-unsigned.apk release-artifacts/hyperos-plus-aligned.apk
apksigner sign --ks /path/to/authorized-release.jks --out release-artifacts/hyperos-plus-0.1.0-rc01.apk release-artifacts/hyperos-plus-aligned.apk
apksigner verify --verbose --print-certs release-artifacts/hyperos-plus-0.1.0-rc01.apk
shasum -a 256 release-artifacts/hyperos-plus-0.1.0-rc01.apk
```
Use SDK build-tools on PATH. If the installed debug APK uses another signing certificate,
an in-place release upgrade will not work. Preserve data and ask for approval before any
uninstall. Do not use a debug key for distribution. No signing key is created by this change.

## Final acceptance
Report exact source SHA, build commands, test counts and statuses, redacted screenshots,
APK hashes, manifest audit, actual signed-release verification, and remaining limitations.
Do not tag a stable release, upload APKs, publish a GitHub Release or merge main until
all substantive findings are resolved and independent review approves.
