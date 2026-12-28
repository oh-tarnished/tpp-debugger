#!/bin/sh
# Copies the sources of the Link runtime for Kotlin that this app compiles from one fixed commit of runtime-kotlin, and the
# Kotlin that protoc-gen-link wrote for the updates service from one fixed commit of link. It only reads both (git archive).
# Usage: tools/sync-runtime.sh [RUNTIME_KOTLIN [COMMIT [LINK [LINK_COMMIT]]]]
set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
out=$root/runtime/sources
repo=${1:-$root/../embedded/runtime-kotlin}
commit=$(git -C "$repo" rev-parse "${2:-$(cat "$root/runtime/COMMIT")}")
link=${3:-$root/../embedded/link}
link_commit=$(git -C "$link" rev-parse "${4:-$(cat "$root/runtime/LINK_COMMIT")}")
rm -rf "$out"
mkdir -p "$out/updates/generated" "$out/updates/schema"
device=updates/src/test/kotlin/dev/tpp/updates
git -C "$repo" archive "$commit" LICENSE link/core/src/main link/src/main link/drivers/udp/src/main \
    link/adapters/jca/src/main link/adapters/protobuf/src/main updates/core/src/main updates/src/main \
    updates/adapters/jca/src/main $device/ScriptedDevice.kt $device/DeviceCalls.kt $device/DeviceState.kt \
    $device/TestKit.kt android/bluetooth/gatt/src/main android/bluetooth/platform/src/main android/bluetooth/link/src/main |
    tar -x -C "$out"
golden=plugin/tests/cases/updates/golden
for file in link/LinkTable.kt tpp/updates/v1/link/UpdatesLink.kt; do
    git -C "$link" show "$link_commit:$golden/$file" > "$out/updates/generated/$(basename "$file")"
done
git -C "$link" show "$link_commit:updates/updates.binpb" > "$out/updates/schema/updates_descriptor.binpb"
echo "$commit" > "$root/runtime/COMMIT"
echo "$link_commit" > "$root/runtime/LINK_COMMIT"
echo "runtime-kotlin $commit, link $link_commit"
