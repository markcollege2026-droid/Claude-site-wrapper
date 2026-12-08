#!/usr/bin/env bash
# Runs the guard suite on the booted emulator, with one bounded retry for a demonstrated harness
# flake: run 46481276763 failed with "0 test cases reported, 0 failed" and a re-dispatch of the
# *same* commit was fully green - i.e. the emulator/instrumentation sometimes produces no verdict
# at all. Invoked from the emulator runner as a single command, because that action executes each
# line of its `script:` input in a separate shell (the same reason responsive-probe.sh exists).
#
# Contract with the caller (android.yml, "Run the guards on a real WebView"):
#   - stdout/stderr is teed to /tmp/gradle-instrumented.log by the caller;
#   - the gradle exit code is written to /tmp/gradle-exit (the file the caller already reads);
#   - a zero-result run that is still zero after the retry writes /tmp/instrumented-failed,
#     so the step fails instead of passing on a missing verdict.
set -u

RESULTS_DIR="app/build/outputs/androidTest-results/connected"

run_suite() {
  ./gradlew --no-daemon :app:connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.notClass=app.claudewebview.locked.ScreenDiagnosisTest \
    --stacktrace
  echo $? > /tmp/gradle-exit
}

count_cases() {
  find "$RESULTS_DIR" -name '*.xml' -type f -exec grep -h -o '<testcase' {} + 2>/dev/null | wc -l
}

run_suite

# A run that reported no test cases is a harness flake, not a verdict. A real failure always
# reports its cases, so this retry can never mask one; a second zero stays red (below).
if [ "$(count_cases)" = "0" ]; then
  echo "::warning title=Instrumented harness flake::The suite reported no test cases at all (emulator/instrumentation flake, cf. run 46481276763); retrying once on the same emulator"
  rm -rf "$RESULTS_DIR"
  sleep 20
  run_suite
fi

if [ "$(count_cases)" = "0" ]; then
  echo "instrumented run produced no test cases even after one retry" > /tmp/instrumented-failed
fi
