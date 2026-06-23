#!/usr/bin/env bash
# Build the installable Ghidra extension zip. Compiles the SLEIGH specs first (gradle only zips
# them), then runs `gradlew buildExtension`. Requires GHIDRA_INSTALL_DIR in the environment.
#
# Run from the repo root:  bash editors/ghidra-extension/tools/build_ext.sh
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
EXT="$(dirname "$HERE")"

bash "$HERE/build_sleigh.sh"

cd "$EXT"
rm -f dist/*.zip   # avoid stale zips so consumers can glob a single dist/*.zip
./gradlew --offline --console=plain "${@:-buildExtension}"
echo
echo "== dist =="
ls -l dist/ 2>/dev/null || echo "(no dist/)"
