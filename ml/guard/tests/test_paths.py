from __future__ import annotations

import os
import sys

import pytest

from guard import blocklist
from guard.exit_codes import INPUT_REJECTED, GuardError, run_cli
from guard.paths import is_sealed


def _link(link, target, kind):
    if kind == "symlink":
        try:
            os.symlink(target, link, target_is_directory=True)
        except (OSError, NotImplementedError) as e:
            pytest.skip(f"심볼릭 링크를 만들 권한이 없다: {e}")
    else:
        if sys.platform != "win32":
            pytest.skip("정션은 Windows 전용이다")
        import _winapi

        _winapi.CreateJunction(str(target), str(link))


@pytest.mark.parametrize("case", ["direct", "dotdot", "case", "symlink", "junction", "link_out"])
def test_sealed_path_rejected(tmp_path, case):
    """T8: 봉인 경로, `..`, 대소문자, 심볼릭 링크·정션을 모두 실제 경로로 판정해 코드 2, 출력 미생성."""
    sealed = tmp_path / "data" / ("Vision-Sealed" if case == "case" else "vision-sealed")
    sealed.mkdir(parents=True)
    (sealed / "x.json").write_text('{"bundles": []}', encoding="utf-8")
    other = tmp_path / "other"
    other.mkdir()
    (other / "x.json").write_text('{"bundles": []}', encoding="utf-8")
    if case in ("direct", "case"):
        path = sealed / "x.json"
    elif case == "dotdot":
        (tmp_path / "data" / "plain").mkdir()
        path = tmp_path / "data" / "plain" / ".." / "vision-sealed" / "x.json"
    elif case == "link_out":
        # 봉인 폴더 안의 링크가 밖을 가리켜도 거부한다.
        _link(sealed / "out", other, "symlink" if sys.platform != "win32" else "junction")
        path = sealed / "out" / "x.json"
    else:
        _link(tmp_path / "alias", sealed, case)
        path = tmp_path / "alias" / "x.json"
    assert is_sealed(path)

    out = tmp_path / "result.json"
    code = run_cli(lambda: blocklist.run(path, path, path, path, [path], out, tmp_path / "kept.json", {}, "r" * 64))
    assert code == INPUT_REJECTED
    assert not out.exists()
    with pytest.raises(GuardError) as e:
        blocklist.run(other / "x.json", other / "x.json", other / "x.json", other / "x.json", [other / "x.json"],
                      sealed / "o.json", tmp_path / "kept.json", {}, "r" * 64)
    assert e.value.code == INPUT_REJECTED
    assert not is_sealed(other / "x.json")
