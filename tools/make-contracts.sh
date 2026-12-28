#!/bin/sh
# Writes the contract files of the starter service: the descriptor set of thermo.proto, with its comments, and the numbers
# that protoc-gen-link gave it. It only reads the link repository. Usage: tools/make-contracts.sh [LINK_REPOSITORY]
set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
link=${1:-$root/../embedded/link}
out=$root/engine/src/main/resources/contracts
mkdir -p "$out"
protoc --include_imports --include_source_info --descriptor_set_out="$out/thermo.binpb" \
    -I "$link/examples/starter/proto" -I "$link/plugin/tests/common" acme/thermo/v1/thermo.proto
cp "$link/plugin/tests/cases/starter/golden/acme/thermo/v1/thermo.link.json" "$out/thermo.link.json"
