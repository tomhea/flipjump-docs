"""Generate golden .fjm files + expected-memory dumps for the Java FjmFile tests.

Uses the vendored reference implementation (vendor/flip-jump) as ground truth: writes one
small, representative program across every (word_size, version) combination with the reference
Writer, then dumps the memory the reference Reader produces. The Java parser must reproduce these
dumps exactly.

Run from the repo root:  .venv/Scripts/python.exe editors/ghidra-extension/tools/gen_golden.py
"""

import struct
import sys
from pathlib import Path

REPO = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(REPO / "vendor" / "flip-jump"))

from flipjump.fjm.fjm_writer import Writer  # noqa: E402
from flipjump.fjm.fjm_reader import Reader, GarbageHandling  # noqa: E402
from flipjump.fjm.fjm_consts import FJMVersion  # noqa: E402

OUT = Path(__file__).resolve().parent / "golden"
CORPUS = REPO / "vendor" / "flip-jump" / "tests" / "compiled"

# A few real compiler-produced files, copied next to their dumps so the test is self-contained.
# Chosen for coverage: the lone w16/v0 file, the smallest w64/v3 files, and a larger w64/v3 one
# to exercise a multi-chunk real LZMA2 stream and real relative-jump magnitudes.
REAL_FILES = [
    "quine16.fjm",
    "sanity_checks/not.fjm",
    "sanity_checks/simple.fjm",
    "sanity_checks/rep.fjm",
    "func_tests/func1.fjm",
]

WORD_SIZES = [8, 16, 32, 64]
VERSIONS = [
    FJMVersion.BaseVersion,        # 0
    FJMVersion.NormalVersion,      # 1
    FJMVersion.RelativeJumpVersion,  # 2
    FJMVersion.CompressedVersion,  # 3
]

# A small program exercising the loader's paths. All values stay < 256 so the SAME data is valid
# for every word size (incl. w=8). Layout is in memory-WORDS; ops are (flip, jump) pairs.
#  - seg A at word 0: 4 ops, fully backed by data (also satisfies "first op at address 0").
#  - seg B at word 16: 2 ops of data + a zero-filled tail (segment_length > data_length).
#  - seg C at word 64: values with 0x00/0xff/high-bit to stress LE byte order and relative-jump
#    wraparound (a jump word whose relative form goes negative and must mask back correctly).
SEG_A = [0, 16, 32, 16, 0, 48, 8, 24]   # start=0  len=8  data=8
SEG_B = [5, 200, 7, 100]                # start=16 len=8  data=4  (4-word zero tail)
SEG_C = [255, 255, 0, 128]              # start=64 len=4  data=4


def build(path: Path, word_size: int, version: FJMVersion) -> None:
    w = Writer(path, word_size, version)
    w.add_data(SEG_A)
    w.add_segment(0, 8, 0, 8)
    w.add_data(SEG_B)
    w.add_segment(16, 8, 8, 4)
    w.add_data(SEG_C)
    w.add_segment(64, 4, 12, 4)
    w.write_to_file()


# (segment_start, segment_length) pairs — the address ranges the test compares over.
SEG_RANGES = [(0, 8), (16, 8), (64, 4)]


def dump_expected(fjm_path: Path, expected_path: Path, word_size: int, version: int) -> None:
    """Synthetic case: dump effective memory over the full segment ranges (mode 'exact')."""
    reader = Reader(fjm_path, garbage_handling=GarbageHandling.Continue)
    mem = reader.get_memory()  # defaultdict(0): uninitialised -> 0
    lines = [f"{word_size} {version} exact"]
    for start, length in SEG_RANGES:
        for addr in range(start, start + length):
            lines.append(f"{addr} {mem[addr]}")
    expected_path.write_text("\n".join(lines) + "\n", encoding="ascii")


def parse_header_and_segments(data: bytes):
    """Minimal independent parse: returns (word_size, version, [(seg_start, data_len), ...])."""
    magic, word_size, version, segment_num = struct.unpack_from("<HHQQ", data, 0)
    off = struct.calcsize("<HHQQ")
    if version > 0:
        off += struct.calcsize("<QL")  # flags + reserved
    segs = []
    for _ in range(segment_num):
        seg_start, seg_len, data_start, data_len = struct.unpack_from("<QQQQ", data, off)
        off += struct.calcsize("<QQQQ")
        segs.append((seg_start, data_len))
    return word_size, version, segs


def dump_expected_data_only(fjm_path: Path, expected_path: Path) -> None:
    """Real case: dump effective memory over data-word addresses only (mode 'data')."""
    raw = fjm_path.read_bytes()
    word_size, version, segs = parse_header_and_segments(raw)
    reader = Reader(fjm_path, garbage_handling=GarbageHandling.Continue)
    mem = reader.get_memory()
    lines = [f"{word_size} {version} data"]
    for seg_start, data_len in segs:
        for addr in range(seg_start, seg_start + data_len):
            lines.append(f"{addr} {mem[addr]}")
    expected_path.write_text("\n".join(lines) + "\n", encoding="ascii")


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    count = 0
    for word_size in WORD_SIZES:
        for version in VERSIONS:
            stem = f"prog_w{word_size}_v{version.value}"
            build(OUT / f"{stem}.fjm", word_size, version)
            dump_expected(OUT / f"{stem}.fjm", OUT / f"{stem}.expected", word_size, version.value)
            count += 1

    real = 0
    for rel in REAL_FILES:
        src = CORPUS / rel
        if not src.exists():
            print(f"  (skipping missing corpus file {rel})")
            continue
        stem = "real_" + rel.replace("/", "_").replace("\\", "_").replace(".fjm", "")
        dst = OUT / f"{stem}.fjm"
        dst.write_bytes(src.read_bytes())
        dump_expected_data_only(dst, OUT / f"{stem}.expected")
        real += 1

    print(f"generated {count} synthetic + {real} real golden (.fjm + .expected) pairs in {OUT}")


if __name__ == "__main__":
    main()
