#!/usr/bin/env bash
set -euo pipefail
repo_dir="$(cd "$(dirname "$0")/.." && pwd)"
cd "$repo_dir"
./gradlew :core:test :backend:test :app:assembleDebug
printf '\nAPK ready: %s/app/build/outputs/apk/debug/app-debug.apk\n' "$repo_dir"
