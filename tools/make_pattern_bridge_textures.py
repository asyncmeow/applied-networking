"""Generates the ME Pattern Bridge textures: the block face and the front of the cable part.

Run: python3 tools/make_pattern_bridge_textures.py
"""
import struct
import sys
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/appliednetworking/textures"

PALETTE = {
    ".": (0, 0, 0, 0),
    "F": (38, 38, 44, 255),     # outer frame
    "G": (96, 98, 110, 255),    # casing
    "H": (140, 142, 156, 255),  # casing highlight
    "D": (24, 26, 32, 255),     # recess
    "B": (52, 92, 170, 255),    # pattern border
    "C": (118, 196, 255, 255),  # pattern glow
    "K": (10, 10, 12, 255),     # screen
    "Y": (236, 214, 82, 255),   # screen text
}

# A blank-pattern sheet and a computer screen, twice, on a machine casing.
BLOCK = [
    "FFFFFFFFFFFFFFFF",
    "FHHHHHHHHHHHHHGF",
    "FHDDDDDDDDDDDDGF",
    "FHDBBBBDDKKKKDGF",
    "FHDBCCBDDKYKKDGF",
    "FHDBCCBDDKKKKDGF",
    "FHDBBBBDDKYYKDGF",
    "FHDDDDDDDDDDDDGF",
    "FHDDDDDDDDDDDDGF",
    "FHDKKKKDDBBBBDGF",
    "FHDKYKKDDBCCBDGF",
    "FHDKKKKDDBCCBDGF",
    "FHDKYYKDDBBBBDGF",
    "FHDDDDDDDDDDDDGF",
    "FGGGGGGGGGGGGGGF",
    "FFFFFFFFFFFFFFFF",
]

# The part's front panel only shows pixels 2..13 (and 5..10 for the small face).
PART = [
    "................",
    "................",
    "..FFFFFFFFFFFF..",
    "..FHHHHHHHHHGF..",
    "..FHDDDDDDDDGF..",
    "..FHDBBBKKKDGF..",
    "..FHDBCBKYKDGF..",
    "..FHDBBBKKKDGF..",
    "..FHDKKKBBBDGF..",
    "..FHDKYKBCBDGF..",
    "..FHDKKKBBBDGF..",
    "..FHDDDDDDDDGF..",
    "..FGGGGGGGGGGF..",
    "..FFFFFFFFFFFF..",
    "................",
    "................",
]


def write_png(path: Path, rows: list[str]) -> None:
    raw = b"".join(b"\x00" + b"".join(bytes(PALETTE[ch]) for ch in row) for row in rows)

    def chunk(kind: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 16, 16, 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(png)
    print(f"wrote {path}", file=sys.stderr)


def main() -> None:
    for rows in (BLOCK, PART):
        assert len(rows) == 16 and all(len(r) == 16 for r in rows)
    write_png(ROOT / "block/pattern_bridge.png", BLOCK)
    write_png(ROOT / "part/pattern_bridge.png", PART)


if __name__ == "__main__":
    main()
