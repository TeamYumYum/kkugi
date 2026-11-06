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


def test_runtime_records_thread_env(monkeypatch):
    """434 CPU 재발 방지 C5: 결과에 CPU 수와 수치 라이브러리 스레드 환경 변수를 남긴다."""
    monkeypatch.setenv("OMP_NUM_THREADS", "6")
    monkeypatch.delenv("MKL_NUM_THREADS", raising=False)
    rt = common.runtime()
    assert rt["cpu_count"] and rt["env"]["OMP_NUM_THREADS"] == "6" and rt["env"]["MKL_NUM_THREADS"] is None
    names = {"OMP_NUM_THREADS", "MKL_NUM_THREADS", "OPENBLAS_NUM_THREADS", "NUMEXPR_NUM_THREADS"}
    assert set(common.THREAD_ENV) == names and common.thread_env(6) == {k: "6" for k in names}
    assert common.CPU_BUDGET == 48
