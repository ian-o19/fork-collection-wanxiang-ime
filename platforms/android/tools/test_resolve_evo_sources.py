#!/usr/bin/env python3
"""Tests for the immutable latest-main EVO source resolver."""
import importlib.util
import tempfile
import unittest
from pathlib import Path
from unittest.mock import call, patch

spec = importlib.util.spec_from_file_location(
    "resolve_evo_sources", Path(__file__).with_name("resolve-evo-sources.py"))
resolver = importlib.util.module_from_spec(spec)
spec.loader.exec_module(resolver)


class ResolveEvoSourcesTest(unittest.TestCase):
    @patch.object(resolver.subprocess, "check_output")
    def test_resolves_all_three_main_heads_and_writes_outputs(self, check_output):
        commits = ["1" * 40, "2" * 40, "3" * 40]
        check_output.side_effect = [
            f"{sha}\trefs/heads/main\n" for sha in commits
        ]
        with tempfile.TemporaryDirectory() as temporary:
            output = Path(temporary) / "output"
            summary = Path(temporary) / "summary"
            with patch("sys.argv", ["resolve-evo-sources.py",
                                    "--output", str(output), "--summary", str(summary)]):
                resolver.main()
            self.assertEqual(output.read_text().splitlines(), [
                f"commit={commits[0]}",
                f"lua_commit={commits[1]}",
                f"octagram_commit={commits[2]}",
            ])
            self.assertIn("latest main at CI start", summary.read_text())
            self.assertIn(commits[2], summary.read_text())
        self.assertEqual(check_output.call_count, 3)
        self.assertEqual(check_output.call_args_list, [
            call(["git", "ls-remote", "--exit-code",
                  f"https://github.com/{repository}.git", "refs/heads/main"],
                 text=True, stderr=resolver.subprocess.STDOUT)
            for _, repository in resolver.SOURCES
        ])

    @patch.object(resolver.subprocess, "check_output")
    def test_rejects_invalid_ref_output(self, check_output):
        check_output.return_value = "not-a-sha\trefs/heads/main\n"
        with self.assertRaisesRegex(RuntimeError, "Invalid"):
            resolver.resolve("amzxyz/librime-evo")


if __name__ == "__main__":
    unittest.main()
