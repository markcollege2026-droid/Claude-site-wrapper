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

# Compile first, separately, so that a compile error is visible as a file we can read back: workflow
# logs and artifacts are not retrievable from the environment this project is developed in, but a file
# committed to the branch is. Without this split, a typo in a test shows up as nothing but
# "cannot find symbol" in a check-run annotation.
# A dependency-store rate limit (HTTP 429) or a 5xx is not a defect in this project: retry once before
# reporting anything as a failure. Every other error is reported immediately.
gradle_retrying() { # log-file, args...
  local log="$1"; shift
  local status=0
  ./gradlew --no-daemon "$@" > "$log" 2>&1 || status=$?
  if [ "$status" -ne 0 ] && grep -qE "status code 429|status code 5[0-9][0-9]|Could not (GET|HEAD|resolve) " "$log"; then
    echo "transient dependency-store failure; retrying once after 60s" | tee -a "$log"
    sleep 60
    status=0
    ./gradlew --no-daemon "$@" > "$log" 2>&1 || status=$?
  fi
  return "$status"
}

set +e
gradle_retrying /tmp/instrumented-compile.log :app:compileDebugAndroidTestJavaWithJavac --stacktrace
COMPILE=${?}
set -e
mkdir -p docs/ci
{
  echo "# Instrumented compile log"
  echo
  echo "Generated $(date -u +%Y-%m-%dT%H:%MZ). \`compileDebugAndroidTestJavaWithJavac\` exit status: ${COMPILE}."
  if grep -qE "status code 429|status code 5[0-9][0-9]" /tmp/instrumented-compile.log 2>/dev/null; then
    echo
    echo "**This was an infrastructure failure** (the dependency store rate-limited the runner, HTTP 429/5xx),"
    echo "not a compilation error. The job retried once and the retry failed the same way, so the run is"
    echo "marked red; re-running it is the fix."
  fi
  echo
  echo '```'
  grep -E "error:|warning: \[|^e: |cannot find symbol|symbol:|location:|BUILD (SUCCESSFUL|FAILED)" \
    /tmp/instrumented-compile.log | head -200 || true
  echo '```'
  echo
  echo "## Tail"
  echo
  echo '```'
  grep -v "^\s*at " /tmp/instrumented-compile.log | tail -40 || true
  echo '```'
} > docs/ci/instrumented-compile.md
if [ "$COMPILE" -ne 0 ]; then
  echo "androidTest compilation failed; see docs/ci/instrumented-compile.md"
  exit "$COMPILE"
fi

set +e
gradle_retrying /tmp/instrumented.log :app:connectedDebugAndroidTest --stacktrace
STATUS=${?}
set -e
# Emulator runs are the one place where a single unreachable screen is worth a second look; keep the log.
cp /tmp/instrumented.log docs/ci/instrumented-run.log 2>/dev/null || true

adb logcat -d -s ClaudeWebViewLocked:* > /tmp/logcat-wrapper.txt || true
echo "--- wrapper logcat ---"
head -200 /tmp/logcat-wrapper.txt || true

# Launch the app and photograph what the WebView actually rendered, challenge page included.
# The test run above ends with the app uninstalled, so it is reinstalled first; the tests' own
# screenshots die with that uninstall, which is why the surviving picture is taken from outside the
# test process, at a few points in the load.
adb install -r -g app/build/outputs/apk/debug/app-debug.apk >/dev/null 2>&1 || true
adb shell am force-stop app.claudewebview.locked || true
adb shell am start -W -n app.claudewebview.locked/.MainActivity >/dev/null 2>&1 || true
for i in 1 2 3 4; do
  sleep 8
  adb exec-out screencap -p > "$SHOT_DIR/shot-$i.png" 2>/dev/null || true
done
adb shell uiautomator dump /sdcard/window.xml >/dev/null 2>&1 || true
adb pull /sdcard/window.xml "$SHOT_DIR/window.xml" >/dev/null 2>&1 || true
adb shell dumpsys activity activities 2>/dev/null | grep -E "mResumedActivity|topResumedActivity" \
  > "$SHOT_DIR/resumed-activity.txt" || true

# Pull anything the tests wrote to the app's own external files directory. `adb pull` works there
# without run-as; the debug build is also debuggable, so run-as is a fallback.
PKG_DIR="/sdcard/Android/data/app.claudewebview.locked/files/screenshots"
# `adb pull <dir> <dest>` nests the directory; `dir/.` copies the contents instead.
adb pull "$PKG_DIR/." "$SHOT_DIR" >/dev/null 2>&1 || true
# In case it nested anyway, flatten.
find "$SHOT_DIR" -mindepth 2 -name '*.png' -exec mv {} "$SHOT_DIR"/ \; 2>/dev/null || true
if [ -z "$(ls -A "$SHOT_DIR" 2>/dev/null)" ]; then
  for name in $(adb shell run-as app.claudewebview.locked ls "$PKG_DIR" 2>/dev/null | tr -d '\r'); do
    adb exec-out run-as app.claudewebview.locked cat "$PKG_DIR/$name" > "$SHOT_DIR/$name" 2>/dev/null || true
  done
fi

ls -la "$SHOT_DIR" || true
exit "$STATUS"
