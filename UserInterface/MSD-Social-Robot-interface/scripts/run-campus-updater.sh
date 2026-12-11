#!/usr/bin/env bash
set -euo pipefail
# In the repo: build with ./gradlew :backend:installDist first.
# Portable layout: put this launcher beside a lib/ directory containing the built distribution JARs.
script_dir="$(cd "$(dirname "$0")" && pwd)"
if [[ -d "$script_dir/lib" ]]; then
  updater_lib="$script_dir/lib"
else
  updater_lib="$script_dir/../backend/build/install/backend/lib"
fi
[[ -d "$updater_lib" ]] || { printf 'Build the updater distribution first: ./gradlew :backend:installDist\n' >&2; exit 1; }
java_bin="java"
if [[ -n "${JAVA_HOME:-}" ]]; then java_bin="$JAVA_HOME/bin/java"; fi
exec "$java_bin" -cp "$updater_lib/*" edu.rit.campus.backend.updater.UpdateMainKt "$@"
