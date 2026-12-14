# U50.1 APK identity and install check

The screenshot reported by the user shows the pre-U49 single-row composer and paperclip header, whereas Qwen's d2343c5 source includes the two-row composer, plus button, 14dp bottom spacing, and call header. This is evidence of a source/APK mismatch, not proof of the exact installation problem. Previously all versions used versionCode 5 and the same versionName. Bump to 6 / 0.2.0-mimi-u50.1 and display installed package metadata in the continuous drawer. Do not uninstall or clear app data.

From the correct feature branch run:
git rev-parse --short HEAD
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell dumpsys package com.hyperosplus.ai

Verify versionCode=6, versionName=0.2.0-mimi-u50.1, and the drawer label. If install fails (signature mismatch or different device), stop and inspect; do not uninstall. Reopen the activity after installation. Verify phone header, plus button, separate action row and bottom gap. This change has not been built or installed in this environment.
