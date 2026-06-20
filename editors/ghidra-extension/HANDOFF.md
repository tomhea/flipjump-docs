# FlipJump Ghidra extension — session handoff

Snapshot for continuing in a new session. The extension is a Ghidra plugin for reverse-engineering
FlipJump `.fjm` binaries (loader + SLEIGH processor + analyzer), living in this directory.

## Where things are

- **Repo:** `C:\Users\tomhe\Documents\flipjump-docs` (github.com/tomhea/flipjump-docs)
- **Branch:** `feature/ghidra-extension` (NOT merged to main; no PR yet)
- **Toolchain:** Ghidra **12.1 PUBLIC** at `C:\Program Files\ghidra_12.1_PUBLIC`, JDK 21, gradle
  wrapper 9.5.1 (vendored). `GHIDRA_INSTALL_DIR` is set in `.claude/settings.local.json`.
- **Design doc:** [`docs/superpowers/specs/2026-06-19-ghidra-extension-design.md`](../../docs/superpowers/specs/2026-06-19-ghidra-extension-design.md)
- **Reference impl (ground truth):** `vendor/flip-jump` (the `flipjump` Python package). The `.fjm`
  format lives in `vendor/flip-jump/flipjump/fjm/`; IO semantics in `interpreter/fjm_run.py`
  (`out_addr = 2w`: flip `2w`→output 0, `2w+1`→output 1; input bit at `3w + bitlen(w)`).

## Current state (IMPORTANT)

Last commit is **`e0b3961` — "(WIP, unverified)"**. It compiles (SLEIGH compiles cleanly) but a
full **build → verify → reinstall was NOT completed** — the build environment was thrashing (see
Gotchas). **First task next session: run the verify suite, fix anything, then reinstall.**

The previously-verified-good commit is **`e868117`** (everything through "load-time disassembly,
bit-address labels, wider dbit, reserve analysis" passed `verify_all.sh`).

## Build / test / install commands (run from repo root)

```sh
# Full verification (parser golden + headless loader/SLEIGH + analyzer). ~1-2 min.
bash editors/ghidra-extension/tools/verify_all.sh

# Just compile the SLEIGH specs (*.slaspec -> *.sla):
bash editors/ghidra-extension/tools/build_sleigh.sh

# Build the installable zip (sleigh + gradle):
bash editors/ghidra-extension/tools/build_ext.sh        # -> dist/ghidra_..._FlipJump.zip

# Headless inspection of one .fjm with a check script (isolated Ghidra config, no GUI conflict):
bash editors/ghidra-extension/tools/headless_test.sh <golden-stem> <CheckScript.java>
#   golden stems live in tools/golden/ : prog_w{8,16,32,64}_v{0,1,2,3}, real_*, display_demo,
#   analyzer_demo, flip_demo. Check scripts in tools/: FjmHeadlessCheck, FjmAnalyzeCheck,
#   FjmEquateCheck (uses CodeUnitFormat to show operand text), FjmRefCheck (refs+labels), FjmSummaryCheck.

# Regenerate golden/demo .fjm from the reference impl:
.venv/Scripts/python.exe editors/ghidra-extension/tools/gen_golden.py
.venv/Scripts/python.exe editors/ghidra-extension/tools/gen_analyzer_fjm.py

# Install into the user's Ghidra (GHIDRA MUST BE CLOSED — the jar gets locked otherwise):
EXTDIR="$APPDATA/ghidra/ghidra_12.1_PUBLIC/Extensions"
rm -rf "$EXTDIR/FlipJump"; mkdir -p "$EXTDIR"
unzip -q -o "$(ls -t editors/ghidra-extension/dist/*.zip | head -1)" -d "$EXTDIR"
```

## Gotchas (these bit me — read before building)

- **Run ONE build at a time.** This environment auto-backgrounds `java`/`gradle` commands; if you
  kick off several, each spawns a `SleighCompile` JVM that outlives its bash wrapper and they starve
  each other (builds look stuck / `.sla` look stale). Launch a single build (foreground, or one
  `run_in_background` and *wait* for the notification). If JVMs pile up: `jps -l` to find stray
  `SleighCompile`/`ghidra.Ghidra` PIDs and `taskkill //F //PID <pid>` (never kill `idea.Main` — the
  user's IntelliJ). `./gradlew --stop` for gradle daemons. (All were cleaned at session end; only
  IntelliJ should be running.)
- **MSYS path mangling:** for `analyzeHeadless`/`SleighCompile` calls, set
  `export MSYS2_ARG_CONV_EXCL='*'; export MSYS_NO_PATHCONV=1` and pass Windows paths via
  `cygpath -m`. The `;` classpath separator + spaces in the Ghidra path break otherwise.
- **Headless uses an ISOLATED Ghidra config** (`APPDATA=C:\temp\fjm_appdata`) so it never conflicts
  with a running GUI. Project dir must be a SHORT path (`C:\temp\...`) — deep paths fail project
  creation on Windows.
- **Controlled Folder Access (CFA):** Ghidra (java) can't create files under `Documents`. Create
  Ghidra projects OUTSIDE Documents (made `C:\Users\tomhe\GhidraProjects` for this). git-bash CAN
  write under Documents (it's on CFA's allowlist), which is why the repo build works there.
- Compiled `*.sla` are gitignored (regenerated from `*.slaspec`).

## Architecture

- **`FjmFile.java`** — pure parser (no Ghidra deps), unit-tested with plain `java` against golden
  dumps from the reference reader. Versions 0–3, raw-LZMA2 (xz jar ships in Ghidra), relative jumps,
  word↔byte math.
- **`FlipJumpLoader.java`** — picks `flipjump:LE:<w>:default`; maps each segment (initialized data
  block + reserve block). **Disassembles every op at load time** (so the import summary's
  instruction count = op count). Sets per-op context bits `jnext` (jump→next op) and `selfloop`
  (jump→self), skipping data ops. Small reserves (≤1000 ops) are initialized + analyzed; big ones
  left uninitialized.
- **`FlipJumpAnalyzer.java`** — classifies each op (Data/Variable/Input/Instruction), labels every
  op by kind + **bit-address** (`OP_`/`VAR_`/`IN_`/`DATA_<bithex>`), adds the flip WRITE xref to the
  variable base (primary → "=>label" + clickable), self-loop + self-modifying-op bookmarks. Removes
  READ/READ_WRITE refs so a flip shows a plain `W`.
- **SLEIGH** (`data/languages/`): `flipjump.ldefs/.cspec/.pspec`, four `flipjump_<w>.slaspec` (per-w
  tokens, fields, `@define` constants) + shared `flipjump.sinc` (display + semantics). Context reg
  has `jnext` and `selfloop` bits. Key fields: `flipval/flo/fhi/foff/fk`, `jumpval/jlow/jmul/jdata`.
  `w=64` uses 32-bit sub-fields because SLEIGH can't equality/compare a full 64-bit field.

## Disassembly display rules (current intent)

| Op | Shows as |
|----|----------|
| general | `<flip> ; <jumptarget-label>` (flip = `k*dw + dbit + x` / `IO` / `IO+1` / empty when 0) |
| jump → next op | `<flip> ;` (jump omitted; `jnext` context) |
| self-loop | `self-loop` (clickable) |
| data (flip 0, jump=k·dw, k≤0xf) | `data <k>` |

Flips and jumps are click-navigable. Flip shows `=>OP_<base>` (appended) and points the WRITE xref
at the variable base. Jump shows the **target's label** (option 3, this round).

## What to do next session

1. **Verify the WIP commit** (`e0b3961`): `bash editors/ghidra-extension/tools/verify_all.sh`.
   - It builds + runs parser golden + headless display/analyzer checks. Expect `ALL CHECKS PASSED`.
   - Spot-check item 3: `bash tools/headless_test.sh display_demo FjmEquateCheck.java` — jumps
     should render the target label; `FjmRefCheck.java` shows the primary jump ref + labels.
   - If a check's assertion is stale (the check scripts assert specific text), update the script, not
     the behavior — confirm the actual GUI rendering matches intent.
2. If green, **amend/replace the WIP commit** with a proper message (drop the "WIP, unverified"),
   then rebuild and **reinstall** (Ghidra closed).
3. Open items still pending / discuss with user:
   - **Operand truncation** (an earlier ask): long `flip ; jump` lines get cut — this is the
     CodeBrowser **Operands field width / Max Lines** (a GUI tool option, not extension-settable).
     Tell the user to raise *Edit ▸ Tool Options ▸ Listing Fields ▸ Operands Field ▸ Maximum Lines*.
   - `data <k>` / `dbit + x` print `k`/`x` in hex with `0x` (e.g. `data 0x1`, `dbit + 0x2`) — the
     user wrote `data 1` / `dbit + 0`; switching to no-`0x` decimal isn't trivial in SLEIGH (fields
     default hex). Confirm whether they care.
   - Item 3's RW→W removal is defensive (couldn't reproduce the RW in test programs); confirm on a
     real file whether `RW` is gone.
4. When the user is satisfied: `superpowers:finishing-a-development-branch` → open a PR
   `feature/ghidra-extension` → `main` (repo uses PRs). CI builds editor plugins on PRs.

## Verification evidence (as of e868117, last full green run)

`ALL CHECKS PASSED`: 21/21 parser golden (all w × versions + real corpus), headless real w=64/v3
load+SLEIGH, headless display rules, headless analyzer; `-noanalysis` load shows
`numInstructions == op count`.
