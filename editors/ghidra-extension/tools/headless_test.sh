#!/usr/bin/env bash
# Headless integration test for the FlipJump extension. Runs against an ISOLATED Ghidra user-config
# dir (its own APPDATA under C:\temp) so it never touches — or gets blocked by — a running Ghidra
# GUI that holds the installed extension jar.
#
# Run from the repo root:  bash editors/ghidra-extension/tools/headless_test.sh [golden-stem] [Script.java]
# Defaults: prog_w8_v0 + FjmHeadlessCheck.java
set -uo pipefail

GHIDRA="${GHIDRA_INSTALL_DIR:-C:/Program Files/ghidra_12.1_PUBLIC}"
HERE="$(cd "$(dirname "$0")" && pwd)"
EXT="$(dirname "$HERE")"
STEM="${1:-prog_w8_v0}"
SCRIPT="${2:-FjmHeadlessCheck.java}"
FJM="$EXT/tools/golden/$STEM.fjm"
GVER="$(basename "$GHIDRA" | sed 's/^ghidra_//')"   # e.g. 12.1_PUBLIC

# Isolated config so a running GUI never conflicts (no shared, lockable extension jar).
ISO_MSYS="/c/temp/fjm_appdata"
ISO_WIN='C:\temp\fjm_appdata'
EXTDIR_MSYS="$ISO_MSYS/ghidra/ghidra_${GVER}/Extensions"

# 1. Build + install the extension into the isolated config dir.
bash "$HERE/build_ext.sh" >/dev/null
rm -rf "$EXTDIR_MSYS/FlipJump" 2>/dev/null || true
mkdir -p "$EXTDIR_MSYS"
ZIP="$(ls -t "$EXT"/dist/*.zip | head -1)"
unzip -q -o "$ZIP" -d "$EXTDIR_MSYS"
echo "installed extension into isolated config $EXTDIR_MSYS/FlipJump"

# 2. Headless import + post-script on a throwaway project (short path; deep paths fail on Windows).
FJM_WIN="$(cygpath -m "$FJM")"
SCRIPTS_WIN="$(cygpath -m "$HERE")"
PROJ_MSYS="/c/temp/fjm_headless"
PROJ_WIN='C:\temp\fjm_headless'
rm -rf "$PROJ_MSYS"; mkdir -p "$PROJ_MSYS"

export MSYS2_ARG_CONV_EXCL='*'; export MSYS_NO_PATHCONV=1
export APPDATA="$ISO_WIN"   # point Ghidra at the isolated config (where we installed the extension)
"$GHIDRA/support/analyzeHeadless.bat" "$PROJ_WIN" fjmtest \
  -import "$FJM_WIN" \
  -scriptPath "$SCRIPTS_WIN" \
  -postScript "$SCRIPT" \
  -deleteProject 2>&1 | grep -E "FJCHK|FJANALYZE|Using Loader|Using Language|ERROR|Exception" || true
