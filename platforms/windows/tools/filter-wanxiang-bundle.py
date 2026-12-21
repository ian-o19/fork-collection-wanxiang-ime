#!/usr/bin/env python3
"""Exclude mobile-only schema files from the verified Windows scheme bundle."""
import hashlib
import json
from pathlib import Path
import shutil
import sys
import tempfile
import zipfile

EXCLUDED = {f"wanxiang_{keys}key.schema.yaml" for keys in (9, 14, 17, 18)}
REQUIRED = {"wanxiang.schema.yaml", "wanxiang_english.schema.yaml", "default.yaml", "weasel.yaml"}


def sha(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def file_digests(archive):
    result = {}
    for entry in archive.infolist():
        if entry.is_dir() or entry.filename in result:
            raise ValueError(f"Unexpected scheme entry: {entry.filename}")
        with archive.open(entry) as stream:
            result[entry.filename] = {
                "size": entry.file_size,
                "sha256": hashlib.file_digest(stream, "sha256").hexdigest(),
            }
    return result


def filter_bundle(bundle):
    archive_path = bundle / "wanxiang.zip"
    manifest_path = bundle / "manifest.json"
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    if sha(archive_path) != manifest["sha256"]:
        raise ValueError("Original scheme ZIP checksum mismatch")

    with tempfile.TemporaryDirectory(dir=bundle) as tmp:
        candidate = Path(tmp) / "wanxiang.zip"
        with zipfile.ZipFile(archive_path) as source:
            original = file_digests(source)
            if original != manifest["file_hashes"] or len(original) != manifest["files"]:
                raise ValueError("Original scheme manifest mismatch")
            if not REQUIRED <= original.keys():
                raise ValueError("Missing required desktop scheme files")
            retained = {name: digest for name, digest in original.items() if name not in EXCLUDED}
            with zipfile.ZipFile(candidate, "w", compression=zipfile.ZIP_DEFLATED,
                                 compresslevel=9) as dest:
                for name in sorted(retained):
                    entry = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0))
                    entry.compress_type = zipfile.ZIP_DEFLATED
                    entry.external_attr = 0o100644 << 16
                    with source.open(name) as incoming, dest.open(entry, "w") as outgoing:
                        shutil.copyfileobj(incoming, outgoing)
        with zipfile.ZipFile(candidate) as result:
            if file_digests(result) != retained:
                raise ValueError("Desktop scheme resource bytes changed")
        manifest.update(sha256=sha(candidate), files=len(retained), file_hashes=retained)
        new_manifest = Path(tmp) / "manifest.json"
        new_manifest.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
        candidate.replace(archive_path)
        new_manifest.replace(manifest_path)
    print("Windows bundle excluded:", ", ".join(sorted(original.keys() & EXCLUDED)))
    print(f"Retained {len(retained)} unmodified resources.")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("Usage: filter-wanxiang-bundle.py BUNDLE_DIRECTORY")
    filter_bundle(Path(sys.argv[1]).resolve())
