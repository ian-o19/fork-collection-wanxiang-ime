#!/usr/bin/env python3
"""Validate the unified product version and Android upgrade order."""
import argparse
import re
import subprocess
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parents[3]
VERSION_FILE = "build-logic/convention/src/main/kotlin/Versions.kt"
VERSION_RE = r"(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)"
TAG_RE = re.compile("v(" + VERSION_RE + ")")


def read_legacy_version(source):
    names = re.findall(r'^\s*const val baseVersionName\s*=\s*"([^"]+)"(?:[ \t]*//[^\n]*)?[ \t]*$', source, re.M)
    codes = re.findall(r'^\s*const val baseVersionCode\s*=\s*([0-9]+)\s*$', source, re.M)
    if len(names) != 1 or not re.fullmatch(VERSION_RE, names[0]):
        raise ValueError("Versions.kt must define one baseVersionName in X.Y.Z form")
    if len(codes) == 1:
        code = int(codes[0])  # Historical versions.
    elif not codes and "val baseVersionCode: Int = baseVersionName.split" in source:
        code = rolling_code(names[0])
    else:
        raise ValueError("Versions.kt has no recognized baseVersionCode")
    if not 1 <= code <= 209_999_999:
        raise ValueError("baseVersionCode is outside Android limits")
    return names[0], code


def rolling_code(version):
    if not re.fullmatch(VERSION_RE, version):
        raise ValueError(f"Invalid product version: {version}")
    major, minor, patch = version_tuple(version)
    if not (0 <= major <= 209 and 0 <= minor <= 999 and 0 <= patch <= 999):
        raise ValueError("Version exceeds rolling versionCode bounds (209.999.999)")
    code = major * 1_000_000 + minor * 1_000 + patch
    if not 1 <= code <= 209_999_999:
        raise ValueError("baseVersionCode is outside Android limits")
    return code


def read_product_version(source):
    version = source.strip()
    return version, rolling_code(version)


def version_tuple(version):
    return tuple(map(int, version.split(".")))


def validate_release(current, tag, previous):
    version, code = current
    if tag != "v" + version:
        raise ValueError(f"Release tag {tag} does not match version.txt (expected v{version})")
    for old_tag, (old_version, old_code) in previous:
        if old_tag != "v" + old_version:
            raise ValueError(f"Previous release {old_tag} has inconsistent version metadata")
        if version_tuple(version) <= version_tuple(old_version):
            raise ValueError(f"baseVersionName must increase beyond {old_version} ({old_tag})")
        if code <= old_code:
            raise ValueError(f"baseVersionCode must increase beyond {old_code} ({old_tag})")


def git(*args):
    return subprocess.check_output(["git", *args], cwd=REPO_ROOT, text=True).strip()


def git_show_optional(tag, path):
    result = subprocess.run(
        ["git", "show", f"refs/tags/{tag}:{path}"], cwd=REPO_ROOT,
        text=True, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
    )
    return result.stdout if result.returncode == 0 else None


def historical_version(tag):
    unified = git_show_optional(tag, "version.txt")
    # Preserve the actual historical versionCode for releases before the migration.
    for path in (f"platforms/android/{VERSION_FILE}", VERSION_FILE):
        source = git_show_optional(tag, path)
        if source is not None and re.search(r"^\s*const val baseVersionName\s*=", source, re.M):
            legacy = read_legacy_version(source)
            if unified is not None and unified.strip() != legacy[0]:
                raise ValueError(f"Previous release {tag} has inconsistent version metadata")
            return legacy
    if unified is None:
        raise ValueError(f"Previous release {tag} has no readable version metadata")
    return read_product_version(unified)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tag", help="Release tag; omit for a manual build")
    args = parser.parse_args()
    try:
        current = read_product_version((REPO_ROOT / "version.txt").read_text(encoding="utf-8"))
        if args.tag:
            previous = []
            for tag in git("tag", "--merged", "HEAD").splitlines():
                if tag == args.tag or not TAG_RE.fullmatch(tag):
                    continue
                previous.append((tag, historical_version(tag)))
            validate_release(current, args.tag, previous)
        print(f"value={current[0]}")
        print(f"code={current[1]}")
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        print(f"Release version validation failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
