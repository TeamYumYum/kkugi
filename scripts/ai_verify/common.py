"""ai_verify 공통 코드. 표준 라이브러리만 쓴다."""

from __future__ import annotations

import importlib.util
import subprocess
import sys
from pathlib import Path

sys.dont_write_bytecode = True  # .harness/에 __pycache__를 남기지 않는다


class VerifyError(Exception):
    """입력·git·환경 오류(종료 코드 2). 검사 실패와 구분한다."""


def git(project: Path, *args: str, check: bool = True) -> str:
    done = subprocess.run(
        ["git", "-c", "core.quotepath=off", *args], cwd=project, capture_output=True, timeout=120
    )
    if done.returncode != 0:
        if not check:
            return ""
        message = done.stderr.decode("utf-8", "replace").strip()
        raise VerifyError(f"git {args[0]} 실패: {message}")
    return done.stdout.decode("utf-8", "replace")


def repo_root(path: Path) -> Path:
    return Path(git(path, "rev-parse", "--show-toplevel").strip())


def load_harness(project: Path, relative: str, name: str):
    """`.harness/`의 기존 모듈을 읽는다. 파싱 규칙을 두 벌로 만들지 않기 위해서다."""
    path = project / ".harness" / relative
    if not path.is_file():
        raise VerifyError(f"{path} 이 없다")
    sys.path.insert(0, str(path.parent))  # collect.py가 같은 디렉터리의 모듈을 읽는다
    try:
        spec = importlib.util.spec_from_file_location(name, path)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        return module
    finally:
        sys.path.pop(0)


def setup_streams() -> None:
    for stream in (sys.stdout, sys.stderr):
        if hasattr(stream, "reconfigure"):
            stream.reconfigure(encoding="utf-8", errors="replace")
