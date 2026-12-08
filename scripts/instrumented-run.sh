#!/usr/bin/env bash
# Instrumented suite driver, run inside reactivecircus/android-emulator-runner.
#
# It runs the device tests, copies every screenshot the tests take into
# app/build/outputs/screenshots (so the workflow can commit them), and prints the logcat lines the
# wrapper writes ("refused ...", "egress ...") so a failure can be diagnosed from the run.
set -uo pipefail

SHOT_DIR="app/build/outputs/screenshots"
mkdir -p "$SHOT_DIR"
adb logcat -c || true

set +e
./gradlew --no-daemon :app:connectedDebugAndroidTest --stacktrace 2>&1 | tee /tmp/instrumented.log
STATUS=${PIPESTATUS[0]}
set -e

adb logcat -d -s ClaudeWebViewLocked:* > /tmp/logcat-wrapper.txt || true
echo "--- wrapper logcat ---"
head -200 /tmp/logcat-wrapper.txt || true

# Pull anything the tests wrote to the app's own external files directory.
adb shell run-as app.claudewebview.locked ls /sdcard/Android/data/app.claudewebview.locked/files/screenshots 2>/dev/null | while read -r name; do
  adb shell run-as app.claudewebview.locked cat \
    "/sdcard/Android/data/app.claudewebview.locked/files/screenshots/$name" > "$SHOT_DIR/$name" 2>/dev/null || true
done

ls -la "$SHOT_DIR" || true
exit "$STATUS"
