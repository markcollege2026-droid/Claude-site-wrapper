#!/usr/bin/env bash
# API-34 logged-out emulator smoke driver invoked by reactivecircus/android-emulator-runner as ONE
# single-line `script: bash tools/ci/run-emulator-smoke.sh` entry.
#
# Why a file: android-emulator-runner's parseScript() splits EVERY non-empty line into a separate
# `sh -c <line>` process (Ubuntu `sh` = dash: no `pipefail`, no shared variables or multiline blocks).
# Running this file under bash preserves pipefail, variables, subshell capture, and stage logging.
#
# Logged-out & credential-free: never captures page text, cookies, or raw logcat (only AndroidRuntime:E).
set -uo pipefail

cd "${GITHUB_WORKSPACE:-$PWD}"
mkdir -p out

set +e
(
  set -euo pipefail
  echo "== stage: resolve identity & verify APK hashes =="
  BASE_ID="$(grep -E '^APP_ID=' gradle.properties | cut -d= -f2- | tr -d '[:space:]')"
  BASE_ID="${APP_ID:-$BASE_ID}"
  NS="$(grep -E '^APP_NAMESPACE=' gradle.properties | cut -d= -f2- | tr -d '[:space:]')"
  NS="${APP_NAMESPACE:-$NS}"
  SUFFIX="$(grep -E '^DEBUG_APP_ID_SUFFIX=' gradle.properties | cut -d= -f2- | tr -d '\r')"
  if [ -n "${DEBUG_APP_ID_SUFFIX+x}" ]; then SUFFIX="$DEBUG_APP_ID_SUFFIX"; fi
  PKG="${BASE_ID}${SUFFIX}"

  SUMS_PATH="$(find artifacts/debug -type f -name SHA256SUMS.debug -print -quit)"
  DBG_PATH="$(find artifacts/debug -type f -name app-debug.apk -print -quit)"
  TEST_PATH="$(find artifacts/debug -type f -name app-debug-androidTest.apk -print -quit)"
  if [ ! -f "$SUMS_PATH" ] || [ ! -f "$DBG_PATH" ] || [ ! -f "$TEST_PATH" ]; then
    echo "Missing downloaded artifact(s): SUMS=$SUMS_PATH DBG=$DBG_PATH TEST=$TEST_PATH"
    find artifacts/debug -maxdepth 6 -type f 2>/dev/null || true
    exit 1
  fi
  actual="$(awk '$2=="app-debug.apk"{print $1}' "$SUMS_PATH")"
  if [ -z "$actual" ] || [ "$actual" != "$(sha256sum "$DBG_PATH" | awk '{print $1}')" ]; then
    echo "app-debug.apk SHA-256 mismatch against $SUMS_PATH"
    exit 1
  fi
  test_apk_sum="$(awk '$2=="app-debug-androidTest.apk"{print $1}' "$SUMS_PATH")"
  if [ -z "$test_apk_sum" ] || [ "$test_apk_sum" != "$(sha256sum "$TEST_PATH" | awk '{print $1}')" ]; then
    echo "app-debug-androidTest.apk SHA-256 mismatch against $SUMS_PATH"
    exit 1
  fi
  echo "Verified downloaded APK sha256=$actual (androidTest=$test_apk_sum) for package $PKG" | tee out/apk-sha256.txt

  echo "== stage: device & WebView inventory =="
  echo "ANDROID_SERIAL=${ANDROID_SERIAL:-<default>} EMULATOR_PORT=${EMULATOR_PORT:-<default>}"
  adb devices -l
  adb shell getprop sys.boot_completed
  adb shell getprop ro.build.version.sdk
  adb shell dumpsys webviewupdate 2>&1 | head -n 40 || true

  echo "== stage: install same-key target + instrumentation APKs =="
  adb install -r "$DBG_PATH"
  adb install -r "$TEST_PATH"

  echo "== stage: am instrument ${PKG}.test =="
  set +e
  adb shell am instrument -w -r "${PKG}.test/androidx.test.runner.AndroidJUnitRunner" > out/instrumentation.txt 2>&1
  rc=$?
  set -e
  cat out/instrumentation.txt
  echo "am instrument exit=$rc"
  if [ "$rc" -ne 0 ] || ! grep -q '^OK (' out/instrumentation.txt; then
    echo "== AndroidRuntime error tail (Java crashes only; no URL/page capture) =="
    adb logcat -d -t 120 -s AndroidRuntime:E 2>&1 | tail -n 80 > out/logcat-androidruntime.txt || true
    cat out/logcat-androidruntime.txt || true
    exit 1
  fi

  echo "== stage: launch MainActivity & capture logged-out screenshot =="
  adb shell am start -W -n "${PKG}/${NS}.MainActivity" > out/activity-launch.txt 2>&1
  cat out/activity-launch.txt
  sleep 6
  adb exec-out screencap -p > out/emulator-screen.png
  test -s out/emulator-screen.png
  echo "Screenshot bytes: $(wc -c < out/emulator-screen.png)"
  echo "EMULATOR_SCRIPT_OK"
) > out/emulator-script.log 2>&1
rc=$?
cat out/emulator-script.log
exit "$rc"
