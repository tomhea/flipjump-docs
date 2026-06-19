"""Generate a small w=8 .fjm that deliberately triggers every FlipJumpAnalyzer feature, for the
headless analyzer check (tools/FjmAnalyzeCheck.java).

Run from the repo root:  .venv/Scripts/python.exe editors/ghidra-extension/tools/gen_analyzer_fjm.py

Layout (w=8, so 1 byte/word, 2 bytes/op, dw=16, IO bit-range [16,32) = bytes [2,4)):
  op0 @byte0 : flip=0x20 jump=0x00  -> instruction; jump->byte0 == self (SELF-LOOP)
  op1 @byte2 : flip=0x04 jump=0x12  -> instruction; flip->byte0 inside op0 (SMC); jump=0x12 in IO;
                                       jump->byte2 == self (self-loop too)
  op2 @byte4 : flip=0x00 jump=0x00  -> DATA (flip==0, jump within 0xff*dw field)
  op3 @byte6 : flip=0x1A jump=0x10  -> VARIABLE (jump==dw; preceding flip 0x00 not in [3w,4w))
  op4 @byte8 : flip=0x07 jump=0x10  -> INPUT jump (jump==dw; preceding op3 flip 0x1A=26 in [24,32))
  op5 @byte10: flip=0x09 jump=0x16  -> instruction; jump=0x16=22 in IO range
"""

import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(REPO / "vendor" / "flip-jump"))

from flipjump.fjm.fjm_writer import Writer  # noqa: E402
from flipjump.fjm.fjm_consts import FJMVersion  # noqa: E402

OUT = Path(__file__).resolve().parent / "golden"

WORDS = [
    0x20, 0x00,
    0x04, 0x12,
    0x00, 0x00,
    0x1A, 0x10,
    0x07, 0x10,
    0x09, 0x16,
]


# A second w=8 program focused on the disassembly DISPLAY rules (req 1/3/4/5):
#   op0 @byte0 : flip=0x10(16=dw)   jump=0x06          -> "IO ; 0x6"      (#3 IO output 0)
#   op1 @byte2 : flip=0x11(17=dw+1) jump=0x08          -> "IO+1 ; 0x8"    (#3 IO output 1)
#   op2 @byte4 : flip=0x00          jump=0x0a          -> "; 0xa"         (#4 missing flip)
#   op3 @byte6 : flip=0x20          jump=0x40(->byte8) -> "0x20 ;"        (#5 jump to next op)
#   op4 @byte8 : flip=0x09          jump=0x12          -> "0x9 ; 0x12"    (default)
#   op5 @byte10: flip=0x07          jump=0x16          -> "0x7 ; 0x16"    (default)
WORDS_DISPLAY = [
    0x10, 0x06,   # op0 @0 : IO ; 0x6
    0x11, 0x08,   # op1 @2 : IO+1 ; 0x8
    0x00, 0x0A,   # op2 @4 : ; 0xa            (missing flip)
    0x20, 0x40,   # op3 @6 : 0x20 ;           (#5 jump to next op @byte8)
    0x09, 0x20,   # op4 @8 : 0x9 ; 0x2*dw     (jump to op-aligned 0x20=2*dw=byte4)
    0x00, 0x30,   # op5 @10: ; 0x3*dw         (#1 data: flip 0, jump 3*dw)
]


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    path = OUT / "analyzer_demo.fjm"
    w = Writer(path, 8, FJMVersion.BaseVersion)
    w.add_simple_segment_with_data(0, WORDS)
    w.write_to_file()
    print(f"wrote {path} ({len(WORDS)} words)")

    path2 = OUT / "display_demo.fjm"
    w2 = Writer(path2, 8, FJMVersion.BaseVersion)
    w2.add_simple_segment_with_data(0, WORDS_DISPLAY)
    w2.write_to_file()
    print(f"wrote {path2} ({len(WORDS_DISPLAY)} words)")

    # Flip-equate demo (#2): a variable at op0 (bit 0), then ops flipping it at label-relative
    # offsets. w=8 -> dw=16, dbit=12.
    #   op0 @0 : flip=0x05 jump=0x10(dw)  -> VARIABLE, labelled var_0
    #   op1 @2 : flip=0x0e(14=0+dbit+2)   -> flip shows "var_0 + dbit + 2"
    #   op2 @4 : flip=0x03(0+3, <dbit)    -> flip shows "var_0 + 3"
    #   op3 @6 : flip=0x07 jump=0x06      -> plain op (self-ish), no label base
    words_flip = [
        0x05, 0x10,
        0x0E, 0x06,
        0x03, 0x08,
        0x07, 0x06,
    ]
    path3 = OUT / "flip_demo.fjm"
    w3 = Writer(path3, 8, FJMVersion.BaseVersion)
    w3.add_simple_segment_with_data(0, words_flip)
    w3.write_to_file()
    print(f"wrote {path3} ({len(words_flip)} words)")


if __name__ == "__main__":
    main()
