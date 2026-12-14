#!/usr/bin/env bash
set -euo pipefail
mkdir -p ci-results
# Only a disposable emulator is allowed here; never clear or instrument a personal phone.
serial="$(adb devices | awk '$1 ~ /^emulator-/ && $2 == "device" {print $1}')"
if [[ "$(printf '%s\n' "$serial" | grep -c '^emulator-' || true)" != 1 ]]; then
  echo "Exactly one emulator is required" >&2
  exit 1
fi
if [[ "$(adb devices | awk '$2 == "device" {print $1}' | wc -l)" != 1 ]]; then
  echo "Disconnect other Android devices before running tests" >&2
  exit 1
fi
export ANDROID_SERIAL="$serial"
trap 'adb -s "$ANDROID_SERIAL" logcat -d -t 4000 > ci-results/emulator-logcat.txt || true' EXIT
bash ./gradlew --no-daemon --stacktrace :app:connectedDebugAndroidTest
python3 scripts/ci/check-test-results.py app/build/outputs/androidTest-results/connected
