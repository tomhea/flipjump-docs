# FlipJump Ghidra extension

A [Ghidra](https://ghidra-sre.org/) extension for reverse-engineering FlipJump `.fjm` binaries:

- **Loader** (`FlipJumpLoader`) — parses the `.fjm` format (versions 0–3, incl. raw-LZMA2
  compression and relative jumps), maps word-addressable memory into Ghidra's byte-addressable
  blocks.
- **Processor** (`flipjump` SLEIGH module) — models the single `flip ; jump` instruction with
  strict bit-to-byte P-Code, in four word-size variants (8/16/32/64).
- **Analyzer** (`FlipJumpAnalyzer`) — code/data/variable heuristics, IO and `dbit` labelling,
  Xrefs, and self-modifying-op bookmarks.

Built and tested against **Ghidra 12.1** with **JDK 21**.

## Status

Work in progress — see [the design doc](../../docs/superpowers/specs/2026-06-19-ghidra-extension-design.md).

- [x] M1 — `.fjm` parser core (`FjmFile`) + golden tests (21/21 passing)
- [ ] M2 — SLEIGH processor module
- [ ] M3 — Loader (Ghidra adapter) + headless smoke test
- [ ] M4 — Analyzer
- [ ] M5 — packaged `.zip` + final verification

## Building

```sh
cd editors/ghidra-extension
GHIDRA_INSTALL_DIR="/path/to/ghidra_12.1_PUBLIC" ./gradlew buildExtension
# -> dist/*.zip, installable via Ghidra's File > Install Extensions
```

## Testing the parser core

The `.fjm` parser has no Ghidra dependencies and is tested with a plain JDK (no gradle/JUnit/network)
against golden memory dumps produced by the vendored reference implementation:

```sh
# regenerate golden .fjm + expected-memory dumps from vendor/flip-jump
.venv/Scripts/python.exe editors/ghidra-extension/tools/gen_golden.py
# compile + run the golden comparison
bash editors/ghidra-extension/tools/run_tests.sh
```
