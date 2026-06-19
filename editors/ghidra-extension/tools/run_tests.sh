#!/usr/bin/env bash
# Compile and run the dependency-free FjmFile golden tests with a plain JDK (no gradle/JUnit).
# Run from the repo root:  bash editors/ghidra-extension/tools/run_tests.sh
set -euo pipefail

EXT="editors/ghidra-extension"
BUILD="$EXT/build"
OUT="$BUILD/test-classes"
GHIDRA="${GHIDRA_INSTALL_DIR:-C:/Program Files/ghidra_12.1_PUBLIC}"
XZ_SRC="$GHIDRA/Ghidra/Framework/Project/lib/xz-1.9.jar"

mkdir -p "$OUT"

# Copy the xz jar to a relative, space-free path so a ';'-joined Windows classpath resolves
# cleanly under Git Bash (MSYS leaves relative paths unmangled; the Windows JVM splits on ';').
cp "$XZ_SRC" "$BUILD/xz-1.9.jar"
XZ="$BUILD/xz-1.9.jar"

echo "== compile =="
javac -d "$OUT" -cp "$XZ" \
  "$EXT/src/main/java/flipjump/FjmException.java" \
  "$EXT/src/main/java/flipjump/FjmFile.java" \
  "$EXT/src/test/java/flipjump/FjmFileTest.java"

echo "== run =="
java -cp "$OUT;$XZ" flipjump.FjmFileTest "$EXT/tools/golden"
