# FlipJump Ghidra extension — data/op display refinements

Design for five refinements to op classification and listing display in the FlipJump Ghidra
extension (`editors/ghidra-extension/`). Builds on the loader + SLEIGH + analyzer architecture
described in the repo README and the original design doc.

## 1. Low region (< 32·dw) is all ops

Below bit-address `32·dw`, every word is treated as an op (instruction); nothing is classified
data / variable / input **except the IO cell** (bit `dw` / `dw+1`), which stays data.

- **Loader:** set a new context bit `datactx` only for a *true* data word — the data token pattern
  (flip == 0, jump == k·dw, k ≤ 0xf) **and** op bit-address ≥ `32·dw`.
- **SLEIGH:** the `data k` constructor additionally requires `datactx=1`, so a data-pattern word in
  the low region falls through to the normal `; <jump>` op rendering.
- **Analyzer `classify()`:** for ops below `32·dw`, return `INSTRUCTION` (so no VAR_/IN_/DATA_
  markup); the IO cell is unaffected.

## 2. Flip operand shows `DATA_10780 + dbit+3` (label clickable)

Replace the `0x20f*dw + dbit + 0x3 => DATA_…` rendering with `DATA_10780 + dbit+3`, the label
leading and clickable.

- The flip operand becomes a sub-table. Its base part computes the base op's **byte** address
  (`fk * (dw>>3)` = `fk * opBytes`) and exports it as a `ram` varnode, so SLEIGH renders the label
  at that address (clickable) — the same mechanism the jump operand `JT` already uses.
- The offset part renders `+ dbit+x` (or `+ N` outside the dbit window, nothing when 0).
- The parent constructor still exports the full flip bit-address for `flipbit`.
- Special cases `;` (flip 0), `IO`, `IO+1` keep their current rendering.
- The analyzer keeps adding the primary WRITE reference so the flip reads as `W`.

## 3. Align `data` / `self-loop` with the `f ; j` operand column

`data` and `self-loop` currently sit in the mnemonic column because they are mnemonics; the general
op uses an empty mnemonic so its `f ; j` text sits in the operand column. Convert the `data` and
`self-loop` constructors to empty-mnemonic constructors with their text as an operand, so all three
align.

## 4. Short labels (no leading zeros)

`String.format("%08x", …)` → `String.format("%x", …)`: `OP_4480`, `DATA_10780`, `VAR_…`, `IN_…`.
Update headless-check assertions that match the zero-padded form.

## 5. Merge consecutive data into one unit

Second analyzer pass: a **maximal run** of consecutive data ops (each ≥ 32·dw) is merged into a
single code unit spanning all `n · opBytes` bytes, displayed as:

```
data n, bit=X, hex=Y, str=Z
```

- `n` = number of data ops in the run. **Never auto-split** (one unit per maximal run).
- `hex=Y` (always, when the run is data): each data value `k` (0..0xf) is a **nibble**, LSB-nibble
  first (first address = least significant). `Y = Σ kᵢ · 16ⁱ`, printed in **decimal**.
- `bit=X` (only if every value ≤ 1): each data is a **bit**, LSB first. `X = Σ kᵢ · 2ⁱ`, printed in
  **decimal**.
- `str=Z` (only if every value ≤ 1 **and** `n % 8 == 0`): 8 bits per char, LSB-first within a byte,
  first 8 addresses = first char. Printed quoted.
- Prefixes stay literally `bit=` / `hex=` (they name the per-word interpretation, not the radix).

**Mechanism (revised during implementation):** the run is laid down as a real Ghidra **array** of a
custom one-op element type `FlipJumpDataWord` (a `BuiltIn`, mnemonic `data`, length = `opBytes`), so
the run renders as `data[n]` and — crucially — a flip/jump landing inside it renders as
`DATA_xxx[opIndex]` (Ghidra's native array offcut markup; `opIndex = byteOffset / opBytes`). The
`data n, bit=X, hex=Y, str=Z` summary is attached as an **EOL comment** on the run's first line.

A purely custom `DataType` cannot do both: a program's `DataTypeManager` can't persist a custom
type's Java-rendered text (so the type must be a `BuiltIn`, persisted by class), and Ghidra renders
offcut references as `[index]` only for genuine arrays — one type cannot be both a custom aggregate
display *and* an array. Hence array-of-element + comment.

### Array-index offcut references

A flip or jump whose target lands inside a merged run renders the run label with the op index:
`DATA_4080+0x40 + dbit+0x6` → `DATA_4080[4] + dbit+0x6`, and `; DATA_4080+0x20` → `; DATA_4080[2]`.
This follows automatically from the run being an array of `opBytes`-stride elements (verified in
w=16 via `FjmIndexCheck`, since a w=8 run at ≥ 32·dw is unreachable by any 8-bit jump).

## Verification

Extend the headless checks (`tools/*.java`, golden demos via `gen_*.py`):
- update label assertions to the short form (4);
- assert the flip operand renders `LABEL + dbit+x` (2) via `FjmEquateCheck`;
- assert low-region data-pattern words render as `; jump`, not `data k` (1);
- a new check for the merged `data n, …` unit and its X/Y/Z values (5).
Run `tools/verify_all.sh` to green, then build + reinstall (Ghidra closed).
