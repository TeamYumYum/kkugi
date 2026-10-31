"""봉인 경로 거부(S15P31E101-428 플랜 2.5). 해석된 실제 경로 기준으로 `vision-sealed` 요소를 찾는다.

대소문자, 상대 경로(`..`), 심볼릭 링크, Windows 정션과 무관하게 거부한다. 해석 전 경로(`..`만 정리한 절대 경로)와
해석 뒤 실제 경로를 둘 다 본다. 링크가 봉인 폴더를 가리키거나, 봉인 폴더 안의 링크가 밖을 가리키는 경우를 모두 막기 위해서다.
"""

from __future__ import annotations

import os
from pathlib import Path

from guard.exit_codes import INPUT_REJECTED, GuardError

SEALED_DIR_NAME = "vision-sealed"


def is_sealed(path: str | os.PathLike, sealed_name: str = SEALED_DIR_NAME) -> bool:
    target = sealed_name.casefold()
    lexical = Path(os.path.abspath(os.fspath(path)))
    real = Path(os.path.realpath(os.fspath(path)))
    return any(part.casefold() == target for p in (lexical, real) for part in p.parts)


def reject_sealed(*paths: str | os.PathLike | None, sealed_name: str = SEALED_DIR_NAME) -> None:
    """하나라도 봉인 경로면 코드 2로 거부한다. None은 건너뛴다."""
    for path in paths:
        if path is not None and is_sealed(path, sealed_name):
            raise GuardError(INPUT_REJECTED, f"봉인 경로는 입력·출력으로 쓸 수 없다: {os.fspath(path)}")
