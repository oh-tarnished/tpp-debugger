#!/bin/sh
# Copies the sources of the Link runtime for Kotlin that this app compiles from one fixed commit of runtime-kotlin.
# It only reads that repository (git archive). Usage: tools/sync-runtime.sh [REPOSITORY] [COMMIT]
set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
repo=${1:-$root/../embedded/runtime-kotlin}
commit=$(git -C "$repo" rev-parse "${2:-$(cat "$root/runtime/COMMIT")}")
rm -rf "$root/runtime/sources"
mkdir -p "$root/runtime/sources"
git -C "$repo" archive "$commit" LICENSE link/core/src/main link/src/main link/drivers/udp/src/main link/adapters/jca/src/main \
    android/bluetooth/gatt/src/main android/bluetooth/platform/src/main android/bluetooth/link/src/main |
    tar -x -C "$root/runtime/sources"
echo "$commit" > "$root/runtime/COMMIT"
echo "runtime-kotlin $commit"
