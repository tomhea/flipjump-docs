"""Generate a small w=8 .fjm that deliberately triggers every FlipJumpAnalyzer feature, for the
headless analyzer check (tools/FjmAnalyzeCheck.java).

Run from the repo root:  .venv/Scripts/python.exe editors/ghidra-extension/tools/gen_analyzer_fjm.py

w=8 -> 1 byte/word, 2 bytes/op, dw=16. The "low region" cutoff is 32*dw = 512 bits = byte 64, so
data/variable/input only classify at/above byte 64; below it everything is an op (besides the IO
cell at bit dw=16 = byte 2). Two segments:

Segment A @byte0 (low region -> all ops; exercises self-loop, SMC, and item 1):
  op @byte0 : flip=0x20(->byte4) jump=0x00(->byte0)  -> SELF-LOOP; flip->byte4 inside next op (SMC)
  op @byte2 : flip=0x00 jump=0x00                    -> the IO cell (always data; labelled IO)
  op @byte4 : flip=0x04(->byte0) jump=0x20(->byte4)  -> SELF-LOOP; flip->byte0 inside op0 (SMC)
  op @byte6 : flip=0x00 jump=0x10(=dw)               -> data PATTERN but low region -> op "; IO"

Segment B @byte64 (>= 32*dw -> real classification; exercises variable/input and the item-5 merge):
  op @byte64: flip=0x1A jump=0x10(dw)  -> VARIABLE (prev flip = none)
  op @byte66: flip=0x07 jump=0x10(dw)  -> INPUT jump (prev flip 0x1A=26 in [3w,4w)=[24,32))
  op @byte68..82 : 8 data words k=[1,1,0,0,0,0,1,0]  -> merged "data 8, bit=67, hex=16777233, str=C"
  op @byte84: flip=0x29 jump=0x06      -> instruction (flip->OP_20 WRITE; breaks the data run)
  op @byte86..90 : 3 data words k=[5,2,0]           -> merged "data 3, hex=37" (k=5>1 drops bit/str)
"""

import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(REPO / "vendor" / "flip-jump"))

from flipjump.fjm.fjm_writer import Writer  # noqa: E402
from flipjump.fjm.fjm_consts import FJMVersion  # noqa: E402

OUT = Path(__file__).resolve().parent / "golden"

# Segment A: low region (bytes 0..7).
WORDS_A = [
    0x20, 0x00,   # op @0 : self-loop (jump->0) + flip->byte4 (SMC into op @byte4)
    0x00, 0x00,   # op @2 : IO cell
    0x04, 0x20,   # op @4 : self-loop (jump->byte4) + flip->byte0 (SMC into op @byte0)
    0x00, 0x10,   # op @6 : data-pattern (flip 0, jump=dw) but low region -> renders as op "; IO"
]

# Segment B: high region, starts at word 64 (= byte 64 = 32*dw).
WORDS_B = [
    0x1A, 0x10,   # op @64 : VARIABLE  (flip 0x1A=26, jump=dw)
    0x07, 0x10,   # op @66 : INPUT     (jump=dw; prev flip 26 in [24,32))
    0x00, 0x10,   # @68 data k=1   ] run of 8 -> values [1,1,0,0,0,0,1,0]
    0x00, 0x10,   # @70 data k=1   ]  bit=67, hex=16777233, str="C"
    0x00, 0x00,   # @72 data k=0   ]
    0x00, 0x00,   # @74 data k=0   ]
    0x00, 0x00,   # @76 data k=0   ]
    0x00, 0x00,   # @78 data k=0   ]
    0x00, 0x10,   # @80 data k=1   ]
    0x00, 0x00,   # @82 data k=0   ]
    0x29, 0x06,   # op @84 : instruction (flip base byte4=OP_20, jump->byte0; breaks the run)
    0x00, 0x50,   # @86 data k=5   ] run of 3 -> values [5,2,0]
    0x00, 0x20,   # @88 data k=2   ]  hex=37 (bit/str dropped: k=5>1)
    0x00, 0x00,   # @90 data k=0   ]
]
SEG_B_START_WORD = 64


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
    w.add_simple_segment_with_data(0, WORDS_A)
    w.add_simple_segment_with_data(SEG_B_START_WORD, WORDS_B)
    w.write_to_file()
    print(f"wrote {path} ({len(WORDS_A) + len(WORDS_B)} words, 2 segments)")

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

    # Array-index demo (new): a w=16 program whose ops reference INTO a merged data run, so the
    # offcut references must render as DATA_<run>[opIndex]. (w=8 can't reach a run: a run lives at
    # >= 32*dw = byte 128, beyond any 8-bit jump.) w=16 -> 2 bytes/word, 4 bytes/op, dw=32, dbit=21,
    # 32*dw = 1024 bits = byte 128 = word 64. Run at DATA_400 (byte 128, bit 0x400), 4 ops k=[3,1,0,2].
    #   op @byte0 : flip=0x0005 jump=0x0440(=1088->byte136=run[2])  -> "...; DATA_400[2]"
    #   op @byte4 : flip=0x0475(=1141: fk=35->byte140=run[3], foff=21=dbit) jump=0x0006 -> "DATA_400[3] + dbit+0x0 ;"
    words_idx_a = [
        0x0005, 0x0440,   # op @0 : jump into run at index 2
        0x0475, 0x0006,   # op @4 : flip into run at index 3 (dbit)
    ]
    words_idx_b = [
        0x0000, 0x0060,   # @128 data k=3 ] DATA_400, run of 4
        0x0000, 0x0020,   # @132 data k=1 ]
        0x0000, 0x0000,   # @136 data k=0 ]  (= run index 2, jump target above)
        0x0000, 0x0040,   # @140 data k=2 ]  (= run index 3, flip base above)
    ]
    path4 = OUT / "datarun_demo.fjm"
    w4 = Writer(path4, 16, FJMVersion.BaseVersion)
    w4.add_simple_segment_with_data(0, words_idx_a)
    w4.add_simple_segment_with_data(64, words_idx_b)
    w4.write_to_file()
    print(f"wrote {path4} ({len(words_idx_a) + len(words_idx_b)} words, w=16, 2 segments)")


if __name__ == "__main__":
    main()
