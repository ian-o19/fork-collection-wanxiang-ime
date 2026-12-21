import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).with_name('sync-release-to-dev.sh').resolve()


class SyncReleaseToDevTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        root = Path(self.temp.name)
        self.remote = root / 'remote.git'
        self.repo = root / 'checkout'
        subprocess.run(['git', 'init', '--bare', '--initial-branch=wanxiang', str(self.remote)], check=True, capture_output=True)
        subprocess.run(['git', 'clone', str(self.remote), str(self.repo)], check=True, capture_output=True)
        self.git('config', 'user.name', 'Test')
        self.git('config', 'user.email', 'test@example.com')
        self.write_version('0.1.22')
        (self.repo / 'code.txt').write_text('base\n')
        self.git('add', '.')
        self.git('commit', '-m', 'base')
        self.base = self.git('rev-parse', 'HEAD')
        self.git('push', 'origin', 'HEAD:wanxiang', 'HEAD:dev')

    def git(self, *args):
        return subprocess.check_output(['git', *args], cwd=self.repo, text=True, stderr=subprocess.PIPE).strip()

    def write_version(self, version):
        (self.repo / 'version.txt').write_text(version + '\n')
        (self.repo / '.release-please-manifest.json').write_text(json.dumps({'.': version}) + '\n')

    def commit(self, message):
        self.git('add', '.')
        self.git('commit', '-m', message)
        return self.git('rev-parse', 'HEAD')

    def make_release(self):
        self.write_version('0.1.23')
        target = self.commit('release')
        self.git('push', 'origin', 'HEAD:wanxiang')
        return target

    def dev_head(self):
        return self.git('ls-remote', 'origin', 'refs/heads/dev').split()[0]

    def sync(self, target):
        env = os.environ.copy()
        env.pop('GITHUB_STEP_SUMMARY', None)
        return subprocess.run(['bash', str(SCRIPT), self.base, target], cwd=self.repo, text=True, capture_output=True, env=env)

    def test_ordinary_push_is_skipped(self):
        (self.repo / 'code.txt').write_text('main change\n')
        target = self.commit('ordinary change')
        self.git('push', 'origin', 'HEAD:wanxiang')
        self.assertEqual(self.sync(target).returncode, 0)
        self.assertEqual(self.dev_head(), self.base)

    def test_fast_forward_and_repeat(self):
        target = self.make_release()
        result = self.sync(target)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.dev_head(), target)
        self.assertEqual(self.sync(target).returncode, 0)
        self.assertEqual(self.dev_head(), target)

    def test_divergent_dev_keeps_commits_and_release_ancestry(self):
        target = self.make_release()
        self.git('switch', '--detach', self.base)
        (self.repo / 'code.txt').write_text('new dev work\n')
        dev = self.commit('dev work')
        self.git('push', 'origin', 'HEAD:dev')
        result = self.sync(target)
        self.assertEqual(result.returncode, 0, result.stderr)
        head = self.dev_head()
        self.git('merge-base', '--is-ancestor', dev, head)
        self.git('merge-base', '--is-ancestor', target, head)
        self.assertEqual(self.git('show', f'{head}:code.txt'), 'new dev work')
        self.assertEqual(self.git('show', f'{head}:version.txt'), '0.1.23')

    def test_conflict_never_pushes(self):
        target = self.make_release()
        self.git('switch', '--detach', self.base)
        self.write_version('0.2.0')
        dev = self.commit('conflicting dev version')
        self.git('push', 'origin', 'HEAD:dev')
        result = self.sync(target)
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(self.dev_head(), dev)

    def test_inconsistent_manifest_never_pushes(self):
        self.write_version('0.1.23')
        (self.repo / '.release-please-manifest.json').write_text('{".":"0.1.24"}\n')
        target = self.commit('invalid release')
        self.git('push', 'origin', 'HEAD:wanxiang')
        self.assertNotEqual(self.sync(target).returncode, 0)
        self.assertEqual(self.dev_head(), self.base)


if __name__ == '__main__':
    unittest.main()
