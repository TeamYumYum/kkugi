"""P1~P4 CLI 공용 실행 틀: 봉인 경로 거부, 규칙 SHA 대조, 출력과 원장 행 함께 쓰기."""

from __future__ import annotations

import argparse
import json
import subprocess
from collections.abc import Callable
from pathlib import Path

from guard import rules as rules_mod
from guard.blocklist import write_outputs
from guard.exit_codes import INPUT_REJECTED, GuardError
from guard.ledger import Ledger, now
from guard.paths import reject_sealed
from guard.rules import sha256_bytes

JIRA = "S15P31E101-433"


def add_s411_args(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--s411", required=True, help="411 산출물 폴더(out-v1)")
    parser.add_argument("--stage-summary-sha", required=True, help="411 stage-summary.json의 기대 SHA256")


def add_common_args(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--out", required=True, help="새 결과 JSON 경로")
    parser.add_argument("--ledger", required=True, help="실행 원장 JSONL")
    parser.add_argument("--rules", default=str(rules_mod.DEFAULT_RULES))
    parser.add_argument("--run-id", required=True)


def code_state() -> tuple[str | None, bool | None]:
    """이 도구가 있는 저장소의 HEAD 커밋과, `ml/evaluation`·`ml/guard`에 커밋되지 않은 변경이 있는지.

    P3·P4는 `evaluation.classifier_runtime`과 `guard`를 쓰므로 도구 폴더보다 넓게 본다.
    """
    here = Path(__file__).resolve().parent
    scope = [str(here.parent), str(here.parents[1] / "guard")]
    try:
        head = subprocess.run(["git", "-C", str(here), "rev-parse", "HEAD"], check=True, capture_output=True).stdout
        dirty = subprocess.run(["git", "-C", str(here), "status", "--porcelain", "--", *scope], check=True,
                               capture_output=True).stdout
    except (subprocess.CalledProcessError, OSError):
        return None, None
    return head.decode().strip(), bool(dirty.strip())


def run(args: argparse.Namespace, stage: str, extra_paths: list, compute: Callable[[dict], dict], jira: str = JIRA) -> dict:
    """규칙을 대조한 뒤 `compute(rules)`의 결과를 `args.out`에 쓰고 원장 행을 남긴다. 거부하면 출력이 없다."""
    reject_sealed(*[p for p in (getattr(args, "s411", None), args.out, args.ledger, args.rules) if p], *extra_paths)
    if Path(args.out).exists():
        raise GuardError(INPUT_REJECTED, f"출력 경로가 이미 있다: {args.out}")
    ledger = Ledger(args.ledger)
    started = now()
    info = rules_mod.check(args.rules, ledger=ledger, run_id=args.run_id)
    doc = compute(info["rules"])
    commit, dirty = code_state()
    doc = {"jira": jira, "stage": stage, "rules_sha256": info["rules_sha"], "rules_commit": info["rules_commit"],
           "code_commit": commit, "code_dirty": dirty, **doc}
    data = (json.dumps(doc, ensure_ascii=False, indent=1, sort_keys=True) + "\n").encode("utf-8")
    row = {"run_id": args.run_id, "jira": jira, "stage": stage, "started_at": started, "ended_at": now(),
           "rules_sha": info["rules_sha"], "rules_commit": info["rules_commit"], "code_commit": commit,
           "inputs": doc["inputs"], "output_path": str(args.out), "output_sha": sha256_bytes(data), "exit_code": 0,
           "note": "ml/evaluation·ml/guard에 커밋되지 않은 변경 있음" if dirty else None}
    write_outputs([(Path(args.out), data)], ledger, {k: v for k, v in row.items() if v is not None})
    return doc
