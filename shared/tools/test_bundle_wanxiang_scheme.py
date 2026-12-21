#!/usr/bin/env python3
"""Reject a bundled scheme that cannot compile its native rewrite resources."""
import importlib.util
import io
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile

spec = importlib.util.spec_from_file_location(
    "bundle_wanxiang_scheme", Path(__file__).with_name("bundle-wanxiang-scheme.py"))
bundle = importlib.util.module_from_spec(spec)
spec.loader.exec_module(bundle)


class BundleValidationTest(unittest.TestCase):
    def archive(self, omit=(), empty=()):
        data = io.BytesIO()
        with zipfile.ZipFile(data, "w") as archive:
            for name in bundle.REQUIRED - set(omit):
                body = b"fixture"
                if name == "default.yaml":
                    body = b"schema_list:\n  - schema: wanxiang\n"
                elif name == "wanxiang.schema.yaml":
                    body = b"input_types: {}\n"
                archive.writestr(name, b"" if name in empty else body)
        return zipfile.ZipFile(data)

    def test_missing_charset_rejected(self):
        with self.archive(omit={"data/charset.txt"}) as archive:
            with self.assertRaisesRegex(ValueError, "data/charset.txt"):
                bundle.validate_zip(archive)

    def test_empty_charset_rejected(self):
        with self.archive(empty={"data/charset.txt"}) as archive:
            with self.assertRaisesRegex(ValueError, "data/charset.txt"):
                bundle.validate_zip(archive)

    def test_digest_is_based_on_file_content(self):
        import hashlib
        with self.archive() as archive:
            hashes = bundle.file_digests(archive)
            self.assertEqual(set(hashes), bundle.REQUIRED)
            self.assertEqual(hashes["data/charset.txt"], {
                "size": len(b"fixture"),
                "sha256": hashlib.sha256(b"fixture").hexdigest(),
            })

    def test_all_required_resources(self):
        with self.archive() as archive:
            self.assertEqual(len(bundle.REQUIRED), bundle.validate_zip(archive))


    def test_shared_source_independent_of_working_directory(self):
        with tempfile.TemporaryDirectory() as temporary:
            env = {**os.environ, "GITHUB_ACTIONS": "false"}
            script = str(Path(__file__).with_name("bundle-wanxiang-scheme.py").resolve())
            root = Path(temporary)
            source = root / "scheme"
            source.mkdir()
            with self.archive() as archive:
                archive.extractall(source)
            (source / "user.yaml").write_bytes(b"user state")
            (source / "wanxiang.gram").write_bytes(b"model")
            (source / "weasel.yaml").write_bytes(b"desktop settings")
            for keys in (9, 14, 17, 18):
                (source / f"wanxiang_{keys}key.schema.yaml").write_bytes(b"mobile schema")

            def git(*args):
                return subprocess.check_output(
                    ["git", "-C", str(source), *args], text=True).strip()

            git("init", "-q")
            git("config", "user.name", "Bundle test")
            git("config", "user.email", "bundle@example.invalid")
            git("config", "core.autocrlf", "false")
            git("add", ".")
            git("-c", "commit.gpgsign=false", "commit", "-qm", "fixture")
            commit = git("rev-parse", "HEAD")

            manifests = []
            for platform in ("android", "windows"):
                # Simulate the different Git checkout defaults on the runners.
                git("config", "core.autocrlf", "true" if platform == "windows" else "false")
                git("config", "core.eol", "crlf" if platform == "windows" else "lf")
                work = root / platform
                work.mkdir()
                output = work / "generated"
                subprocess.run(
                    [sys.executable, script, "--source", str(source),
                     "--output", str(output), "--expected-commit", commit],
                    cwd=work, env=env, check=True, capture_output=True)
                manifest = json.loads((output / "manifest.json").read_text(encoding="utf-8"))
                manifests.append(manifest)
                self.assertEqual(manifest["commit"], commit)
                self.assertEqual(manifest["repository"], "amzxyz/rime-wanxiang")
                self.assertIn("weasel.yaml", manifest["file_hashes"])
                self.assertIn("wanxiang_9key.schema.yaml", manifest["file_hashes"])
                self.assertNotIn("user.yaml", manifest["file_hashes"])
                self.assertNotIn("wanxiang.gram", manifest["file_hashes"])
                self.assertEqual(manifest["sha256"], bundle.sha(output / "wanxiang.zip"))
                with zipfile.ZipFile(output / "wanxiang.zip") as packed:
                    self.assertEqual(packed.read("default.yaml"), b"schema_list:\n  - schema: wanxiang\n")
            self.assertEqual(*manifests)

    def test_platform_must_choose_output_directory(self):
        script = str(Path(__file__).with_name("bundle-wanxiang-scheme.py").resolve())
        for flag in ("--source", "--verify-apk"):
            result = subprocess.run([sys.executable, script, flag, "unused"],
                                    capture_output=True, text=True)
            self.assertEqual(result.returncode, 2)
            self.assertIn("requires --output", result.stderr)


if __name__ == "__main__":
    unittest.main()
