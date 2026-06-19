#!/usr/bin/env bash
# Compile the FlipJump SLEIGH specs (data/languages/*.slaspec -> *.sla) using Ghidra's
# SleighCompile, the same way data/buildLanguage.xml does. `gradle buildExtension` only zips the
# module, so the .sla files must be built first.
#
# Run from the repo root:  bash editors/ghidra-extension/tools/build_sleigh.sh
set -euo pipefail

GHIDRA="${GHIDRA_INSTALL_DIR:-C:/Program Files/ghidra_12.1_PUBLIC}"
FW="$GHIDRA/Ghidra/Framework"
CP="$FW/SoftwareModeling/lib/*;$FW/Generic/lib/*;$FW/Utility/lib/*"

# Stop Git Bash/MSYS from rewriting the Windows ';'-separated classpath and the '*' globs.
export MSYS2_ARG_CONV_EXCL='*'
export MSYS_NO_PATHCONV=1

cd "$(dirname "$0")/.."/data
java -Xmx2048M -cp "$CP" ghidra.pcodeCPort.slgh_compile.SleighCompile \
  -i sleighArgs.txt -a ./languages
