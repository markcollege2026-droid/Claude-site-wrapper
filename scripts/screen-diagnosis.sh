#!/usr/bin/env bash
# Reproduces the on-device screen-size problem in CI: boots the app at one WxH@density, drives the
# live page with real touch events via ScreenDiagnosisTest, and collects screenshots + logcat.
# Invoked from the emulator runner; it must be a single command because that action runs each line
# of its `script:` input in a separate shell.
set -u
ENTRY="${1:?usage: screen-diagnosis.sh WxH@density}"
SIZE="${ENTRY%@*}"
DENSITY="${ENTRY#*@}"
EVIDENCE="docs/evidence/screen-diagnosis/$ENTRY"
mkdir -p "$EVIDENCE"
set -x
adb shell wm size "$SIZE" 2>&1 | tee "$EVIDENCE/wm-size.txt"
adb shell wm density "$DENSITY" 2>&1 | tee "$EVIDENCE/wm-density.txt"
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb shell rm -f /data/local/tmp/ui-*.png 2>&1 || true
adb logcat -c || true
set -o pipefail
./gradlew --no-daemon :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=app.claudewebview.locked.ScreenDiagnosisTest \
  --stacktrace 2>&1 | tee "$EVIDENCE/gradle.log"
GRADLE_EXIT="${PIPESTATUS[0]}"
adb logcat -d -s ClaudeWebViewLocked:V > "$EVIDENCE/logcat.txt" || true
adb logcat -d -b crash > "$EVIDENCE/logcat-crash.txt" || true
adb logcat -d -t 1200 > "$EVIDENCE/logcat-recent.txt" || true
mkdir -p "$EVIDENCE/shots"
for f in $(adb shell ls /data/local/tmp/ 2>/dev/null | tr -d '\r' | grep '^ui-' || true); do
  adb pull "/data/local/tmp/$f" "$EVIDENCE/shots/$f" >/dev/null 2>&1 || true
done
adb shell dumpsys window displays > "$EVIDENCE/displays.txt" 2>&1 || true
echo "=== screen diagnosis at $ENTRY ==="
grep -E 'diagnosis (device|webview|loaded|\[|connect-row|tapping)' "$EVIDENCE/logcat.txt" | cut -c1-600 || true
echo "gradle exit: $GRADLE_EXIT"
ls -la "$EVIDENCE/shots" || true
exit "$GRADLE_EXIT"
