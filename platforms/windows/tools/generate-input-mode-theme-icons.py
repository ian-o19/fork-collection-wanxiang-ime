#!/usr/bin/env python3
"""Derive light/dark tray and language-bar assets from the black-on-white tips.

Keep all native frames, antialiasing, alpha and AND masks exact; only invert
the visible RGB channels for a dark Windows taskbar.
"""
import struct
from pathlib import Path

RESOURCE = Path(__file__).resolve().parents[1] / "resource"


def main():
    for name in ("zh", "en", "en_upper"):
        canonical = (RESOURCE / f"{name}_status.ico").read_bytes()
        (RESOURCE / f"{name}.ico").write_bytes(canonical)
        dark = bytearray(canonical)
        reserved, kind, count = struct.unpack_from("<HHH", canonical)
        assert (reserved, kind) == (0, 1)
        for i in range(count):
            w, h, _, _, planes, bits, length, offset = struct.unpack_from(
                "<BBBBHHII", canonical, 6 + i * 16)
            assert w == h and w and bits == 32 and planes == 1
            assert struct.unpack_from("<IiiHH", canonical, offset) == (40, w, 2*h, 1, 32)
            for pixel in range(offset + 40, offset + 40 + w*h*4, 4):
                if dark[pixel + 3]:
                    dark[pixel:pixel+3] = bytes(255-c for c in dark[pixel:pixel+3])
        (RESOURCE / f"{name}_dark.ico").write_bytes(dark)
        svg = (RESOURCE / f"{name}_status.svg").read_text()
        assert "#000000" in svg and "#FFFFFF" in svg
        (RESOURCE / f"{name}.svg").write_text(svg)
        (RESOURCE / f"{name}_dark.svg").write_text(
            svg.replace("#000000", "#TEMP").replace("#FFFFFF", "#000000")
               .replace("#TEMP", "#FFFFFF"))


if __name__ == "__main__":
    main()
