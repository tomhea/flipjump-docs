# FlipJump Ghidra Extension — Design

A Ghidra extension for the FlipJump architecture: a `.fjm` loader, a SLEIGH processor module, and
a post-load analyzer. Lives at `editors/ghidra-extension/`, alongside the existing VS Code and
JetBrains editor tooling. Built with `gradle buildExtension` into an installable `.zip`.

Target toolchain: **Ghidra 12.1 PUBLIC**, **JDK 21**, gradle wrapper **9.5.1** (≥ Ghidra's min 8.5).

## FlipJump in one paragraph

FlipJump is a one-instruction-set computer. The single instruction `a;b` flips (inverts) the bit
at bit-address `a`, then jumps to bit-address `b`. An instruction is two memory words; a word is
`w` bits (`w ∈ {8,16,32,64}`). `dw = 2w` is one instruction; `dbit = w + ceil(log2(2w))` is the
bit-distance from a variable's start to its value. Execution starts at bit-address 0.

## Source of truth

The vendored reference implementation `vendor/flip-jump` (the `flipjump` Python package) is ground
truth. Where the original project prose disagrees with the reference reader/writer, the reference
wins. Two deviations were found and corrected:

1. **Relative-jump reconstruction (v2/v3).** Prose said
   `actual = stored + word_address_of_this_jump_word`. The reference
   (`fjm_reader.py` / `fjm_writer.py`) actually computes
   `actual = (stored + word_index * w) & ((1<<w) - 1)` — the offset added is the jump word's
   **bit-address** (`word_index * w`), not its word address, and the result is masked to `w` bits.
2. **Compression format.** Prose said "LZMA2-compressed". The reference uses liblzma
   `FORMAT_RAW` with a single `FILTER_LZMA2` — a **raw LZMA2 stream**, not an `.xz`/`.lzma`
   container. Java decodes it with `org.tukaani.xz.LZMA2InputStream` (the `xz-1.9.jar` that ships
   inside Ghidra). The format stores no preset, so the decoder dictionary is sized at 64 MiB
   (LZMA preset 9, the largest the writer can use); a raw decoder accepts any dictionary at least
   as large as the one used to compress.

## Architecture

```
editors/ghidra-extension/
├── build.gradle, settings.gradle, gradlew[.bat], gradle/wrapper/   # self-contained, offline build
├── extension.properties, Module.manifest
├── data/languages/                 # SLEIGH: flipjump.ldefs/.cspec + .sinc + flipjump_{8,16,32,64}.slaspec
├── src/main/java/flipjump/
│   ├── FjmFile.java                 # PURE parser (no Ghidra imports) — testable core
│   ├── FjmException.java
│   ├── FlipJumpLoader.java          # thin Ghidra Loader adapter over FjmFile
│   └── FlipJumpAnalyzer.java        # post-load heuristics, markup, Xrefs, bookmarks
├── src/test/java/flipjump/FjmFileTest.java   # dependency-free golden harness (plain `java`)
└── tools/                          # gen_golden.py, run_tests.sh, golden/ (.fjm + .expected)
```

### `.fjm` format (little-endian throughout)

Header: `u16 magic (0x4a46)`, `u16 word_size`, `u64 version`, `u64 segment_num`. For `version > 0`
only: `u64 flags`, `u32 reserved (==0)`. Then `segment_num` × `{u64 segment_start, segment_length,
data_start, data_length}` (all in **words**). Then the data blob (raw-LZMA2-compressed for v3).

Segment mapping: data words live at file-pool indices `[data_start, data_start+data_length)`; they
map into memory at word `[segment_start, segment_start+data_length)`. Remaining
`segment_length - data_length` words are zero-fill. Word `i` occupies bytes `[i·w/8, (i+1)·w/8)`,
little-endian; bit-address `a` → byte `a>>3`, bit `a&7` (a flat LE bit array, for any `w`).

`FjmFile` exposes parsed header fields, per-segment reconstructed `dataWords`, `dataBytes(seg)`
(data words only — the Loader maps the zero tail as a separate block to avoid materialising huge
regions), and `buildMemory()` / `buildDataMemory()` views for tests.

### SLEIGH (M2)

Four language variants `flipjump:LE:{8,16,32,64}:default` (one `.ldefs`), sharing a `.sinc` with
per-`w` token widths. One instruction `flip ; jump` (length `2w` bits = `w/4` bytes):
- **flip**: `off = flip>>3; b = *[ram]:1 off; *[ram]:1 off = b ^ (1 << (flip&7));`
- **jump**: `goto [ram](jump>>3)` — branch to the **byte** address (never the raw bit-address).

### Loader (M3)

Picks the language id from `word_size`. Per segment: an initialised `MemoryBlock` (RWX) at byte
`segment_start·w/8` for the data words; a separate block for the zero-fill tail. Image base 0,
entry point at byte 0.

### Analyzer (M4) — heuristics taken literally from the project spec

Per `dw`-aligned op-pair `(flip, jump)`: classify Data (`flip==0 && (jump & ~(0xff·dw))==0`),
Variable/Input (`jump==dw`, disambiguated by whether the preceding op flips an address in
`[3w,4w)`), else Instruction. Markup: self-loops; IO labels for any address in `[dw, 2dw)` as
`IO + (x-dw)`; `dbit+x` flip offsets shown as `label + dbit + x`; WRITE + COMPUTED_JUMP Xrefs per
instruction; a `BookmarkManager` "self-modified op" bookmark when a flip target lands inside any
identified instruction.

## Testing strategy

The parser core has zero Ghidra imports, so it is tested with a plain `javac`/`java` run (no
JUnit, no network) against golden memory dumps produced by the reference `Reader`:
`tools/gen_golden.py` writes one small program in every `(word_size, version)` combination via the
reference `Writer` (16 cases), and copies a handful of real compiler-produced files from the
vendored corpus (5 cases, incl. real LZMA2 + relative jumps). `tools/run_tests.sh` runs all 21.
SLEIGH compilation, the Loader, and the Analyzer are exercised end-to-end via Ghidra's headless
`analyzeHeadless` (no GUI) in later milestones.

## Milestones — all complete

1. **FjmFile parser** + golden data + plain-`java` tests — done, 21/21 passing.
2. SLEIGH (`.ldefs`/`.cspec`/`.sinc` + 4 `.slaspec`), compiled via SleighCompile — done, all 4 compile.
3. `FlipJumpLoader` adapter + headless import smoke test — done, verified in Ghidra 12.1 headless.
4. `FlipJumpAnalyzer` (heuristics, Xrefs, IO/dbit labels, SMC bookmarks) + headless analysis test —
   done, `FJANALYZE PASS`.
5. `buildExtension` → installable `.zip`, README, full-suite verification (`tools/verify_all.sh`,
   `ALL CHECKS PASSED`, incl. a real w=64/v3 corpus file through the full pipeline) — done.
