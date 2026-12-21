#!/usr/bin/env python3
"""Verify native ICO frames, solid backing and exact theme inversion."""
import struct
from math import ceil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SIZES = {16, 20, 24, 32, 40, 48, 64}
NAMES = ("zh", "en", "en_upper")
icons = {}
heights = {}
for name in NAMES:
    canonical = (ROOT / "resource" / (name + "_status.ico")).read_bytes()
    assert (ROOT / "resource" / (name + ".ico")).read_bytes() == canonical
    for suffix in ("", "_dark", "_status"):
        resource = name + suffix
        data = (ROOT / "resource" / (resource + ".ico")).read_bytes()
        assert struct.unpack_from("<HHH", data) == (0, 1, len(SIZES)), resource
        seen = set()
        for i in range(len(SIZES)):
            w, h, _, _, planes, bits, length, offset = struct.unpack_from(
                "<BBBBHHII", data, 6 + 16 * i)
            assert w == h and w in SIZES and w not in seen and bits == 32 and planes == 1, (resource, w)
            assert offset + length <= len(data), resource
            assert struct.unpack_from("<IiiHH", data, offset) == (40, w, 2 * h, 1, 32), resource
            stride = ((w + 31) // 32) * 4
            assert length == 40 + w * h * 4 + stride * h, (resource, w)
            pixels = data[offset + 40:offset + 40 + w * h * 4]
            alpha = pixels[3::4]
            mask_offset = offset + 40 + w * h * 4
            mask = data[mask_offset:mask_offset + stride * h]
            assert len(mask) == stride * h, (resource, w)
            assert min(alpha) < 128 and 255 in alpha, (resource, w)
            assert all(alpha[j] < 128 for j in (0, w - 1, w * (h - 1), w * h - 1)), (resource, w)
            assert sum(a == 255 for a in alpha) >= w * h * 0.85, (resource, w)
            for j, a in enumerate(alpha):
                y, x = divmod(j, w)
                assert bool(mask[y * stride + x // 8] & (128 >> (x % 8))) == (a == 0), (resource, w)
                if a:
                    b, g, r = pixels[4 * j:4 * j + 3]
                    assert b == g == r, (resource, w, "not grayscale")
            key = (name, w)
            if suffix == "_dark":
                original, original_mask = icons[key]
                assert alpha == original[3::4] and mask == original_mask, (resource, w, "theme changed transparency")
                for j, a in enumerate(alpha):
                    expected = bytes(255 - c for c in original[4 * j:4 * j + 3]) if a else original[4 * j:4 * j + 3]
                    assert pixels[4 * j:4 * j + 3] == expected, (resource, w, "incorrect theme inversion")
            else:
                icons[key] = (pixels, mask)
            # Normalize to the light palette for common geometry checks.
            gray = [255 - c if suffix == "_dark" else c for c in pixels[::4]]
            inset = ceil(w * 0.10)
            interior = [y * w + x for y in range(inset, h - inset) for x in range(inset, w - inset)]
            assert all(alpha[j] == 255 for j in interior), (resource, w, "transparent interior")
            assert any(gray[j] == 255 for j in interior), (resource, w, "missing backing")
            assert any(gray[j] == 0 for j in interior), (resource, w, "missing glyph")
            occupied_rows = {
                y for y in range(inset, h - inset)
                if any(gray[y * w + x] < 128 for x in range(inset, w - inset))
            }
            assert int(w * 0.46) <= len(occupied_rows) <= ceil(w * 0.72), (resource, w)
            for x, y in ((w // 2, 0), (w // 2, h - 1), (0, h // 2), (w - 1, h // 2)):
                j = y * w + x
                assert alpha[j] >= 192 and gray[j] == 0, (resource, w, "missing frame")
            for x, y in ((w // 2, inset - 1), (w // 2, h - inset),
                         (inset - 1, h // 2), (w - inset, h // 2)):
                assert gray[y * w + x] > 127, (resource, w, "frame touches glyph")
            heights[key] = len(occupied_rows)
            seen.add(w)
        assert seen == SIZES, resource
    svg = (ROOT / "resource" / (name + ".svg")).read_text()
    assert svg == (ROOT / "resource" / (name + "_status.svg")).read_text()
    assert "#000000" in svg and "#FFFFFF" in svg
    assert (ROOT / "resource" / (name + "_dark.svg")).read_text() == (
        svg.replace("#000000", "#TEMP").replace("#FFFFFF", "#000000").replace("#TEMP", "#FFFFFF"))
for w in SIZES:
    assert heights["en", w] < heights["en_upper", w], (w, "lowercase proportion")
    assert heights["en", w] < heights["zh", w], (w, "lowercase proportion")
    assert len({icons[name, w][0] for name in NAMES}) == 3, w
for project in ("WeaselTSF", "WeaselServer"):
    rc = (ROOT / project / (project + ".rc")).read_text(encoding="utf-16")
    for name in NAMES:
        for suffix in ("", "_dark", "_status"):
            assert name + suffix + ".ico" in rc, (project, name, suffix)
            assert "IDI_" + name.upper() + suffix.upper() in rc, (project, name, suffix)
print("Verified 63 native-size frames, solid black/white palettes and exact theme inversion.")
