import importlib.util
import json
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from zipfile import ZipFile

spec = importlib.util.spec_from_file_location("release_notes", Path(__file__).with_name("generate-release-notes.py"))
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)

REPOSITORY = "amzxyz/wanxiang-ime"


class ReleaseNotesTest(unittest.TestCase):
    def setUp(self):
        temporary = TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.repo = temporary.name
        self.git("init", "-b", "main", "-q")
        self.git("config", "user.name", "Release Notes")
        self.git("config", "user.email", "release-notes@example.invalid")
        git_fixture = patch.object(module, "git", self.git)
        git_fixture.start()
        self.addCleanup(git_fixture.stop)

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.repo, encoding="utf-8").strip()

    def commit(self, title):
        self.git("commit", "--allow-empty", "-q", "-m", title)
        return self.git("rev-parse", "HEAD")

    def test_uses_previous_published_reachable_version(self):
        self.commit("feat: 上一版的功能")
        self.git("tag", "v0.1.9")
        self.git("switch", "-q", "-c", "other")
        self.commit("fix: 其他发布线")
        self.git("tag", "v0.1.11")
        self.git("switch", "-q", "main")

        feature = self.commit("feat: 部署期间支持英文")
        self.git("tag", "v0.1.10")
        self.commit("fix(keyboard): 修正退格 [#1]")
        self.commit("ci: 跟随内核主分支")
        self.git("tag", "-a", "v0.1.12", "-m", "Release")

        published = ["v0.1.9", "v0.1.11", "v0.1.12", "v0.1.13", "v0.1.12-rc"]
        notes = module.generate_notes(REPOSITORY, "v0.1.12", published)

        self.assertIn("### 功能与改进\n\n- 部署期间支持英文", notes)
        self.assertIn(f"/commit/{feature}", notes)
        self.assertIn(r"### 问题修复" + "\n\n" + r"- 修正退格 \[#1\]（keyboard）", notes)
        self.assertIn("### 构建与其他变更\n\n- ci: 跟随内核主分支", notes)
        self.assertIn("/compare/v0.1.9...v0.1.12", notes)
        self.assertNotIn("上一版的功能", notes)
        self.assertNotIn("其他发布线", notes)

    def test_first_release_lists_recent_commits_as_plain_text(self):
        self.commit("feat: older")
        self.commit("fix: <tag> @team [text]")
        self.git("tag", "v1.0.0")
        with patch.object(module, "FIRST_RELEASE_LIMIT", 1):
            notes = module.generate_notes(REPOSITORY, "v1.0.0", [])
        self.assertIn(r"&lt;tag&gt; &#64;team \[text\]", notes)
        self.assertIn("/commits/v1.0.0", notes)
        self.assertNotIn("older", notes)

    def test_same_commit_has_an_explicit_empty_changelog(self):
        self.commit("feat: initial")
        self.git("tag", "v1.0.0")
        self.git("tag", "v1.0.1")
        notes = module.generate_notes(REPOSITORY, "v1.0.1", ["v1.0.0"])
        self.assertIn("此版本没有新的代码提交", notes)
        self.assertIn("/compare/v1.0.0...v1.0.1", notes)

    def test_rejects_non_release_tag(self):
        with self.assertRaisesRegex(ValueError, "Invalid release tag"):
            module.generate_notes(REPOSITORY, "v1.0.0-rc", [])

    def test_compares_packaged_kernel_and_frontend_independently(self):
        self.commit("fix: 旧前端改动")
        self.git("tag", "v0.1.21")
        app = self.commit("feat: 更新页面")
        self.git("tag", "v0.1.22")
        before, after = "1" * 40, "3" * 40
        lock = Path(self.repo) / module.EVO_LOCK
        lock.write_text(json.dumps({"repository": module.EVO_REPOSITORY, "commit": after}))

        def github(*args):
            if args[:2] == ("release", "view"):
                self.assertIn("v0.1.21", args)
                return "SHA256SUMS.txt\nwanxiang-0.1.21-arm64-v8a.apk"
            if args[:2] == ("release", "download"):
                name = args[args.index("--pattern") + 1]
                self.assertEqual(name, "wanxiang-0.1.21-arm64-v8a.apk")
                with ZipFile(Path(args[-1]) / name, "w") as apk:
                    apk.writestr("assets/bundled/rime-sdk-manifest.json",
                                 json.dumps({"engine_family": "evo", "librime_commit": before}))
                return ""
            self.assertEqual(args[:2], ("api", "--paginate"))
            self.assertIn(f"{before}...{after}?per_page=100", args[2])
            commits = [{"sha": "2" * 40, "title": "fix: 原码 [优先]"},
                       {"sha": after, "title": "fix: 多窗口造词"}]
            return "\n".join(json.dumps({"status": "ahead", "commits": [c]}) for c in commits)

        with patch.object(module, "gh", side_effect=github):
            notes = module.generate_notes(REPOSITORY, "v0.1.22", ["v0.1.21"], lock)
        kernel, frontend = notes.split("### 前端更新")
        self.assertIn("### 内核更新", kernel)
        self.assertIn(f"/librime-evo/compare/{before}...{after}", kernel)
        self.assertIn(f"/librime-evo/commit/{after}", kernel)
        self.assertLess(kernel.index("多窗口造词"), kernel.index(r"原码 \[优先\]"))
        self.assertNotIn("更新页面", kernel)
        self.assertIn(f"/wanxiang-ime/commit/{app}", frontend)
        self.assertNotIn("多窗口造词", frontend)

    def test_same_kernel_downloads_only_the_small_lock(self):
        sha = "4" * 40
        def github(*args):
            if args[:2] == ("release", "view"):
                return "wanxiang-0.1.22-arm64-v8a.apk\n" + module.EVO_LOCK
            self.assertEqual(args[:2], ("release", "download"))
            self.assertEqual(args[args.index("--pattern") + 1], module.EVO_LOCK)
            (Path(args[-1]) / module.EVO_LOCK).write_text(
                json.dumps({"repository": module.EVO_REPOSITORY, "commit": sha}))
            return ""
        with patch.object(module, "gh", side_effect=github):
            notes = "\n".join(module.kernel_notes(REPOSITORY, "v0.1.22", sha))
        self.assertIn("同一版内核", notes)
        self.assertIn(f"/librime-evo/commit/{sha}", notes)

    def test_no_previous_kernel_does_not_invent_a_range(self):
        sha = "5" * 40
        with patch.object(module, "gh", return_value="SHA256SUMS.txt") as gh:
            notes = "\n".join(module.kernel_notes(REPOSITORY, None, sha))
            gh.assert_not_called()
            self.assertIn(f"/commit/{sha}", notes)
            notes = "\n".join(module.kernel_notes(REPOSITORY, "v0.1.1", sha))
            self.assertIn("缺少可核对", notes)
            self.assertNotIn("/compare/", notes)

    def test_divergent_kernel_history_links_the_comparison(self):
        before, after = "1" * 40, "2" * 40
        page = json.dumps({"status": "diverged", "commits": [{"sha": after, "title": "fix: 改写历史"}]})
        with patch.object(module, "previous_evo_commit", return_value=before), patch.object(module, "gh", return_value=page):
            notes = "\n".join(module.kernel_notes(REPOSITORY, "v0.1.21", after))
        self.assertIn(f"/compare/{before}...{after}", notes)
        self.assertNotIn("改写历史", notes)
