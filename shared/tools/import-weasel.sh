#!/usr/bin/env bash
# One-time, byte-preserving import of the reviewed Weasel Nightly snapshot.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
test "$(git branch --show-current)" = migration/windows
test -z "$(git status --porcelain --untracked-files=no)"
test ! -e platforms/windows
test -z "$(git ls-files -- platforms/windows)"
source_commit=78ca35b4d2bacd8066ac4379b8ba5b2182b5ada7
source_tree=3ec73f62dffec0e96affdf80fcafb3ef110a8bc7
git -c protocol.file.allow=never fetch --no-tags --depth=1 https://github.com/rime/weasel.git "$source_commit"
test "$(git rev-parse FETCH_HEAD)" = "$source_commit"
test "$(git rev-parse FETCH_HEAD^{tree})" = "$source_tree"
git read-tree --prefix=platforms/windows/ -u "$source_commit"
# Verify all files, modes, binary blobs and gitlinks before any product edits.
test "$(git rev-parse "$(git write-tree):platforms/windows")" = "$source_tree"
git config -f .gitmodules submodule.windows-librime.path platforms/windows/librime
git config -f .gitmodules submodule.windows-librime.url https://github.com/rime/librime.git
git config -f .gitmodules submodule.windows-plum.path platforms/windows/plum
git config -f .gitmodules submodule.windows-plum.url https://github.com/rime/plum.git
git add -- .gitmodules
git diff --cached --stat
git commit -m "chore(windows): 完整导入小狼毫 Nightly 78ca35b" -m "Upstream: rime/weasel@$source_commit" -m "Upstream tree: $source_tree"
test "$(git rev-parse HEAD:platforms/windows)" = "$source_tree"
