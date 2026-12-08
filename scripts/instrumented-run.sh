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
set +e
./gradlew --no-daemon :app:compileDebugAndroidTestJavaWithJavac --stacktrace \
  > /tmp/instrumented-compile.log 2>&1
COMPILE=${?}
set -e
mkdir -p docs/ci
{
  echo "# Instrumented compile log"
  echo
  echo "Generated $(date -u +%Y-%m-%dT%H:%MZ). \`compileDebugAndroidTestJavaWithJavac\` exit status: ${COMPILE}."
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
./gradlew --no-daemon :app:connectedDebugAndroidTest --stacktrace 2>&1 | tee /tmp/instrumented.log
STATUS=${PIPESTATUS[0]}
set -e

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
