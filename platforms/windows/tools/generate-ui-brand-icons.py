#!/usr/bin/env python3
"""Generate only the in-app monochrome marks; requires Inkscape and Pillow."""
from pathlib import Path
from tempfile import TemporaryDirectory
from io import BytesIO
import struct
import subprocess

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
MASTER = ROOT.parents[1] / "shared/brand/wanxiang.svg"
SIZES = (24, 32, 40, 48, 56, 64, 80, 100, 120, 140, 160, 200, 240, 256)


def main():
    with TemporaryDirectory() as temp:
        rendered = Path(temp) / "mark.png"
        subprocess.run(["inkscape", str(MASTER), "--export-type=png",
                        f"--export-filename={rendered}", "--export-width=1024",
                        "--export-height=1024"], check=True)
        mask = Image.open(rendered).convert("RGBA").getchannel("A")
    for variant, ink in (("dark", (33, 33, 33)), ("light", (255, 255, 255))):
        frames = []
        for n in SIZES:
            alpha = mask.resize((n, n), Image.Resampling.LANCZOS)
            # Remove tiny resampling halos at the transparent perimeter.
            for i in range(n):
                for point in ((i, 0), (i, n-1), (0, i), (n-1, i)):
                    alpha.putpixel(point, 0)
            image = Image.new("RGBA", (n, n), (*ink, 255))
            image.putalpha(alpha)
            stream = BytesIO()
            image.save(stream, "PNG", optimize=True)
            frames.append(stream.getvalue())
        offset = 6 + 16 * len(frames)
        output = bytearray(struct.pack("<HHH", 0, 1, len(frames)))
        for n, frame in zip(SIZES, frames):
            output.extend(struct.pack("<BBBBHHII", n % 256, n % 256, 0, 0,
                                      1, 32, len(frame), offset))
            offset += len(frame)
        output.extend(b"".join(frames))
        (ROOT / "resource" / f"wanxiang-ui-{variant}.ico").write_bytes(output)


if __name__ == "__main__":
    main()
