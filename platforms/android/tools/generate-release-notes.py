#!/usr/bin/env python3
"""Render the Android changelog from the previous published release to the target tag."""

import argparse
import html
import json
from pathlib import Path
import re
import subprocess
import sys
from tempfile import TemporaryDirectory
from zipfile import BadZipFile, ZipFile

TAG = re.compile(r"v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)")
FIRST_RELEASE_LIMIT = 50
SECTIONS = ("功能与改进", "问题修复", "构建与其他变更")
EVO_REPOSITORY = "amzxyz/librime-evo"
EVO_LOCK = "evo-release.lock.json"


def git(*args):
    return subprocess.check_output(["git", *args], encoding="utf-8").strip()


def previous_release(tag, target, published_tags):
    version = tuple(map(int, TAG.fullmatch(tag).groups()))
    merged = set(git("tag", "--merged", target).splitlines())
    versions = {}
    for candidate in merged.intersection(published_tags):
        match = TAG.fullmatch(candidate)
        if match:
            earlier = tuple(map(int, match.groups()))
            if earlier < version:
                versions[candidate] = earlier
    return max(versions, key=versions.get, default=None)


def describe_change(subject):
    title = re.match(r"^(feat|perf|refactor|fix|revert)(?:\(([^)]+)\))?!?:\s+(.+)$", subject)
    if title is None:
        return SECTIONS[2], subject
    kind, scope, description = title.groups()
    section = SECTIONS[1] if kind in {"fix", "revert"} else SECTIONS[0]
    return section, f"{description}（{scope}）" if scope else description


def markdown_text(text):
    # Commit subjects are plain text even when they contain Markdown or mentions.
    escaped = re.sub(r"([\\\x60*_[\]~])", r"\\\1", html.escape(text, quote=False))
    return escaped.replace("@", "&#64;")


def change_line(description, base_url, sha):
    return f"- {markdown_text(description)} ([{sha[:8]}]({base_url}/commit/{sha}))"


def full_commit(value):
    if not isinstance(value, str) or not re.fullmatch(r"[0-9a-f]{40}", value):
        raise ValueError(f"Expected a full EVO commit SHA, got {value!r}")
    return value


def read_evo_lock(path):
    lock = json.loads(path.read_text(encoding="utf-8"))
    if lock.get("repository") != EVO_REPOSITORY:
        raise ValueError(f"{path}: unexpected EVO repository")
    return full_commit(lock.get("commit"))


def gh(*args):
    return subprocess.check_output(["gh", *args], encoding="utf-8").strip()


def previous_evo_commit(repository, tag):
    assets = gh("release", "view", tag, "--repo", repository, "--json", "assets",
                "--jq", ".assets[].name").splitlines()
    # Releases before the source lock was published carry the SHA inside the APK.
    name = EVO_LOCK if EVO_LOCK in assets else f"wanxiang-{tag[1:]}-arm64-v8a.apk"
    if name not in assets:
        return None
    with TemporaryDirectory() as directory:
        gh("release", "download", tag, "--repo", repository, "--pattern", name, "--dir", directory)
        path = Path(directory) / name
        if name == EVO_LOCK:
            return read_evo_lock(path)
        with ZipFile(path) as apk:
            try:
                manifest = json.loads(apk.read("assets/bundled/rime-sdk-manifest.json"))
            except KeyError:
                return None
        if manifest.get("engine_family") == "evo":
            return full_commit(manifest.get("librime_commit"))
        return None


def kernel_notes(repository, previous_tag, current):
    base = f"https://github.com/{EVO_REPOSITORY}"
    link = f"[librime-evo {current[:8]}]({base}/commit/{current})"
    previous = previous_evo_commit(repository, previous_tag) if previous_tag else None
    notes = ["### 内核更新", ""]
    if previous is None:
        message = f"本版使用 {link}。"
        if previous_tag:
            message += f"`{previous_tag}` 缺少可核对的 EVO 内核版本记录。"
        return [*notes, message, ""]
    if previous == current:
        return [*notes, f"与 `{previous_tag}` 使用同一版内核 {link}。", ""]

    comparison = f"{previous}...{current}"
    notes.extend([f"[librime-evo {previous[:8]} → {current[:8]}]({base}/compare/{comparison})", ""])
    # gh emits one compact object per page; leave file diffs out of the notes.
    pages = gh("api", "--paginate", f"repos/{EVO_REPOSITORY}/compare/{comparison}?per_page=100",
               "--jq", '{status, commits: [.commits[] | select((.parents | length) < 2) | '
                       '{sha, title: (.commit.message | split("\\n")[0])}]} | @json')
    changes = []
    for page in pages.splitlines():
        result = json.loads(page)
        if result["status"] != "ahead":
            return [*notes, "本次切换了内核版本，改动范围见上方对比。", ""]
        for commit in result["commits"]:
            _, description = describe_change(commit["title"])
            changes.append(change_line(description, base, commit["sha"]))
    return [*notes, *reversed(changes), ""]


def generate_notes(repository, tag, published_tags, evo_lock=None):
    if TAG.fullmatch(tag) is None:
        raise ValueError(f"Invalid release tag: {tag}")
    target = f"refs/tags/{tag}"
    previous = previous_release(tag, target, published_tags)
    if previous:
        revisions = [f"refs/tags/{previous}..{target}"]
    else:
        revisions = [f"--max-count={FIRST_RELEASE_LIMIT}", target]
    base_url = f"https://github.com/{repository}"
    sections = {section: [] for section in SECTIONS}
    for entry in git("log", "--no-merges", "--format=%H%x09%s", *revisions).splitlines():
        sha, _, subject = entry.partition("\t")
        section, description = describe_change(subject.strip() or "无标题提交")
        sections[section].append(change_line(description, base_url, sha))

    notes = ["## 更新内容", ""]
    if previous:
        notes.extend([f"相较于 `{previous}` 的变更。", ""])
    else:
        notes.extend([f"当前发布线没有可比较的正式版，列出最近最多 {FIRST_RELEASE_LIMIT} 项变更。", ""])
    if evo_lock is not None:
        notes.extend(kernel_notes(repository, previous, read_evo_lock(evo_lock)))
        notes.extend(["### 前端更新", ""])
    section_level = "####" if evo_lock is not None else "###"
    for section, entries in sections.items():
        if entries:
            notes.extend([f"{section_level} {section}", "", *entries, ""])
    if not any(sections.values()):
        notes.extend(["此版本没有新的前端提交。" if evo_lock is not None else "此版本没有新的代码提交。", ""])
    if previous:
        notes.append(f"[查看前端完整差异]({base_url}/compare/{previous}...{tag})")
    else:
        notes.append(f"[查看提交历史]({base_url}/commits/{tag})")
    return "\n".join(notes) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repository", required=True, help="GitHub owner/repository")
    parser.add_argument("--tag", required=True)
    parser.add_argument("--published-tags", required=True, type=Path, help="One published stable release tag per line")
    parser.add_argument("--evo-lock", type=Path, help="EVO source lock from this release's verified build artifacts")
    args = parser.parse_args()
    try:
        tags = args.published_tags.read_text(encoding="utf-8").splitlines()
        sys.stdout.write(generate_notes(args.repository, args.tag, tags, args.evo_lock))
    except (OSError, ValueError, BadZipFile, subprocess.CalledProcessError) as error:
        print(f"Release notes generation failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
