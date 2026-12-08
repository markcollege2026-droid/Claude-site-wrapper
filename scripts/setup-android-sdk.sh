#!/usr/bin/env bash
# Prepare the GitHub runner's preinstalled Android SDK for this project.
#
# Used instead of a third-party setup action so the build's trust path contains only actions that do
# what their name says. Idempotent: it locates the SDK, exports it to later steps, accepts the licences
# and installs the platform/build-tools only if they are missing.
set -euo pipefail

candidates=(
  "${ANDROID_HOME:-}"
  "${ANDROID_SDK_ROOT:-}"
  "/usr/local/lib/android/sdk"
  "$HOME/Android/Sdk"
)

sdk=""
for candidate in "${candidates[@]}"; do
  if [ -n "$candidate" ] && [ -d "$candidate" ]; then
    sdk="$candidate"
    break
  fi
done

if [ -z "$sdk" ]; then
  echo "::error title=No Android SDK::none of the known SDK locations exists on this runner"
  exit 1
fi

echo "Android SDK: $sdk"
echo "ANDROID_HOME=$sdk" >> "$GITHUB_ENV"
echo "ANDROID_SDK_ROOT=$sdk" >> "$GITHUB_ENV"
echo "PATH=$sdk/cmdline-tools/latest/bin:$sdk/platform-tools:$PATH" >> "$GITHUB_ENV"

SDKMANAGER=""
for path in "$sdk/cmdline-tools/latest/bin/sdkmanager" "$sdk/cmdline-tools/bin/sdkmanager" \
            "$sdk/tools/bin/sdkmanager"; do
  if [ -x "$path" ]; then SDKMANAGER="$path"; break; fi
done

if [ -n "$SDKMANAGER" ]; then
  yes | "$SDKMANAGER" --licenses > /dev/null 2>&1 || true   # licence text is noise, not a secret
  # Install what the project compiles against if the image does not already have it.
  install=()
  [ -d "$sdk/platforms/android-35" ] || install+=("platforms;android-35")
  [ -d "$sdk/build-tools/35.0.0" ] || install+=("build-tools;35.0.0")
  if [ ${#install[@]} -gt 0 ]; then
    echo "Installing: ${install[*]}"
    "$SDKMANAGER" --install "${install[@]}"
  fi
else
  echo "::warning title=No sdkmanager::falling back to whatever the image has installed"
fi

echo "--- installed platforms ---"
ls "$sdk/platforms" 2>/dev/null || true
echo "--- installed build-tools ---"
ls "$sdk/build-tools" 2>/dev/null || true
