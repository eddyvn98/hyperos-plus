# HyperOS Plus Tools — Quick Launch prototype

Separate feature branch based on independently accepted Round 01C, not the unverified
Island RC01 stack. Application ID: com.hyperosplus.quicktools. It installs alongside
the original com.hyperosplus.app. No Island components or Island permissions are
registered in this APK. Island production and test sources are removed from this branch; they remain in the original Git history and Island branches.

- Pin up to eight launchable apps, search and reorder favorites.
- Add a Quick Settings tile through Android's official user-approved dialog or manually.
- Open favorite apps or system settings from the tile after unlocking.
- No Internet, overlay, notification listener, boot receiver, foreground monitoring,
  root or Accessibility. Only launchable activity visibility via manifest queries.
- Favorites remain local. App list is rebuilt on resume and validated before launch.

Build: JDK 17, Android SDK 36, Android 13 min/target. Run
`./gradlew lintDebug testDebugUnitTest assembleDebug`.
See docs/QUICK_TOOLS_TEST_PLAN.md. This is unverified source, not a released APK.
