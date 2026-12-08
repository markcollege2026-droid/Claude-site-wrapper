#!/usr/bin/env bash
# Measures whether the app's main WebView and sidebar are fully scrollable at one screen size.
# Invoked from the emulator runner; it must be a single command because that action executes each
# line of its `script:` input in a separate shell.
set -u
SCREEN="${1:?usage: responsive-probe.sh WxH}"
EVIDENCE="docs/evidence/responsive"
mkdir -p "$EVIDENCE"
set -x
adb shell wm size "$SCREEN" 2>&1 | tee "$EVIDENCE/wm-size.txt"
adb shell wm density 320 2>&1 | tee "$EVIDENCE/wm-density.txt"
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb logcat -c || true
set -o pipefail
# One bounded retry for the harness flake demonstrated on the instrumented job (run 46481276763:
# zero test cases, zero failures, and a re-dispatch of the same commit was fully green): a
# no-verdict run is retried once on the same emulator. Real failures always report their cases,
# so they are never retried; a second zero fails the probe below.
run_suite() {
  ./gradlew --no-daemon :app:connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.class=app.claudewebview.locked.web.ResponsiveScrollTest \
    --stacktrace 2>&1 | tee -a "$EVIDENCE/gradle-$SCREEN.log"
  GRADLE_EXIT="${PIPESTATUS[0]}"
}
count_cases() {
  find app/build/outputs/androidTest-results/connected -name '*.xml' -type f \
    -exec grep -h -o '<testcase' {} + 2>/dev/null | wc -l
}
rm -f "$EVIDENCE/gradle-$SCREEN.log"
run_suite
if [ "$(count_cases)" = "0" ]; then
  echo "::warning title=Responsive harness flake at $SCREEN::The suite reported no test cases at all; retrying once on the same emulator"
  rm -rf app/build/outputs/androidTest-results/connected
  sleep 20
  run_suite
fi
if [ "$(count_cases)" = "0" ]; then
  echo "responsive run at $SCREEN produced no test cases even after one retry"
  exit 1
fi
adb logcat -d -s ClaudeWebViewLocked:V > "$EVIDENCE/logcat-$SCREEN.txt" || true
echo "=== responsive probe at $SCREEN ==="
grep 'responsive probe' "$EVIDENCE/logcat-$SCREEN.txt" || true
echo "gradle exit: $GRADLE_EXIT"
exit "$GRADLE_EXIT"
