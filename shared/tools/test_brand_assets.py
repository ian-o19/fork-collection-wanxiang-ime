#!/usr/bin/env python3
"""Ensure the standalone application tile is distinct from transparent UI marks."""
import struct
import xml.etree.ElementTree as ET
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WIN = ROOT / "platforms/windows"
ANDROID = ROOT / "platforms/android/app/src/main/res"
NS = "{http://schemas.android.com/apk/res/android}"


def png_pixels(payload):
    """Decode non-interlaced RGBA PNG icon frames without Pillow in CI."""
    assert payload[:8] == b"\x89PNG\r\n\x1a\n"
    data = bytearray()
    offset = 8
    while offset < len(payload):
        length, kind = struct.unpack_from(">I4s", payload, offset)
        chunk = payload[offset + 8:offset + 8 + length]
        if kind == b"IHDR":
            w, h, depth, color, comp, filt, interlace = struct.unpack(">IIBBBBB", chunk)
            assert (depth, color, comp, filt, interlace) == (8, 6, 0, 0, 0)
        elif kind == b"IDAT":
            data.extend(chunk)
        offset += length + 12
    stride = w * 4
    raw = zlib.decompress(data)
    assert len(raw) == (stride + 1) * h
    result = bytearray()
    previous = bytearray(stride)
    for y in range(h):
        start = y * (stride + 1)
        method = raw[start]
        row = bytearray(raw[start + 1:start + stride + 1])
        for x in range(stride):
            a = row[x - 4] if x >= 4 else 0
            b = previous[x]
            c = previous[x - 4] if x >= 4 else 0
            if method == 1:
                value = a
            elif method == 2:
                value = b
            elif method == 3:
                value = (a + b) // 2
            elif method == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                value = a if pa <= pb and pa <= pc else b if pb <= pc else c
            else:
                assert method == 0
                value = 0
            row[x] = (row[x] + value) & 255
        result.extend(row)
        previous = row
    return w, h, result


def icon_frames(path):
    data = path.read_bytes()
    reserved, kind, count = struct.unpack_from("<HHH", data)
    assert (reserved, kind) == (0, 1)
    frames = {}
    for i in range(count):
        w, h, _, _, _, bits, length, offset = struct.unpack_from("<BBBBHHII", data, 6 + 16*i)
        w, h = w or 256, h or 256
        assert w == h and bits == 32 and offset + length <= len(data)
        pw, ph, pixels = png_pixels(data[offset:offset + length])
        assert (pw, ph) == (w, h)
        frames[w] = pixels
    return frames


def main():
    masks = {}
    for variant, ink in (("dark", (33, 33, 33)), ("light", (255, 255, 255))):
        frames = icon_frames(WIN / "resource" / f"wanxiang-ui-{variant}.ico")
        assert {24, 32, 40, 48, 56, 64, 80, 100, 120, 140, 160, 200, 240, 256} == frames.keys()
        for size, pixels in frames.items():
            alpha = pixels[3::4]
            # The frame must consist solely of a mark (not a tile); corners
            # and the outermost rows/columns remain fully transparent.
            assert 0 in alpha and 255 in alpha
            assert all(alpha[i] == 0 for i in range(size))
            assert all(alpha[-1-i] == 0 for i in range(size))
            assert all(alpha[y*size] == alpha[y*size+size-1] == 0 for y in range(size))
            assert 0.10 < sum(a >= 128 for a in alpha) / (size * size) < 0.60
            assert all(tuple(pixels[i:i+3]) == ink for i in range(0, len(pixels), 4)
                       if pixels[i+3])
            if variant == "dark":
                masks[size] = alpha
            else:
                assert masks[size] == alpha, "Dark mode changed brand geometry"
    rc = (WIN / "WeaselDeployer/WeaselDeployer.rc").read_text(encoding="utf-16")
    for name in ("wanxiang.ico", "wanxiang-ui-dark.ico", "wanxiang-ui-light.ico"):
        assert name in rc
    settings = (WIN / "WeaselDeployer/SettingsCenter.cpp").read_text(encoding="utf-8-sig")
    assert "MAKEINTRESOURCEW(IDI_DEPLOY)" in settings  # shell/window tile
    assert "header_brand_.Draw(" in settings and "about_brand_.Draw(" in settings
    assert "GetClassLongPtrW(hwnd_, GCLP_HICON)" not in settings

    # Debug aliases must resolve the same foreground; no separate dot path.
    aliases = {item.attrib["name"]: item.text for item in
               ET.parse(ANDROID / "values/wanxiang_brand.xml").getroot().findall("item")}
    for suffix in ("", "_monochrome"):
        name = "ic_launcher_foreground" + suffix
        assert aliases[name + "_debug"] == "@drawable/" + name
        for folder in ("drawable", "drawable-night"):
            assert not (ANDROID / folder / (name + "_debug.xml")).exists()
    master = ET.parse(ROOT / "shared/brand/wanxiang.svg").getroot()[0].attrib["d"]
    for folder, name in (("drawable", "ic_launcher_foreground"), ("drawable", "ic_launcher_foreground_monochrome"),
                         ("drawable-night", "ic_launcher_foreground_monochrome")):
        root = ET.parse(ANDROID / folder / (name + ".xml")).getroot()
        paths = root.findall(".//path")
        assert len(paths) == 1 and paths[0].attrib[NS+"pathData"] == master
        assert paths[0].attrib[NS+"fillColor"] == "#212121"
    print("Verified transparent Windows brand frames and unified Android launcher foregrounds.")


if __name__ == "__main__":
    main()
