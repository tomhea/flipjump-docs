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


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    path = OUT / "analyzer_demo.fjm"
    w = Writer(path, 8, FJMVersion.BaseVersion)
    w.add_simple_segment_with_data(0, WORDS)
    w.write_to_file()
    print(f"wrote {path} ({len(WORDS)} words)")


if __name__ == "__main__":
    main()
