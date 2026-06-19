#!/usr/bin/env bash
# Headless integration test: install the built extension into Ghidra's (writable) user Extensions
# dir, import a golden .fjm, and run FjmHeadlessCheck to confirm the Loader + SLEIGH work
# end-to-end (language assignment, memory blocks, disassembly, pcode).
#
# Run from the repo root:  bash editors/ghidra-extension/tools/headless_test.sh [golden-stem]
# Default golden file: prog_w8_v0 (instruction operands are easy to verify by hand).
set -euo pipefail

GHIDRA="${GHIDRA_INSTALL_DIR:-C:/Program Files/ghidra_12.1_PUBLIC}"
HERE="$(cd "$(dirname "$0")" && pwd)"
EXT="$(dirname "$HERE")"
STEM="${1:-prog_w8_v0}"
SCRIPT="${2:-FjmHeadlessCheck.java}"
FJM="$EXT/tools/golden/$STEM.fjm"

# Ghidra version tag (matches the install dir name's suffix), used to find the user Extensions dir.
GVER="$(basename "$GHIDRA" | sed 's/^ghidra_//')"   # e.g. 12.1_PUBLIC
EXTDIR_MSYS="${APPDATA:-$HOME/AppData/Roaming}/ghidra/ghidra_${GVER}/Extensions"

# 1. Build + install the extension into the user Extensions dir (Program Files needs admin).
bash "$HERE/build_ext.sh" >/dev/null
mkdir -p "$EXTDIR_MSYS"
rm -rf "$EXTDIR_MSYS/FlipJump"
unzip -q -o "$EXT"/dist/*.zip -d "$EXTDIR_MSYS"
echo "installed extension into $EXTDIR_MSYS/FlipJump"

# 2. Headless import + post-script on a throwaway project (short path; deep paths fail on Windows).
# Convert paths to Windows form for analyzeHeadless, then disable MSYS mangling for the call.
FJM_WIN="$(cygpath -m "$FJM")"
SCRIPTS_WIN="$(cygpath -m "$HERE")"   # FjmHeadlessCheck.java lives in tools/ (kept out of the shipped zip)
PROJ_MSYS="/c/temp/fjm_headless"
PROJ_WIN='C:\temp\fjm_headless'
rm -rf "$PROJ_MSYS"; mkdir -p "$PROJ_MSYS"

export MSYS2_ARG_CONV_EXCL='*'; export MSYS_NO_PATHCONV=1
"$GHIDRA/support/analyzeHeadless.bat" "$PROJ_WIN" fjmtest \
  -import "$FJM_WIN" \
  -scriptPath "$SCRIPTS_WIN" \
  -postScript "$SCRIPT" \
  -deleteProject 2>&1 | grep -E "FJCHK|FJANALYZE|Using Loader|Using Language|ERROR|Exception" || true
