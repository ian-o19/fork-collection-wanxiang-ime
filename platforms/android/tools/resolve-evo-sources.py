#!/usr/bin/env python3
"""Resolve one immutable CI snapshot of the latest EVO source repositories."""
import argparse
import os
import re
import subprocess
from pathlib import Path

SOURCES = (
    ("commit", "amzxyz/librime-evo"),
    ("lua_commit", "amzxyz/librime-evo-lua"),
    ("octagram_commit", "amzxyz/librime-evo-octagram"),
)
BRANCH = "main"
SHA = re.compile(r"[0-9a-f]{40}")


def resolve(repository):
    url = f"https://github.com/{repository}.git"
    ref = f"refs/heads/{BRANCH}"
    result = subprocess.check_output(
        ["git", "ls-remote", "--exit-code", url, ref],
        text=True,
        stderr=subprocess.STDOUT,
    ).strip().splitlines()
    if len(result) != 1:
        raise RuntimeError(f"Expected one {repository}:{ref} result, got {len(result)}")
    fields = result[0].split()
    if len(fields) != 2 or fields[1] != ref or not SHA.fullmatch(fields[0]):
        raise RuntimeError(f"Invalid {repository}:{ref} result: {result[0]!r}")
    return fields[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=Path(os.environ.get("GITHUB_OUTPUT", "/dev/null")))
    parser.add_argument("--summary", type=Path, default=Path(os.environ.get("GITHUB_STEP_SUMMARY", "/dev/null")))
    args = parser.parse_args()

    resolved = [(key, repository, resolve(repository)) for key, repository in SOURCES]
    with args.output.open("a", encoding="utf-8") as output:
        for key, repository, commit in resolved:
            output.write(f"{key}={commit}\n")
    with args.summary.open("a", encoding="utf-8") as summary:
        summary.write("### EVO source snapshot (latest main at CI start)\n\n")
        for key, repository, commit in resolved:
            summary.write(f"- [{repository}@{commit[:8]}](https://github.com/{repository}/commit/{commit})\n")
    for key, repository, commit in resolved:
        print(f"{repository} {commit}")


if __name__ == "__main__":
    main()
