import importlib.util
from pathlib import Path
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("release_version", Path(__file__).with_name("validate-release-version.py"))
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


class ReleaseVersionTest(unittest.TestCase):
    def test_read_version(self):
        self.assertEqual(module.read_legacy_version('const val baseVersionName = "0.1.3"\nconst val baseVersionCode = 11\n'), ("0.1.3", 11))

    def test_invalid_version_or_code(self):
        for name, code in [("0.01.3", 11), ("0.1.3-dev", 11), ("0.1.3", 0), ("0.1.3", 210000000)]:
            with self.subTest(name=name, code=code), self.assertRaises(ValueError):
                module.read_legacy_version(f'const val baseVersionName = "{name}"\nconst val baseVersionCode = {code}')

    def test_tag_matches_source(self):
        module.validate_release(("0.1.3", 11), "v0.1.3", [])
        with self.assertRaisesRegex(ValueError, "does not match"):
            module.validate_release(("0.1.3", 11), "v0.1.4", [])

    def test_monotonic_release(self):
        previous = [("v0.1.9", ("0.1.9", 11))]
        module.validate_release(("0.1.10", 12), "v0.1.10", previous)
        with self.assertRaisesRegex(ValueError, "baseVersionCode"):
            module.validate_release(("0.1.10", 11), "v0.1.10", previous)
        with self.assertRaisesRegex(ValueError, "baseVersionName"):
            module.validate_release(("0.1.8", 12), "v0.1.8", previous)

    def test_rolling_versions_and_manual_milestones(self):
        self.assertEqual(module.rolling_code("0.1.23"), 1023)
        self.assertGreater(module.rolling_code("0.2.0"), module.rolling_code("0.1.999"))
        self.assertGreater(module.rolling_code("1.0.0"), module.rolling_code("0.999.999"))
        with self.assertRaises(ValueError):
            module.rolling_code("0.1.1000")

    def test_release_please_marker_and_derived_code(self):
        source = 'const val baseVersionName = "0.1.23" // x-release-please-version\n'
        source += "val baseVersionCode: Int = baseVersionName.split('.')"
        self.assertEqual(module.read_legacy_version(source), ("0.1.23", 1023))

    def test_product_version(self):
        self.assertEqual(module.read_product_version("0.1.23\n"), ("0.1.23", 1023))
        self.assertEqual(module.read_product_version("209.999.999"), ("209.999.999", 209999999))
        for value in ("", "0.0.0", "0.01.23", "0.1.23-dev", "210.0.0", "0.1000.0", "0.1.1000"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                module.read_product_version(value)

    def test_historical_version_before_monorepo(self):
        values = {module.VERSION_FILE: 'const val baseVersionName = "0.1.22"\nconst val baseVersionCode = 30'}
        with patch.object(module, "git_show_optional", side_effect=lambda tag, path: values.get(path)):
            self.assertEqual(module.historical_version("v0.1.22"), ("0.1.22", 30))

    def test_historical_version_after_migration(self):
        values = {"version.txt": "0.1.23\n"}
        with patch.object(module, "git_show_optional", side_effect=lambda tag, path: values.get(path)):
            self.assertEqual(module.historical_version("v0.1.23"), ("0.1.23", 1023))

    def test_historical_version_with_both_sources(self):
        values = {"version.txt": "0.1.22", f"platforms/android/{module.VERSION_FILE}":
                  'const val baseVersionName = "0.1.22"\nconst val baseVersionCode = 30'}
        with patch.object(module, "git_show_optional", side_effect=lambda tag, path: values.get(path)):
            self.assertEqual(module.historical_version("v0.1.22"), ("0.1.22", 30))
            values["version.txt"] = "0.1.23"
            with self.assertRaisesRegex(ValueError, "inconsistent"):
                module.historical_version("v0.1.22")
