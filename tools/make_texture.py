"""Generates the 16x16 icon drawn in the centre of the Wired Network P2P Tunnel.

Run: python3 tools/make_texture.py
"""
import struct
import sys
import zlib
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/appliednetworking/textures/part/p2p_tunnel_wired.png"

CLEAR = (0, 0, 0, 0)
DARK = (46, 46, 46, 255)      # outer frame
GREY = (120, 120, 120, 255)   # cable sheath
LIGHT = (178, 178, 178, 255)  # cable highlight
RED = (200, 40, 40, 255)      # modem light
REDHI = (255, 96, 80, 255)

# The base P2P model samples UV 4..12, so only the centre 8x8 is visible.
PATTERN = [
    "DDDDDDDD",
    "DGGLLGGD",
    "DGLLLLGD",
    "DLLRHLLD",
    "DLLRRLLD",
    "DGLLLLGD",
    "DGGLLGGD",
    "DDDDDDDD",
]
PALETTE = {"D": DARK, "G": GREY, "L": LIGHT, "R": RED, "H": REDHI}


def main() -> None:
    pixels = [[CLEAR] * 16 for _ in range(16)]
    for y, row in enumerate(PATTERN):
        for x, ch in enumerate(row):
            pixels[y + 4][x + 4] = PALETTE[ch]

    raw = b"".join(b"\x00" + b"".join(bytes(p) for p in row) for row in pixels)

    def chunk(kind: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 16, 16, 8, 6, 0, 0, 0)) \
        + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_bytes(png)
    print(f"wrote {OUT}", file=sys.stderr)


if __name__ == "__main__":
    main()
