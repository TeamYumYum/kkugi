"""G3 동결 기록 검증과 D6 1회 제한(S15P31E101-428 플랜 2.9).

D6 평가 도구(W11)는 실행 전에 `authorize_d6_eval`을 거친다. 기록이 없거나 다음 조건 중 하나라도 어긋나면 코드 6이다.

- 승인자가 규칙 파일 `g3_approvers`의 사람 이름이다. 빈 값과 AI 행위자(`claude`·`codex`·`gpt`·`assistant`·`local_`)는 거부한다.
- 승인 원문 위치와 그 SHA가 있고, 원문 파일의 실제 SHA가 같다.
- 분류기 모델·탐지기 모델·사전·sim 표·매핑·전처리·임계값 파일의 경로와 SHA가 모두 있고 실제 파일 SHA와 같다.
  W11은 탐지 + 영역별 분류 경로를 평가하므로 탐지기도 동결한다(S15P31E101-745). 탐지 임계값·후처리·상한은
  `thresholds`가 가리키는 파일(운영 탐지기의 `detector.json`)에 있다.
- 원장 경로가 규칙 `d6.access_ledger`(서버 `~/runs/S15P31E101-427/ledger.jsonl`) 하나다. 다른 경로는 코드 6이다(U2).
- 원장의 D6 접근 횟수(`d6_eval` 행 수)가 0이고, 원장 밖 표지 파일(`<원장>.d6-anchor.json`)이 없다.
  통과하면 같은 원장 잠금 안에서 `d6_eval` 행을 쓰고(U8), 그때의 원장 행 수와 머리 SHA를 표지 파일에 남긴다.
  두 번째 실행은 코드 6이다. 표지 뒤 원장이 짧아지거나 고쳐졌으면 코드 10이다(U2).

기록 형식(JSON):
    {"approver": "박시현", "approval_ref": "<원문 파일>", "approval_sha256": "...", "approved_at": "2026-...",
     "artifacts": {"model": {"path": "...", "sha256": "..."}, "detector": {...}, "dictionary": {...}, "sim_table": {...},
                   "mapping": {...}, "preprocess": {...}, "thresholds": {...}}}

    python -m guard.g3_record authorize --record <g3.json> --ledger <원장> --run-id <실행 ID>
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
from pathlib import Path

from guard import rules as rules_mod
from guard.exit_codes import G3_INVALID, LEDGER_INTEGRITY, GuardError, run_cli
from guard.ledger import Ledger, contains_head
from guard.paths import is_sealed
from guard.rules import sha256_file

ARTIFACTS = ("model", "detector", "dictionary", "sim_table", "mapping", "preprocess", "thresholds")
AI_ACTOR = re.compile(r"claude|codex|gpt|assistant|^local_", re.IGNORECASE)


def access_ledger_path(rules: dict) -> Path:
    return Path(os.path.realpath(os.path.expanduser(rules_mod.require(rules, "d6", "access_ledger"))))


def anchor_path(ledger: Ledger) -> Path:
    return ledger.path.with_name(ledger.path.name + ".d6-anchor.json")


def check_access(rules: dict, ledger: Ledger, rows: list[dict]) -> None:
    """D6 접근 원장이 정해진 경로이고, 표지 파일과 원장 행 기준으로 아직 접근하지 않았는지 본다."""
    if Path(os.path.realpath(ledger.path)) != access_ledger_path(rules):
        raise GuardError(G3_INVALID, f"D6 접근 원장은 {access_ledger_path(rules)} 하나다: {ledger.path}")
    anchor = anchor_path(ledger)
    if anchor.exists():
        try:
            mark = json.loads(anchor.read_text(encoding="utf-8"))
            count, head = int(mark["ledger_rows"]), str(mark["ledger_head"])
        except (OSError, ValueError, KeyError, TypeError) as e:
            raise GuardError(LEDGER_INTEGRITY, f"D6 표지 파일을 읽지 못했다: {e}") from e
        if not contains_head(rows, count, head):
            raise GuardError(LEDGER_INTEGRITY, "D6 표지 뒤 원장이 짧아지거나 고쳐졌다")
        raise GuardError(G3_INVALID, "D6 접근 횟수가 이미 소진됐다(표지 파일 있음)")
    if sum(1 for r in rows if r.get("stage") == "d6_eval") != 0:
        raise GuardError(G3_INVALID, "D6 접근 횟수가 이미 소진됐다(원장 d6_eval 행 있음)")


def validate(record_path: str | Path | None, rules: dict, ledger: Ledger, rows: list[dict] | None = None) -> dict:
    if record_path is None or not Path(record_path).is_file():
        raise GuardError(G3_INVALID, "G3 동결 기록이 없다")
    try:
        record = json.loads(Path(record_path).read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        raise GuardError(G3_INVALID, f"G3 동결 기록을 읽지 못했다: {e}") from e
    if not isinstance(record, dict):
        raise GuardError(G3_INVALID, "G3 동결 기록이 객체가 아니다")

    approver = record.get("approver")
    if not isinstance(approver, str) or not approver.strip():
        raise GuardError(G3_INVALID, "승인자가 비어 있다")
    if AI_ACTOR.search(approver.strip()):
        raise GuardError(G3_INVALID, f"승인자가 AI 행위자다: {approver}")
    if approver.strip() not in rules["g3_approvers"]:
        raise GuardError(G3_INVALID, f"승인자가 허용 목록에 없다: {approver}")
    if not record.get("approved_at"):
        raise GuardError(G3_INVALID, "승인 시각이 없다")
    _check_file(record.get("approval_ref"), record.get("approval_sha256"), "승인 원문")

    artifacts = record.get("artifacts")
    if not isinstance(artifacts, dict):
        raise GuardError(G3_INVALID, "artifacts가 없다")
    missing = [k for k in ARTIFACTS if not isinstance(artifacts.get(k), dict)]
    if missing:
        raise GuardError(G3_INVALID, f"동결 파일이 빠졌다: {missing}")
    for key in ARTIFACTS:
        _check_file(artifacts[key].get("path"), artifacts[key].get("sha256"), key)

    check_access(rules, ledger, ledger.rows() if rows is None else rows)
    return record


def authorize_d6_eval(record_path, rules: dict, ledger: Ledger, run_id: str, rules_sha: str | None = None) -> dict:
    """검사와 `d6_eval` 기록, 표지 파일 쓰기를 한 원장 잠금 안에서 한다(U8)."""
    with ledger.transaction() as tx:
        record = validate(record_path, rules, ledger, tx.rows)
        row = tx.append({"run_id": run_id, "stage": "d6_eval", "d6_access": 1, "rules_sha": rules_sha,
                         "g3_record_sha": sha256_file(record_path), "approval_ref": record["approval_ref"], "exit_code": 0})
        count, head = tx.head()
        with open(anchor_path(ledger), "x", encoding="utf-8") as f:
            json.dump({"ledger_rows": count, "ledger_head": head, "run_id": run_id,
                       "g3_record_sha": row["g3_record_sha"]}, f, ensure_ascii=False)
    return row


def _check_file(path, expected, what: str) -> None:
    if not isinstance(path, str) or not path or not isinstance(expected, str) or len(expected) != 64:
        raise GuardError(G3_INVALID, f"{what}의 경로나 SHA가 없다")
    if is_sealed(path):
        raise GuardError(G3_INVALID, f"{what} 경로가 봉인 경로다: {path}")
    if not Path(path).is_file():
        raise GuardError(G3_INVALID, f"{what} 파일이 없다: {path}")
    actual = sha256_file(path)
    if actual != expected:
        raise GuardError(G3_INVALID, f"{what} SHA {actual}가 기록 {expected}와 다르다")


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="G3 동결 기록 검증")
    sub = parser.add_subparsers(dest="cmd", required=True)
    for name in ("check", "authorize"):
        p = sub.add_parser(name)
        p.add_argument("--record")
        p.add_argument("--ledger", required=True)
        p.add_argument("--rules", default=str(rules_mod.DEFAULT_RULES))
        p.add_argument("--run-id", default="d6-eval")
    args = parser.parse_args(argv)
    ledger = Ledger(args.ledger)
    info = rules_mod.check(args.rules, ledger=ledger, run_id=args.run_id)
    if args.cmd == "check":
        validate(args.record, info["rules"], ledger)
        print(json.dumps({"valid": True, "d6_access": ledger.d6_access_count()}))
    else:
        row = authorize_d6_eval(args.record, info["rules"], ledger, args.run_id, info["rules_sha"])
        print(json.dumps({"authorized": True, "d6_access": ledger.d6_access_count(), "prev_sha": row["prev_sha"]}))


if __name__ == "__main__":
    sys.exit(run_cli(main))
