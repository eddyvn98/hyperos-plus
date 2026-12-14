# Mimi quality gate

## Normal workflow
Push to feat/hyperos-ai-agentweb-ui or main; open a PR to either branch. GitHub Actions runs :app:assembleDebug, :app:assembleDebugAndroidTest, :app:testDebugUnitTest and :app:lintDebug. Only after these succeed, an Android API 33 x86_64 emulator runs all instrumentation tests. The test-report gate rejects missing reports, all-skipped runs, and failures. Download the tested APK from the successful workflow's Artifacts section. Unit, lint and emulator diagnostic reports are retained for 14 days.

No production DashScope key or real email recipient is required. MockWebServer exercises the SSE parser via loopback, not the live provider. The tests use synthetic inputs. Never add secrets to fixtures or logs.

## Windows local iteration
Install JDK 17, Android SDK 36, platform-tools, Python 3 and set ANDROID_HOME. In PowerShell:

    powershell -ExecutionPolicy Bypass -File scripts/ci/verify-local.ps1

To explicitly install a locally built APK on one device without clearing its data:

    adb devices
    powershell -ExecutionPolicy Bypass -File scripts/ci/verify-local.ps1 -Install -Serial YOUR_SERIAL

This uses your local debug signing key. GitHub-hosted runners may sign with a different debug key. Do not uninstall Mimi to resolve a signature mismatch unless you have backed up its data and knowingly accept data loss. The local script never uninstalls or clears the app. -SkipLint is for local iteration only, not a release gate.

## Test on a disposable emulator
With precisely one emulator connected and no personal device connected, run:

    bash scripts/ci/run-emulator-tests.sh

This invokes Gradle connectedDebugAndroidTest and checks executed test reports. Do not run the full instrumentation suite on a personal production phone until all tests have been audited for data isolation.

## Coverage and remaining gaps
Existing regression tests cover structured tool calls, email draft and alarm/timer arguments, invalid-call recovery, generic Computer Use controls, timeline and SQLite task recovery, and Compose screens. Loopback transport tests cover fragmented SSE and truncated streams. Instrumentation exercises Android behavior on AOSP, not the HyperOS ROM.

Still required: actual DashScope provider integration, real ASR/audio playback and microphone, real cross-app tasks with target apps installed, and HyperOS background/accessibility behavior. Do not label these as passed merely because the offline suite passes. Use a dedicated test account/device and collect redacted diagnostics locally.

For a public repository, do not attach a personal Windows machine as an automatically triggered self-hosted runner. Untrusted repository code could execute there. The local opt-in script is safer. If a dedicated isolated runner is later necessary, configure its permissions and triggers separately.

## Definition of done
- CI is green for the exact commit.
- No compile, unit, lint or instrumentation failures.
- Every reported bug has a focused regression test where feasible.
- The tested APK is downloadable; live-device-only limitations are documented.
- Do not silently disable tests, lower assertions, or swallow errors to obtain a green check.

A workflow is not a passing build until GitHub Actions reports success.
