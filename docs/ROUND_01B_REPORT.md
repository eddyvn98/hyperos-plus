# HyperOS Plus — Round 01B report

Date: 2026-12-13
Baseline reviewed by ChatGPT: `617d032786ed0039a5ae2c1aea1b84c7699dce20`
Device: Redmi K40 (`M2012K11AC`), Android 13/API 33
Round 02/03 features: **not started**

## Delivery status

Round 01B implementation and offline verification are complete. The report distinguishes verified results from blocked physical/device checks. It does not claim that every acceptance item passed.

APK: `app/build/outputs/apk/debug/app-debug.apk`
APK SHA-256: `2f6ca31221a22f2d9e97d7b1c4fe630f9e2b48bc3cb90677a85149f7cb30fbcf`

## Safety and privacy

- Stock ROM; no root, bootloader unlock, Shizuku, Accessibility, hidden-API bypass, system-package modification, or disabled Android security mechanism.
- No Internet permission, NotificationListener, MediaSession, or BootReceiver.
- No PIN/password was created or changed. No background-start restriction was disabled.
- All Preview data is synthetic. No battery simulation is reported as physical charging evidence.
- Raw private app/notification captures are excluded. Published images contain only the HyperOS Plus UI and its synthetic Preview.

## Build and automated checks

Commands:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
```

Result: `BUILD SUCCESSFUL`.

| Suite | Executed | Passed | Failed | Skipped | Status |
|---|---:|---:|---:|---:|---|
| JVM unit tests | 34 | 34 | 0 | 0 | PASS |
| Device service instrumentation | 3 | 3 | 0 | 0 | PASS |
| Compose instrumentation | 7 attempted | 0 verified | 7 failed in failed attempts | 0 | BLOCKED by MIUI Activity launch policy |

Unit suites:

- `IslandEventCoordinatorTest`: 7/7.
- `IslandSettingsStoreTest`: 6/6.
- `IslandStateMachineTest`: 6/6.
- `OverlayGeometryResolverTest`: 8/8.
- `IslandLayoutCalculatorTest`: 7/7.

Device service tests:

- `previewFromStopped_stopsTemporaryService`: PASS.
- `previewFromRunning_preservesService`: PASS.
- `startNearPreviewCompletion_preservesNewStartRequest`: PASS at 3,150/3,300/3,450 ms.

Compose tests use the standard `createAndroidComposeRule` in the final source. Attempts to reuse a host Activity were not retained. MIUI logged `Abort background activity starts`; no security setting was changed to work around it. Earlier `@ClassRule`/Activity attempts are not counted as passing tests.

## Findings-to-fixes traceability

| ID | Fix | Verification |
|---|---|---|
| R01-01 | Pending events are cancelled and bounded by generation/TTL; screen-off and interactive/keyguard guards prevent stale rendering. | Coordinator 7/7; H03/H04 manual regression PASS. |
| R01-02 | Geometry validation precedes attach and unsafe camera placement falls back below the status bar. | Resolver 8/8; camera/below-status device Preview. |
| R01-03 | Safe add/update/remove cleans animation/callbacks after WindowManager failures. | Source review and device cleanup checks. |
| R01-04 | `IslandEventCoordinator` owns Preview/temporary completion and cannot stop a newer Start. | H01/H02 instrumentation and race regression PASS. |
| R01-05 | Portrait-only rendering and configuration invalidation prevent stale replay. | Landscape resolver test; earlier rotation regression. |
| R01-06 | AppOps watcher and MainActivity resume guard stop on permission loss; restoration never auto-restarts. | Final H08/H09 PASS. |
| R01-07 | `START_NOT_STICKY` prevents killed-service restart recovery in this round. | Source and merged Manifest audit. |
| R01-08 | Settings are sanitized, expected DataStore I/O failures are caught, and sliders commit once on release. | Settings 6/6; Compose source test present. |
| R01-09 | Measured text/icon regions, font scaling, label ellipsizing, percent priority, and visible-only charging pulse. | Layout 7/7; 100% device captures; font-1.3 diagnostics. |
| R01-10 | Backup is disabled, the app stays offline, and permissions/exported components are inspected. | Merged Manifest inspection PASS. |
| R01-11 | Overlay remains bounded/non-focusable; touch and back-gesture limitations are documented. | H16 PARTIAL. |
| R01-12 | Unused template repository/ViewModel tests are removed; lifecycle, geometry, settings, and layout tests are added. | 34/34 JVM unit tests PASS. |
| R01-13 | `AndroidJUnitRunner` is declared and the test APK builds/runs. | 3/3 service tests; Compose execution PARTIAL. |

## Hardening checklist

Items marked “earlier regression” were verified during Round 01B before the final renderer integration. Items marked BLOCKED/PARTIAL require further action and are not represented as PASS.

| ID | Status | Evidence / limitation |
|---|---|---|
| H01 | PASS | Instrumentation: Preview from STOPPED self-stops and waits for actual service destruction. |
| H02 | PASS | Instrumentation: Preview from RUNNING preserves service. |
| H03 | PASS | Earlier manual regression: screen-off cancels pending event. |
| H04 | PASS | Earlier manual regression: off→on does not replay the old event. |
| H05 | PASS | Earlier manual regression: Stop during expand removes service/overlay. |
| H06 | PASS | Earlier manual regression: Stop during collapse removes service/overlay. |
| H07 | BLOCKED | Secure-keyguard behavior was not verified on the final build; no credential/security setting was changed. |
| H08 | PASS | Final build: AppOps deny stopped the foreground service and removed its overlay path. |
| H09 | PASS | Final build: AppOps allow did not restart the service. |
| H10 | PASS | Earlier manual landscape regression; final resolver also has a landscape unit test. |
| H11 | PASS | Earlier rotation-during-animation regression; portrait restoration does not replay. |
| H12 | PASS (unit) | Invalid/oversized/partial cutouts fall back; invalid below-status geometry is hidden. No hardware fault was injected. |
| H13 | PARTIAL | Min/max/font tests PASS; font-1.3 diagnostics show a valid expanded layout. A satisfactory font-1.3 screenshot was not obtained. |
| H14 | PASS | Synthetic 100% Preview verified in below-status and camera captures without clipping. |
| H15 | PARTIAL | Twenty-event regression passed earlier; it was not repeated after final renderer integration. |
| H16 | PARTIAL | Touch/shade/keyboard/back-key checks passed earlier; back gesture was not confirmed. |
| H17 | BLOCKED | Physical charger unplug/replug was not performed. |
| H18 | BLOCKED | Operation after physical USB/ADB disconnect was not performed. |
| H19 | PARTIAL | 3/3 service instrumentation PASS; 7 Compose tests blocked by MIUI launch policy. |
| H20 | PARTIAL | No crash/ANR/leaked window observed in executed checks; not claimable for unexecuted cases. |

## Visual evidence

- `r01b-hyperos4-app.png`: final Compose preview on the device.
- `r01b-below-status-100.png`: 100% below-status Preview.
- `r01b-camera-100.png`: camera-area Preview with reserved camera gap, ellipsized label, and intact 100%.

The visual reference is official HyperOS 4 media emphasizing dynamic light, content-adaptive transparency, depth, and continuous motion: https://www.mi.com/africa-en/event/2026/hyperos-2026/. That page does not establish an official charging-pill feature, so this implementation only describes itself as HyperOS 4-inspired.

## Device state after testing

- HyperIsland service stopped and device returned to Home.
- `font_scale=1.0`, `user_rotation=0`.
- Overlay AppOps restored to `allow`.
- Battery simulation was not used for the final 100% Preview; the device already reported 100%.
- Stay-awake remains enabled at the user's explicit request.

## Remaining actions

1. Verify secure-keyguard behavior without changing credentials.
2. Perform physical charger unplug/replug and USB/ADB-disconnect checks with user assistance.
3. Resolve or document the MIUI Compose instrumentation launch constraint; rerun all seven Compose tests.
4. Repeat the 20-event stress and back-gesture checks on the final build.
5. Hold Round 02 until independent review accepts the Round 01B result.
