# Quick Tools local test plan

Baseline 3ed613d96ba39799764833029c16e0d4f85705a3. Independent app ID
com.hyperosplus.quicktools, version 0.1.0-quicktools01. Do not merge main or
replace/uninstall the user's existing Island APK without permission.

Build: ./gradlew lintDebug testDebugUnitTest assembleDebug
Expected JVM tests: 42 including historical 38 and four new policy tests.
Historical Island instrumentation is not applicable because those components are
intentionally absent from this manifest. Do not run them as Quick Tools acceptance.

Q01 Install alongside original; launcher opens Tools, no permission prompts or FGS.
Q02 Edit/search apps, add/remove, limit 8, reorder, process restart preserves favorites.
Q03 Open user-selected apps via favorite; test back/home and app uninstalled/disabled.
Q04 Add QS tile via Android prompt; test accept, deny, manually add/remove, repeated add.
Q05 Tap tile from another app; confirm panel collapses and Tools opens; return to original
app or launch a favorite. No app is opened without user interaction.
Q06 Locked screen: tile requests unlock; cancel leaves device locked and opens nothing.
Q07 Wi-Fi/Bluetooth/Sound/Display/Battery saver shortcuts open ordinary Settings pages,
never toggle settings automatically. Handle missing OEM activity without crash.
Q08 No overlays or background service; inspect merged manifest for absence of INTERNET,
SYSTEM_ALERT_WINDOW, notification listener, boot receiver, FGS, QUERY_ALL_PACKAGES.
Tile is exported only with system BIND_QUICK_SETTINGS_TILE protection.
Q09 Reboot (only with user consent), test tile persistence and favorites; no auto-start.
Q10 Test without USB. Report MIUI tile restrictions as BLOCKED, do not bypass.
Record actual build/test counts, device behavior, APK hash and commit. No private app
lists or screenshots without user approval. Existing Island code is dormant in this variant.
