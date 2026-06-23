# FlipJump Ghidra extension

A [Ghidra](https://ghidra-sre.org/) extension for reverse-engineering FlipJump `.fjm` binaries.
FlipJump is a one-instruction-set computer: the single instruction `a;b` flips (inverts) the bit at
bit-address `a`, then jumps to bit-address `b`.

- **Loader** (`FlipJumpLoader`) — parses the `.fjm` format (versions 0–3, including raw-LZMA2
  compression and relative jumps), selects the matching word-size language, and maps
  word-addressable memory into Ghidra's byte-addressable blocks.
- **Processor** (`flipjump` SLEIGH module) — models the single `flip ; jump` instruction with
  strict bit-to-byte P-Code, in four word-size variants (`flipjump:LE:{8,16,32,64}:default`).
- **Analyzer** (`FlipJumpAnalyzer`) — disassembles every op (so the whole image reads in op-sized
  cells and the instruction count equals the op count), classifies each as code/data/variable/input,
  and adds `flip`/`jump` Xrefs, IO and `label + dbit + x` operand annotations, `data_`/`var_` labels,
  and self-loop / self-modifying-op bookmarks.

Built and tested against **Ghidra 12.1** with **JDK 21**.

## Status — complete

All milestones implemented and verified (see [the design doc](../../docs/superpowers/specs/2026-06-19-ghidra-extension-design.md)):

- [x] **M1** — `.fjm` parser core (`FjmFile`) + golden tests (21/21 passing)
- [x] **M2** — SLEIGH processor module (4 word-size variants)
- [x] **M3** — Loader (Ghidra adapter) + headless smoke test
- [x] **M4** — Analyzer (heuristics, Xrefs, labels, bookmarks)
- [x] **M5** — packaged `.zip`, docs, full-suite verification

## How it maps bit-addresses to Ghidra

FlipJump memory is bit-addressed; Ghidra is byte-addressed. The extension uses a flat
little-endian byte layout where bit-address `a` lives at byte `a>>3`, bit `a&7`:

- **flip**: `b = *[ram]:1 (a>>3); *[ram]:1 (a>>3) = b ^ (1 << (a&7))`
- **jump**: `goto [ram](b>>3)` — always the *byte* address, never the raw bit-address.

### Disassembly display

An op `a;b` is shown as `a ; b` (no `FJ` mnemonic), with these special cases derived from the
FlipJump conventions:

| Case | Shown as | Why |
|------|----------|-----|
| `flip == 0` | `; b` | flip of bit 0 is a no-op; the flip is "missing" |
| `flip == 2w` | `IO ; b` | flipping bit `2w` outputs `0` |
| `flip == 2w+1` | `IO+1 ; b` | flipping bit `2w+1` outputs `1` |
| `flip` is `label + k` (`k < dw`) | `label + k`, or `label + dbit + x` if `k == dbit+x` | flip into a labelled variable, shown relative to it |
| `jump` is `k·dw` (op-aligned) | `k*dw` | op-index form (jump targets land on op boundaries) |
| `jump` targets the next op | `a ;` | sequential fall-through; the jump is omitted |
| data op (`flip 0`, `jump k·dw`) | `; k*dw` (labelled `data_<bit-addr>` above `16·dw`) | a data word |

Notes:
- `IO` vs `IO+1` are distinct because they select which bit is output — they live in the same
  *byte*, so this distinction is in the SLEIGH operand (bit-granular), not a byte-granular reference.
- The flip `label + offset` / `label + dbit + x` text is bit-granular, which Ghidra references can't
  express (they're byte-granular). It's done with an **equate** keyed on the flip's bit-value (which
  uniquely identifies the target); the WRITE xref is kept as a non-primary reference so it still
  appears in the xref list without overriding the equate text.
- "Omit jump on fall-through" can't be a token pattern (it depends on the op's own address), so the
  loader sets a `jnext` context bit on those ops and the SLEIGH spec has a matching constructor.
- Every op is disassembled as an instruction (no data items), so the instruction count equals the
  op count (`# of Bytes / (Address Size · 2)`, one op = two words).

The four language variants exist because `w` is fixed per file (in the header) but a `.slaspec` is
static; the Loader picks `flipjump:LE:<w>:default` from the header's `word_size`. For `w=64`,
`dw=128` exceeds SLEIGH's 64-bit token cap, so the two operands use two 64-bit tokens.

Note: because FlipJump addresses are bit-granular while Ghidra references/labels are byte-granular,
the analyzer emits the byte-granular `flip`/`jump` references as real Ghidra references, while the
bit-level `IO + n` and `label + dbit + x` offsets are emitted as EOL comments.

## Building

```sh
cd editors/ghidra-extension
GHIDRA_INSTALL_DIR="/path/to/ghidra_12.1_PUBLIC" bash tools/build_ext.sh
# -> dist/ghidra_<ver>_<date>_FlipJump.zip
```

Compiling SLEIGH and packaging are separate steps; `tools/build_ext.sh` runs `tools/build_sleigh.sh`
(SleighCompile) then `gradlew buildExtension`. The only third-party dependency, `org.tukaani.xz`
(raw LZMA2 for version-3 files), ships inside Ghidra, so the build needs no network.

## Installing

In Ghidra: **File ▸ Install Extensions ▸ +**, choose the built `.zip`, and restart. Then import a
`.fjm` file — the FlipJump loader is selected automatically. (For headless/CI, extract the zip into
Ghidra's user extensions dir, e.g. `%APPDATA%/ghidra/ghidra_12.1_PUBLIC/Extensions/`.)

## Testing

```sh
# Everything (parser golden + headless loader/SLEIGH on w=8 and real w=64/v3 + analyzer):
bash tools/verify_all.sh

# Just the dependency-free parser core (plain JDK, no gradle/JUnit/network):
.venv/Scripts/python.exe tools/gen_golden.py   # golden dumps from vendor/flip-jump
bash tools/run_tests.sh

# Headless integration (installs the built extension into Ghidra's user dir, imports, inspects):
bash tools/headless_test.sh prog_w8_v0    FjmHeadlessCheck.java   # loader + SLEIGH
bash tools/headless_test.sh analyzer_demo FjmAnalyzeCheck.java    # analyzer markup
```

The parser is validated against the vendored reference implementation (`vendor/flip-jump`): golden
memory dumps come from the reference `Reader`, across every `(word_size, version)` combination plus
real compiler-produced corpus files.
