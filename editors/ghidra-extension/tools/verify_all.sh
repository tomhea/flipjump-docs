#!/usr/bin/env bash
# Full verification suite for the FlipJump Ghidra extension. Runs:
#   1. the dependency-free FjmFile golden tests (all word sizes x versions + real corpus files);
#   2. a headless loader+SLEIGH check on a synthetic w=8 file;
#   3. the same check on a real w=64/v3 corpus file (real LZMA2 + relative jumps);
#   4. a headless analyzer check on the crafted demo (xrefs, bookmarks, labels, classification).
#
# Run from the repo root:  bash editors/ghidra-extension/tools/verify_all.sh
set -uo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
fail=0

run() { # <label> <expected-marker> <command...>
	local label="$1" marker="$2"; shift 2
	echo "=================================================================="
	echo "== $label"
	echo "=================================================================="
	local out
	out="$("$@" 2>&1)"
	echo "$out" | grep -E "PASS|FAIL|passed|FJCHK (INSN|PASS|FAIL)|FJANALYZE (COUNTS|PASS|FAIL)" || true
	if echo "$out" | grep -q "$marker"; then
		echo "  -> OK"
	else
		echo "  -> FAILED ($label)"
		fail=1
	fi
}

# Regenerate golden + demo inputs from the reference implementation.
.venv/Scripts/python.exe "$HERE/gen_golden.py" >/dev/null
.venv/Scripts/python.exe "$HERE/gen_analyzer_fjm.py" >/dev/null

run "Parser golden tests"            "OK"            bash "$HERE/run_tests.sh"
run "Headless loader/SLEIGH (real w=64/v3)" "FJCHK PASS" bash "$HERE/headless_test.sh" real_func_tests_func1 FjmHeadlessCheck.java
run "Headless display rules (w=8: f;j, IO/IO+1, missing flip, omit jump, data ;x*dw)" "FJCHK PASS" bash "$HERE/headless_test.sh" display_demo FjmHeadlessCheck.java
run "Headless flip equates (label+offset / label+dbit+x)" "FJEQ PASS" bash "$HERE/headless_test.sh" flip_demo FjmEquateCheck.java
run "Headless analyzer"              "FJANALYZE PASS" bash "$HERE/headless_test.sh" analyzer_demo FjmAnalyzeCheck.java
run "Headless data-run op resolution (w=16: refs -> per-op DATA_ label; rename shows new name)" "FJIDX PASS" bash "$HERE/headless_test.sh" datarun_demo FjmIndexCheck.java

echo "=================================================================="
if [ "$fail" -eq 0 ]; then
	echo "ALL CHECKS PASSED"
else
	echo "SOME CHECKS FAILED"
fi
exit "$fail"
