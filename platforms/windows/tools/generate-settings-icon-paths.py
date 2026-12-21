#!/usr/bin/env python3
"""Compile Windows-local outline SVGs into portable, flattened stroke geometry.

Only the Windows SVG assets and Python's standard library are needed.
Flattening is done at edit time (maximum error 0.025 artboard units), not
when the settings window is drawing. The checked-in header is used by MSVC.
"""
import argparse
import math
import re
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "resource" / "settings-icons"
OUTPUT = ASSETS / "paths.generated.h"
GLYPHS = (
    "None Palette Keyboard Book PackagePlus Database Download Folder Info Refresh "
    "Package ArrowLeft ArrowRight Check Close Sun Moon Edit Star File Copy Archive "
    "History FileIn FileOut Link Unlink Trash Globe Layers Rewrite Sliders Plus "
    "ChevronDown ChevronRight FolderOpen ChevronUp External"
).split()
TOLERANCE = 0.025
TOKEN = re.compile(r"[A-Za-z]|[-+]?(?:\d*\.\d+|\d+\.?)(?:[eE][-+]?\d+)?")
ARITY = {"M": 2, "L": 2, "H": 1, "V": 1, "C": 6, "Q": 4, "A": 7}


def distance(p, a, b):
    vx, vy = b[0] - a[0], b[1] - a[1]
    length = vx * vx + vy * vy
    t = max(0, min(1, ((p[0] - a[0]) * vx + (p[1] - a[1]) * vy) / length)) if length else 0
    return math.hypot(p[0] - a[0] - t * vx, p[1] - a[1] - t * vy)


def bezier(points, emit, depth=0):
    if max(distance(p, points[0], points[-1]) for p in points[1:-1]) <= TOLERANCE:
        emit(points[-1])
        return
    if depth >= 16:
        raise ValueError("Bezier subdivision did not converge")
    left, right = [points[0]], [points[-1]]
    while len(points) > 1:
        points = [((a[0] + b[0]) / 2, (a[1] + b[1]) / 2)
                  for a, b in zip(points, points[1:])]
        left.append(points[0])
        right.append(points[-1])
    bezier(left, emit, depth + 1)
    bezier(right[::-1], emit, depth + 1)


def arc(a, b, rx, ry, rotation, large, sweep, emit):
    # SVG endpoint-to-center conversion in the original 24-unit coordinate grid.
    if a == b:
        return
    rx, ry = abs(rx), abs(ry)
    if not rx or not ry:
        emit(b)
        return
    phi = math.radians(rotation % 360)
    c, s = math.cos(phi), math.sin(phi)
    dx, dy = (a[0] - b[0]) / 2, (a[1] - b[1]) / 2
    x, y = c * dx + s * dy, -s * dx + c * dy
    scale = max(1, math.hypot(x / rx, y / ry))
    rx, ry = rx * scale, ry * scale
    ratio = (x / rx) ** 2 + (y / ry) ** 2
    factor = math.sqrt(max(0, (1 - ratio) / ratio)) * (-1 if large == sweep else 1)
    cx, cy = factor * rx * y / ry, -factor * ry * x / rx
    ox = c * cx - s * cy + (a[0] + b[0]) / 2
    oy = s * cx + c * cy + (a[1] + b[1]) / 2
    u = math.atan2((y - cy) / ry, (x - cx) / rx)
    v = math.atan2((-y - cy) / ry, (-x - cx) / rx)
    delta = (v - u) % math.tau
    if not sweep:
        delta -= math.tau
    # Bound sagitta on the larger radius of the ellipse.
    step = min(math.pi / 12, 2 * math.acos(max(-1, 1 - TOLERANCE / max(rx, ry))))
    n = max(1, math.ceil(abs(delta) / step))
    for i in range(1, n):
        t = u + delta * i / n
        ex, ey = rx * math.cos(t), ry * math.sin(t)
        emit((ox + c * ex - s * ey, oy + s * ex + c * ey))
    emit(b)


def flatten(path):
    tokens = TOKEN.findall(path)
    if re.sub(r"[\s,]", "", path) != "".join(tokens):
        raise ValueError(f"Invalid SVG path: {path}")
    result = []
    p = origin = (0.0, 0.0)
    cmd = None
    i = 0

    def emit(end):
        nonlocal p
        if p != end:
            result.append((*p, *end))
        p = end

    while i < len(tokens):
        if tokens[i].isalpha():
            cmd = tokens[i]
            i += 1
        if cmd is None:
            raise ValueError("Missing path command")
        kind = cmd.upper()
        if kind == "Z":
            emit(origin)
            cmd = None
            continue
        if kind not in ARITY:
            raise ValueError(f"Unsupported command: {cmd}")
        n = ARITY[kind]
        v = list(map(float, tokens[i:i + n]))
        if len(v) != n:
            raise ValueError(f"Missing coordinates for {cmd}")
        i += n
        relative = cmd.islower()
        base = p if relative else (0, 0)

        def point(j):
            return (base[0] + v[j], base[1] + v[j + 1])

        if kind == "M":
            p = origin = point(0)
            cmd = "l" if relative else "L"
        elif kind == "L":
            emit(point(0))
        elif kind == "H":
            emit((base[0] + v[0], p[1]))
        elif kind == "V":
            emit((p[0], base[1] + v[0]))
        elif kind in ("Q", "C"):
            bezier([p] + [point(j) for j in range(0, n, 2)], emit)
        elif kind == "A":
            if v[3] not in (0, 1) or v[4] not in (0, 1):
                raise ValueError("Invalid arc flags")
            arc(p, point(5), *v[:5], emit)
    return result


def file_name(glyph):
    return re.sub(r"(?<!^)([A-Z])", r"-\1", glyph).lower() + ".svg"


def f(value):
    s = f"{value:.5f}".rstrip("0").rstrip(".")
    if s in ("-0", ""):
        s = "0"
    return s + (".0f" if "." not in s else "f")


def generate():
    expected = {file_name(glyph) for glyph in GLYPHS[1:]}
    assert {p.name for p in ASSETS.glob("*.svg")} == expected
    strokes = []
    glyphs = [(0, 0, 0)]
    for glyph in GLYPHS[1:]:
        root = ET.parse(ASSETS / file_name(glyph)).getroot()
        assert root.tag == "{http://www.w3.org/2000/svg}svg"
        assert root.get("viewBox") == "0 0 24 24" and len(root) == 1
        path = root[0]
        assert path.tag.endswith("}path") and path.get("fill") == "none"
        assert path.get("stroke-linecap") == path.get("stroke-linejoin") == "round"
        assert path.get("stroke") == "#000000"
        width = float(path.get("stroke-width"))
        segments = flatten(path.get("d"))
        assert segments and 1 <= width <= 3
        assert all(math.isfinite(n) and 0 <= n <= 24 for s in segments for n in s), glyph
        glyphs.append((len(strokes), len(segments), width))
        strokes += segments

    lines = [
        "#pragma once",
        "// Generated by tools/generate-settings-icon-paths.py; edit the Windows SVGs.",
        "#include <cstddef>",
        "",
        "namespace settings_icons {",
        "enum class Glyph {",
        *[f"  {g}," for g in GLYPHS],
        "};",
        "namespace geometry {",
        "struct Stroke { float x1, y1, x2, y2; };",
        "struct Shape { std::size_t offset, count; float width; };",
        "inline constexpr Stroke kStrokes[] = {",
        *["  {" + ", ".join(map(f, stroke)) + "}," for stroke in strokes],
        "};",
        "inline constexpr Shape kShapes[] = {",
        *[f"  {{{off}, {count}, {f(width)}}},  // {g}"
          for g, (off, count, width) in zip(GLYPHS, glyphs)],
        "};",
        "}  // namespace geometry",
        "}  // namespace settings_icons",
        "",
    ]
    return "\n".join(lines)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="verify checked-in generated geometry")
    args = parser.parse_args()
    generated = generate()
    if args.check:
        if not OUTPUT.exists() or OUTPUT.read_text(encoding="utf-8") != generated:
            raise SystemExit("Windows settings icon geometry is stale; regenerate it")
        print(f"Verified {len(GLYPHS) - 1} Windows-local SVGs")
    else:
        OUTPUT.write_text(generated, encoding="utf-8", newline="\n")
