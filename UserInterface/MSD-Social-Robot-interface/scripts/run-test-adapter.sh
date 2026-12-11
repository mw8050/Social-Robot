#!/usr/bin/env bash
set -euo pipefail
script_dir="$(cd "$(dirname "$0")" && pwd)"
if [[ -d "$script_dir/lib" ]]; then bridge_lib="$script_dir/lib"; else bridge_lib="$script_dir/../backend/build/install/backend/lib"; fi
[[ -d "$bridge_lib" ]] || { printf 'Build the backend distribution first.\n' >&2; exit 1; }
java_bin="java"
if [[ -n "${JAVA_HOME:-}" ]]; then java_bin="$JAVA_HOME/bin/java"; fi
exec "$java_bin" -cp "$bridge_lib/*" edu.rit.campus.backend.bridge.TestAdapterMainKt "$@"
