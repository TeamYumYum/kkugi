"""CLI 공용 틀(434 리뷰 F8): 커밋되지 않은 변경이 있으면 `code_dirty`가 true다."""

from __future__ import annotations

import subprocess

from training.w09a import common


def _git(cwd, *args):
    subprocess.run(["git", "-C", str(cwd), *args], check=True, capture_output=True)


def test_code_dirty_reflects_uncommitted_changes(tmp_path, monkeypatch):
    repo = tmp_path / "copy"
    (repo / "training").mkdir(parents=True)
    (repo / "training" / "tool.py").write_text("x = 1\n", encoding="utf-8")
    _git(repo, "init", "-q")
    _git(repo, "-c", "user.name=t", "-c", "user.email=t@example.invalid", "add", ".")
    _git(repo, "-c", "user.name=t", "-c", "user.email=t@example.invalid", "commit", "-q", "-m", "init")
    monkeypatch.setattr(common, "ML", repo)
    head, dirty = common.code_state()
    assert head and dirty is False
    (repo / "training" / "tool.py").write_text("x = 2\n", encoding="utf-8")
    assert common.code_state() == (head, True)
    monkeypatch.setattr(common, "ML", tmp_path / "not-a-repo")
    assert common.code_state() == (None, None)
