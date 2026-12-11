#!/usr/bin/env bash
set -euo pipefail
repo_dir="$(cd "$(dirname "$0")/.." && pwd)"
apk_path="$repo_dir/app/build/outputs/apk/debug/app-debug.apk"
if [[ ! -f "$apk_path" ]]; then
  printf 'Build first with scripts/build-demo.sh\n' >&2; exit 1
fi
campus_adb="$(command -v adb || true)"
if [[ -z "$campus_adb" ]]; then
  campus_sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
  if [[ -z "$campus_sdk" && -f "$repo_dir/local.properties" ]]; then
    campus_sdk="$(sed -n 's/^sdk.dir=//p' "$repo_dir/local.properties")"
  fi
  campus_adb="$campus_sdk/platform-tools/adb"
fi
if [[ ! -x "$campus_adb" ]]; then
  printf 'Android platform-tools were not found. Open the project in Android Studio or set ANDROID_HOME.\n' >&2; exit 1
fi
if [[ $# -gt 0 ]]; then target=(-s "$1"); else target=(-d); fi
"$campus_adb" "${target[@]}" get-state
"$campus_adb" "${target[@]}" install -r "$apk_path"
"$campus_adb" "${target[@]}" shell am start -n edu.rit.msd.campusassistant.demo/edu.rit.campus.app.MainActivity
