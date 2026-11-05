"""G2 공용 가드의 종료 코드(S15P31E101-428 플랜 2.2). 거부 유형마다 다른 코드를 쓴다.

거부하면 출력 파일을 만들지 않는다. 표는 `ml/guard/README.md`와 같아야 한다(T37).
"""

from __future__ import annotations

import sys
from typing import Callable

OK = 0
INPUT_REJECTED = 2
RULES_SHA_MISMATCH = 3
INPUT_PIN_MISMATCH = 4
BLOCK_RESIDUAL = 5
G3_INVALID = 6
GPU_ENV_REJECTED = 7
RESUME_REJECTED = 8
WALLCLOCK_TIMEOUT = 9
LEDGER_INTEGRITY = 10

CODES = {
    OK: "정상",
    INPUT_REJECTED: "입력 거부: 봉인 경로, 잘못된 인자, 스키마 위반",
    RULES_SHA_MISMATCH: "규칙 파일 SHA가 커밋된 기대값과 다름",
    INPUT_PIN_MISMATCH: "입력 핀 불일치: 동결 manifest·지문 추출본·알려진 근접 목록의 SHA가 다름",
    BLOCK_RESIDUAL: "차단 잔여: 제거 뒤 재검사에서 1건 이상 남음",
    G3_INVALID: "G3 기록 무효 또는 D6 접근 횟수 소진",
    GPU_ENV_REJECTED: "GPU 환경 거부: CUDA_VISIBLE_DEVICES가 정확히 0이 아님, GPU0 없음, GPU0에 다른 작업",
    RESUME_REJECTED: "재개 거부: 재개 원장의 SHA 불일치, 사람 재개 지시 없음",
    WALLCLOCK_TIMEOUT: "벽시계 상한 초과로 자기 PGID 종료",
    LEDGER_INTEGRITY: "원장 무결성 실패: 해시 사슬 끊김",
}


class GuardError(Exception):
    """가드가 거부할 때 올린다. `code`는 위 종료 코드 중 하나다."""

    def __init__(self, code: int, message: str):
        if code not in CODES or code == OK:
            raise ValueError(f"정의되지 않은 거부 코드: {code}")
        super().__init__(message)
        self.code = code


def run_cli(main: Callable[[], None]) -> int:
    """CLI 진입점을 감싸 GuardError를 종료 코드로 바꾼다."""
    try:
        main()
    except GuardError as e:
        print(f"guard 거부(코드 {e.code}): {e}", file=sys.stderr)
        return e.code
    return OK
