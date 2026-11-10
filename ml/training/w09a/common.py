"""W09-a CLI 공용 실행 틀: 봉인 경로 거부, 입력 핀, 규칙 SHA 대조, 출력과 원장 행 함께 쓰기.

`evaluation.top1_diagnosis.common`(433)과 같은 방식이다. 그 모듈은 433 소유라 고치지 않고 같은 틀을 여기 둔다.
여기서는 출력이 여러 개이고, 중단(종료 코드 1)도 원장에 남긴다.
"""

from __future__ import annotations

import argparse
import json
import os
import subprocess
import sys
from collections.abc import Callable
from pathlib import Path

from guard import rules as rules_mod
from guard.blocklist import write_outputs
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError, run_cli
from guard.ledger import Ledger, now
from guard.paths import reject_sealed
from guard.rules import sha256_bytes, sha256_file

JIRA = "S15P31E101-434"
ML = Path(__file__).resolve().parents[2]
STOPPED = 1  # 규칙의 중단 조건에 걸림. 가드 거부 코드(2~10)와 겹치지 않는다
CHILD_FAILED = 11  # 드라이버가 띄운 자식 프로세스가 하나 이상 실패함(`crop_source detect`)
# 공유 GPU 서버(192코어)에서 우리 작업 하나가 쓰는 CPU 스레드 합계 상한(434 CPU 재발 방지 Q-CPU-1 A)
CPU_BUDGET = 48
THREAD_ENV = ("OMP_NUM_THREADS", "MKL_NUM_THREADS", "OPENBLAS_NUM_THREADS", "NUMEXPR_NUM_THREADS")


def thread_env(threads: int) -> dict[str, str]:
    """수치 라이브러리 스레드 수를 정하는 환경 변수. 자식 프로세스에 그대로 넘긴다."""
    return {k: str(threads) for k in THREAD_ENV}


def runtime() -> dict:
    """결과에 남길 실행 때의 CPU 설정(C5). 사후에 CPU 사용을 확인하는 근거다."""
    return {"cpu_count": os.cpu_count(), "env": {k: os.environ.get(k) for k in THREAD_ENV}}


class Stop(Exception):
    """멈춰야 하는 결과다. 결과 문서(원인 분석 통계)는 쓰고 `code`(기본 1, 규칙 중단)로 끝난다."""

    def __init__(self, message: str, doc: dict, code: int = STOPPED):
        super().__init__(message)
        self.doc, self.code = doc, code


def add_common_args(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--ledger", required=True, help="실행 원장 JSONL")
    parser.add_argument("--rules", default=str(rules_mod.DEFAULT_RULES))
    parser.add_argument("--run-id", required=True)


def pin(path: str | Path, expected: str | None, what: str) -> str:
    """봉인 경로를 거부하고 SHA를 대조한다. `expected`가 None이면 대조 없이 SHA만 돌려준다."""
    path = Path(path)
    reject_sealed(path)
    if not path.is_file():
        raise GuardError(INPUT_REJECTED, f"{what} 파일이 없다: {path}")
    actual = sha256_file(path)
    if expected is not None and actual != expected:
        raise GuardError(INPUT_PIN_MISMATCH, f"{what} SHA {actual}가 기대값 {expected}와 다르다: {path}")
    return actual


def code_state() -> tuple[str | None, bool | None]:
    """HEAD 커밋과, 이 도구가 쓰는 `ml/training`·`ml/guard`·`ml/evaluation`에 커밋되지 않은 변경이 있는지."""
    scope = [str(ML / "training"), str(ML / "guard"), str(ML / "evaluation")]
    try:
        head = subprocess.run(["git", "-C", str(ML), "rev-parse", "HEAD"], check=True, capture_output=True).stdout
        dirty = subprocess.run(["git", "-C", str(ML), "status", "--porcelain", "--", *scope], check=True,
                               capture_output=True).stdout
    except (subprocess.CalledProcessError, OSError):
        return None, None
    return head.decode().strip(), bool(dirty.strip())


def canonical(doc) -> bytes:
    return (json.dumps(doc, ensure_ascii=False, indent=1, sort_keys=True) + "\n").encode("utf-8")


def run(args: argparse.Namespace, stage: str, outputs: list[str | Path], paths: list,
        compute: Callable[[dict], tuple[dict, list[tuple[Path, bytes]]]], jira: str = JIRA) -> dict:
    """규칙을 대조한 뒤 `compute(rules)`가 돌려준 (결과 문서, 추가 출력)을 쓰고 원장 행을 남긴다.

    `outputs[0]`은 결과 JSON 경로다. 추가 출력은 결과 문서에 SHA로 이어진다. 거부하면 아무것도 쓰지 않는다.
    `Stop`이면 결과 문서만 쓰고(추가 출력 없음) 원장 행의 종료 코드를 1로 남긴 뒤 다시 올린다.
    """
    reject_sealed(args.ledger, args.rules, *outputs, *[p for p in paths if p is not None])
    for p in outputs:
        if Path(p).exists():
            raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {p}")
    ledger = Ledger(args.ledger)
    started = now()
    info = rules_mod.check(args.rules, ledger=ledger, run_id=args.run_id)
    stop: Stop | None = None
    try:
        doc, extra = compute(info["rules"])
    except Stop as e:
        stop, doc, extra = e, e.doc, []
    commit, dirty = code_state()
    doc = {"jira": jira, "stage": stage, "rules_sha256": info["rules_sha"], "rules_commit": info["rules_commit"],
           "code_commit": commit, "code_dirty": dirty, "stopped": str(stop) if stop else None,
           "outputs": {Path(p).name: sha256_bytes(data) for p, data in extra}, "runtime": runtime(), **doc}
    data = canonical(doc)
    row = {"run_id": args.run_id, "jira": jira, "stage": stage, "started_at": started, "ended_at": now(),
           "rules_sha": info["rules_sha"], "rules_commit": info["rules_commit"], "code_commit": commit,
           "inputs": doc.get("inputs"), "output_path": str(outputs[0]), "output_sha": sha256_bytes(data),
           "exit_code": stop.code if stop else 0,
           "note": "; ".join(n for n in (str(stop) if stop else None,
                                         "ml/training·ml/guard·ml/evaluation에 커밋되지 않은 변경 있음" if dirty else None) if n) or None}
    write_outputs([(Path(outputs[0]), data), *extra], ledger, {k: v for k, v in row.items() if v is not None})
    if stop:
        raise stop
    return doc


def cli(main: Callable[[], object]) -> int:
    """CLI 진입점. `GuardError`는 가드 종료 코드로, `Stop`은 그 `code`(규칙 중단 1, 자식 실패 11)로 바꾼다."""
    try:
        return run_cli(main)
    except Stop as e:
        print(f"중단: {e}", file=sys.stderr)
        return e.code
