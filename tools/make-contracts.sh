#!/bin/sh
# Writes the built-in contract files: the descriptor set of a .proto, with its comments, and the numbers that
# protoc-gen-link gave it. thermo is the starter service of the link repository, buildlight the build light of the firmware
# repository, updates the firmware updates of the link repository. It needs protoc and kiln, and only reads both. Usage: tools/make-contracts.sh [LINK_REPOSITORY [FIRMWARE_REPOSITORY]]
set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
link=${1:-$root/../embedded/link}
firmware=${2:-$root/../embedded/firmware}
out=$root/engine/src/main/resources/contracts
mkdir -p "$out"
protoc --include_imports --include_source_info --descriptor_set_out="$out/thermo.binpb" \
    -I "$link/examples/starter/proto" -I "$link/plugin/tests/common" acme/thermo/v1/thermo.proto
cp "$link/plugin/tests/cases/starter/golden/acme/thermo/v1/thermo.link.json" "$out/thermo.link.json"
light=$firmware/examples/build-light
# kiln has the Google and validation protos that this one imports.
(cd "$light" && kiln -I proto --emit "descriptors=$out/buildlight.binpb" proto/buildlight/v1/buildlight.proto)
cp "$light/gen/link/link.link.json" "$out/buildlight.link.json"
# The updates service: link keeps its descriptor set, with comments, beside the proto.
cp "$link/updates/updates.binpb" "$out/updates.binpb"
cp "$link/plugin/tests/cases/updates/golden/tpp/updates/v1/updates.link.json" "$out/updates.link.json"
